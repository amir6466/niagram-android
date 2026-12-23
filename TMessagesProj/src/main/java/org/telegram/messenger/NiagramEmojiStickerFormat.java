package org.telegram.messenger;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;

/** Real pixel conversion to a static 512px WEBP. Custom-emoji bytes are never uploaded unchanged. */
public final class NiagramEmojiStickerFormat {
    public static final int SIDE=512, MAX_BYTES=512*1024;
    private static final long MAX_INPUT_BYTES=16L*1024*1024;
    private static final int MAX_INPUT_SIDE=2048;
    private static final String PREFIX="niagram-emoji-sticker-";
    private NiagramEmojiStickerFormat() {}

    public static final class Result {
        public final File file;
        private boolean retained;
        private Result(File file){this.file=file;}
        public void retain(){retained=true;}
        public void discard(){if(!retained)deleteOwned(file);}
    }
    private static void deleteOwned(File file){
        if(file==null)return;
        try{File cache=FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);if(cache==null)return;File directory=cache.getCanonicalFile();if(file.getName().startsWith(PREFIX)&&directory.equals(file.getCanonicalFile().getParentFile()))file.delete();}catch(IOException ignored){}
    }
    private static boolean live(BooleanSupplier owner){try{return owner.getAsBoolean();}catch(RuntimeException revoked){return false;}}
    private static boolean dimensions(int width,int height){return width>0&&height>0&&width<=MAX_INPUT_SIDE&&height<=MAX_INPUT_SIDE;}
    private static Bitmap decode(File source,String mime)throws Exception {
        if("image/webp".equals(mime)){
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(source.getAbsolutePath(),bounds);
            if(!dimensions(bounds.outWidth,bounds.outHeight)||!"image/webp".equals(bounds.outMimeType))return null;
            BitmapFactory.Options options=new BitmapFactory.Options();options.inPreferredConfig=Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(source.getAbsolutePath(),options);
        }
        if(!"video/webm".equals(mime))return null;
        MediaMetadataRetriever video=new MediaMetadataRetriever();
        try{
            video.setDataSource(source.getAbsolutePath());
            int width=Integer.parseInt(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height=Integer.parseInt(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            if(!dimensions(width,height))return null;
            return video.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        }finally{video.release();}
    }
    public static Result convert(File source,String mime,BooleanSupplier owner)throws Exception {
        if(source==null||!source.isFile()||source.length()<=0||source.length()>MAX_INPUT_BYTES||!live(owner))return null;
        Bitmap decoded=null,canvasBitmap=null;File output=null;boolean success=false;
        try{
            decoded=decode(source,mime);
            if(decoded==null||!dimensions(decoded.getWidth(),decoded.getHeight())||!live(owner))return null;
            canvasBitmap=Bitmap.createBitmap(SIDE,SIDE,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(canvasBitmap);
            float scale=496f/Math.max(decoded.getWidth(),decoded.getHeight());
            float width=decoded.getWidth()*scale,height=decoded.getHeight()*scale;
            RectF destination=new RectF((SIDE-width)/2f,(SIDE-height)/2f,(SIDE+width)/2f,(SIDE+height)/2f);
            canvas.drawBitmap(decoded,null,destination,new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG));
            if(!live(owner))return null;
            File directory=FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
            if(directory==null||!directory.isDirectory())return null;
            output=File.createTempFile(PREFIX,".webp",directory);
            for(int quality:new int[]{95,85,70,50}){
                if(!live(owner))return null;
                boolean encoded=false;
                try(OutputStream stream=new LimitedOutput(new FileOutputStream(output))){encoded=canvasBitmap.compress(Bitmap.CompressFormat.WEBP,quality,stream);}catch(IOException tooLarge){/* Retry this owned file at the next native WEBP quality. */}
                if(encoded&&valid(output)&&decodesAsSticker(output)){
                    if(!live(owner))return null;
                    success=true;return new Result(output);
                }
            }
            return null;
        }finally{
            if(decoded!=null)decoded.recycle();
            if(canvasBitmap!=null)canvasBitmap.recycle();
            if(!success)deleteOwned(output);
        }
    }
    private static final class LimitedOutput extends FilterOutputStream {
        private int written;
        LimitedOutput(OutputStream output){super(output);}
        @Override public void write(int value)throws IOException{if(written>=MAX_BYTES)throw new IOException("Sticker output exceeds512KiB");out.write(value);written++;}
        @Override public void write(byte[] buffer,int offset,int length)throws IOException{if(length<0||written>MAX_BYTES-length)throw new IOException("Sticker output exceeds512KiB");out.write(buffer,offset,length);written+=length;}
    }
    private static boolean decodesAsSticker(File file){
        Bitmap bitmap=null;
        try{
            bitmap=BitmapFactory.decodeFile(file.getAbsolutePath());
            return bitmap!=null&&bitmap.getWidth()==SIDE&&bitmap.getHeight()==SIDE
                    &&(bitmap.getPixel(0,0)>>>24)==0&&(bitmap.getPixel(SIDE-1,0)>>>24)==0
                    &&(bitmap.getPixel(0,SIDE-1)>>>24)==0&&(bitmap.getPixel(SIDE-1,SIDE-1)>>>24)==0;
        }catch(RuntimeException invalid){return false;}finally{if(bitmap!=null)bitmap.recycle();}
    }
    private static long little(byte[] data,int at,int count){long result=0;for(int i=0;i<count;i++)result|=(long)(data[at+i]&255)<<(8*i);return result;}
    private static boolean tag(byte[] data,int at,String value){for(int i=0;i<4;i++)if(data[at+i]!=(byte)value.charAt(i))return false;return true;}
    /** Independent container gate; a complete native decoder also verifies every newly encoded output. */
    public static boolean valid(File file){
        if(file==null||!file.isFile()||file.length()<30||file.length()>MAX_BYTES)return false;
        try(FileInputStream input=new FileInputStream(file)){
            byte[] data=new byte[(int)file.length()];int read=0;while(read<data.length){int n=input.read(data,read,data.length-read);if(n<0)return false;read+=n;}
            if(input.read()!=-1||!tag(data,0,"RIFF")||!tag(data,8,"WEBP")||little(data,4,4)+8!=data.length)return false;
            int at=12,images=0;boolean alpha=false,extended=false;int width=0,height=0;
            while(at<data.length){
                if(at>data.length-8)return false;long length=little(data,at+4,4),end=(long)at+8+length,next=end+(length&1);
                if(end>data.length||next>data.length||next<=at)return false;int body=at+8;
                if(tag(data,at,"ANIM")||tag(data,at,"ANMF"))return false;
                if(tag(data,at,"VP8X")){
                    if(extended||images!=0||length!=10||(data[body]&2)!=0)return false;
                    extended=true;alpha=(data[body]&16)!=0;
                    if(little(data,body+4,3)+1!=SIDE||little(data,body+7,3)+1!=SIDE)return false;
                }else if(tag(data,at,"ALPH")){
                    if(!extended||images!=0||length<1)return false;alpha=true;
                }else if(tag(data,at,"VP8 ")){
                    if(++images!=1||length<10||(data[body]&1)!=0||(data[body+3]&255)!=0x9d||(data[body+4]&255)!=1||(data[body+5]&255)!=0x2a)return false;
                    width=(int)little(data,body+6,2)&0x3fff;height=(int)little(data,body+8,2)&0x3fff;
                }else if(tag(data,at,"VP8L")){
                    if(++images!=1||length<5||(data[body]&255)!=0x2f)return false;
                    long bits=little(data,body+1,4);width=(int)(bits&0x3fff)+1;height=(int)((bits>>>14)&0x3fff)+1;alpha|=((bits>>>28)&1)!=0;
                }else return false; // Native encoder emits no original EXIF/XMP/unknown metadata.
                if((length&1)!=0&&data[(int)end]!=0)return false;at=(int)next;
            }
            return at==data.length&&images==1&&width==SIDE&&height==SIDE&&alpha;
        }catch(Exception invalid){return false;}
    }
}

package org.telegram.messenger;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import androidx.core.content.FileProvider;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.browser.Browser;
import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Explicit ordinary-media exports. No protected-window capture, cache recovery or automatic download. */
public final class NiagramXfMediaActions {
    private NiagramXfMediaActions() {}
    public static boolean eligible(MessageObject message) {
        if(!NiagramXfMedia.ordinary(message)||message.deleted||message.getId()<=0||!NiagramRestrictedAccess.canExport(message.currentAccount,message.getDialogId()))return false;
        NiagramXfFilters.Decision filter=NiagramXfFilters.decide(message);
        return filter.mode==NiagramXfFilters.NATIVE&&filter.ranges.isEmpty();
    }
    public static BooleanSupplier lease(MessageObject message) {
        if(!eligible(message))return ()->false;
        final NiagramRestrictedAccess.Token owner=NiagramRestrictedAccess.capture(message.currentAccount);
        final org.telegram.tgnet.TLRPC.Message original=message.messageOwner;
        final int id=message.getId(),edit=message.messageOwner.edit_date;
        final int account=message.currentAccount;
        final long dialog=message.getDialogId();
        return ()->NiagramRestrictedAccess.current(owner)&&eligible(message)&&message.messageOwner==original
                &&message.currentAccount==account&&message.getId()==id&&message.getDialogId()==dialog&&message.messageOwner.edit_date==edit;
    }
    public static File cached(MessageObject message) {
        if(!eligible(message))return null;
        File file=FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        if((file==null||!file.isFile())&&message.messageOwner.attachPath!=null&&!message.messageOwner.attachPath.isEmpty())file=new File(message.messageOwner.attachPath);
        return file!=null&&file.isFile()&&file.length()>0&&file.canRead()?file:null;
    }
    private static void copyFile(Activity activity,File file,BooleanSupplier owner) {
        if(!owner.getAsBoolean())return;
        try {
            android.net.Uri uri=FileProvider.getUriForFile(activity,ApplicationLoader.getApplicationId()+".provider",file);
            if(!owner.getAsBoolean())return;
            ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newUri(activity.getContentResolver(),"Niagram media",uri));
        }catch(RuntimeException unavailable){notice(activity,"Copy failed",owner);}
    }
    public static void copyPhoto(Activity activity,MessageObject message,BooleanSupplier scene) {
        BooleanSupplier identity=lease(message); BooleanSupplier owner=()->identity.getAsBoolean()&&scene.getAsBoolean();
        if(!owner.getAsBoolean()||!photoLike(message))return;
        File file=cached(message);if(file==null){notice(activity,"Download this photo first",owner);return;}
        copyFile(activity,file,owner);
    }
    public static void copyFrame(Activity activity,MessageObject message,long positionMs,BooleanSupplier scene) {
        BooleanSupplier identity=lease(message); BooleanSupplier owner=()->identity.getAsBoolean()&&scene.getAsBoolean();
        if(!owner.getAsBoolean()||!(message.isVideo()||message.isGif()||message.isRoundVideo()))return;
        File source=cached(message);if(source==null){notice(activity,"Download this video first",owner);return;}
        copyCachedFrame(activity,source,positionMs,owner);
    }
    /** Caller must supply its actual native export admission and captured owner/scene lease. */
    public static void copyCachedPhoto(Activity activity,File source,BooleanSupplier owner) {
        if(source!=null&&source.isFile()&&source.length()>0&&owner.getAsBoolean())copyFile(activity,source,owner);
    }
    /** Used also by native-permitted story exports; no Surface/Texture or protected-window capture. */
    public static void copyCachedFrame(Activity activity,File source,long positionMs,BooleanSupplier owner) {
        if(!owner.getAsBoolean()||source==null||!source.isFile()||source.length()<=0||!source.canRead())return;
        Utilities.globalQueue.postRunnable(()->{
            MediaMetadataRetriever reader=new MediaMetadataRetriever();Bitmap frame=null;File target=null;
            try {
                if(!owner.getAsBoolean())return;
                reader.setDataSource(source.getAbsolutePath());
                int width=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int height=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                if(!validFrameSize(width,height))throw new IllegalArgumentException("Frame dimensions exceed limit");
                frame=reader.getFrameAtTime(safeMicros(positionMs),MediaMetadataRetriever.OPTION_CLOSEST);
                if(frame==null||!owner.getAsBoolean())return;
                File folder=new File(activity.getCacheDir(),"niagram-xf-media-clipboard");
                if(!folder.getCanonicalFile().getParentFile().equals(activity.getCacheDir().getCanonicalFile()))throw new IllegalStateException("Invalid clipboard cache location");
                if(!folder.isDirectory()&&!folder.mkdirs())throw new IllegalStateException("Clipboard cache unavailable");
                cleanup(folder);
                target=new File(folder,"xf-frame-"+UUID.randomUUID()+".png");
                try(FileOutputStream stream=new FileOutputStream(target)){if(!frame.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IllegalStateException("Frame encoding failed");}
                if(target.length()>32L*1024*1024)throw new IllegalArgumentException("Encoded frame exceeds cache limit");
                trim(folder,target);
                final File result=target;
                AndroidUtilities.runOnUIThread(()->{if(owner.getAsBoolean())copyFile(activity,result,owner);else ownedDelete(folder,result);});
            }catch(Exception|OutOfMemoryError failed){if(target!=null)ownedDelete(target.getParentFile(),target);notice(activity,"Unable to copy this video frame",owner);}
            finally{if(frame!=null)frame.recycle();try{reader.release();}catch(Exception ignored){}}
        });
    }
    public static void scanQr(Activity activity,MessageObject message,long positionMs,Theme.ResourcesProvider theme,BooleanSupplier scene) {
        BooleanSupplier identity=lease(message);BooleanSupplier owner=()->identity.getAsBoolean()&&scene.getAsBoolean();
        if(!owner.getAsBoolean())return;
        File file=cached(message);if(file==null){notice(activity,"Download this photo first",owner);return;}
        Utilities.globalQueue.postRunnable(()->{
            Bitmap bitmap=null;
            try{
                if(!owner.getAsBoolean())return;
                if(photoLike(message)) {
                    BitmapFactory.Options dimensions=new BitmapFactory.Options();dimensions.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),dimensions);
                    if(dimensions.outWidth<=0||dimensions.outHeight<=0)throw new IllegalArgumentException("Invalid image");
                    BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;
                    while((long)(dimensions.outWidth/options.inSampleSize)*(dimensions.outHeight/options.inSampleSize)>4194304L)options.inSampleSize*=2;
                    bitmap=BitmapFactory.decodeFile(file.getAbsolutePath(),options);
                } else {
                    MediaMetadataRetriever video=new MediaMetadataRetriever();
                    try {
                        video.setDataSource(file.getAbsolutePath());
                        int width=Integer.parseInt(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                        int height=Integer.parseInt(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                        if(!validFrameSize(width,height))throw new IllegalArgumentException("Frame dimensions exceed limit");
                        bitmap=video.getFrameAtTime(safeMicros(positionMs),MediaMetadataRetriever.OPTION_CLOSEST);
                    } finally {video.release();}
                    if(bitmap!=null&&(long)bitmap.getWidth()*bitmap.getHeight()>4194304L) {
                        float scale=(float)Math.sqrt(4194304.0/((long)bitmap.getWidth()*bitmap.getHeight()));
                        Bitmap scaled=Bitmap.createScaledBitmap(bitmap,Math.max(1,(int)(bitmap.getWidth()*scale)),Math.max(1,(int)(bitmap.getHeight()*scale)),true);
                        if(scaled!=bitmap)bitmap.recycle();bitmap=scaled;
                    }
                }
                if(bitmap==null)throw new IllegalArgumentException("Invalid image");
                int width=bitmap.getWidth(),height=bitmap.getHeight();int[] pixels=new int[width*height];bitmap.getPixels(pixels,0,width,0,0,width,height);
                String text=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width,height,pixels)))).getText();
                if(text==null||text.isEmpty()||text.length()>8192)throw new IllegalArgumentException("No usable QR code");
                AndroidUtilities.runOnUIThread(()->{
                    if(!owner.getAsBoolean())return;
                    AlertDialog.Builder dialog=new AlertDialog.Builder(activity,theme).setTitle("QR").setMessage(text)
                            .setNegativeButton(LocaleController.getString(R.string.Cancel),null)
                            .setPositiveButton(LocaleController.getString(R.string.Copy),(d,w)->{if(owner.getAsBoolean())((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("QR",text));});
                    if(openableQr(text))dialog.setNeutralButton(LocaleController.getString(R.string.Open),(d,w)->{if(owner.getAsBoolean())Browser.openUrl(activity,text);});
                    dialog.show();
                });
            }catch(Exception|OutOfMemoryError none){notice(activity,"No QR code found",owner);}finally{if(bitmap!=null)bitmap.recycle();}
        });
    }
    public static boolean validFrameSize(int width,int height){return width>0&&height>0&&(long)width*height<=16777216L;}
    public static boolean photoLike(MessageObject message){if(message==null)return false;if(message.isPhoto())return true;org.telegram.tgnet.TLRPC.MessageMedia media=MessageObject.getMedia(message.messageOwner);return media instanceof org.telegram.tgnet.TLRPC.TL_messageMediaWebPage&&media.webpage!=null&&media.webpage.photo!=null&&media.webpage.document==null;}
    public static long safeMicros(long milliseconds){return milliseconds<0?0:milliseconds>Long.MAX_VALUE/1000?Long.MAX_VALUE:milliseconds*1000;}
    public static boolean openableQr(String text){String value=text.toLowerCase(java.util.Locale.ROOT);return value.startsWith("https://")||value.startsWith("http://")||value.startsWith("tg://");}
    private static void notice(Activity activity,String text,BooleanSupplier owner){AndroidUtilities.runOnUIThread(()->{if(owner.getAsBoolean())android.widget.Toast.makeText(activity,text,android.widget.Toast.LENGTH_LONG).show();});}
    private static void cleanup(File folder){File[] files=folder.listFiles();if(files==null)return;long cutoff=System.currentTimeMillis()-2*24*60*60*1000L;for(File file:files)if(file.getName().startsWith("xf-frame-")&&file.getName().endsWith(".png")&&file.lastModified()<cutoff)ownedDelete(folder,file);}
    private static void trim(File folder,File keep){File[] files=folder.listFiles();if(files==null)return;java.util.Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));long bytes=keep.length();int count=1;for(File file:files){if(file.equals(keep)||!file.getName().startsWith("xf-frame-")||!file.getName().endsWith(".png"))continue;if(count>=8||bytes+file.length()>64L*1024*1024)ownedDelete(folder,file);else{count++;bytes+=file.length();}}}
    private static void ownedDelete(File folder,File file){try{if(folder!=null&&file.getCanonicalFile().getParentFile().equals(folder.getCanonicalFile())&&file.getName().startsWith("xf-frame-")&&file.getName().endsWith(".png"))file.delete();}catch(Exception ignored){}}
}

package org.telegram.messenger;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Build;
import androidx.core.content.FileProvider;
import org.telegram.tgnet.TLRPC;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Explicit ordinary cached-file operations. User source files and protected-media lifecycles are never changed. */
public final class NiagramXfMessageFiles {
    private NiagramXfMessageFiles(){}
    public static boolean contained(File root,File file){try{if(root==null||file==null||!root.isDirectory())return false;String parent=root.getCanonicalPath(),child=file.getCanonicalPath();return child.startsWith(parent+File.separator)&&!file.getAbsolutePath().equals(root.getAbsolutePath());}catch(IOException invalid){return false;}}
    private static boolean managed(File file){if(file==null||!file.isFile())return false;for(int type=FileLoader.MEDIA_DIR_IMAGE;type<=FileLoader.MEDIA_DIR_FILES;type++)if(contained(FileLoader.checkDirectory(type),file))return true;return false;}
    private static ArrayList<File> files(MessageObject message){
        ArrayList<File> result=new ArrayList<>();if(!NiagramXfMediaActions.eligible(message))return result;
        FileLoader loader=FileLoader.getInstance(message.currentAccount);HashSet<String> seen=new HashSet<>();ArrayList<File> candidates=new ArrayList<>();candidates.add(loader.getPathToMessage(message.messageOwner));
        TLRPC.Document document=message.getDocument();if(document!=null){candidates.add(loader.getPathToAttach(document,false));candidates.add(loader.getPathToAttach(document,true));}
        TLRPC.MessageMedia media=MessageObject.getMedia(message.messageOwner);if(media!=null&&media.alt_documents!=null)for(TLRPC.Document alternate:media.alt_documents){candidates.add(loader.getPathToAttach(alternate,false));candidates.add(loader.getPathToAttach(alternate,true));}
        File original=null;try{if(message.messageOwner.attachPath!=null&&!message.messageOwner.attachPath.isEmpty())original=new File(message.messageOwner.attachPath).getCanonicalFile();}catch(IOException ignored){}
        for(File file:candidates)if(managed(file))try{File canonical=file.getCanonicalFile();if(!canonical.equals(original)&&seen.add(canonical.getPath()))result.add(canonical);}catch(IOException ignored){}
        return result;
    }
    public static boolean canClear(MessageObject message){return NiagramXfMediaActions.eligible(message)&&MediaController.getInstance().getPlayingMessageObject()!=message&&!FileLoader.getInstance(message.currentAccount).isLoadingFile(message.getFileName())&&!files(message).isEmpty();}
    public static void clear(MessageObject message,BooleanSupplier scene,Runnable changed){
        BooleanSupplier identity=NiagramXfMediaActions.lease(message);BooleanSupplier owner=()->identity.getAsBoolean()&&scene.getAsBoolean();if(!owner.getAsBoolean()||!canClear(message))return;
        ArrayList<File> selected=files(message);HashMap<String,long[]> pins=new HashMap<>();for(File file:selected)pins.put(file.getPath(),new long[]{file.length(),file.lastModified()});
        Utilities.globalQueue.postRunnable(()->{
            if(!owner.getAsBoolean()||!canClear(message))return;boolean removed=false;
            for(File file:selected){if(!owner.getAsBoolean())break;long[] pin=pins.get(file.getPath());if(pin==null||!managed(file)||file.length()!=pin[0]||file.lastModified()!=pin[1])continue;
                try{if(file.isFile()&&file.getCanonicalFile().equals(file))removed|=file.delete();}catch(IOException ignored){}
            }
            final boolean success=removed;AndroidUtilities.runOnUIThread(()->{if(!owner.getAsBoolean())return;message.checkMediaExistance();if(success)ImageLoader.getInstance().clearMemory();if(changed!=null)changed.run();});
        });
    }
    public static void copyAsSticker(Activity activity,MessageObject message,BooleanSupplier scene,Runnable copied){
        BooleanSupplier identity=NiagramXfMediaActions.lease(message);BooleanSupplier owner=()->identity.getAsBoolean()&&scene.getAsBoolean();
        if(activity==null||!owner.getAsBoolean()||!NiagramXfMediaActions.photoLike(message))return;
        final File input=NiagramXfMediaActions.cached(message);if(input==null||input.length()>64L*1024*1024)return;
        Utilities.globalQueue.postRunnable(()->{
            Bitmap bitmap=null,scaled=null;File output=null;boolean handedOff=false;
            try{
                if(!owner.getAsBoolean())return;
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(input.getPath(),bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>65535||bounds.outHeight>65535)return;
                int sample=1;while(bounds.outWidth/sample>1024||bounds.outHeight/sample>1024)sample*=2;
                BitmapFactory.Options decode=new BitmapFactory.Options();decode.inSampleSize=sample;decode.inPreferredConfig=Bitmap.Config.ARGB_8888;bitmap=BitmapFactory.decodeFile(input.getPath(),decode);if(bitmap==null||!owner.getAsBoolean())return;
                float factor=Math.min(1f,512f/Math.max(bitmap.getWidth(),bitmap.getHeight()));int width=Math.max(1,Math.round(bitmap.getWidth()*factor)),height=Math.max(1,Math.round(bitmap.getHeight()*factor));scaled=Bitmap.createScaledBitmap(bitmap,width,height,true);
                File folder=new File(activity.getCacheDir(),"niagram-xf-sticker-clipboard");if(!folder.isDirectory()&&!folder.mkdirs())return;
                File[] existing=folder.listFiles();if(existing!=null){long bytes=0;int count=0;for(File file:existing)if(file.isFile()){bytes+=file.length();count++;}if(count>=64||bytes>32L*1024*1024)throw new IOException("Clipboard cache full");}
                output=new File(folder,UUID.randomUUID()+".webp");if(!contained(folder,output))return;
                try(FileOutputStream stream=new FileOutputStream(output)){if(!scaled.compress(Build.VERSION.SDK_INT>=30?Bitmap.CompressFormat.WEBP_LOSSY:Bitmap.CompressFormat.WEBP,90,stream))throw new IOException("WebP encoding failed");}
                if(output.length()<=0||output.length()>512*1024||!owner.getAsBoolean())return;
                final File result=output;handedOff=true;
                AndroidUtilities.runOnUIThread(()->{
                    boolean retained=false;
                    try{if(!owner.getAsBoolean())return;android.net.Uri uri=FileProvider.getUriForFile(activity,ApplicationLoader.getApplicationId()+".provider",result);if(!owner.getAsBoolean())return;ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);if(clipboard==null)return;clipboard.setPrimaryClip(ClipData.newUri(activity.getContentResolver(),"Niagram sticker",uri));retained=true;if(copied!=null)copied.run();}
                    catch(RuntimeException ignored){}finally{if(!retained){result.delete();failure(activity,owner);}}
                });
            }catch(IOException|RuntimeException|OutOfMemoryError ignored){}
            finally{if(scaled!=null&&scaled!=bitmap)scaled.recycle();if(bitmap!=null)bitmap.recycle();if(!handedOff){if(output!=null)output.delete();failure(activity,owner);}}
        });
    }
    private static void failure(Activity activity,BooleanSupplier owner){AndroidUtilities.runOnUIThread(()->{if(owner.getAsBoolean())android.widget.Toast.makeText(activity,"fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"تبدیل عکس به استیکر انجام نشد؛ کش موقت را هم بررسی کن.":"Photo-to-sticker conversion failed; check temporary cache too.",android.widget.Toast.LENGTH_SHORT).show();});}
}

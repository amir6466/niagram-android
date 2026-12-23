package org.telegram.messenger;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import java.io.*;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import org.json.JSONObject;

/** Global ordinary emoji-font library; original native bitmap/system choices remain the default. */
public final class NiagramXfEmojiFonts {
    private NiagramXfEmojiFonts(){}
    private static final String KEY="EmojiFontPack";
    private static volatile State state;
    private static final ThreadLocal<Paint> paints=new ThreadLocal<Paint>(){@Override protected Paint initialValue(){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextAlign(Paint.Align.CENTER);p.setTextLocale(Locale.forLanguageTag("und-Zsye"));return p;}};
    private static final class State{final String id;final Typeface face;State(String id,Typeface face){this.id=id;this.face=face;}}
    public static final class Pack{public final String id,name;public final File file;public final Typeface preview;Pack(String id,String name,File file){this(id,name,file,null);}Pack(String id,String name,File file,Typeface face){this.id=id;this.name=name;this.file=file;preview=face;}}
    public interface Result{void ready(Pack pack,String error);}
    private static File directory(){return new File(ApplicationLoader.getFilesDirFixed(),"NiagramEmojiFonts");}
    public static boolean validId(String id){return id!=null&&id.matches("[a-f0-9]{64}");}
    private static File font(String id){return validId(id)?new File(directory(),id+".font"):null;}
    private static State state(){
        State s=state;if(s!=null)return s;
        synchronized(NiagramXfEmojiFonts.class){if(state!=null)return state;
            if(ApplicationLoader.applicationContext==null)return new State("",null);
            String id=NiagramXfConfig.global().getString(KEY,"");State pending=new State(id,null);state=pending;
            if(validId(id))Utilities.globalQueue.postRunnable(()->{Typeface face=null;File file=font(id);if(file!=null&&file.isFile())try{face=Typeface.createFromFile(file);}catch(RuntimeException invalid){}final Typeface loaded=face;AndroidUtilities.runOnUIThread(()->{synchronized(NiagramXfEmojiFonts.class){if(state!=pending)return;state=new State(id,loaded);}NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.emojiLoaded);});});
            return pending;
        }
    }
    public static boolean active(){return state().face!=null;}
    public static String selected(){return NiagramXfConfig.global().getString(KEY,"");}
    private static void apply(Pack pack,Typeface face){NiagramXfConfig.global().edit().putString(KEY,pack.id).apply();state=new State(pack.id,face);SharedConfig.useSystemEmoji=false;SharedConfig.saveConfig();NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.emojiLoaded);}
    public static void select(String id){
        if(id==null||id.isEmpty()){NiagramXfConfig.global().edit().remove(KEY).apply();state=new State("",null);}
        else throw new IllegalArgumentException("Use owner-bound activate for font selection");
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.emojiLoaded);
    }
    /** Same donor centered font raster metrics; native drawable bounds/alpha/inversion stay authoritative. */
    public static boolean draw(Canvas canvas,Rect bounds,String code,int alpha,boolean invert){
        State s=state();if(s.face==null||bounds==null||bounds.width()<=0||bounds.height()<=0||code==null)return false;
        Paint paint=paints.get();paint.setTypeface(s.face);paint.setTextSize(Math.min(bounds.width(),bounds.height())*.85f);paint.setAlpha(alpha);
        Paint.FontMetricsInt fm=paint.getFontMetricsInt();float baseline=bounds.top+(bounds.height()-(fm.descent-fm.ascent))/2f-fm.ascent;
        canvas.save();try{if(invert)canvas.scale(-1,1,bounds.centerX(),bounds.centerY());canvas.drawText(code,bounds.exactCenterX(),baseline,paint);}finally{canvas.restore();}return true;
    }
    public static ArrayList<Pack> packs(){
        ArrayList<Pack> result=new ArrayList<>();File[] files=directory().listFiles();if(files==null)return result;
        for(File f:files){String name=f.getName();if(!name.endsWith(".font"))continue;String id=name.substring(0,name.length()-5);if(!validId(id)||!f.isFile())continue;String title=id.substring(0,12);try{title=new JSONObject(NiagramXfConfig.global().getString("EmojiFontMeta_"+id,"{}")).optString("name",title);}catch(Exception invalid){}result.add(new Pack(id,title,f));}
        Collections.sort(result,(a,b)->a.name.compareToIgnoreCase(b.name));return result;
    }
    public static void remove(String id){File file=font(id);if(file==null)return;if(id.equals(selected()))select("");if(file.delete())NiagramXfConfig.global().edit().remove("EmojiFontMeta_"+id).apply();}
    static Pack install(InputStream input,String title,Owner owner)throws Exception{
        File dir=directory();if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Font directory unavailable");File pending=File.createTempFile("import-",".pending",dir);
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0;try(OutputStream out=new FileOutputStream(pending)){byte[] buffer=new byte[32768];int n;while((n=input.read(buffer))!=-1){if(!owner.live())throw new IOException("Import canceled");if(n>64L*1024*1024-total)throw new IOException("Emoji font exceeds64MiB");total+=n;digest.update(buffer,0,n);out.write(buffer,0,n);}}
            if(total<12)throw new IOException("Invalid font");try(DataInputStream data=new DataInputStream(new FileInputStream(pending))){int magic=data.readInt();if(magic!=0x00010000&&magic!=0x4f54544f&&magic!=0x74746366)throw new IOException("Unsupported font header");}
            Typeface face=Typeface.createFromFile(pending);if(face==null||face.equals(Typeface.DEFAULT))throw new IOException("Font cannot be loaded");
            StringBuilder id=new StringBuilder();for(byte b:digest.digest())id.append(String.format(Locale.ROOT,"%02x",b&255));File target=font(id.toString());if(!owner.live())throw new IOException("Import canceled");if(target.isFile())pending.delete();else if(!pending.renameTo(target))throw new IOException("Cannot install emoji font");
            String name=title==null?"Emoji font":title.replaceAll("[\\p{Cntrl}\\r\\n]","");if(name.length()>128)name=name.substring(0,128);NiagramXfConfig.global().edit().putString("EmojiFontMeta_"+id,new JSONObject().put("name",name).toString()).apply();return new Pack(id.toString(),name,target,face);
        }finally{if(pending.exists())pending.delete();}
    }
    static final class Owner{final int account,login;final long uid;final NiagramRestrictedAccess.Token token;volatile boolean canceled;Owner(int a){account=a;UserConfig u=UserConfig.getInstance(a);login=u.loginTime;uid=u.getClientUserId();token=NiagramRestrictedAccess.capture(a);}boolean live(){UserConfig u=UserConfig.getInstance(account);return !canceled&&uid>0&&u.isClientActivated()&&u.getClientUserId()==uid&&u.loginTime==login&&UserConfig.selectedAccount==account&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi();}}
    public static final class ImportJob{private final Owner owner;ImportJob(Owner owner){this.owner=owner;}public void cancel(){owner.canceled=true;}}
    public static ImportJob activate(int account,Pack pack,Result callback){
        Owner owner=new Owner(account);ImportJob job=new ImportJob(owner);Utilities.globalQueue.postRunnable(()->{Typeface face=null;String error=null;try{File expected=pack==null?null:font(pack.id);if(expected==null||!expected.isFile()||!expected.getCanonicalFile().equals(pack.file.getCanonicalFile())||!owner.live())throw new IOException("Font unavailable");face=pack.preview!=null?pack.preview:Typeface.createFromFile(expected);}catch(Exception invalid){error=invalid.getMessage();}final Typeface ready=face;final String failure=error;AndroidUtilities.runOnUIThread(()->{if(!owner.live())return;if(ready!=null)apply(pack,ready);callback.ready(ready==null?null:pack,failure);});});return job;
    }
    public static ImportJob importUri(int account,Uri uri,String name,Result callback){
        Owner owner=new Owner(account);ImportJob job=new ImportJob(owner);Utilities.globalQueue.postRunnable(()->{Pack pack=null;String error=null;try(InputStream input=ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)){if(input==null)throw new IOException("Font stream unavailable");String title=name;if(title==null)try(android.database.Cursor cursor=ApplicationLoader.applicationContext.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())title=cursor.getString(0);}pack=install(input,title,owner);}catch(Exception invalid){error=invalid.getMessage();}final Pack ready=pack;final String failure=error;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.ready(ready,failure);});});return job;
    }
}

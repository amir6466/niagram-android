package org.telegram.messenger;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Configured Niagram release channel. No donor APK can pass package/current-signer validation. */
public final class NiagramXfUpdates {
    public interface Callback { void complete(NiagramXfUpdateManifest release, File apk, String error); }
    private static final long MAX_APK = 512L*1024*1024;
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2),r->{Thread t=new Thread(r,"Niagram-XF-updates");t.setDaemon(true);return t;});
    private NiagramXfUpdates() {}
    public static final class Job implements AutoCloseable {
        final AtomicBoolean cancelled=new AtomicBoolean();final int account,login;final long uid;final BooleanSupplier owner;
        volatile HttpURLConnection connection;volatile File partial;volatile boolean completed;
        Job(int a, BooleanSupplier o){account=a;owner=o;UserConfig u=UserConfig.getInstance(a);uid=u.getClientUserId();login=u.loginTime;}
        boolean live(){UserConfig u=UserConfig.getInstance(account);return !cancelled.get()&&owner.getAsBoolean()&&uid>0&&u.isClientActivated()&&u.getClientUserId()==uid&&u.loginTime==login&&UserConfig.selectedAccount==account&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(account)&&NiagramRestrictedAccess.fullUi();}
        void require()throws IOException{if(!live()||Thread.currentThread().isInterrupted())throw new IOException("CANCELLED");}
        @Override public void close(){cancelled.set(true);HttpURLConnection c=connection;if(c!=null)c.disconnect();File f=partial;if(f!=null&&!completed)f.delete();}
    }
    public static Job check(int account, String metadataUrl, String channel, BooleanSupplier owner, Callback callback) {
        Job job=new Job(account,owner);
        submit(job,callback,()->{
            if(metadataUrl==null||metadataUrl.trim().isEmpty())throw new IOException("NIAGRAM_UPDATE_SOURCE_NOT_CONFIGURED");
            job.require();byte[] raw=read(job,NiagramXfUpdateManifest.https(metadataUrl.trim()),65536,20000,null);
            PackageInfo own=ApplicationLoader.applicationContext.getPackageManager().getPackageInfo(ApplicationLoader.applicationContext.getPackageName(),0);
            NiagramXfUpdateManifest m=NiagramXfUpdateManifest.parse(new String(raw,StandardCharsets.UTF_8),own.packageName,version(own),Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS,channel);
            complete(job,callback,m,null,null);
        });return job;
    }
    public static Job download(int account, NiagramXfUpdateManifest release, BooleanSupplier owner, Callback callback) {
        Job job=new Job(account,owner);
        submit(job,callback,()->{
            job.require();File dir=new File(ApplicationLoader.applicationContext.getCacheDir(),"niagram-xf-updates");if(!dir.exists()&&!dir.mkdirs())throw new IOException("UPDATE_STORAGE_UNAVAILABLE");
            File file=new File(dir,"Niagram-"+release.versionCode+"-"+release.sha256.substring(0,16)+".apk");job.partial=file;
            if(file.isFile()&&release.sha256.equals(hash(file))){verifyApk(ApplicationLoader.applicationContext,file,release);job.require();job.completed=true;complete(job,callback,release,file,null);return;}
            if(file.exists()&&!file.delete())throw new IOException("UPDATE_STORAGE_UNAVAILABLE");
            File[] older=dir.listFiles((d,n)->n.matches("Niagram-[0-9]+-[a-f0-9]{16}\\.apk"));if(older!=null&&older.length>=2){Arrays.sort(older,(a,b)->Long.compare(a.lastModified(),b.lastModified()));for(int i=0;i<=older.length-2;i++)if(!older[i].delete())throw new IOException("UPDATE_CACHE_BUSY");}
            read(job,release.url,MAX_APK,300000,file);job.require();
            if(!release.sha256.equals(hash(file)))throw new IOException("APK_CHECKSUM_MISMATCH");
            verifyApk(ApplicationLoader.applicationContext,file,release);job.require();job.completed=true;complete(job,callback,release,file,null);
        });return job;
    }
    private interface Task{void run()throws Exception;}
    private static void submit(Job j,Callback cb,Task action){try{WORK.execute(()->{try{action.run();}catch(Exception e){File f=j.partial;if(f!=null&&!j.completed)f.delete();String message=e.getMessage();complete(j,cb,null,null,e instanceof IOException&&message!=null&&message.matches("[A-Z0-9_]{1,80}")?message:"UPDATE_NETWORK_FAILED");}finally{HttpURLConnection c=j.connection;if(c!=null)c.disconnect();j.connection=null;}});}catch(java.util.concurrent.RejectedExecutionException e){complete(j,cb,null,null,"UPDATE_BUSY");}}
    private static void complete(Job j,Callback cb,NiagramXfUpdateManifest m,File file,String error){AndroidUtilities.runOnUIThread(()->{if(j.live())cb.complete(m,file,error);});}
    private static byte[] read(Job job,String address,long limit,long timeout,File file)throws IOException{
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout);
        for(int redirect=0;redirect<=3;redirect++){
            job.require();long remaining=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());if(remaining<=0)throw new IOException("UPDATE_TIMEOUT");HttpURLConnection c=(HttpURLConnection)new URL(NiagramXfUpdateManifest.https(address)).openConnection();job.connection=c;c.setConnectTimeout((int)Math.min(10000,remaining));c.setReadTimeout((int)Math.min(10000,remaining));c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","Niagram-Update/1");int status=c.getResponseCode();
            if(status>=300&&status<400){String next=c.getHeaderField("Location");if(next==null)throw new IOException("INVALID_UPDATE_REDIRECT");address=new URL(new URL(address),next).toString();c.disconnect();continue;}
            if(status!=200)throw new IOException("UPDATE_HTTP_"+status);long declared=Build.VERSION.SDK_INT>=24?c.getContentLengthLong():c.getContentLength();if(declared>limit)throw new IOException("UPDATE_SIZE_LIMIT");
            ByteArrayOutputStream memory=file==null?new ByteArrayOutputStream():null;
            try(InputStream in=c.getInputStream();OutputStream out=file==null?memory:new FileOutputStream(file)){
                byte[] bytes=new byte[16384];long size=0;int n;while((n=in.read(bytes))!=-1){job.require();if(System.nanoTime()>deadline)throw new IOException("UPDATE_TIMEOUT");size+=n;if(size>limit)throw new IOException("UPDATE_SIZE_LIMIT");out.write(bytes,0,n);}if(size==0)throw new IOException("EMPTY_UPDATE_RESPONSE");
            }finally{c.disconnect();}return memory==null?null:memory.toByteArray();
        }throw new IOException("TOO_MANY_UPDATE_REDIRECTS");
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static Signature[] signatures(PackageInfo p){if(Build.VERSION.SDK_INT>=28)return p.signingInfo==null?null:p.signingInfo.getApkContentsSigners();return p.signatures;}
    public static void verifyApk(Context context,File file,NiagramXfUpdateManifest expected)throws Exception{
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;PackageManager pm=context.getPackageManager();PackageInfo own=pm.getPackageInfo(context.getPackageName(),flags),apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(apk==null||!own.packageName.equals(apk.packageName)||!expected.appPackage.equals(apk.packageName)||version(apk)!=expected.versionCode||version(apk)<=version(own))throw new IOException("APK_PACKAGE_VERSION_MISMATCH");
        Signature[] current=signatures(own),next=signatures(apk);if(current==null||next==null||current.length==0||current.length!=next.length)throw new IOException("APK_SIGNER_MISMATCH");
        String[] a=new String[current.length],b=new String[next.length];for(int i=0;i<a.length;i++)a[i]=digest(current[i].toByteArray());for(int i=0;i<b.length;i++)b[i]=digest(next[i].toByteArray());Arrays.sort(a);Arrays.sort(b);if(!Arrays.equals(a,b))throw new IOException("APK_SIGNER_MISMATCH");
    }
    public static void install(Context context,File verified,NiagramXfUpdateManifest release)throws Exception{
        verifyApk(context,verified,release);if(!release.sha256.equals(hash(verified)))throw new IOException("APK_CHECKSUM_MISMATCH");
        if(Build.VERSION.SDK_INT>=26&&!context.getPackageManager().canRequestPackageInstalls()){context.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.getPackageName())));return;}
        Uri uri=FileProvider.getUriForFile(context,context.getPackageName()+".provider",verified);Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);context.startActivity(intent);
    }
    private static String hash(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}return hex(digest.digest());}
    private static String digest(byte[] bytes)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    private static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(java.util.Locale.US,"%02x",v&255));return b.toString();}
}

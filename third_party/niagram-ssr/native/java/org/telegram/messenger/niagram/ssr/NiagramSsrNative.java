package org.telegram.messenger.niagram.ssr;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.os.Process;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Staged private SSR worker facade. No static native load, app wiring, service, UI or main-process initialization. */
public final class NiagramSsrNative implements AutoCloseable {
    public static final int STARTING=1,LISTENING=2,STOPPING=3,STOPPED=4,FAILED=5;
    private static boolean loaded;private final Context context;private long handle;
    public static final class Snapshot{
        public final int result,state,error,port;public final boolean finished,joined,clean;
        private Snapshot(long[] raw)throws IOException{if(raw==null||raw.length!=7)throw new IOException("SSR status");result=(int)raw[0];state=(int)raw[1];error=(int)raw[2];port=(int)raw[3];finished=raw[4]!=0;joined=raw[5]!=0;clean=raw[6]!=0;}
        @Override public String toString(){return "SSRStatus{state="+state+",result="+result+"}";}
    }
    private static boolean worker(Context context){
        if(context==null||Build.VERSION.SDK_INT<24)return false;String name=null;
        if(Build.VERSION.SDK_INT>=28)name=Application.getProcessName();
        else{ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);List<ActivityManager.RunningAppProcessInfo> processes=manager==null?null:manager.getRunningAppProcesses();if(processes!=null)for(ActivityManager.RunningAppProcessInfo info:processes)if(info.pid==Process.myPid())name=info.processName;}
        return (context.getPackageName()+":niagram_ssr").equals(name);
    }
    private static void requireWorker(Context context,boolean blocking){if(!worker(context)||blocking&&Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("SSR worker thread");}
    private static synchronized void load(Context context){requireWorker(context,true);if(!loaded){System.loadLibrary("niagramssr");loaded=true;}}
    public static NiagramSsrNative start(Context context,NiagramSsrProfile profile,int slot,long owner,int localPort,String localUser,String localPassword)throws IOException,NiagramSsrUriParser.Invalid{
        requireWorker(context,true);profile.requireOwner(slot,owner);if(localPort<1024||localPort>65535||localUser==null||localPassword==null)throw new IOException("SSR options");
        byte[][] fields={bytes(profile.host),bytes(profile.password),bytes(profile.method),bytes(profile.protocol),bytes(profile.protocolParam),bytes(profile.obfs),bytes(profile.obfsParam),bytes(localUser),bytes(localPassword)};
        try{load(context);long handle=startNative(fields,profile.remotePort,localPort);if(handle==0)throw new IOException("SSR initialization");return new NiagramSsrNative(context,handle);}finally{for(byte[] field:fields)Arrays.fill(field,(byte)0);}
    }
    private static byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
    private NiagramSsrNative(Context context,long handle){this.context=context;this.handle=handle;}
    private void require(boolean blocking)throws IOException{requireWorker(context,blocking);if(handle==0)throw new IOException("SSR closed");}
    private synchronized long token(boolean blocking)throws IOException{require(blocking);return handle;}
    public Snapshot status()throws IOException{return new Snapshot(statusNative(token(false)));}
    public Snapshot awaitReady(int timeoutMs)throws IOException{long id=token(true);if(timeoutMs<0||timeoutMs>30000)throw new IOException("SSR deadline");return new Snapshot(awaitReadyNative(id,timeoutMs));}
    private Snapshot stopToken(long id,int timeoutMs)throws IOException{if(timeoutMs<0||timeoutMs>30000)throw new IOException("SSR deadline");Snapshot state=new Snapshot(stopAwaitNative(id,timeoutMs));if(state.result==0&&state.finished&&state.joined&&state.clean)synchronized(this){if(handle==id)handle=0;}return state;}
    public Snapshot stopAndAwait(int timeoutMs)throws IOException{return stopToken(token(true),timeoutMs);}
    @Override public void close()throws IOException{long id;requireWorker(context,true);synchronized(this){if(handle==0)return;id=handle;}Snapshot state=stopToken(id,5000);if(!state.clean||!state.joined||state.result!=0)throw new IOException("SSR cleanup incomplete");}
    private static native long startNative(byte[][] fields,int remotePort,int localPort);
    private static native long[] statusNative(long handle);
    private static native long[] awaitReadyNative(long handle,int timeout);
    private static native long[] stopAwaitNative(long handle,int timeout);
}

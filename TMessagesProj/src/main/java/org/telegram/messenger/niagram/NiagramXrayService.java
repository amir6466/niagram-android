package org.telegram.messenger.niagram;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.telegram.messenger.R;
import libv2ray.CoreController;
import libv2ray.CoreCallbackHandler;
import libv2ray.Libv2ray;

/** Dedicated authenticated loopback worker. It never initializes Telegram accounts or a VPN. */
public final class NiagramXrayService extends Service {
    private static final int NOTIFICATION=44881;
    private static final String CHANNEL="niagram_xray";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayList<Messenger> clients=new ArrayList<>();
    private volatile CoreController core;
    private String lease="";
    private int state=NiagramXrayProtocol.STARTING,port;
    private volatile boolean stopping,terminating;
    private boolean configured,failed,userStop,stopOnClose=true,runAsService,foreground;
    private long policyVersion=-1;
    private final Messenger incoming=new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message message) {
            if(message.sendingUid!=Process.myUid()||terminating)return;
            Bundle data=message.getData();
            if(lease.isEmpty()||!lease.equals(data.getString(NiagramXrayProtocol.LEASE,"")))return;
            if(message.what==NiagramXrayProtocol.STOP){requestStop(true);return;}
            if(message.what==NiagramXrayProtocol.POLICY){
                readPolicy(data.getLong("policy_version",0),data.getBoolean("stop_on_close",true),data.getBoolean("run_as_service",false));
                return;
            }
            if(message.what==NiagramXrayProtocol.REGISTER&&message.replyTo!=null){
                boolean found=false;for(Messenger client:clients)if(client.getBinder().equals(message.replyTo.getBinder()))found=true;
                if(!found)clients.add(message.replyTo);sendStatus();
            }else if(message.what==NiagramXrayProtocol.CONFIG&&!configured){
                String source=data.getString(NiagramXrayProtocol.SOURCE,"");
                readPolicy(data.getLong("policy_version",0),data.getBoolean("stop_on_close",true),data.getBoolean("run_as_service",false));
                if(source.isEmpty()||source.length()>NiagramXrayProfile.MAX_SOURCE){fail();return;}
                configured=true;worker.execute(()->runCore(source));
            }
        }
    });
    @Override public void onCreate(){
        super.onCreate();
        if(Build.VERSION.SDK_INT>=26)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel(CHANNEL,getString(R.string.NiagramXray),NotificationManager.IMPORTANCE_LOW));
        main.postDelayed(()->{if(!configured&&!terminating)fail();},15000);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        boolean requestedForeground=intent!=null&&intent.getBooleanExtra("run_as_service",false);
        if(!claim(intent)){
            if(lease.isEmpty()){fail();return START_NOT_STICKY;}
            if(requestedForeground)ensureForeground();
            applyCurrentPolicy();
            return START_NOT_STICKY;
        }
        if(requestedForeground)ensureForeground();
        applyCurrentPolicy();
        sendStatus();refresh();return START_NOT_STICKY;
    }
    private boolean claim(Intent intent){
        String requested=intent==null?null:intent.getStringExtra(NiagramXrayProtocol.LEASE);
        if(Build.VERSION.SDK_INT<24||requested==null||requested.isEmpty())return false;
        try{UUID.fromString(requested);}catch(IllegalArgumentException invalid){return false;}
        if(!lease.isEmpty()&&!lease.equals(requested))return false;
        lease=requested;
        readPolicy(intent.getLongExtra("policy_version",0),intent.getBooleanExtra("stop_on_close",true),intent.getBooleanExtra("run_as_service",false));
        return true;
    }
    private void readPolicy(long version,boolean close,boolean service){
        if(version<0||version<policyVersion)return;
        policyVersion=version;stopOnClose=close;runAsService=service;applyCurrentPolicy();
    }
    private void ensureForeground(){
        if(foreground)return;
        if(Build.VERSION.SDK_INT>=34)startForeground(NOTIFICATION,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(NOTIFICATION,notification());
        foreground=true;
    }
    private void applyCurrentPolicy(){
        if(runAsService)ensureForeground();
        else {if(foreground){stopForeground(true);foreground=false;}stopSelf();}
    }
    @Override public IBinder onBind(Intent intent){return claim(intent)?incoming.getBinder():null;}
    private void runCore(String source){
        try{
            if(!NiagramXrayProcess.isWorker(this)||Build.VERSION.SDK_INT<24)throw new IllegalStateException("Xray worker");
            NiagramXrayProfile profile=NiagramXrayProfile.parse(source);
            InetAddress loopback=InetAddress.getByAddress(new byte[]{127,0,0,1});int selected;
            try(ServerSocket candidate=new ServerSocket(0,1,loopback)){selected=candidate.getLocalPort();}
            String user="niagram-xray-"+lease,password=lease;
            go.Seq.setContext(getApplicationContext());
            // The core generates its own XUDP key. The lease only identifies this local session.
            Libv2ray.initCoreEnv(getNoBackupFilesDir().getAbsolutePath(),"");
            core=Libv2ray.newCoreController(new CoreCallbackHandler(){
                @Override public long startup(){return 0;}
                @Override public long shutdown(){main.post(()->{if(!stopping&&!terminating)fail();});return 0;}
                @Override public long onEmitStatus(long code,String ignored){return 0;}
            });
            core.startLoop(profile.config(selected,user,password),0);
            if(!core.getIsRunning())throw new IllegalStateException("Xray listener");
            verifyLocalSocks(loopback,selected,user,password);
            main.post(()->{if(!stopping&&!terminating&&!failed){port=selected;state=NiagramXrayProtocol.ON;sendStatus();refresh();}});
        }catch(Throwable invalid){main.post(this::fail);}
    }
    private static void verifyLocalSocks(InetAddress loopback,int port,String user,String password)throws Exception {
        byte[] username=user.getBytes(StandardCharsets.UTF_8),secret=password.getBytes(StandardCharsets.UTF_8);
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(loopback,port),3000);socket.setSoTimeout(3000);
            OutputStream out=socket.getOutputStream();DataInputStream in=new DataInputStream(socket.getInputStream());
            out.write(new byte[]{5,1,2});out.flush();if(in.readUnsignedByte()!=5||in.readUnsignedByte()!=2)throw new IllegalStateException("Xray listener authentication");
            out.write(1);out.write(username.length);out.write(username);out.write(secret.length);out.write(secret);out.flush();
            if(in.readUnsignedByte()!=1||in.readUnsignedByte()!=0)throw new IllegalStateException("Xray listener authentication");
        }
    }
    private void fail(){if(terminating)return;failed=true;state=NiagramXrayProtocol.FAILED;sendStatus();requestStop(false);}
    private void requestStop(boolean explicit){
        if(stopping||terminating)return;stopping=true;userStop|=explicit;
        if(!failed)state=NiagramXrayProtocol.STOPPING;sendStatus();refresh();
        worker.execute(()->{try{if(core!=null)core.stopLoop();}catch(Throwable ignored){}finally{main.post(this::finishWorker);}});
        main.postDelayed(this::finishWorker,5000);
    }
    private void finishWorker(){
        if(terminating)return;terminating=true;state=userStop&&!failed?NiagramXrayProtocol.OFF:NiagramXrayProtocol.FAILED;
        sendStatus();if(foreground)stopForeground(true);stopSelf();worker.shutdownNow();
        main.postDelayed(()->{if(NiagramXrayProcess.isWorker(this))Process.killProcess(Process.myPid());},200);
    }
    private void sendStatus(){for(int i=clients.size()-1;i>=0;i--){
        Message message=Message.obtain(null,NiagramXrayProtocol.STATUS);Bundle data=new Bundle();
        data.putString(NiagramXrayProtocol.LEASE,lease);data.putInt(NiagramXrayProtocol.STATE,state);data.putInt(NiagramXrayProtocol.PORT,port);message.setData(data);
        try{clients.get(i).send(message);}catch(RemoteException closed){clients.remove(i);}
    }}
    private Notification notification(){
        int text=state==NiagramXrayProtocol.ON?R.string.NiagramXrayConnected:state==NiagramXrayProtocol.STOPPING?R.string.NiagramXrayStopping:state==NiagramXrayProtocol.FAILED?R.string.NiagramXrayFailed:R.string.NiagramXrayStarting;
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.notification).setContentTitle(getString(R.string.NiagramXray)).setContentText(getString(text)).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE);
        Intent stop=new Intent(NiagramXrayProtocol.ACTION_STOP).setClass(this,NiagramXrayActionReceiver.class).setData(Uri.parse("niagram-xray://stop/"+lease)).putExtra(NiagramXrayProtocol.LEASE,lease);
        builder.addAction(new Notification.Action.Builder(null,getString(R.string.NiagramXrayStop),PendingIntent.getBroadcast(this,44882,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE)).build());
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());if(launch!=null)builder.setContentIntent(PendingIntent.getActivity(this,44883,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));return builder.build();
    }
    private void refresh(){if(!terminating&&foreground)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION,notification());}
    @Override public void onTaskRemoved(Intent rootIntent){
        if(stopOnClose&&!stopping&&!terminating){
            Intent stopped=new Intent(NiagramXrayProtocol.ACTION_TASK_REMOVED).setClass(this,NiagramXrayActionReceiver.class).putExtra(NiagramXrayProtocol.LEASE,lease);
            sendBroadcast(stopped);requestStop(true);
        }
        super.onTaskRemoved(rootIntent);
    }
    @Override public boolean onUnbind(Intent intent){
        if(!runAsService&&!stopping&&!terminating){
            if(stopOnClose){
                Intent stopped=new Intent(NiagramXrayProtocol.ACTION_TASK_REMOVED).setClass(this,NiagramXrayActionReceiver.class).putExtra(NiagramXrayProtocol.LEASE,lease);
                sendBroadcast(stopped);
            }
            requestStop(true);
        }
        return false;
    }
    @Override public void onDestroy(){
        if(!terminating)requestStop(false);
        super.onDestroy();
    }
}

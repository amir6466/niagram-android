package org.telegram.messenger.niagram;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import java.util.ArrayList;
import java.util.UUID;
import org.telegram.messenger.R;
import org.torproject.jni.TorService;

/** Dedicated native worker. It uses Android APIs, never Telegram account or proxy singletons. */
public final class NiagramTorService extends TorService {
    private static final int NOTIFICATION=44721;
    private static final String CHANNEL="niagram_tor";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayList<Messenger> clients=new ArrayList<>();
    private final String generation=UUID.randomUUID().toString();
    private String lease="";
    private int state=NiagramTorProtocol.STARTING;
    private boolean userStop, failed, nativeEnded, terminating;
    private final Messenger incoming=new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message message) {
            if (message.sendingUid!=Process.myUid()) return;
            if (message.what==NiagramTorProtocol.REGISTER && message.replyTo!=null) {
                boolean exists=false;
                for (Messenger client:clients) if (client.getBinder().equals(message.replyTo.getBinder())) exists=true;
                if (!exists) clients.add(message.replyTo);
                sendStatus();
            } else if (message.what==NiagramTorProtocol.STOP) requestStop(true);
        }
    });
    @Override public void onCreate() {
        if (Build.VERSION.SDK_INT>=26) {
            NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,getString(R.string.NiagramTor),NotificationManager.IMPORTANCE_LOW));
        }
        Notification notification=notification();
        if (Build.VERSION.SDK_INT>=34) startForeground(NOTIFICATION,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTIFICATION,notification);
        super.onCreate();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        String requested=intent==null?null:intent.getStringExtra(NiagramTorProtocol.LEASE);
        if (requested!=null && !requested.isEmpty()) {
            if (!lease.isEmpty() && !lease.equals(requested)) { failed=true; requestStop(false); return START_NOT_STICKY; }
            lease=requested;
        }
        sendStatus();
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent) { return incoming.getBinder(); }
    @Override protected void onTorStatusChanged(String status) {
        main.post(() -> {
            if (terminating || userStop) return;
            if (STATUS_ON.equals(status)) state=NiagramTorProtocol.ON;
            else if (STATUS_STARTING.equals(status)) state=NiagramTorProtocol.STARTING;
            sendStatus(); refreshNotification();
        });
    }
    @Override protected void onTorControlReady() { main.post(() -> { sendStatus(); refreshNotification(); }); }
    @Override protected void onTorError(Throwable error) {
        main.post(() -> { failed=true; state=NiagramTorProtocol.FAILED; sendStatus(); requestStop(false); });
    }
    @Override protected void onTorStopped() {
        main.post(() -> { nativeEnded=true; finishWorker(); });
    }
    private void requestStop(boolean explicit) {
        userStop|=explicit;
        if (!failed) state=NiagramTorProtocol.STOPPING;
        sendStatus(); refreshNotification();
        requestTorShutdown();
        main.postDelayed(() -> { if (!nativeEnded) finishWorker(); },5000);
    }
    private void finishWorker() {
        if (terminating) return;
        terminating=true;
        state=userStop&&!failed?NiagramTorProtocol.OFF:NiagramTorProtocol.FAILED;
        sendStatus(); stopForeground(true); stopSelf();
        // The secondary process owns all native Tor state. Telegram is never terminated here.
        main.postDelayed(() -> {
            if (NiagramTorProcess.isWorker(NiagramTorService.this)) Process.killProcess(Process.myPid());
        },200);
    }
    private void sendStatus() {
        for (int i=clients.size()-1;i>=0;i--) {
            Message message=Message.obtain(null,NiagramTorProtocol.STATUS);
            Bundle data=new Bundle(); data.putString(NiagramTorProtocol.LEASE,lease);
            data.putString(NiagramTorProtocol.GENERATION,generation);
            data.putInt(NiagramTorProtocol.STATE,state); data.putInt(NiagramTorProtocol.PORT,getSocksPort());
            message.setData(data);
            try { clients.get(i).send(message); } catch (RemoteException closed) { clients.remove(i); }
        }
    }
    private Notification notification() {
        int text=state==NiagramTorProtocol.ON?R.string.NiagramTorConnected
                :state==NiagramTorProtocol.STOPPING?R.string.NiagramTorStopping
                :state==NiagramTorProtocol.FAILED?R.string.NiagramTorInterrupted:R.string.NiagramTorStarting;
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.notification).setContentTitle(getString(R.string.NiagramTor))
                .setContentText(getString(text)).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE);
        Intent stop=new Intent(NiagramTorProtocol.ACTION_STOP).setClassName(getPackageName(),"org.telegram.messenger.niagram.NiagramTorActionReceiver");
        PendingIntent action=PendingIntent.getBroadcast(this,44722,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        builder.addAction(new Notification.Action.Builder(null,getString(R.string.NiagramTorStop),action).build());
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch!=null) builder.setContentIntent(PendingIntent.getActivity(this,44723,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        return builder.build();
    }
    private void refreshNotification() {
        if (!terminating) ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION,notification());
    }
    @Override public void onDestroy() {
        super.onDestroy();
        if (!terminating) { failed=true; finishWorker(); }
    }
}

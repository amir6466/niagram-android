package org.telegram.messenger;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

/** Opt-in real foreground host for the existing native MTProto push connection. */
public final class NiagramInAppPushService extends Service {
    private static final int NOTIFICATION=0x4e5053;
    private static volatile NiagramInAppPushService current;
    private boolean promoted,receiverRegistered;
    private final BroadcastReceiver permissionChanged=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){if(current==NiagramInAppPushService.this&&!NiagramPushModes.notificationsAllowed(NiagramInAppPushService.this))finish("notifications_blocked");}
    };
    public static boolean running(){NiagramInAppPushService service=current;return service!=null&&service.promoted&&NiagramPushModes.mode()==NiagramPushModes.IN_APP&&NiagramPushModes.notificationsAllowed(service);}
    public static void stop(Context context){if(context!=null)context.stopService(new Intent(context,NiagramInAppPushService.class));}
    private Notification notification(){
        NotificationCompat.Builder builder=new NotificationCompat.Builder(this,NiagramPushModes.CHANNEL)
                .setSmallIcon(R.drawable.notification).setContentTitle(NiagramPushModes.text("niagram_xf_inapp_notification_title"))
                .setContentText(NiagramPushModes.text("niagram_xf_inapp_notification_text")).setOngoing(true).setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW).setCategory(NotificationCompat.CATEGORY_SERVICE);
        Intent launch=getPackageManager().getLaunchIntentForPackage(getPackageName());
        if(launch!=null)builder.setContentIntent(PendingIntent.getActivity(this,NOTIFICATION,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        return builder.build();
    }
    @Override public void onCreate(){
        super.onCreate();
        if(current!=null&&current!=this){stopSelf();return;}
        if(NiagramPushModes.mode()!=NiagramPushModes.IN_APP){NiagramPushModes.setStatus("stopped");stopSelf();return;}
        if(!NiagramPushModes.notificationsAllowed(this)){NiagramPushModes.setStatus("notifications_blocked");stopSelf();return;}
        try{
            NiagramPushModes.ensureChannel(this);
            if(!NiagramPushModes.notificationsAllowed(this)){NiagramPushModes.setStatus("notifications_blocked");stopSelf();return;}
            ServiceCompat.startForeground(this,NOTIFICATION,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            promoted=true;current=this;
            IntentFilter filter=new IntentFilter();filter.addAction("android.app.action.APP_BLOCK_STATE_CHANGED");filter.addAction("android.app.action.NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED");
            if(Build.VERSION.SDK_INT>=33)registerReceiver(permissionChanged,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(permissionChanged,filter);
            receiverRegistered=true;
            ApplicationLoader.postInitApplication();
            if(!NiagramPushModes.hasAccounts()){finish("no_accounts");return;}
            NiagramPushModes.applyConnections();NiagramPushModes.setStatus("running");
        }catch(RuntimeException failure){FileLog.e(failure);if(current==null||current==this)NiagramPushModes.setStatus("start_rejected");finish("start_rejected");}
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(current!=this||!promoted||NiagramPushModes.mode()!=NiagramPushModes.IN_APP||!NiagramPushModes.notificationsAllowed(this)||!NiagramPushModes.hasAccounts()){finish("stopped");return START_NOT_STICKY;}
        NiagramPushModes.applyConnections();return START_STICKY;
    }
    private void finish(String reason){
        boolean owner=current==this;
        if(owner){current=null;NiagramPushModes.setStatus(reason);}
        if(promoted){promoted=false;if(owner||current==null)stopForeground(true);}
        if(owner)NiagramPushModes.applyConnections();
        stopSelf();
    }
    @Override public void onTimeout(int startId,int type){finish("os_timeout");}
    @Override public void onTimeout(int startId){finish("os_timeout");}
    @Override public void onDestroy(){
        boolean owner=current==this;
        if(owner){current=null;NiagramPushModes.setStatus("stopped");}
        promoted=false;
        if(receiverRegistered){try{unregisterReceiver(permissionChanged);}catch(IllegalArgumentException alreadyRemoved){}receiverRegistered=false;}
        if(owner||current==null)stopForeground(true);
        if(owner)NiagramPushModes.applyConnections();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}

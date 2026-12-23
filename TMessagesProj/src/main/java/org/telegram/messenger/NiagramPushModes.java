package org.telegram.messenger;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;

/** One canonical push selector. Mode0 uses the real foreground MTProto connection, without a push token. */
public final class NiagramPushModes {
    public static final String KEY="PushServiceType", CHANNEL="niagram_inapp_connection_v1";
    public static final int IN_APP=0, NATIVE=1, UNIFIED=2, MICROG=3;
    private static final AtomicLong epoch=new AtomicLong();
    private static final Map<TLObject,Lease> registrations=new WeakHashMap<>();
    private static final SharedPreferences preferences=NiagramXfConfig.global();
    private static volatile WeakReference<Activity> foreground=new WeakReference<>(null);
    private static volatile String status="stopped";
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener=(prefs,key)->{
        if(key!=null&&!KEY.equals(key))return;
        epoch.incrementAndGet();
        AndroidUtilities.runOnUIThread(()->{
            for(int account=0;account<UserConfig.MAX_ACCOUNT_COUNT;account++)if(UserConfig.getInstance(account).isClientActivated())MessagesController.getInstance(account).niagramPushModeChanged();
            if(mode()!=IN_APP)NiagramInAppPushService.stop(ApplicationLoader.applicationContext);
            ApplicationLoader.invalidateNiagramPushProvider();
            Activity activity=foreground.get();if(visible(activity))ApplicationLoader.refreshNiagramPushProvider();
        });
    };
    static {preferences.registerOnSharedPreferenceChangeListener(listener);}
    private NiagramPushModes() {}
    public static int normalize(int value){return value>=IN_APP&&value<=MICROG?value:NATIVE;}
    public static int mode(){try{return normalize(preferences.getInt(KEY,NATIVE));}catch(RuntimeException invalid){return NATIVE;}}
    public static boolean accepts(int mode,int type){mode=normalize(mode);return mode==IN_APP?false:mode==UNIFIED?type==PushListenerController.PUSH_TYPE_SIMPLE:mode==MICROG?type==PushListenerController.PUSH_TYPE_FIREBASE:type!=PushListenerController.PUSH_TYPE_SIMPLE;}
    public static boolean accepts(int type){return accepts(mode(),type);}
    public static String text(String name){int id=ApplicationLoader.applicationContext.getResources().getIdentifier(name,"string",ApplicationLoader.applicationContext.getPackageName());if(id==0)throw new android.content.res.Resources.NotFoundException(name);return LocaleController.getString(name,id);}
    public static boolean compatibleFcm(Context context){try{return GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)==ConnectionResult.SUCCESS;}catch(RuntimeException unavailable){return false;}}
    public static boolean notificationsAllowed(Context context){
        try{
            if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
            if(!NotificationManagerCompat.from(context).areNotificationsEnabled())return false;
            if(Build.VERSION.SDK_INT>=26){NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);NotificationChannel channel=manager.getNotificationChannel(CHANNEL);if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;}
            return true;
        }catch(RuntimeException unavailable){return false;}
    }
    public static void ensureChannel(Context context){
        if(Build.VERSION.SDK_INT<26)return;
        NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        if(manager.getNotificationChannel(CHANNEL)==null){NotificationChannel channel=new NotificationChannel(CHANNEL,text("niagram_xf_inapp_notification_title"),NotificationManager.IMPORTANCE_LOW);channel.setDescription(text("niagram_xf_inapp_notification_text"));channel.setShowBadge(false);channel.enableVibration(false);channel.setSound(null,null);manager.createNotificationChannel(channel);}
    }
    private static boolean visible(Activity activity){
        return activity!=null&&!activity.isFinishing()&&!activity.isDestroyed()&&!ApplicationLoader.mainInterfacePaused&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&NiagramRestrictedAccess.fullUi();
    }
    public static boolean hasAccounts(){for(int account=0;account<UserConfig.MAX_ACCOUNT_COUNT;account++)if(UserConfig.getInstance(account).isClientActivated())return true;return false;}
    public static boolean select(Activity activity,int value){
        value=normalize(value);if(!visible(activity)||!hasAccounts())return false;
        if(value==IN_APP){ensureChannel(activity);if(!notificationsAllowed(activity))return false;}
        if(value==MICROG&&!compatibleFcm(activity))return false;
        foreground=new WeakReference<>(activity);int before=mode();SharedPreferences.Editor editor=preferences.edit();if(value==NATIVE)editor.remove(KEY);else editor.putInt(KEY,value);editor.apply();
        if(value==IN_APP)start(activity);else NiagramInAppPushService.stop(activity);
        if(before==value)ApplicationLoader.refreshNiagramPushProvider();
        return true;
    }
    public static void onForeground(Activity activity){
        foreground=new WeakReference<>(activity);
        if(mode()==IN_APP&&visible(activity)&&hasAccounts())start(activity);
    }
    public static void accountsChanged(){
        if(mode()!=IN_APP)return;
        AndroidUtilities.runOnUIThread(()->{if(!hasAccounts()){setStatus("no_accounts");NiagramInAppPushService.stop(ApplicationLoader.applicationContext);}else{Activity activity=foreground.get();if(visible(activity))start(activity);}});
    }
    private static void start(Activity activity){
        if(mode()!=IN_APP||!visible(activity)||!hasAccounts())return;
        ensureChannel(activity);
        if(!notificationsAllowed(activity)){setStatus("notifications_blocked");NiagramInAppPushService.stop(activity);return;}
        if(NiagramInAppPushService.running()){applyConnections();return;}
        try{setStatus("starting");Intent intent=new Intent(activity,NiagramInAppPushService.class);if(Build.VERSION.SDK_INT>=26)activity.startForegroundService(intent);else activity.startService(intent);}catch(RuntimeException denied){setStatus("start_rejected");FileLog.e(denied);}
    }
    public static boolean pushConnection(boolean nativeValue){return mode()==IN_APP&&NiagramInAppPushService.running()||nativeValue;}
    static void applyConnections(){
        Utilities.stageQueue.postRunnable(()->{
            for(int account=0;account<UserConfig.MAX_ACCOUNT_COUNT;account++){
                UserConfig user=UserConfig.getInstance(account);long uid=user.getClientUserId();int login=user.loginTime;
                if(uid<=0||!user.isClientActivated()||NiagramConfig.accountOff(account))continue;
                org.telegram.tgnet.ConnectionsManager connection=org.telegram.tgnet.ConnectionsManager.getInstance(account);
                if(user.getClientUserId()!=uid||user.loginTime!=login)continue;
                connection.setPushConnectionEnabled(connection.isPushConnectionEnabled());
                if(mode()==IN_APP&&NiagramInAppPushService.running())connection.resumeNetworkMaybe();
            }
        });
    }
    static void setStatus(String value){status=value;}
    public static String status(){return NiagramInAppPushService.running()?"running":status;}
    public static final PushListenerController.IPushListenerServiceProvider PROVIDER=new PushListenerController.IPushListenerServiceProvider(){
        public String getLogTitle(){return "In-app foreground connection";}
        public int getPushType(){return PushListenerController.PUSH_TYPE_FIREBASE;}
        public boolean hasServices(){return notificationsAllowed(ApplicationLoader.applicationContext);}
        public void onRequestPushToken(){if(mode()!=IN_APP)return;if(NiagramInAppPushService.running())applyConnections();else if(!notificationsAllowed(ApplicationLoader.applicationContext))setStatus("notifications_blocked");else if("stopped".equals(status)||"waiting_foreground".equals(status))setStatus("waiting_foreground");}
    };
    public static final class Lease {
        final int account,type,login;final long uid,version,attempt;final String token,membership;
        Lease(int account,int type,String token,long attempt){this.account=account;this.type=type;this.token=token;this.attempt=attempt;UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;version=epoch.get();membership=members();}
        public boolean ownerCurrent(){UserConfig user=UserConfig.getInstance(account);return uid>0&&user.isClientActivated()&&uid==user.getClientUserId()&&login==user.loginTime;}
        public boolean current(){return ownerCurrent()&&version==epoch.get()&&accepts(type)&&membership.equals(members())&&MessagesController.getInstance(account).niagramPushAttemptCurrent(attempt);}
    }
    private static String members(){StringBuilder value=new StringBuilder();for(int account=0;account<UserConfig.MAX_ACCOUNT_COUNT;account++){UserConfig user=UserConfig.getInstance(account);value.append(user.isClientActivated()?user.getClientUserId():0).append(':').append(user.loginTime).append(';');}return value.toString();}
    public static Lease remember(int account,TL_account.registerDevice request,long attempt){Lease lease=new Lease(account,request.token_type,request.token,attempt);synchronized(registrations){registrations.put(request,lease);}return lease;}
    public static boolean allowRegistration(int account,TLObject original,TLObject transformed){
        if(!(original instanceof TL_account.registerDevice)&&!(transformed instanceof TL_account.registerDevice))return true;
        if(!(transformed instanceof TL_account.registerDevice))return false;
        TL_account.registerDevice request=(TL_account.registerDevice)transformed;
        if(!accepts(request.token_type))return false;
        synchronized(registrations){Lease lease=registrations.get(original);return lease==null||lease.account==account&&lease.current()&&lease.type==request.token_type&&java.util.Objects.equals(lease.token,request.token);}
    }
    public static boolean beforeNativeDispatch(int account,TLObject original,TLObject transformed,RequestDelegate callback,RequestDelegateTimestamp timestamp){
        if(allowRegistration(account,original,transformed))return true;
        TLRPC.TL_error error=new TLRPC.TL_error();error.code=400;error.text="NIAGRAM_PUSH_PROVIDER_CHANGED";
        if(callback!=null)callback.run(null,error);if(timestamp!=null)timestamp.run(null,error,0);return false;
    }
}

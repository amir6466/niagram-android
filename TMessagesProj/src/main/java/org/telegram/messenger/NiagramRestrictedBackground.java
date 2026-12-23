package org.telegram.messenger;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutManager;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.widget.RemoteViews;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;

/** External inventories are FULL-only. A visible restricted peer never grants global publication. */
public final class NiagramRestrictedBackground {
    private NiagramRestrictedBackground() {}
    public static final class Lease {
        public final int account;
        private final boolean enforced;
        private final NiagramRestrictedAccess.Token token;
        private Lease(int account, boolean enforced, NiagramRestrictedAccess.Token token) {
            this.account=account;this.enforced=enforced;this.token=token;
        }
    }
    private static final WeakHashMap<Activity,Lease> windows=new WeakHashMap<>();
    private static final HashSet<Uri> widgetUris=new HashSet<>();
    private static final String processSession=java.util.UUID.randomUUID().toString();
    private static final class Scope {
        final int account;final Lease lease;
        Scope(int account,Lease lease){this.account=account;this.lease=lease;}
    }
    private static final ThreadLocal<Scope> workScope=new ThreadLocal<>();
    /** Queue work can maintain native state but cannot acquire authority newer than its origin. */
    public static void runScoped(int account,Lease lease,Runnable task) {
        Scope previous=workScope.get();workScope.set(new Scope(account,lease));
        try{task.run();}finally{if(previous==null)workScope.remove();else workScope.set(previous);}
    }

    public static boolean full(int account) {
        return !NiagramRestrictedAccess.featureActive() || NiagramRestrictedAccess.mode(account)==NiagramRestrictedAccess.Mode.FULL;
    }
    public static Lease captureFull(int account) {
        synchronized(NiagramRestrictedAccess.class) {
            Scope scope=workScope.get();
            if(scope!=null)return scope.account==account&&currentFull(scope.lease)?scope.lease:null;
            if(!NiagramRestrictedAccess.featureActive())return new Lease(account,false,null);
            if(!full(account))return null;
            NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);
            return NiagramRestrictedAccess.current(token)?new Lease(account,true,token):null;
        }
    }
    public static boolean currentFull(Lease lease) {
        synchronized(NiagramRestrictedAccess.class) {
            if(lease==null)return false;
            if(!lease.enforced)return !NiagramRestrictedAccess.featureActive();
            return NiagramRestrictedAccess.featureActive()&&NiagramRestrictedAccess.current(lease.token)&&full(lease.account);
        }
    }
    /** Atomic check + publication relative to Access.install/revoke/cold-lock. */
    public static boolean publish(Lease lease,Runnable action) {
        synchronized(NiagramRestrictedAccess.class) {
            if(!currentFull(lease))return false;
            action.run();return true;
        }
    }
    public static void notify(Lease lease,NotificationManagerCompat manager,int id,Notification value) {
        publish(lease,()->manager.notify(id,value));
    }
    public static void notify(Lease lease,NotificationManagerCompat manager,String tag,int id,Notification value) {
        publish(lease,()->manager.notify(tag,id,value));
    }
    public static void postBadge(int count,Runnable action) {
        Lease lease=captureFull(UserConfig.selectedAccount);
        AndroidUtilities.runOnUIThread(()->{
            if(count==0) {synchronized(NiagramRestrictedAccess.class){action.run();}}
            else publish(lease,action);
        });
    }
    public static Intent stamp(Intent intent,Lease lease) {
        if(intent!=null&&lease!=null&&lease.enforced) {
            intent.putExtra("nr_epoch",lease.token.epoch);intent.putExtra("nr_owner",lease.token.owner);
            intent.putExtra("nr_login",lease.token.login);intent.putExtra("nr_account",lease.account);
            intent.putExtra("nr_session",processSession);
        }
        return intent;
    }
    public static Lease accept(Intent intent,int account) {
        synchronized(NiagramRestrictedAccess.class) {
            Lease lease=captureFull(account);
            if(lease==null||intent==null)return null;
            if(!lease.enforced)return lease;
            return intent.getIntExtra("nr_account",-1)==account
                    &&processSession.equals(intent.getStringExtra("nr_session"))
                    &&intent.getLongExtra("nr_epoch",-1)==lease.token.epoch
                    &&intent.getLongExtra("nr_owner",-1)==lease.token.owner
                    &&intent.getIntExtra("nr_login",-1)==lease.token.login?lease:null;
        }
    }
    public static String epochValue(Lease lease){return lease!=null&&lease.enforced?Long.toString(lease.token.epoch):"";}
    public static String ownerValue(Lease lease){return lease!=null&&lease.enforced?Long.toString(lease.token.owner):"";}
    public static String loginValue(Lease lease){return lease!=null&&lease.enforced?Integer.toString(lease.token.login):"";}
    public static String sessionValue(Lease lease){return lease!=null&&lease.enforced?processSession:"";}
    public static Uri.Builder stamp(Uri.Builder builder,Lease lease) {
        if(lease!=null&&lease.enforced)builder.appendQueryParameter("nr_epoch",epochValue(lease))
                .appendQueryParameter("nr_owner",ownerValue(lease)).appendQueryParameter("nr_login",loginValue(lease))
                .appendQueryParameter("nr_session",processSession);
        return builder;
    }
    public static Lease accept(Uri uri,int account) {
        synchronized(NiagramRestrictedAccess.class) {
            Lease lease=captureFull(account);
            if(lease==null||uri==null)return null;
            if(!lease.enforced)return lease;
            return epochValue(lease).equals(uri.getQueryParameter("nr_epoch"))
                    &&processSession.equals(uri.getQueryParameter("nr_session"))
                    &&ownerValue(lease).equals(uri.getQueryParameter("nr_owner"))
                    &&loginValue(lease).equals(uri.getQueryParameter("nr_login"))?lease:null;
        }
    }
    public static ParcelFileDescriptor openFile(Lease lease,File file)throws FileNotFoundException {
        synchronized(NiagramRestrictedAccess.class) {
            if(!currentFull(lease)||NiagramXfPasscodes.needsCode(lease.account))throw new FileNotFoundException("Unavailable");
            return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }
    public static Lease captureWidget(Context context,int id) {
        int account=context.getSharedPreferences("shortcut_widget",Activity.MODE_PRIVATE).getInt("account"+id,UserConfig.selectedAccount);
        return NiagramXfPasscodes.needsCode(account) ? null : captureFull(account);
    }
    public static RemoteViews blankWidget(Context context) {
        RemoteViews blank=new RemoteViews(context.getPackageName(),R.layout.widget_deleted);
        blank.setTextViewText(R.id.widget_deleted_text,"");return blank;
    }
    public static boolean hideWidget(Context context,AppWidgetManager manager,int id) {
        synchronized(NiagramRestrictedAccess.class) {
            if(captureWidget(context,id)!=null)return false;
            manager.updateAppWidget(id,blankWidget(context));return true;
        }
    }
    public static void grantWidgetUri(Lease lease,Context context,String packageName,Uri uri) {
        publish(lease,()->{
            context.grantUriPermission(packageName,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(lease.enforced)widgetUris.add(uri);
        });
    }
    public static boolean watch(Activity activity,Intent intent) {
        synchronized(NiagramRestrictedAccess.class) {
            int account=intent==null?UserConfig.selectedAccount:intent.getIntExtra("currentAccount",UserConfig.selectedAccount);
            Lease lease=accept(intent,account);
            if(lease==null||NiagramXfPasscodes.needsCode(account))return false;
            windows.put(activity,lease);return true;
        }
    }
    public static boolean watchCurrent(Activity activity) {
        synchronized(NiagramRestrictedAccess.class) {Lease lease=windows.get(activity);return currentFull(lease)&&!NiagramXfPasscodes.needsCode(lease.account);}
    }
    public static void unwatch(Activity activity) {
        synchronized(NiagramRestrictedAccess.class) {windows.remove(activity);}
    }
    /** Invoked under the same Access monitor after every visibility epoch change. */
    public static void onModeChanged() {
        synchronized(NiagramRestrictedAccess.class) {
            if(!NiagramRestrictedAccess.featureActive())return;
            Context context=ApplicationLoader.applicationContext;
            if(context==null)return;
            // Retire even FULL -> FULL epochs: already-built callbacks belong to the previous lease.
            try {NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(manager!=null)manager.cancelAll();}catch(Exception e){FileLog.e(e);}
            NotificationBadge.applyCount(0);
            NiagramRestrictedServiceSurfaces.onModeChanged();
            for(Map.Entry<Activity,Lease> entry:new ArrayList<>(windows.entrySet())) {
                Activity activity=entry.getKey();
                if(activity!=null&&!currentFull(entry.getValue()))AndroidUtilities.runOnUIThread(()->{
                    if(activity.getWindow()!=null&&activity.getWindow().getDecorView()!=null)activity.getWindow().getDecorView().setVisibility(android.view.View.INVISIBLE);
                    activity.finish();
                });
            }
            for(Uri uri:new HashSet<>(widgetUris))try {context.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception e){FileLog.e(e);}
            widgetUris.clear();
            try {
                ArrayList<String> ids=new ArrayList<>();
                for(ShortcutInfoCompat shortcut:ShortcutManagerCompat.getShortcuts(context,ShortcutManagerCompat.FLAG_MATCH_DYNAMIC|ShortcutManagerCompat.FLAG_MATCH_CACHED))ids.add(shortcut.getId());
                ShortcutManagerCompat.removeAllDynamicShortcuts(context);
                if(Build.VERSION.SDK_INT>=30) {ShortcutManager manager=context.getSystemService(ShortcutManager.class);if(manager!=null)manager.removeLongLivedShortcuts(ids);}
            }catch(Exception e){FileLog.e(e);}
            try {
                AppWidgetManager manager=AppWidgetManager.getInstance(context);
                for(Class<?> provider:new Class<?>[]{ChatsWidgetProvider.class,ContactsWidgetProvider.class,FeedWidgetProvider.class}) {
                    int[] ids=manager.getAppWidgetIds(new ComponentName(context,provider));
                    for(int id:ids)manager.updateAppWidget(id,blankWidget(context));
                    if(ids.length>0)manager.notifyAppWidgetViewDataChanged(ids,R.id.list_view);
                }
            }catch(Exception e){FileLog.e(e);}
        }
    }
}

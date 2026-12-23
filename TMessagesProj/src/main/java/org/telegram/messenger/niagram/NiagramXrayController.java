package org.telegram.messenger.niagram;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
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
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramProxyVpn;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

public final class NiagramXrayController {
    public static final String STOP_ON_CLOSE = "NIAGRAM_XRAY_STOP_ON_CLOSE";
    public static final String RUN_AS_SERVICE = "NIAGRAM_XRAY_RUN_AS_SERVICE";
    private static final String POLICY_VERSION = "NIAGRAM_XRAY_POLICY_VERSION";
    private static final int UNAVAILABLE_PORT = 9;
    private static final long STARTUP_TIMEOUT_MS = 30_000L;
    private static final long ROUTE_TIMEOUT_MS = 20_000L;

    public enum RouteCheck { UNTESTED, CHECKING, REACHABLE, UNREACHABLE }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ArrayList<Runnable> listeners = new ArrayList<>();
    private static NiagramXrayLease lease;
    private static Connection connection;
    private static String stoppingLease="";
    private static SharedPreferences.OnSharedPreferenceChangeListener proxyListener;
    private static NotificationCenter.NotificationCenterDelegate accountListener;
    private static int observedOwner = -1;
    private static int state = NiagramXrayProtocol.OFF;

    private NiagramXrayController() {}

    public static boolean supported() { return Build.VERSION.SDK_INT >= 24; }
    public static boolean canEdit(int account) {
        return account>=0&&account<UserConfig.MAX_ACCOUNT_COUNT&&account==UserConfig.selectedAccount
            &&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(account)
            &&UserConfig.getInstance(account).isClientActivated()
            &&NiagramRestrictedAccess.mode(account)==NiagramRestrictedAccess.Mode.FULL;
    }
    private static boolean originCurrent(NiagramRestrictedAccess.Token token) {
        return token!=null&&canEdit(token.account)&&NiagramRestrictedAccess.current(token);
    }
    public static int state() { return state; }

    public static RouteCheck routeCheck(int account) {
        return canCheckRoute(account) ? connection.currentRouteCheck() : RouteCheck.UNTESTED;
    }

    public static boolean canCheckRoute(int account) {
        return canEdit(account) && hasActiveRoute();
    }

    private static boolean hasActiveRoute() {
        return state == NiagramXrayProtocol.ON && lease != null && lease.active() && lease.requested()
                && lease.validAccount() && lease.owned() && connection != null && connection.activated
                && !connection.stopping && !NiagramProxyVpn.blocksProxy();
    }

    // Match the running route when the settings screen first migrates an old profile.
    static int legacyProfileAccount() {
        return hasActiveRoute() ? lease.account() : -1;
    }

    public static void checkRoute(int account) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> checkRoute(account));
            return;
        }
        synchronized (NiagramRestrictedAccess.class) {
            if (canCheckRoute(account)) {
                NiagramRestrictedAccess.Token probe = NiagramRestrictedAccess.capture(account);
                if (originCurrent(probe)) connection.checkRoute(probe);
            }
        }
    }

    public static boolean requested() { return lease != null && lease.requested(); }
    public static boolean hasLease() {
        if (lease != null) return lease.active();
        Context context = ApplicationLoader.applicationContext;
        return context != null && !context.getSharedPreferences("niagram_xray_lease", Context.MODE_PRIVATE)
                .getString("id", "").isEmpty();
    }
    public static boolean stopOnClose() { return NiagramConfig.global().getBoolean(STOP_ON_CLOSE, true); }
    public static boolean runAsService() { return NiagramConfig.global().getBoolean(RUN_AS_SERVICE, false); }
    private static long policyVersion() { return NiagramConfig.global().getLong(POLICY_VERSION,0); }
    private static boolean storePolicy(String key,boolean value) {
        SharedPreferences preferences=NiagramConfig.global();long version=policyVersion();
        if(version<0 || version==Long.MAX_VALUE)return false;
        boolean existed=preferences.contains(key),previous=preferences.getBoolean(key,STOP_ON_CLOSE.equals(key));
        if(preferences.edit().putLong(POLICY_VERSION,version+1).putBoolean(key,value).commit())return true;
        SharedPreferences.Editor restore=preferences.edit().putLong(POLICY_VERSION,version);
        if(existed)restore.putBoolean(key,previous);else restore.remove(key);
        restore.commit();
        return false;
    }
    public static void stopIfMatches(String id) {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(()->stopIfMatches(id));return;}
        initialize();
        if (lease != null && lease.active() && lease.id().equals(id)) stop();
    }
    public static void stopForTaskRemoval(String id) {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(()->stopForTaskRemoval(id));return;}
        if (stopOnClose()) stopIfMatches(id);
    }
    public static void onAppBackgrounded() {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(NiagramXrayController::onAppBackgrounded);return;}
        // A bound connection survives Home/camera transitions while its client lives.
    }
    public static void onAppTaskClosed() {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(NiagramXrayController::onAppTaskClosed);return;}
        if(stopOnClose() && hasLease())stop();
    }
    public static void setRunAsService(boolean value) {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(()->setRunAsService(value));return;}
        if(!storePolicy(RUN_AS_SERVICE,value))return;
        if(value && hasLease() && connection!=null && !connection.stopping
                && (state==NiagramXrayProtocol.STARTING || state==NiagramXrayProtocol.ON)) {
            try {
                Context context=ApplicationLoader.applicationContext;
                if(Build.VERSION.SDK_INT>=26)context.startForegroundService(workerIntent());else context.startService(workerIntent());
            } catch (RuntimeException denied) {
                storePolicy(RUN_AS_SERVICE,false);
                return;
            }
        }
        if(!value && connection!=null && !connection.stopping && connection.remote!=null
                && !connection.ensureAutoCreate()) {
            storePolicy(RUN_AS_SERVICE,true);
            return;
        }
        updatePolicy();
        changed(state);
    }
    public static void setStopOnClose(boolean value) {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(()->setStopOnClose(value));return;}
        if(!storePolicy(STOP_ON_CLOSE,value))return;
        updatePolicy();
    }
    private static void updatePolicy() {
        if(connection!=null && !connection.stopping
                && (state==NiagramXrayProtocol.STARTING || state==NiagramXrayProtocol.ON)){
            Message policy=Message.obtain(null,NiagramXrayProtocol.POLICY);
            Bundle values=new Bundle();values.putBoolean("stop_on_close",stopOnClose());values.putBoolean("run_as_service",runAsService());values.putLong("policy_version",policyVersion());policy.setData(values);connection.send(policy);
        }
    }

    public static void addListener(Runnable listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    public static void removeListener(Runnable listener) { listeners.remove(listener); }

    private static void changed(int value) {
        if (state == value) return;
        state = value;
        notifyListeners();
        NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
    }

    private static void notifyListeners() {
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
    }

    public static void initialize() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramXrayController::initialize);
            return;
        }
        Context context = ApplicationLoader.applicationContext;
        if (lease != null || context == null || !supported() || NiagramXrayProcess.isWorker(context) || NiagramTorProcess.isWorker(context)) return;
        lease = new NiagramXrayLease();
        boolean yieldedToTor=false;
        if (lease.active() && (NiagramTorController.hasLease() || NiagramShadowsocksController.hasLease()) && !lease.owned()) {
            lease.setRequested(false);
            lease.release(false);
            try { context.stopService(new Intent(context, NiagramXrayService.class)); }
            catch (RuntimeException unavailable) { }
            yieldedToTor=true;
        }
        boolean vpnBlocked = NiagramProxyVpn.blocksProxy();
        if (!vpnBlocked && !yieldedToTor) lease.recover();
        proxyListener = (preferences, key) -> {
            if (lease.applying || !lease.active() || key == null || !key.startsWith("proxy_")) return;
            if (!lease.owned()) stop(false);
        };
        lease.preferences().registerOnSharedPreferenceChangeListener(proxyListener);
        accountListener = (id, account, args) -> {
            if (lease.active() && !lease.validAccount()) stop(true);
        };
        if (yieldedToTor) {
            changed(lease.active() ? NiagramXrayProtocol.FAILED : NiagramXrayProtocol.OFF);
            return;
        }
        if (vpnBlocked) {
            stopBlockedByVpn();
            return;
        }
        watchOwner();
        if (!lease.active()) return;
        if (!lease.requested() || !lease.owned()) {
            changed(NiagramXrayProtocol.FAILED);
            return;
        }
        changed(NiagramXrayProtocol.STARTING);
        // Rebind a running worker on process recreation. Start only after a user gesture.
        if (!bindExisting()) failClosed();
    }

    public static void start(int account) {
        if(Looper.myLooper()!=Looper.getMainLooper()){MAIN.post(()->start(account));return;}
        synchronized (NiagramRestrictedAccess.class) {
            if (!canEdit(account)) return;
            NiagramRestrictedAccess.Token origin = NiagramRestrictedAccess.capture(account);
            if (!originCurrent(origin)) return;
            startLocked(origin);
        }
    }

    private static void startLocked(NiagramRestrictedAccess.Token origin) {
        int account = origin.account;
        if ((NiagramTorController.hasLease() || NiagramShadowsocksController.hasLease())) { changed(NiagramXrayProtocol.FAILED); return; }
        try { NiagramXrayStore.load(account); }
        catch (Exception invalid) { changed(NiagramXrayProtocol.FAILED); return; }
        if (NiagramProxyVpn.blocksProxy()) {
            stopForVpn();
            return;
        }
        initialize();
        if (lease == null || connection != null || !UserConfig.getInstance(account).isClientActivated()) return;
        if (!lease.acquire(account)) {
            if (NiagramProxyVpn.blocksProxy()) stopBlockedByVpn();
            else changed(NiagramXrayProtocol.FAILED);
            return;
        }
        watchOwner();
        changed(NiagramXrayProtocol.STARTING);
        if (!lease.requested()) return;
        if (NiagramProxyVpn.blocksProxy()) {
            stopBlockedByVpn();
            return;
        }
        try {
            Context context = ApplicationLoader.applicationContext;
            Intent intent = workerIntent().setAction(NiagramXrayProtocol.ACTION_START)
                    .putExtra(NiagramXrayProtocol.LEASE, lease.id());
            boolean persistent=runAsService();
            if(persistent) {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
                else context.startService(intent);
            }
            if (!bindWorker(true, origin)) failClosed();
        } catch (RuntimeException unavailable) {
            failClosed();
        }
    }

    public static boolean canRetry(int account) {
        return canEdit(account) && !NiagramProxyVpn.blocksProxy() && lease != null && lease.active()
                && lease.validAccount() && lease.owned() && requested() && connection == null
                && state == NiagramXrayProtocol.FAILED;
    }

    public static void stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramXrayController::stop);
            return;
        }
        initialize();
        if (lease != null) stop(true);
    }

    /** Called by the app's network policy when an opted-in VPN is active. */
    public static void stopForVpn() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramXrayController::stopForVpn);
            return;
        }
        if (!NiagramProxyVpn.blocksProxy()) return;
        if (lease == null) {
            if (hasLease()) initialize();
            return;
        }
        stopBlockedByVpn();
    }

    private static void stopBlockedByVpn() {
        if (lease.applying || !lease.active() && connection == null) return;
        if (lease.active()) { stoppingLease=lease.id(); lease.releaseForVpn(); }
        if (!lease.active()) unwatchOwner();
        changed(lease.active() ? NiagramXrayProtocol.FAILED
                : connection != null ? NiagramXrayProtocol.STOPPING : NiagramXrayProtocol.OFF);
        if (connection != null) {
            if (!connection.stopping) connection.requestStop();
        } else {
            // Do not bind or start a worker just to stop a persisted session after restart.
            try {
                ApplicationLoader.applicationContext.stopService(workerIntent());
            } catch (RuntimeException ignored) {
                // The native Telegram proxy has already been disabled.
            }
        }
    }

    private static void stop(boolean restore) {
        if (NiagramProxyVpn.blocksProxy()) {
            stopBlockedByVpn();
            return;
        }
        stoppingLease=lease.id();
        lease.setRequested(false);
        lease.release(restore);
        if (!lease.active()) unwatchOwner();
        changed(lease.active() ? NiagramXrayProtocol.FAILED
                : connection != null ? NiagramXrayProtocol.STOPPING : NiagramXrayProtocol.OFF);
        if (connection == null && !bindExisting()) return;
        if (connection != null) connection.requestStop();
    }

    private static Intent workerIntent() {
        return new Intent(ApplicationLoader.applicationContext, NiagramXrayService.class)
                .putExtra("stop_on_close", stopOnClose()).putExtra("run_as_service", runAsService()).putExtra("policy_version",policyVersion())
                .putExtra(NiagramXrayProtocol.LEASE, lease == null || !lease.active() ? stoppingLease : lease.id());
    }

    private static void watchOwner() {
        if (!lease.active()) return;
        int owner = lease.account();
        if (owner >= 0 && owner < UserConfig.MAX_ACCOUNT_COUNT && owner != observedOwner) {
            unwatchOwner();
            NotificationCenter.getInstance(owner).addObserver(accountListener, NotificationCenter.appDidLogout);
            observedOwner = owner;
        }
    }

    private static void unwatchOwner() {
        if (observedOwner < 0) return;
        NotificationCenter.getInstance(observedOwner).removeObserver(accountListener, NotificationCenter.appDidLogout);
        observedOwner = -1;
    }

    private static boolean bindExisting() { return bindWorker(false, null); }

    private static boolean bindWorker(boolean create, NiagramRestrictedAccess.Token origin) {
        if (connection != null) return true;
        Context context = ApplicationLoader.applicationContext;
        Connection candidate = new Connection(origin);
        candidate.autoCreate=create;
        connection = candidate;
        try {
            if (context.bindService(workerIntent(), candidate, create ? Context.BIND_AUTO_CREATE : 0)) {
                MAIN.postDelayed(candidate.timeout, 15_000L);
                return true;
            }
        } catch (RuntimeException unavailable) {
            // No worker is registered for this application process.
        }
        connection = null;
        return false;
    }

    private static void failClosed() {
        if (NiagramProxyVpn.blocksProxy()) {
            stopBlockedByVpn();
            return;
        }
        if (requested() && lease.owned()) lease.applyPort(UNAVAILABLE_PORT);
        changed(NiagramXrayProtocol.FAILED);
    }

    private static void disconnected(Connection old) {
        if (connection != old) return;
        connection = null;
        MAIN.removeCallbacks(old.timeout);
        try {
            ApplicationLoader.applicationContext.unbindService(old);
        } catch (IllegalArgumentException ignored) {
            // A service disconnected before Android recorded the binding.
        }
        int previousState = state;
        if (requested()) failClosed();
        else changed(hasLease() ? NiagramXrayProtocol.FAILED : NiagramXrayProtocol.OFF);
        if (state == previousState) notifyListeners();
    }

    private static final class Connection implements ServiceConnection {
        private final NiagramRestrictedAccess.Token origin;
        private boolean activated;
        private int activePort;
        private int routeGeneration;
        private NiagramRestrictedAccess.Token routeOrigin;
        private RouteCheck routeCheck = RouteCheck.UNTESTED;
        private final String workerLease=lease.active()?lease.id():stoppingLease;
        private final Runnable timeout = () -> disconnected(this);
        private final Messenger status = new Messenger(new Handler(Looper.getMainLooper(), this::handle));
        private Messenger remote;
        private boolean stopping;
        private boolean autoCreate;

        private Connection(NiagramRestrictedAccess.Token origin) {
            this.origin = origin;
        }

        private boolean ensureAutoCreate() {
            if(autoCreate)return true;
            autoCreate=true;
            try {
                if(ApplicationLoader.applicationContext.bindService(workerIntent(),this,Context.BIND_AUTO_CREATE))return true;
            } catch(RuntimeException denied) { }
            autoCreate=false;return false;
        }

        private boolean handle(Message message) {
            synchronized(NiagramRestrictedAccess.class){return handleLocked(message);}
        }
        private boolean handleLocked(Message message) {
            if (connection != this || stopping || message.sendingUid != Process.myUid()
                    || message.what != NiagramXrayProtocol.STATUS) return true;
            if (NiagramProxyVpn.blocksProxy()) {
                stopBlockedByVpn();
                return true;
            }
            if(!activated&&origin!=null&&!originCurrent(origin)){stop(true);return true;}
            Bundle data = message.getData();
            if (!lease.active() || !lease.id().equals(data.getString(NiagramXrayProtocol.LEASE))) return true;
            if (!lease.validAccount() || !lease.owned()) {
                stop(true);
                return true;
            }
            int reported = data.getInt(NiagramXrayProtocol.STATE, NiagramXrayProtocol.FAILED);
            int port = data.getInt(NiagramXrayProtocol.PORT, -1);
            if (reported == NiagramXrayProtocol.ON && port > 0 && port <= 65535) {
                if (activated && activePort == port) return true;
                if (lease.applyPort(port)) {
                    activated = true;
                    activePort = port;
                    routeOrigin = null;
                    routeCheck = RouteCheck.UNTESTED;
                    MAIN.removeCallbacks(timeout);
                    changed(NiagramXrayProtocol.ON);
                    NiagramXrayController.checkRoute(UserConfig.selectedAccount);
                } else {
                    failClosed();
                }
            } else if (reported == NiagramXrayProtocol.FAILED || reported == NiagramXrayProtocol.OFF) {
                failClosed();
            }
            return true;
        }

        private RouteCheck currentRouteCheck() {
            return NiagramRestrictedAccess.current(routeOrigin) ? routeCheck : RouteCheck.UNTESTED;
        }

        private void checkRoute(NiagramRestrictedAccess.Token probe) {
            if (currentRouteCheck() == RouteCheck.CHECKING) return;
            ProxySettings settings = ProxySettings.fromSharedPreferences(lease.preferences());
            if (!settings.isValid() || settings.getPort() != activePort) return;
            int generation = ++routeGeneration;
            routeOrigin = probe;
            routeCheck = RouteCheck.CHECKING;
            notifyListeners();
            if (connection != this || !hasActiveRoute() || !NiagramRestrictedAccess.current(probe)) return;
            MAIN.postDelayed(() -> completeRouteCheck(probe, generation, false), ROUTE_TIMEOUT_MS);
            try {
                ConnectionsManager.getInstance(probe.account).checkProxy(settings, time ->
                        MAIN.post(() -> completeRouteCheck(probe, generation, time >= 0)));
            } catch (RuntimeException unavailable) {
                completeRouteCheck(probe, generation, false);
            }
        }

        private void completeRouteCheck(NiagramRestrictedAccess.Token probe, int generation, boolean reachable) {
            synchronized (NiagramRestrictedAccess.class) {
                if (connection != this || generation != routeGeneration || routeOrigin != probe
                        || routeCheck != RouteCheck.CHECKING) return;
                if (!hasActiveRoute() || !NiagramRestrictedAccess.current(probe)) {
                    routeOrigin = null;
                    routeCheck = RouteCheck.UNTESTED;
                } else {
                    routeCheck = reachable ? RouteCheck.REACHABLE : RouteCheck.UNREACHABLE;
                }
                notifyListeners();
            }
        }

        private void send(Message message) {
            if (remote == null) return;
            try {
                Bundle data = message.getData();
                data.putString(NiagramXrayProtocol.LEASE, workerLease);
                message.setData(data);
                remote.send(message);
            } catch (RemoteException closed) {
                disconnected(this);
            }
        }

        private void requestStop() {
            stopping = true;
            send(Message.obtain(null, NiagramXrayProtocol.STOP));
            MAIN.removeCallbacks(timeout);
            MAIN.postDelayed(timeout, 7_000L);
        }

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            synchronized(NiagramRestrictedAccess.class){connectedLocked(binder);}
        }
        private void connectedLocked(IBinder binder) {
            if (connection != this) return;
            MAIN.removeCallbacks(timeout);
            // Binding succeeds before the worker has started the Xray core.
            MAIN.postDelayed(timeout, STARTUP_TIMEOUT_MS);
            remote = new Messenger(binder);
            if(!stopping && !runAsService() && !ensureAutoCreate()) { stop(true);return; }
            Message register = Message.obtain(null, NiagramXrayProtocol.REGISTER);
            register.replyTo = status;
            send(register);
            if (stopping) { requestStop(); return; }
            if(origin==null)return; // Recovery only registers with an already configured worker.
            if(!originCurrent(origin)||!lease.validAccount()||!lease.owned()){stop(true);return;}
            try {
                NiagramXrayProfile profile = NiagramXrayStore.load(origin.account);
                Message configure = Message.obtain(null, NiagramXrayProtocol.CONFIG);
                Bundle settings = new Bundle();
                settings.putString(NiagramXrayProtocol.SOURCE, profile.source);
                settings.putBoolean("stop_on_close", stopOnClose());
                settings.putBoolean("run_as_service", runAsService());
                settings.putLong("policy_version", policyVersion());
                configure.setData(settings);
                send(configure);
            } catch (Exception unavailable) { stop(true); }
        }

        @Override public void onServiceDisconnected(ComponentName name) { disconnected(this); }
        @Override public void onBindingDied(ComponentName name) { disconnected(this); }
        @Override public void onNullBinding(ComponentName name) { disconnected(this); }
    }
}

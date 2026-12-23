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
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;

public final class NiagramTorController {
    public static final String DRAWER_KEY = "BIFTOR_REPLACE_TOR_DRAWER";
    public static final String CONNECT_ON_NOTIFICATION = "BIFTOR_CONNECT_TOR_WHEN_NOTIFY";
    private static long lastNotificationWake = -10_000L;
    private static final int UNAVAILABLE_PORT = 9;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ArrayList<Runnable> listeners = new ArrayList<>();
    private static NiagramTorLease lease;
    private static Connection connection;
    private static SharedPreferences.OnSharedPreferenceChangeListener proxyListener;
    private static NotificationCenter.NotificationCenterDelegate accountListener;
    private static int observedOwner = -1;
    private static int state = NiagramTorProtocol.OFF;

    private NiagramTorController() {}

    public static boolean supported() { return Build.VERSION.SDK_INT >= 24; }
    public static int state() { return state; }
    public static boolean requested() { return lease != null && lease.requested(); }
    public static boolean hasLease() {
        if (lease != null) return lease.active();
        Context context = ApplicationLoader.applicationContext;
        return context != null && !context.getSharedPreferences("niagram_tor_lease", Context.MODE_PRIVATE)
                .getString("id", "").isEmpty();
    }
    public static boolean connected() {
        return state == NiagramTorProtocol.ON && lease != null && lease.requested()
                && lease.validAccount() && lease.owned() && !NiagramProxyVpn.blocksProxy();
    }

    /** Called only after a push is authenticated, or a new native notification is admitted. */
    public static void onNotificationReceived(int notificationAccount) {
        if (!supported() || ApplicationLoader.applicationContext == null
                || notificationAccount < 0 || notificationAccount >= UserConfig.MAX_ACCOUNT_COUNT) return;
        if (!NiagramConfig.global().getBoolean(CONNECT_ON_NOTIFICATION, false) && !hasLease()) return;
        final UserConfig source = UserConfig.getInstance(notificationAccount);
        final long sourceOwner = source.getClientUserId();
        final int sourceLogin = source.loginTime;
        final int account = UserConfig.selectedAccount;
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return;
        final UserConfig owner = UserConfig.getInstance(account);
        final long ownerId = owner.getClientUserId();
        final int ownerLogin = owner.loginTime;
        MAIN.post(() -> {
            final boolean sourceValid = source.isClientActivated() && source.getClientUserId() == sourceOwner
                    && source.loginTime == sourceLogin && !NiagramConfig.accountOff(notificationAccount);
            final boolean ownerValid = account == UserConfig.selectedAccount && owner.isClientActivated()
                    && owner.getClientUserId() == ownerId && owner.loginTime == ownerLogin
                    && !NiagramConfig.accountOff(account);
            if (!sourceValid || !ownerValid || (NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease())) return;
            initialize();
            if (!NiagramTorWakePolicy.mayWake(NiagramConfig.global().getBoolean(CONNECT_ON_NOTIFICATION, false),
                    requested(), sourceValid, ownerValid, SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter,
                    NiagramProxyVpn.blocksProxy() || (NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease()),
                    org.telegram.tgnet.ConnectionsManager.getInstance(notificationAccount).getConnectionState())) return;
            final long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastNotificationWake < 5_000L) return;
            lastNotificationWake = now;
            start(account, true);
        });
    }

    public static boolean replaceDrawerProxy() {
        return supported() && NiagramConfig.global().getBoolean(DRAWER_KEY, false);
    }

    public static void addListener(Runnable listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    public static void removeListener(Runnable listener) { listeners.remove(listener); }

    private static void changed(int value) {
        if (state == value) return;
        state = value;
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
        NiagramTorTile.requestUpdate();
        NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged);
    }

    public static void initialize() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramTorController::initialize);
            return;
        }
        Context context = ApplicationLoader.applicationContext;
        if (lease != null || context == null || !supported() || NiagramTorProcess.isWorker(context)
                || NiagramShadowsocksProcess.isWorker(context)) return;
        lease = new NiagramTorLease();
        boolean vpnBlocked = NiagramProxyVpn.blocksProxy();
        boolean yieldToShadowsocks = (NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease()) && (!lease.active() || !lease.owned());
        if (yieldToShadowsocks && lease.active()) {
            lease.setRequested(false);
            lease.release(false);
        }
        if (!yieldToShadowsocks && !vpnBlocked) lease.recover();
        proxyListener = (preferences, key) -> {
            if (lease.applying || !lease.active() || key == null || !key.startsWith("proxy_")) return;
            if (!lease.owned()) stop(false);
        };
        lease.preferences().registerOnSharedPreferenceChangeListener(proxyListener);
        accountListener = (id, account, args) -> {
            if (lease.active() && !lease.validAccount()) stop(true);
        };
        if (yieldToShadowsocks) {
            changed(lease.active() ? NiagramTorProtocol.FAILED : NiagramTorProtocol.OFF);
            return;
        }
        if (vpnBlocked) {
            stopBlockedByVpn();
            return;
        }
        watchOwner();
        if (!lease.active()) return;
        if (!lease.requested() || !lease.owned()) {
            changed(NiagramTorProtocol.FAILED);
            return;
        }
        changed(NiagramTorProtocol.STARTING);
        // Rebind a running worker on process recreation. Start only after a user gesture.
        if (!bindExisting()) failClosed();
    }

    public static void start(int account) {
        start(account, false);
    }

    private static void start(int account, boolean fromNotification) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> start(account, fromNotification));
            return;
        }
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || account != UserConfig.selectedAccount
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter || NiagramConfig.accountOff(account)) return;
        if (NiagramProxyVpn.blocksProxy()) {
            stopForVpn();
            return;
        }
        if ((NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease())) return;
        initialize();
        if (lease == null || connection != null || !UserConfig.getInstance(account).isClientActivated()) return;
        final boolean hadLease = lease.active();
        if (!lease.acquire(account)) {
            if (NiagramProxyVpn.blocksProxy()) stopBlockedByVpn();
            else changed(NiagramTorProtocol.FAILED);
            return;
        }
        watchOwner();
        changed(NiagramTorProtocol.STARTING);
        if (!lease.requested()) return;
        if (NiagramProxyVpn.blocksProxy()) {
            stopBlockedByVpn();
            return;
        }
        try {
            Context context = ApplicationLoader.applicationContext;
            Intent intent = workerIntent().setAction(NiagramTorProtocol.ACTION_START)
                    .putExtra(NiagramTorProtocol.LEASE, lease.id());
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
            if (!bindExisting()) failClosed();
        } catch (RuntimeException unavailable) {
            if (fromNotification && !hadLease) {
                // Android may deny a downgraded FCM/native-poll background FGS start.
                // Restore the route captured by this attempt; never strand ordinary traffic on port 9.
                lease.setRequested(false);
                lease.release(true);
                if (!lease.active()) unwatchOwner();
                changed(lease.active() ? NiagramTorProtocol.FAILED : NiagramTorProtocol.OFF);
            } else failClosed();
        }
    }

    public static boolean canRetry(int account) {
        return !NiagramProxyVpn.blocksProxy() && !(NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease())
                && lease != null && lease.sameAccount(account) && requested() && connection == null
                && state == NiagramTorProtocol.FAILED;
    }

    public static void stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramTorController::stop);
            return;
        }
        initialize();
        if (lease != null) stop(true);
    }

    /** Called by the app's network policy when an opted-in VPN is active. */
    public static void stopForVpn() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(NiagramTorController::stopForVpn);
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
        if (lease.active()) lease.releaseForVpn();
        if (!lease.active()) unwatchOwner();
        changed(lease.active() ? NiagramTorProtocol.FAILED
                : connection != null ? NiagramTorProtocol.STOPPING : NiagramTorProtocol.OFF);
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
        lease.setRequested(false);
        lease.release(restore);
        if (!lease.active()) unwatchOwner();
        changed(lease.active() ? NiagramTorProtocol.FAILED
                : connection != null ? NiagramTorProtocol.STOPPING : NiagramTorProtocol.OFF);
        if (connection == null && !bindExisting()) return;
        if (connection != null) connection.requestStop();
    }

    private static Intent workerIntent() {
        return new Intent(ApplicationLoader.applicationContext, NiagramTorService.class);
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

    private static boolean bindExisting() {
        if (connection != null) return true;
        Context context = ApplicationLoader.applicationContext;
        Connection candidate = new Connection();
        connection = candidate;
        try {
            if (context.bindService(workerIntent(), candidate, 0)) {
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
        changed(NiagramTorProtocol.FAILED);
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
        if (requested()) failClosed();
        else changed(hasLease() ? NiagramTorProtocol.FAILED : NiagramTorProtocol.OFF);
    }

    private static final class Connection implements ServiceConnection {
        private final Runnable timeout = () -> disconnected(this);
        private final Messenger status = new Messenger(new Handler(Looper.getMainLooper(), this::handle));
        private Messenger remote;
        private boolean stopping;

        private boolean handle(Message message) {
            if (connection != this || stopping || message.sendingUid != Process.myUid()
                    || message.what != NiagramTorProtocol.STATUS) return true;
            if (NiagramProxyVpn.blocksProxy()) {
                stopBlockedByVpn();
                return true;
            }
            Bundle data = message.getData();
            if (!lease.active() || !lease.id().equals(data.getString(NiagramTorProtocol.LEASE))) return true;
            if (!lease.validAccount() || !lease.owned()) {
                stop(true);
                return true;
            }
            int reported = data.getInt(NiagramTorProtocol.STATE, NiagramTorProtocol.FAILED);
            int port = data.getInt(NiagramTorProtocol.PORT, -1);
            if (reported == NiagramTorProtocol.ON && port > 0 && port <= 65535) {
                if (lease.applyPort(port)) changed(NiagramTorProtocol.ON);
                else failClosed();
            } else if (reported == NiagramTorProtocol.FAILED || reported == NiagramTorProtocol.OFF) {
                failClosed();
            }
            return true;
        }

        private void send(Message message) {
            if (remote == null) return;
            try {
                remote.send(message);
            } catch (RemoteException closed) {
                disconnected(this);
            }
        }

        private void requestStop() {
            stopping = true;
            send(Message.obtain(null, NiagramTorProtocol.STOP));
            MAIN.removeCallbacks(timeout);
            MAIN.postDelayed(timeout, 7_000L);
        }

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (connection != this) return;
            MAIN.removeCallbacks(timeout);
            remote = new Messenger(binder);
            Message register = Message.obtain(null, NiagramTorProtocol.REGISTER);
            register.replyTo = status;
            send(register);
            if (stopping) requestStop();
        }

        @Override public void onServiceDisconnected(ComponentName name) { disconnected(this); }
        @Override public void onBindingDied(ComponentName name) { disconnected(this); }
        @Override public void onNullBinding(ComponentName name) { disconnected(this); }
    }
}

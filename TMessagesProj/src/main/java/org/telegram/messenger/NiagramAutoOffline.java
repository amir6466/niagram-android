package org.telegram.messenger;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashMap;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_update;

/** One bounded offline submission after a fresh, accepted, own online update. */
public final class NiagramAutoOffline {
    private static final long COOLDOWN_MS = 30000L;
    private static final long SIGNAL_MS = 5000L;
    private static final long LEASE_MS = 30000L;
    private static final int MAX_BATCH = 4096;
    private static final HashMap<Integer, State> states = new HashMap<>();
    private NiagramAutoOffline() {}

    private static final class State {
        long epoch;
        int changes;
        boolean logout;
        long lastAttempt = -1L;
        Signal lease;
    }
    private static State state(int account) {
        synchronized (states) {
            State state = states.get(Integer.valueOf(account));
            if (state == null) {
                state = new State();
                states.put(Integer.valueOf(account), state);
            }
            return state;
        }
    }

    /** Frozen server fields and identity, never a retained updates array. */
    public static final class Signal implements Runnable, RequestDelegate {
        final State state;
        final MessagesController controller;
        final ConnectionsManager connection;
        final UserConfig config;
        final TLRPC.User user;
        final int account;
        final long owner;
        final int loginTime;
        final long epoch;
        final int date;
        final int expires;
        final TL_update.TL_updateUserStatus source;
        final TLRPC.UserStatus sourceStatus;
        final long capturedAt;
        long leasedAt;
        boolean accepted;
        boolean attempted;
        boolean completed;

        Signal(State state, MessagesController controller, ConnectionsManager connection,
                UserConfig config, int date, TL_update.TL_updateUserStatus source) {
            this.state = state;
            this.controller = controller;
            this.connection = connection;
            this.config = config;
            account = controller.currentAccount;
            user = config.getCurrentUser();
            owner = config.getClientUserId();
            loginTime = config.loginTime;
            epoch = state.epoch;
            this.date = date;
            this.source = source;
            sourceStatus = source.status;
            expires = sourceStatus.expires;
            capturedAt = SystemClock.elapsedRealtime();
        }
        boolean identity() {
            return !state.logout && state.changes == 0 && state.epoch == epoch
                    && user != null && owner > 0L && controller.currentAccount == account
                    && UserConfig.getInstance(account) == config && config.isClientActivated()
                    && config.getClientUserId() == owner && config.getCurrentUser() == user
                    && config.loginTime == loginTime;
        }
        boolean fresh() {
            long age = SystemClock.elapsedRealtime() - capturedAt;
            int now = connection.getCurrentTime();
            long serverAge = (long) now - date;
            return age >= 0L && age <= SIGNAL_MS && date > 0 && serverAge >= -1L && serverAge <= 10L
                    && expires > now && (long) expires - date <= 3600L;
        }
        boolean survived(ArrayList<TLRPC.Update> updates) {
            if (updates == null || updates.size() > MAX_BATCH || source.user_id != owner
                    || source.status != sourceStatus || !(sourceStatus instanceof TLRPC.TL_userStatusOnline)
                    || sourceStatus.expires != expires) return false;
            Object lastOwn = null;
            for (Object value : updates) {
                if (value instanceof TL_update.TL_updateUserStatus
                        && ((TL_update.TL_updateUserStatus) value).user_id == owner) lastOwn = value;
            }
            return lastOwn == source;
        }
        @Override public void run() {
            synchronized (state) {
                if (state.lease != this || attempted || completed) return;
                try {
                    if (!identity() || !fresh() || !NiagramPrivacy.autoOffline(account)
                            || connection.getConnectionState() != ConnectionsManager.ConnectionStateConnected
                            || NiagramConfig.accountOff(account)) return;
                    long now = SystemClock.elapsedRealtime();
                    if (state.lastAttempt >= 0L && (now < state.lastAttempt || now - state.lastAttempt < COOLDOWN_MS)) return;
                    // Charge the attempt before submission, including errors or a missing callback.
                    attempted = true;
                    state.lastAttempt = now;
                    TL_account.updateStatus request = new TL_account.updateStatus();
                    request.offline = true;
                    // Submission is synchronous through native_sendRequest. The same
                    // per-account monitor is acquired before native logout cleanup.
                    int result = connection.sendRequestSync(request, this, null, null,
                            ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagDoNotWaitFloodWait,
                            ConnectionsManager.DEFAULT_DATACENTER_ID, ConnectionsManager.ConnectionTypeGeneric, true);
                    if (state.lease == this && !completed) {
                        if (result <= 0) completed = true;
                    }
                } catch (RuntimeException unavailable) {
                    completed = true;
                } finally {
                    if (state.lease == this && (!attempted || completed)) state.lease = null;
                }
            }
        }
        @Override public void run(TLObject response, TLRPC.TL_error error) {
            synchronized (state) {
                if (state.lease != this || state.epoch != epoch || completed || !attempted) return;
                completed = true;
                state.lease = null;
            }
        }
    }

    /** Called before the original native method; does not reserve or send anything. */
    public static Signal capture(MessagesController controller, ArrayList<TLRPC.Update> updates, boolean fromDifference, int date) {
        try {
            if (controller == null || updates == null || fromDifference || date <= 0
                    || updates.size() == 0 || updates.size() > MAX_BATCH) return null;
            int account = controller.currentAccount;
            if (!(account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT) || !NiagramPrivacy.autoOffline(account)) return null;
            State state = state(account);
            synchronized (state) {
                if (state.logout || state.changes != 0) return null;
                UserConfig config = UserConfig.getInstance(account);
                long owner = config.getClientUserId();
                if (owner <= 0L || !config.isClientActivated()) return null;
                TL_update.TL_updateUserStatus own = null;
                // Last own status wins, including offline/unknown status cancellation.
                for (Object value : updates) {
                    if (value instanceof TL_update.TL_updateUserStatus
                            && ((TL_update.TL_updateUserStatus) value).user_id == owner) {
                        own = (TL_update.TL_updateUserStatus) value;
                    }
                }
                if (own == null || !(own.status instanceof TLRPC.TL_userStatusOnline)) return null;
                ConnectionsManager connection = ConnectionsManager.getInstance(account);
                Signal signal = new Signal(state, controller, connection, config, date, own);
                return signal.identity() && signal.fresh() ? signal : null;
            }
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    /** Only a true return from the complete original native batch admits the signal. */
    public static void accepted(Signal signal, boolean nativeAccepted, ArrayList<TLRPC.Update> actualUpdates) {
        if (signal == null) return;
        State state = signal.state;
        synchronized (state) {
            if (signal.accepted) return;
            signal.accepted = true;
            if (!nativeAccepted) return;
            try {
                if (!signal.survived(actualUpdates) || !signal.identity() || !signal.fresh()
                        || !NiagramPrivacy.autoOffline(signal.account)) return;
                long now = SystemClock.elapsedRealtime();
                if (state.lease != null && now >= state.lease.leasedAt && now - state.lease.leasedAt >= LEASE_MS) state.lease = null;
                if (state.lease != null || (state.lastAttempt >= 0L
                        && (now < state.lastAttempt || now - state.lastAttempt < COOLDOWN_MS))) return;
                signal.leasedAt = now;
                state.lease = signal;
                DispatchQueue2 queue = Utilities.stageQueue;
                if (queue == null || !queue.postRunnable(signal)) state.lease = null;
            } catch (RuntimeException unavailable) {
                if (state.lease == signal) state.lease = null;
            }
        }
    }

    /** First instruction of performLogout: block before auth.logOut/cleanup starts. */
    public static void beforeLogout(MessagesController controller) {
        State state = state(controller.currentAccount);
        synchronized (state) {
            state.epoch++;
            state.logout = true;
            state.lease = null;
        }
    }

    public static void beginChange(UserConfig config) {
        State state = state(config.currentAccount);
        synchronized (state) {
            state.epoch++;
            state.changes++;
            state.lease = null;
        }
    }
    public static void endChange(UserConfig config, boolean login) {
        State state = state(config.currentAccount);
        synchronized (state) {
            state.epoch++;
            if (state.changes > 0) state.changes--;
            if (login && state.changes == 0 && config.isClientActivated()) state.logout = false;
            state.lease = null;
        }
    }
}

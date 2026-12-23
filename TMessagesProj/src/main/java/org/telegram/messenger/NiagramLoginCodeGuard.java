package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.WeakHashMap;
import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.NiagramInvalidateSignInCodes;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_update;

/** Account-owned opt-in at the authenticated unsolicited-update boundary only. */
public final class NiagramLoginCodeGuard {
    private static final String ENABLED = "niagram_sign_in_guard_enabled";
    private static final String OWNER = "niagram_sign_in_guard_owner";
    private static final String SINCE = "niagram_sign_in_guard_since";
    private static final Object lock = NiagramRestrictedAccess.class;
    private static final HashMap<Integer, State> states = new HashMap<>();
    private static final WeakHashMap<UserConfig, Integer> clearing = new WeakHashMap<>();
    private static final long SERVICE = 777000L;
    private static final int MAX_PENDING = 16;
    private static final int MAX_IN_FLIGHT = 4;
    private static final long REQUEST_LIFETIME_MS = 30_000L;

    private NiagramLoginCodeGuard() { }

    /** Memory-only result; contains no code, message, peer or server error text. */
    public enum Outcome { OFF, WAITING, PENDING, CONFIRMED, REJECTED, NETWORK_ERROR, SERVER_ERROR, RATE_LIMITED }

    public static Outcome getOutcome(int account) {
        synchronized (lock) {
            if (!isEnabled(account)) return Outcome.OFF;
            try {
                State state = states.get(account);
                if (state == null || !state.live()) return Outcome.WAITING;
                return !state.requests.isEmpty() ? Outcome.PENDING : state.outcome;
            } catch (RuntimeException unavailable) { return Outcome.WAITING; }
        }
    }

    public static long getOwner(int account) {
        try {
            if (!UserConfig.isValidAccount(account)) return 0L;
            UserConfig config = UserConfig.getInstance(account);
            synchronized (lock) { if (clearing.containsKey(config)) return 0L; }
            return config.isClientActivated() && config.getCurrentUser() != null ? config.getClientUserId() : 0L;
        } catch (RuntimeException unavailable) { return 0L; }
    }

    public static boolean isEnabled(int account) {
        long owner = getOwner(account);
        if (owner <= 0L) return false;
        try {
            SharedPreferences preferences = NiagramConfig.account(account);
            return preferences.getBoolean(ENABLED, false) && preferences.getLong(OWNER, 0L) == owner;
        } catch (RuntimeException unavailable) { return false; }
    }

    public static boolean setEnabled(int account, long expectedOwner, boolean enabled) {
        synchronized (lock) {
            if (expectedOwner <= 0L || getOwner(account) != expectedOwner) return false;
            try {
                NiagramConfig.account(account).edit().putBoolean(ENABLED, enabled)
                        .putLong(OWNER, enabled ? expectedOwner : 0L)
                        .putLong(SINCE, enabled ? ConnectionsManager.native_getCurrentTime(account) : 0L).apply();
                retire(account);
                if (enabled) states.put(account, new State(account));
                return true;
            } catch (RuntimeException unavailable) { return false; }
        }
    }

    public static void clearAccount(int account, UserConfig config) {
        synchronized (lock) {
            try {
                if (UserConfig.getInstance(account) != config) return;
                Integer count = clearing.get(config);
                clearing.put(config, count == null ? 1 : count + 1);
                retire(account);
                NiagramConfig.account(account).edit().remove(ENABLED).remove(OWNER).remove(SINCE).apply();
            } catch (RuntimeException unavailable) { retire(account); }
        }
    }

    public static void clearAccount(UserConfig config) {
        if (config != null) clearAccount(config.currentAccount, config);
    }

    public static void endClearAccount(UserConfig config) {
        if (config == null) return;
        synchronized (lock) {
            Integer count = clearing.get(config);
            if (count == null) return;
            try {
                int account = config.currentAccount;
                if (UserConfig.getInstance(account) == config) {
                    retire(account);
                    NiagramConfig.account(account).edit().remove(ENABLED).remove(OWNER).remove(SINCE).apply();
                }
                if (count == 1) clearing.remove(config);
                else clearing.put(config, count - 1);
            } catch (RuntimeException unavailable) {
                // A partially failed account clear remains blocked for this process.
            }
        }
    }

    /** Revoke before native auth cleanup, then retain the barrier through native clearConfig. */
    public static void beforeLogout(MessagesController controller) {
        if (controller == null) return;
        try { clearAccount(UserConfig.getInstance(controller.currentAccount)); }
        catch (RuntimeException unavailable) { synchronized (lock) { retire(controller.currentAccount); } }
    }

    public static void afterLogout(MessagesController controller) {
        if (controller == null) return;
        try { endClearAccount(UserConfig.getInstance(controller.currentAccount)); }
        catch (RuntimeException unavailable) { synchronized (lock) { retire(controller.currentAccount); } }
    }

    public static void onConnectionState(int connectionState, int account) {
        synchronized (lock) {
            try {
                if (connectionState == ConnectionsManager.ConnectionStateConnected && isEnabled(account)) {
                    State old = states.get(account);
                    if (old == null || !old.live()) { retire(account); states.put(account, new State(account)); }
                }
            } catch (RuntimeException unavailable) { retire(account); }
        }
    }

    /** Cold native callbacks can arrive before a Java connection-state change is observed. */
    private static State liveStateAtDelivery(int account) {
        State state = states.get(account);
        if (state == null && isEnabled(account)) {
            State candidate = new State(account);
            if (candidate.startTime > 0) {
                state = candidate;
                states.put(account, state);
            }
        }
        // Do not replace a stale owner/login/clear epoch just because a message arrived.
        return state != null && state.live() ? state : null;
    }

    /** Bind catch-up to consent at dispatch; never grant consent to an older in-flight RPC. */
    public static Object captureDifferenceRequest(TLObject request, int account) {
        synchronized (lock) {
            if (!(request instanceof TLRPC.TL_updates_getDifference)) return null;
            try {
                return liveStateAtDelivery(account);
            } catch (RuntimeException unavailable) { return null; }
        }
    }

    /** Authenticated catch-up delta only, before RPC diagnostics, storage and previews. */
    public static void acceptDifference(Object requestState, TLObject response, int account) {
        try {
            synchronized (lock) {
                if (!(requestState instanceof State)) return;
                State state = (State) requestState;
                if (state.account != account || !state.live()
                        || !(response instanceof TLRPC.TL_updates_difference
                            || response instanceof TLRPC.TL_updates_differenceSlice)) return;
                TLRPC.updates_Difference difference = (TLRPC.updates_Difference) response;
                if (difference.new_messages != null) {
                    for (TLRPC.Message message : difference.new_messages) acceptMessage(state, message);
                }
                if (difference.other_updates != null) {
                    for (TLRPC.Update update : difference.other_updates) acceptUpdate(state, update);
                }
            }
        } catch (RuntimeException unavailable) {
            // An optional guard cannot break the update stream. Never log the payload.
        }
    }

    /** Replacement for one native decoded-update dump, before native storage and previews. */
    public static void acceptAndDump(TLObject object, long nativeMessageId, int account) {
        try {
            synchronized (lock) {
                State state = object instanceof TLRPC.Updates ? liveStateAtDelivery(account) : null;
                if (state != null) {
                    TLRPC.Updates updates = (TLRPC.Updates) object;
                    if (updates instanceof TLRPC.TL_updateShortMessage) {
                        if (!updates.out && updates.user_id == SERVICE && updates.fwd_from == null && updates.via_bot_id == 0L) {
                            String masked = admit(state, updates.id, updates.date, updates.message);
                            if (masked != null) updates.message = masked;
                        }
                    } else if (updates instanceof TLRPC.TL_updateShort) {
                        acceptUpdate(state, updates.update);
                    } else if (updates instanceof TLRPC.TL_updates || updates instanceof TLRPC.TL_updatesCombined) {
                        if (updates.updates != null) {
                            for (TLRPC.Update update : updates.updates) acceptUpdate(state, update);
                        }
                    }
                }
            }
            FileLog.dumpUnparsedMessage(object, nativeMessageId, account);
        } catch (RuntimeException unavailable) {
            // Never turn an optional guard failure into a receive failure or raw diagnostic dump.
        }
    }

    private static void acceptUpdate(State state, TLRPC.Update update) {
        if (update instanceof TL_update.TL_updateNewMessage) {
            acceptMessage(state, ((TL_update.TL_updateNewMessage) update).message);
        } else if (update instanceof TL_update.TL_updateServiceNotification) {
            TL_update.TL_updateServiceNotification notice = (TL_update.TL_updateServiceNotification) update;
            // Only a dated notification stored by Telegram in its service chat can carry a login code here.
            if ((notice.flags & 2) == 0 || !isFresh(state, notice.inbox_date, notice.message)
                    || (notice.media != null && !(notice.media instanceof TLRPC.TL_messageMediaEmpty))) return;
            List<String> codes = NiagramAuthenticationCodeParser.findServiceNotice(notice.message);
            if (codes.isEmpty()) return;
            long key = Long.MIN_VALUE | ((long) notice.inbox_date << 32) | Integer.toUnsignedLong(codes.hashCode());
            enqueue(state, key, codes);
            notice.message = maskCodeDigits(notice.message);
        }
    }

    private static void acceptMessage(State state, TLRPC.Message message) {
        if (!(message instanceof TLRPC.TL_message) || message.out || message.fwd_from != null || message.via_bot_id != 0L
                || !(message.from_id instanceof TLRPC.TL_peerUser) || message.from_id.user_id != SERVICE
                || !(message.peer_id instanceof TLRPC.TL_peerUser) || message.peer_id.chat_id != 0L || message.peer_id.channel_id != 0L
                || (message.peer_id.user_id != SERVICE && message.peer_id.user_id != state.owner)
                || (message.dialog_id != 0L && message.dialog_id != SERVICE)
                || (message.media != null && !(message.media instanceof TLRPC.TL_messageMediaEmpty))) return;
        String masked = admit(state, message.id, message.date, message.message);
        if (masked != null) message.message = masked;
    }

    private static String admit(State state, int messageId, int date, String text) {
        if (messageId <= 0 || messageId == Integer.MAX_VALUE || !isFresh(state, date, text)) return null;
        List<String> codes = NiagramAuthenticationCodeParser.find(text);
        if (codes.isEmpty() || codes.size() > 8) return null;
        enqueue(state, messageId, codes);
        return maskCodeDigits(text);
    }

    private static boolean isFresh(State state, int date, String text) {
        int now = ConnectionsManager.native_getCurrentTime(state.account);
        return now > 0 && state.live() && date >= state.startTime
                && (long) date - now <= 5L && text != null && text.length() <= 4096;
    }

    private static void enqueue(State state, long key, List<String> codes) {
        if (state.seen.containsKey(key)) return;
        if (state.requests.size() >= MAX_PENDING) {
            state.outcome = Outcome.RATE_LIMITED;
            return;
        }
        Pending pending = new Pending(state, key, codes);
        if (!schedule(pending.expiry, REQUEST_LIFETIME_MS)) {
            state.outcome = Outcome.NETWORK_ERROR;
            return;
        }
        state.requests.add(pending);
        state.seen.put(key, Boolean.TRUE);
        while (state.seen.size() > 128) state.seen.remove(state.seen.keySet().iterator().next());
        state.pump();
    }

    private static boolean schedule(Runnable task, long delay) {
        try {
            return delay == 0L ? Utilities.stageQueue.postRunnable(task) : Utilities.stageQueue.postRunnable(task, delay);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static String maskCodeDigits(String text) {
        char[] result = text.toCharArray();
        for (int i = 0; i < text.length(); i++) {
            char first = text.charAt(i);
            if (first < '0' || first > '9') continue;
            int start = i, digits = 0;
            while (i < text.length()) {
                char value = text.charAt(i);
                if (value >= '0' && value <= '9') { digits++; i++; }
                else if (value == '-') i++;
                else break;
            }
            if (digits >= 5 && digits <= 7) {
                for (int at = start; at < i; at++) if (result[at] >= '0' && result[at] <= '9') result[at] = '\u2022';
            }
        }
        return new String(result);
    }

    public static boolean shouldSkipDump(TLObject request) { return request instanceof GuardedRequest; }

    private static void retire(int account) {
        State old = states.remove(account);
        if (old != null) for (Pending pending : new ArrayList<>(old.requests)) pending.finish(true);
    }

    private static final class State {
        final int account;
        final UserConfig config;
        final TLRPC.User user;
        final long owner;
        final int loginTime;
        final int startTime;
        final LinkedHashMap<Long, Boolean> seen = new LinkedHashMap<>();
        final ArrayList<Pending> requests = new ArrayList<>();
        int inFlight;
        Outcome outcome = Outcome.WAITING;

        State(int account) {
            this.account = account;
            config = UserConfig.getInstance(account);
            user = config.getCurrentUser();
            owner = config.getClientUserId();
            loginTime = config.loginTime;
            int now = ConnectionsManager.native_getCurrentTime(account);
            SharedPreferences preferences = NiagramConfig.account(account);
            long since = preferences.getLong(SINCE, 0L);
            // Migrate a legacy enabled switch without replaying history from before this run.
            if (since <= 0L && now > 0) {
                since = now;
                preferences.edit().putLong(SINCE, since).apply();
            }
            startTime = since > 0L && since <= Integer.MAX_VALUE ? (int) since : 0;
        }

        boolean live() {
            return states.get(account) == this && startTime > 0 && owner > 0L && user != null && isEnabled(account)
                    && NiagramConfig.account(account).getLong(SINCE, 0L) == startTime
                    && !NiagramConfig.accountOff(account)
                    && UserConfig.getInstance(account) == config && config.isClientActivated()
                    // A normal self-profile update replaces User without changing this authorization.
                    && config.getCurrentUser() != null && config.getClientUserId() == owner && config.loginTime == loginTime;
        }

        void pump() {
            if (!live()) return;
            for (Pending pending : new ArrayList<>(requests)) {
                if (inFlight >= MAX_IN_FLIGHT) break;
                if (pending.claimed || pending.finished) continue;
                pending.claimed = true;
                inFlight++;
                if (!schedule(pending, 0L)) {
                    seen.remove(pending.key);
                    outcome = Outcome.NETWORK_ERROR;
                    pending.release(false);
                }
            }
        }
    }

    private static final class Pending implements Runnable {
        final State state;
        final long key;
        final long createdAt = SystemClock.elapsedRealtime();
        final ArrayList<String> codes;
        final Runnable expiry = this::expire;
        ConnectionsManager manager;
        int attempts;
        int requestToken;
        boolean claimed, retrying, finished;

        Pending(State state, long key, List<String> codes) {
            this.state = state;
            this.key = key;
            this.codes = new ArrayList<>(codes);
        }

        boolean live() {
            long age = SystemClock.elapsedRealtime() - createdAt;
            return !finished && state.live() && age >= 0L && age < REQUEST_LIFETIME_MS;
        }

        @Override public void run() {
            try {
                synchronized (lock) {
                    if (!live()) {
                        expire();
                        return;
                    }
                }
                ConnectionsManager connection = ConnectionsManager.getInstance(state.account);
                synchronized (lock) {
                    if (!live()) {
                        expire();
                        return;
                    }
                    manager = connection;
                    retrying = false;
                    int attempt = ++attempts;
                    GuardedRequest active = new GuardedRequest(this, codes);
                    // Serialize and hand off under the same monitor as native ownership changes.
                    try {
                        int token = connection.sendRequestSync(active, (response, error) -> complete(attempt, response, error), null, null,
                                ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagDoNotWaitFloodWait,
                                ConnectionsManager.DEFAULT_DATACENTER_ID, ConnectionsManager.ConnectionTypeGeneric, true);
                        if (!finished && !retrying && attempts == attempt) requestToken = token;
                    } finally {
                        active.freeResources();
                    }
                }
            } catch (RuntimeException unavailable) {
                expire();
            }
        }

        void complete(int attempt, TLObject response, TLRPC.TL_error error) {
            synchronized (lock) {
                if (finished || retrying || attempt != attempts) return;
                requestToken = 0;
                if (state.live()) {
                    if (error != null) {
                        Outcome failure = error.code == 420 || error.code == 429 ? Outcome.RATE_LIMITED
                                : error.code <= 0 ? Outcome.NETWORK_ERROR
                                : error.code >= 500 ? Outcome.SERVER_ERROR : Outcome.REJECTED;
                        if (attempt == 1 && (failure == Outcome.NETWORK_ERROR || failure == Outcome.SERVER_ERROR)
                                && SystemClock.elapsedRealtime() - createdAt < REQUEST_LIFETIME_MS - 1500L) {
                            retrying = schedule(this, 1200L);
                            if (retrying) return;
                        }
                        state.outcome = failure;
                    } else {
                        state.outcome = response instanceof TLRPC.TL_boolTrue ? Outcome.CONFIRMED : Outcome.REJECTED;
                    }
                }
                finish(false);
            }
        }

        void expire() {
            synchronized (lock) {
                if (!finished && state.live()) state.outcome = Outcome.NETWORK_ERROR;
                finish(true);
            }
        }

        void finish(boolean cancel) {
            if (finished) return;
            release(cancel);
            state.pump();
        }

        private void release(boolean cancel) {
            finished = true;
            if (claimed) state.inFlight--;
            state.requests.remove(this);
            codes.clear();
            Utilities.stageQueue.cancelRunnable(this);
            Utilities.stageQueue.cancelRunnable(expiry);
            if (cancel && requestToken != 0 && manager != null) manager.cancelRequest(requestToken, false);
            requestToken = 0;
            manager = null;
        }
    }

    private static final class GuardedRequest extends TLObject {
        final Pending pending;
        NiagramInvalidateSignInCodes payload;

        GuardedRequest(Pending pending, List<String> codes) {
            this.pending = pending;
            payload = new NiagramInvalidateSignInCodes(new ArrayList<>(codes));
        }

        @Override public void serializeToStream(OutputSerializedData stream) {
            synchronized (lock) {
                if (!pending.live() || payload == null) throw new IllegalStateException("Inactive sign-in guard request");
                payload.serializeToStream(stream);
            }
        }

        @Override public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return TLRPC.Bool.TLdeserialize(stream, constructor, exception);
        }

        @Override public void freeResources() { synchronized (lock) { payload = null; } }
    }
}

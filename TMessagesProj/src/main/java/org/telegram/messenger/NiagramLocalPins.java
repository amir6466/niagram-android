package org.telegram.messenger;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.function.LongPredicate;

import org.telegram.tgnet.TLRPC;

/** Local-only ordering over the normal, already filtered All Chats list. */
public final class NiagramLocalPins {
    private static final String KEY_PREFIX = "NIAGRAM_LOCAL_PINS_V1_";
    private static final State[] states = new State[NiagramAccounts.CAPACITY];

    private NiagramLocalPins() {}

    private static final class State {
        final long uid;
        final String key;
        LinkedHashSet<Long> ids;
        Projection projection;

        State(long uid, SharedPreferences preferences) {
            this.uid = uid;
            key = KEY_PREFIX + uid;
            try {
                ids = decode(preferences.getString(key, ""));
            } catch (ClassCastException invalid) {
                FileLog.e(invalid);
                ids = new LinkedHashSet<>();
            }
        }
    }

    private static final class Projection {
        final ArrayList<TLRPC.Dialog> source;
        final TLRPC.Dialog[] snapshot;
        final boolean[] nativePinned;
        final long promoId;
        final ArrayList<TLRPC.Dialog> display;

        Projection(ArrayList<TLRPC.Dialog> source, long promoId, LinkedHashSet<Long> ids) {
            this.source = source;
            this.promoId = promoId;
            snapshot = source.toArray(new TLRPC.Dialog[0]);
            nativePinned = new boolean[snapshot.length];
            for (int i = 0; i < snapshot.length; ++i) {
                nativePinned[i] = snapshot[i].pinned;
            }
            display = reorder(source, promoId, ids);
        }

        boolean matches(ArrayList<TLRPC.Dialog> input, long currentPromoId) {
            if (source != input || promoId != currentPromoId || input.size() != snapshot.length) {
                return false;
            }
            for (int i = 0; i < snapshot.length; ++i) {
                if (snapshot[i] != input.get(i) || nativePinned[i] != snapshot[i].pinned) {
                    return false;
                }
            }
            return true;
        }
    }

    private static State state(int account) {
        NiagramAccounts.requireSlot(account);
        UserConfig config = UserConfig.getInstance(account);
        long uid = config.getClientUserId();
        if (!config.isClientActivated() || uid <= 0) {
            states[account] = null;
            return null;
        }
        if (states[account] == null || states[account].uid != uid) {
            states[account] = new State(uid, NiagramConfig.account(account));
        }
        return states[account];
    }

    public static synchronized boolean contains(int account, long dialogId) {
        State state = state(account);
        return state != null && state.ids.contains(dialogId);
    }

    public static synchronized boolean setPinned(int account, long expectedUid, TLRPC.Dialog dialog, boolean pinned) {
        State state = state(account);
        if (state == null || state.uid != expectedUid || UserConfig.selectedAccount != account
                || SharedConfig.appLocked || !canPin(dialog)) {
            return false;
        }
        if (state.ids.contains(dialog.id) == pinned) {
            return true;
        }
        LinkedHashSet<Long> next = new LinkedHashSet<>();
        if (pinned) {
            next.add(dialog.id);
        }
        next.addAll(state.ids);
        if (!pinned) {
            next.remove(dialog.id);
        }
        SharedPreferences preferences = NiagramConfig.account(account);
        if (!preferences.edit().putString(state.key, encode(next)).commit()) {
            if (!preferences.edit().putString(state.key, encode(state.ids)).commit()) {
                FileLog.e(new IllegalStateException("Local pin preferences unavailable"));
            }
            return false;
        }
        state.ids = next;
        state.projection = null;
        return true;
    }

    public static boolean canPin(TLRPC.Dialog dialog) {
        return dialog instanceof TLRPC.TL_dialog && dialog.folder_id == 0 && validId(dialog.id);
    }

    private static boolean validId(long id) {
        return id != 0 && !DialogObject.isFolderDialogId(id) && !DialogObject.isEncryptedDialog(id);
    }

    public static synchronized ArrayList<TLRPC.Dialog> project(int account, ArrayList<TLRPC.Dialog> source, LongPredicate isPromo) {
        State state = state(account);
        if (state == null || state.ids.isEmpty() || source.isEmpty()) {
            return source;
        }
        long promoId = 0;
        if (isPromo.test(source.get(0).id)) {
            promoId = source.get(0).id;
        } else if (source.get(0) instanceof TLRPC.TL_dialogFolder && source.size() > 1 && isPromo.test(source.get(1).id)) {
            promoId = source.get(1).id;
        }
        if (state.projection == null || !state.projection.matches(source, promoId)) {
            state.projection = new Projection(source, promoId, state.ids);
        }
        return state.projection.display;
    }

    /** Native dragging must still swap the underlying server-pin rows when reading a display copy. */
    public static synchronized boolean isReorderedDisplay(int account, ArrayList<TLRPC.Dialog> dialogs) {
        State state = state(account);
        return state != null && state.projection != null && state.projection.display == dialogs
                && state.projection.source != dialogs;
    }

    private static ArrayList<TLRPC.Dialog> reorder(ArrayList<TLRPC.Dialog> source, long promoId, LinkedHashSet<Long> ids) {
        int prefix = 0;
        while (prefix < source.size()) {
            TLRPC.Dialog dialog = source.get(prefix);
            if (!(dialog instanceof TLRPC.TL_dialogFolder) && !dialog.pinned && (promoId == 0 || dialog.id != promoId)) {
                break;
            }
            ++prefix;
        }
        HashMap<Long, Integer> promoted = new HashMap<>();
        for (int i = prefix; i < source.size(); ++i) {
            TLRPC.Dialog dialog = source.get(i);
            if (!dialog.pinned && dialog.id != promoId && canPin(dialog) && ids.contains(dialog.id)) {
                promoted.putIfAbsent(dialog.id, i);
            }
        }
        if (promoted.isEmpty()) {
            return source;
        }
        ArrayList<TLRPC.Dialog> display = new ArrayList<>(source.size());
        display.addAll(source.subList(0, prefix));
        for (long id : ids) {
            Integer index = promoted.get(id);
            if (index != null) {
                display.add(source.get(index));
            }
        }
        for (int i = prefix; i < source.size(); ++i) {
            TLRPC.Dialog dialog = source.get(i);
            Integer index = promoted.get(dialog.id);
            if (index == null || index != i) {
                display.add(dialog);
            }
        }
        return display;
    }

    private static String encode(LinkedHashSet<Long> ids) {
        StringBuilder value = new StringBuilder();
        for (long id : ids) {
            if (value.length() > 0) {
                value.append(',');
            }
            value.append(id);
        }
        return value.toString();
    }

    private static LinkedHashSet<Long> decode(String value) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        if (value == null || value.isEmpty()) {
            return ids;
        }
        for (String field : value.split(",")) {
            try {
                long id = Long.parseLong(field);
                if (validId(id)) {
                    ids.add(id);
                }
            } catch (NumberFormatException ignored) {
                // Skip only the invalid stored entry.
            }
        }
        return ids;
    }
}

package org.telegram.messenger;

import android.content.SharedPreferences;
import android.text.TextUtils;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

/** Server establishment metadata only; never infer acceptance from creation or local wall time. */
public final class NiagramSecretJoinTime {
    private NiagramSecretJoinTime() { }

    private static long owner(int account, TLRPC.EncryptedChat chat) {
        // Only zero is "no identifier"; a signed id with a sign bit is still a valid chat identity.
        if (!NiagramAccounts.isValidSlot(account) || !(chat instanceof TLRPC.TL_encryptedChat)
                || chat.id == 0 || chat.date <= 0 || chat.auth_key == null || chat.auth_key.length != 256) return 0L;
        UserConfig config = UserConfig.getInstance(account);
        long owner = config.getClientUserId();
        return config.isClientActivated() && owner > 0L
                && (chat.admin_id == owner || chat.participant_id == owner) ? owner : 0L;
    }

    private static String key(long owner, TLRPC.EncryptedChat chat) {
        // A key rotation must not erase the chat's original establishment time.
        return "NIAGRAM_SECRET_JOIN_V1_" + owner + "_" + chat.id + "_" + chat.date;
    }

    /** Called only in the existing successful DH fingerprint-validation branch. */
    public static void recordEstablished(int account, TLRPC.EncryptedChat chat, int eventDate) {
        synchronized (NiagramRestrictedAccess.class) {
            try {
                long owner = owner(account, chat);
                if (owner == 0L || eventDate < chat.date) return;
                int now = ConnectionsManager.native_getCurrentTime(account);
                if (now <= 0 || (long) eventDate - now > 5L) return;
                SharedPreferences preferences = NiagramConfig.account(account);
                String key = key(owner, chat);
                if (preferences.getInt(key, 0) == 0) preferences.edit().putInt(key, eventDate).apply();
            } catch (RuntimeException unavailable) { /* Optional metadata must not break establishment. */ }
        }
    }

    public static int getDate(int account, TLRPC.EncryptedChat chat) {
        synchronized (NiagramRestrictedAccess.class) {
            try {
                long owner = owner(account, chat);
                if (owner == 0L) return 0;
                int date = NiagramConfig.account(account).getInt(key(owner, chat), 0);
                return date >= chat.date ? date : 0;
            } catch (RuntimeException unavailable) { return 0; }
        }
    }

    /** Standalone history row, shown only when a real acceptance time exists. */
    public static CharSequence joinedRowText(int account, TLRPC.EncryptedChat chat) {
        int date = getDate(account, chat);
        return date == 0 ? null : LocaleController.formatString(R.string.NiagramSecretAcceptedAt,
                LocaleController.formatDateTime(date, true));
    }

    public static CharSequence appendAcceptance(int account, TLRPC.EncryptedChat chat, CharSequence original, boolean multiline) {
        int date = getDate(account, chat);
        return date == 0 ? original : TextUtils.concat(original, multiline ? "\n" : " · ",
                LocaleController.formatString(R.string.NiagramSecretAcceptedAt, LocaleController.formatDateTime(date, true)));
    }
}

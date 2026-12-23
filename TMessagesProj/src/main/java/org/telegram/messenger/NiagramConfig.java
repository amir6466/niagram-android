package org.telegram.messenger;

import android.content.SharedPreferences;

/** Existing BGram preference files and keys; no migration or destructive rewrite. */
public final class NiagramConfig {
    public static final String HIDE_PROXY_SPONSOR = "BIFTOR_HIDE_SPONSOR";
    public static final String SHOW_EXACT_COUNTS = "BIFTOR_SHOW_THE_REAL_NUMBER_MEMBERS";
    public static final String COPY_PUBLIC_SOURCE = "NIAGRAM_COPY_PUBLIC_SOURCE";
    public static final String QUIET_ATTACHED_STICKER_ERRORS = "NIAGRAM_QUIET_ATTACHED_STICKER_ERRORS";

    private NiagramConfig() {}

    public static SharedPreferences global() {
        return ApplicationLoader.applicationContext.getSharedPreferences("abcdefghij", 0);
    }

    public static SharedPreferences account(int account) {
        NiagramAccounts.requireSlot(account);
        return ApplicationLoader.applicationContext.getSharedPreferences("cdefghijkl" + (account == 0 ? "" : account), 0);
    }

    public static boolean quietAttachedStickerError(int account, int code) {
        return code >= 500 && code <= 599 && account(account).getBoolean(QUIET_ATTACHED_STICKER_ERRORS, false);
    }

    public static boolean hideProxySponsor() {
        return global().getBoolean(HIDE_PROXY_SPONSOR, false);
    }

    public static boolean showExactCounts(int account) {
        return account(account).getBoolean(SHOW_EXACT_COUNTS, false);
    }

    public static boolean recordingPreview(int account, boolean roundVideo) {
        return account(account).getBoolean(roundVideo ? "BIFTOR_CONFIRM_ROUND_VIDEO" : "BIFTOR_CONFIRM_VOICE", true);
    }

    public static int tabsStyle(int account) {
        return account(account).getInt("BIFTOR_TABS_STYLE", 0);
    }

    public static boolean accountOff(int account) {
        SharedPreferences preferences = account(account);
        UserConfig user = UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId() > 0
                && preferences.getBoolean("BIFTOR_SET_ACCOUNT_OFF", false)
                && preferences.getLong("NIAGRAM_OFF_ACCOUNT_OWNER_V1",
                        preferences.getLong("NIAGRAM_DIALOG_FLAGS_OWNER_V1", -1)) == user.getClientUserId();
    }

    public static boolean showAccount(int account) {
        return UserConfig.getInstance(account).isClientActivated()
                && (!global().getBoolean("BIFTOR_HIDE_OFF_ACCOUNT", false) || !accountOff(account));
    }

    public static int accountOrder(int account) {
        return account(account).getInt("BIFTOR_ACCOUNT_ORDER", -1);
    }

    public static void setAccountOrder(int account, int order) {
        account(account).edit().putInt("BIFTOR_ACCOUNT_ORDER", order).apply();
    }

    public static boolean setAccountOff(int account, boolean off) {
        UserConfig user = UserConfig.getInstance(account);
        if (!user.isClientActivated() || user.getClientUserId() <= 0) return false;
        SharedPreferences preferences = account(account);
        boolean old = preferences.getBoolean("BIFTOR_SET_ACCOUNT_OFF", false);
        boolean hadOwner = preferences.contains("NIAGRAM_OFF_ACCOUNT_OWNER_V1");
        long oldOwner = preferences.getLong("NIAGRAM_OFF_ACCOUNT_OWNER_V1", -1);
        if (preferences.edit().putBoolean("BIFTOR_SET_ACCOUNT_OFF", off)
                .putLong("NIAGRAM_OFF_ACCOUNT_OWNER_V1", user.getClientUserId()).commit()) return true;
        SharedPreferences.Editor restore = preferences.edit().putBoolean("BIFTOR_SET_ACCOUNT_OFF", old);
        if (hadOwner) restore.putLong("NIAGRAM_OFF_ACCOUNT_OWNER_V1", oldOwner);
        else restore.remove("NIAGRAM_OFF_ACCOUNT_OWNER_V1");
        if (!restore.commit()) FileLog.e(new IllegalStateException("Account Off persistence unavailable"));
        return false;
    }

}

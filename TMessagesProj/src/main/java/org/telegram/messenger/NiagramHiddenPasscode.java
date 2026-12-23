package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;

/** Original global BGram hidden-chat passcode, independent of SharedConfig app lock. */
public final class NiagramHiddenPasscode {
    public static String hash = "";
    public static byte[] salt = new byte[0];
    public static int type, badTries;
    public static long retryMillis, lastUptime;
    public static boolean fingerprint;
    private static boolean loaded;

    private NiagramHiddenPasscode() {}

    public static synchronized void load() {
        if (loaded) return;
        SharedPreferences p = NiagramConfig.global();
        hash = p.getString("BIFTOR_PASSCODE_HASH", "");
        type = p.getInt("BIFTOR_PASSCODE_TYPE", 0);
        badTries = Math.max(0, p.getInt("BIFTOR_BAD_PASSCODE_TRIES", 0));
        retryMillis = Math.max(0, p.getLong("BIFTOR_PASSCODE_RETRY_INMS", 0));
        lastUptime = p.getLong("BIFTOR_PASSCODE_LASTUPTIME_INMS", 0);
        fingerprint = p.getBoolean("BIFTOR_PASSCODE_USE_FINGER_PRINT", false);
        try { salt = Base64.decode(p.getString("BIFTOR_PASSCODE_SALT", ""), Base64.DEFAULT); }
        catch (IllegalArgumentException error) {
            salt = new byte[]{0}; // Invalid stored salt must not fall back to the old MD5 reader.
            FileLog.e(error);
        }
        loaded = true;
        refreshRetry();
    }

    public static synchronized long refreshRetry() {
        load();
        long now = SystemClock.elapsedRealtime();
        retryMillis = NiagramPasscodeCodec.remaining(retryMillis, lastUptime, now);
        lastUptime = now;
        return retryMillis;
    }

    public static synchronized boolean save() {
        return NiagramConfig.global().edit()
                .putString("BIFTOR_PASSCODE_HASH", hash)
                .putInt("BIFTOR_PASSCODE_TYPE", type)
                .putInt("BIFTOR_BAD_PASSCODE_TRIES", badTries)
                .putLong("BIFTOR_PASSCODE_RETRY_INMS", retryMillis)
                .putLong("BIFTOR_PASSCODE_LASTUPTIME_INMS", lastUptime)
                .putBoolean("BIFTOR_PASSCODE_USE_FINGER_PRINT", fingerprint)
                .putString("BIFTOR_PASSCODE_SALT", salt.length == 0 ? "" : Base64.encodeToString(salt, Base64.DEFAULT)).commit();
    }

    public static synchronized boolean check(String password) {
        load();
        if (refreshRetry() > 0 || !NiagramPasscodeCodec.matches(password, salt, hash)) return false;
        if (salt.length == 0) {
            // Original BGram MD5 -> salted SHA-256 migration, only after a matching password.
            byte[] nextSalt = new byte[16];
            Utilities.random.nextBytes(nextSalt);
            String nextHash = NiagramPasscodeCodec.saltedHash(password, nextSalt);
            byte[] previousSalt = salt;
            String previousHash = hash;
            salt = nextSalt; hash = nextHash;
            if (!save()) { salt = previousSalt; hash = previousHash; return false; }
        }
        return true;
    }

    public static synchronized void failed() {
        load();
        if (refreshRetry() > 0) return;
        if (badTries < Integer.MAX_VALUE) badTries++;
        retryMillis = NiagramPasscodeCodec.retryDelay(badTries);
        lastUptime = SystemClock.elapsedRealtime();
        if (!save()) FileLog.e(new IllegalStateException("Could not persist hidden-chat retry interval"));
    }

    public static synchronized boolean succeeded() {
        load();
        badTries = 0; retryMillis = 0; lastUptime = SystemClock.elapsedRealtime();
        return save();
    }

    /** One serialized credential worker also owns panic/secondary edits, so concurrent edits cannot shadow the panic code. */
    public static void configureAsync(char[] credential, int nextType, java.util.function.Consumer<Boolean> callback) {
        if (credential == null || callback == null) throw new IllegalArgumentException();
        final char[] copy = credential.clone();
        final int account = UserConfig.selectedAccount;
        final long owner = UserConfig.getInstance(account).getClientUserId();
        final int login = UserConfig.getInstance(account).loginTime;
        final long epoch = NiagramRestrictedAccess.epoch();
        final String binding = NiagramRestrictedUnlockStore.primaryBinding();
        NiagramRestrictedUnlockStore.execute(() -> {
            boolean saved = false;
            try {
                boolean collision = NiagramXfPasscodes.matchesPanicForConfiguration(copy);
                synchronized (NiagramRestrictedAccess.class) {
                    if (account == UserConfig.selectedAccount && owner == UserConfig.getInstance(account).getClientUserId()
                            && login == UserConfig.getInstance(account).loginTime && epoch == NiagramRestrictedAccess.epoch()
                            && binding.equals(NiagramRestrictedUnlockStore.primaryBinding()) && NiagramRestrictedAccess.fullUi()
                            && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                            && !ApplicationLoader.mainInterfacePaused && !NiagramConfig.accountOff(account)
                            && !collision) saved = configureChecked(new String(copy), nextType);
                }
            } finally { java.util.Arrays.fill(copy, '\0'); }
            final boolean result = saved;
            AndroidUtilities.runOnUIThread(() -> callback.accept(result));
        });
    }
    public static boolean configure(String password, int nextType) {
        // Callers on the UI thread cannot run a 600k-round panic comparison. The native editor uses configureAsync.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper() && NiagramXfPasscodes.hasPanicCodeForConfiguration()) return false;
        char[] entered = password == null ? new char[0] : password.toCharArray();
        try { if (NiagramXfPasscodes.matchesPanicForConfiguration(entered)) return false; }
        finally { java.util.Arrays.fill(entered, '\0'); }
        return configureChecked(password, nextType);
    }
    private static boolean configureChecked(String password, int nextType) {
        synchronized (NiagramRestrictedAccess.class) {
            synchronized (NiagramHiddenPasscode.class) {
        load();
        if (password == null || password.isEmpty() || (nextType != 0 && nextType != 1)
                || (nextType == 0 && !password.matches("[0-9]{4}"))) return false;
        byte[] nextSalt = new byte[16];
        Utilities.random.nextBytes(nextSalt);
        String nextHash = NiagramPasscodeCodec.saltedHash(password, nextSalt);
        SharedPreferences.Editor editor = NiagramConfig.global().edit()
                .putString("BIFTOR_PASSCODE_HASH", nextHash)
                .putString("BIFTOR_PASSCODE_SALT", Base64.encodeToString(nextSalt, Base64.DEFAULT))
                .putInt("BIFTOR_PASSCODE_TYPE", nextType)
                .putInt("BIFTOR_BAD_PASSCODE_TRIES", 0)
                .putLong("BIFTOR_PASSCODE_RETRY_INMS", 0)
                .putLong("BIFTOR_PASSCODE_LASTUPTIME_INMS", SystemClock.elapsedRealtime());
        if (!editor.commit()) return false;
        hash = nextHash; salt = nextSalt; type = nextType; badTries = 0; retryMillis = 0;
        lastUptime = SystemClock.elapsedRealtime();
        return true;
            }
        }
    }

    public static synchronized boolean clear() {
        load();
        if (!NiagramConfig.global().edit().putString("BIFTOR_PASSCODE_HASH", "").commit()) return false;
        hash = "";
        return true;
    }
}

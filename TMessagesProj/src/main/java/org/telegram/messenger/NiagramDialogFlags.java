package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.Build;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Original BGram sets, pinned to the authenticated identity owning each old slot. */
public final class NiagramDialogFlags {
    private static final String OWNER = "NIAGRAM_DIALOG_FLAGS_OWNER_V1";
    private NiagramDialogFlags() {}

    private static SharedPreferences legacy(int account, boolean hidden) {
        NiagramAccounts.requireSlot(account);
        return ApplicationLoader.applicationContext.getSharedPreferences((hidden ? "hijklmnop" : "hij")
                + (account == 0 ? "" : account), 0);
    }

    private static Set<String> listStartupPreferenceFiles() {
        if (Build.VERSION.SDK_INT < 24) {
            return null;
        }
        try {
            File directory = new File(ApplicationLoader.applicationContext.getDataDir(), "shared_prefs");
            String[] files = directory.list();
            return files == null ? null : new HashSet<>(Arrays.asList(files));
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static boolean hasStartupPreferenceFile(Set<String> files, String name) {
        String xml = name + ".xml";
        return files.contains(xml) || files.contains(xml + ".bak");
    }

    public static synchronized void pinLegacyOwnersAtStartup() {
        Set<String> files = listStartupPreferenceFiles();
        for (int slot = 0; slot < NiagramAccounts.CAPACITY; slot++) {
            // UserConfig identities have already loaded. Active slots can have
            // in-memory preferences, and an inactive legacy slot still needs
            // its original data pinned away from the next login.
            if (files != null && !UserConfig.getInstance(slot).isClientActivated()) {
                String suffix = slot == 0 ? "" : Integer.toString(slot);
                if (!hasStartupPreferenceFile(files, "cdefghijkl" + suffix)
                        && !hasStartupPreferenceFile(files, "hij" + suffix)
                        && !hasStartupPreferenceFile(files, "hijklmnop" + suffix)) {
                    continue;
                }
            }
            SharedPreferences config = NiagramConfig.account(slot);
            if (config.contains(OWNER)) continue;
            boolean hasLegacy = !legacy(slot, false).getStringSet("FAVOURITE_CHATS", new HashSet<>()).isEmpty()
                    || !legacy(slot, true).getStringSet("HIDDEN_CHATS", new HashSet<>()).isEmpty()
                    || config.getBoolean("BIFTOR_SET_ACCOUNT_OFF", false);
            if (!hasLegacy) continue;
            long owner = UserConfig.getInstance(slot).isClientActivated() ? UserConfig.getInstance(slot).getClientUserId() : -1;
            if (!config.edit().putLong(OWNER, owner).commit()) {
                FileLog.e(new IllegalStateException("Could not pin original dialog preference ownership"));
            }
        }
    }

    private static synchronized SharedPreferences preferences(int account, boolean hidden) {
        NiagramAccounts.requireSlot(account);
        UserConfig user = UserConfig.getInstance(account);
        long owner = user.getClientUserId();
        if (!user.isClientActivated() || owner <= 0) throw new IllegalStateException("Authenticated dialog owner required");
        SharedPreferences config = NiagramConfig.account(account);
        if (!config.contains(OWNER)) {
            // New empty slot. A populated old slot was pinned during startup,
            // before another user could sign in and inherit those sets.
            boolean oldData = !legacy(account, false).getStringSet("FAVOURITE_CHATS", new HashSet<>()).isEmpty()
                    || !legacy(account, true).getStringSet("HIDDEN_CHATS", new HashSet<>()).isEmpty();
            if (oldData) throw new IllegalStateException("Unclaimed original dialog ownership; startup binding required");
            if (!config.edit().putLong(OWNER, owner).commit()) throw new IllegalStateException("Dialog ownership unavailable");
        }
        if (config.getLong(OWNER, -1) == owner) return legacy(account, hidden);
        return ApplicationLoader.applicationContext.getSharedPreferences("niagram_" + (hidden ? "hidden_" : "favorites_")
                + account + "_" + owner, 0);
    }

    public static synchronized boolean restoreSnapshot(int account,long owner,int login,boolean hidden,Set<String> values) {
        UserConfig config=UserConfig.getInstance(account);
        if(!config.isClientActivated() || config.getClientUserId()!=owner || config.loginTime!=login || values.size()>4096)return false;
        Set<String> copy=new HashSet<>();
        try { for(String value:values) { long dialog=Long.parseLong(value);if(dialog==0 || !Long.toString(dialog).equals(value))return false;copy.add(value); } }
        catch(NumberFormatException error){return false;}
        SharedPreferences prefs=preferences(account,hidden);String key=hidden?"HIDDEN_CHATS":"FAVOURITE_CHATS";
        Set<String> previous=new HashSet<>(prefs.getStringSet(key,new HashSet<>()));
        if(prefs.edit().putStringSet(key,copy).commit())return true;
        if(!prefs.edit().putStringSet(key,previous).commit())FileLog.e(new IllegalStateException("Dialog flags restore rollback failed"));
        return false;
    }

    public static synchronized boolean isFavorite(int account, long dialog) {
        return preferences(account, false).getStringSet("FAVOURITE_CHATS", new HashSet<>()).contains(Long.toString(dialog));
    }

    public static synchronized boolean isHidden(int account, long dialog) {
        return preferences(account, true).getStringSet("HIDDEN_CHATS", new HashSet<>()).contains(Long.toString(dialog));
    }

    public static synchronized Set<String> snapshot(int account, boolean hidden) {
        return new HashSet<>(preferences(account, hidden).getStringSet(hidden ? "HIDDEN_CHATS" : "FAVOURITE_CHATS", new HashSet<>()));
    }

    public static synchronized boolean setFavorite(int account, long dialog, boolean value) {
        return setFlag(account, dialog, false, value);
    }

    public static synchronized boolean setHidden(int account, long dialog, boolean value) {
        return setFlag(account, dialog, true, value);
    }

    private static boolean setFlag(int account, long dialog, boolean hidden, boolean value) {
        if (dialog == 0) throw new IllegalArgumentException("Dialog identity required");
        SharedPreferences prefs = preferences(account, hidden);
        String key = hidden ? "HIDDEN_CHATS" : "FAVOURITE_CHATS";
        Set<String> before = new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
        Set<String> set = new HashSet<>(before);
        if (value) set.add(Long.toString(dialog)); else set.remove(Long.toString(dialog));
        if (set.equals(before)) return true;
        SharedPreferences.Editor editor = prefs.edit();
        if (set.isEmpty()) editor.remove(key); else editor.putStringSet(key, set);
        if (editor.commit()) return true;
        // A failed Android commit can already have changed its in-memory map.
        SharedPreferences.Editor restore = prefs.edit();
        if (before.isEmpty()) restore.remove(key); else restore.putStringSet(key, before);
        if (!restore.commit()) FileLog.e(new IllegalStateException("Dialog flag persistence unavailable"));
        return false;
    }

    /** A missing authenticated owner excludes counters until ownership is available. */
    public static synchronized Set<String> counterSnapshot(int account) {
        UserConfig user = UserConfig.getInstance(account);
        if (!user.isClientActivated() || user.getClientUserId() <= 0) return null;
        try { return snapshot(account, true); }
        catch (IllegalStateException unavailable) { FileLog.e(unavailable); return null; }
    }

}

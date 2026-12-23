package org.telegram.messenger;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.function.BooleanSupplier;

/** A last explicit HD/SD choice belongs to one authenticated account, never the global gallery cache. */
public final class NiagramPhotoQuality {
    private static final String OWNER = "NIAGRAM_PHOTO_HD_OWNER_V1";
    private static final String VALUE = "NIAGRAM_PHOTO_HD_V1";
    private NiagramPhotoQuality() {}

    public static final class Session {
        private final int account, login;
        private final long owner;
        private final BooleanSupplier context, visible;
        private Session(int account, long owner, int login, BooleanSupplier context, BooleanSupplier visible) {
            this.account=account;this.owner=owner;this.login=login;this.context=context;this.visible=visible;
        }
        private boolean valid() {
            if (!NiagramAccounts.isValidSlot(account) || owner<=0 || context==null || visible==null
                    || SharedConfig.appLocked || UserConfig.selectedAccount!=account) return false;
            UserConfig user=UserConfig.getInstance(account);
            return user.isClientActivated() && user.getClientUserId()==owner && user.loginTime==login
                    && context.getAsBoolean();
        }
        private boolean writable() { return valid() && visible.getAsBoolean(); }
    }
    public static Session capture(int account, BooleanSupplier visible) {
        return capture(account,visible,visible);
    }
    public static Session capture(int account, BooleanSupplier context, BooleanSupplier visible) {
        if (!NiagramAccounts.isValidSlot(account)) return null;
        UserConfig user=UserConfig.getInstance(account);
        return new Session(account,user.getClientUserId(),user.loginTime,context,visible);
    }
    public static boolean highQuality(Session session) {
        if (session==null || !session.valid()) return false;
        SharedPreferences p=NiagramConfig.account(session.account);
        return p.getLong(OWNER,-1)==session.owner && p.getBoolean(VALUE,false);
    }
    private static boolean eligible(Object value) {
        if (!(value instanceof MediaController.PhotoEntry)) return false;
        MediaController.PhotoEntry entry=(MediaController.PhotoEntry)value;
        return !entry.isVideo || entry.isLivePhoto();
    }
    public static void prepare(Session session,Object value) {
        if (session!=null && session.valid() && eligible(value))
            ((MediaController.PhotoEntry)value).highQuality=highQuality(session);
    }
    public static void prepareAll(Session session,Collection<?> values) {
        if (session==null || !session.valid() || values==null) return;
        for (Object value:new ArrayList<>(values)) prepare(session,value);
    }
    public static boolean choose(Session session,boolean hd,Collection<?> selected,Object current) {
        if (session==null || !session.writable()) return false;
        ArrayList<MediaController.PhotoEntry> photos=new ArrayList<>();
        IdentityHashMap<Object,Boolean> seen=new IdentityHashMap<>();
        if (selected!=null) for(Object value:new ArrayList<>(selected)) {
            if (eligible(value) && seen.put(value,Boolean.TRUE)==null) photos.add((MediaController.PhotoEntry)value);
        }
        if (eligible(current) && seen.put(current,Boolean.TRUE)==null) photos.add((MediaController.PhotoEntry)current);
        if (photos.isEmpty() || !session.writable()) return false;
        SharedPreferences p=NiagramConfig.account(session.account);
        boolean hadOwner=p.contains(OWNER),hadValue=p.contains(VALUE),oldValue=p.getBoolean(VALUE,false);
        long oldOwner=p.getLong(OWNER,-1);
        if (!p.edit().putLong(OWNER,session.owner).putBoolean(VALUE,hd).commit()) {
            SharedPreferences.Editor restore=p.edit();
            if(hadOwner)restore.putLong(OWNER,oldOwner);else restore.remove(OWNER);
            if(hadValue)restore.putBoolean(VALUE,oldValue);else restore.remove(VALUE);
            restore.commit();
            return false;
        }
        if (!session.writable()) return false;
        for (MediaController.PhotoEntry photo:photos) photo.highQuality=hd;
        return true;
    }
}

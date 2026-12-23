package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;
import java.util.HashMap;

/** Presentation of Telegram's own contact flags. Does not load/import/probe contacts. */
public final class NiagramMutualContacts {
    public static final int INAPPLICABLE = 0, CONFIRMED = 1, NOT_CONFIRMED = 2, UNKNOWN = 3;
    private final int account;
    private final long owner;
    private final int login;

    public NiagramMutualContacts(int account) {
        this.account = account;
        UserConfig config = UserConfig.getInstance(account);
        owner = config.getClientUserId();
        login = config.loginTime;
    }

    public boolean valid() {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || UserConfig.selectedAccount != account || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter) return false;
        UserConfig config = UserConfig.getInstance(account);
        return owner > 0 && config.isClientActivated() && config.getClientUserId() == owner && config.loginTime == login && !NiagramConfig.accountOff(account);
    }

    public int status(TLRPC.User user) {
        if (!valid()) return UNKNOWN;
        if (user == null) return UNKNOWN;
        // A recycled cell may still hold an older User object after a cache update.
        user = MessagesController.getInstance(account).getUser(user.id);
        if (user == null) return UNKNOWN;
        if (user.id <= 0 || user.id == owner || user.self || user.deleted || user.bot) return INAPPLICABLE;
        ContactsController contacts = ContactsController.getInstance(account);
        if (!contacts.contactsDict.containsKey(user.id)) return INAPPLICABLE;
        // A min object cannot authoritatively update these flags (Telegram User schema).
        if (!contacts.contactsLoaded || user.min) return UNKNOWN;
        if (!user.contact) return INAPPLICABLE;
        return user.mutual_contact ? CONFIRMED : NOT_CONFIRMED;
    }

    public static final class Sections {
        public final HashMap<String, ArrayList<TLRPC.TL_contact>> users = new HashMap<>();
        public final ArrayList<String> keys = new ArrayList<>();
    }

    public Sections sections() {
        Sections result = new Sections();
        if (!valid()) return result;
        ContactsController contacts = ContactsController.getInstance(account);
        // Preserve native alphabet order while rechecking current cached flags. The
        // native mutual sections can lag a user flag update until their next rebuild.
        for (String key : new ArrayList<>(contacts.sortedUsersSectionsArray)) {
            ArrayList<TLRPC.TL_contact> source = contacts.usersSectionsDict.get(key);
            if (source == null) continue;
            ArrayList<TLRPC.TL_contact> matches = new ArrayList<>();
            for (TLRPC.TL_contact contact : new ArrayList<>(source)) {
                if (contact != null && status(MessagesController.getInstance(account).getUser(contact.user_id)) == CONFIRMED) matches.add(contact);
            }
            if (!matches.isEmpty()) { result.keys.add(key); result.users.put(key, matches); }
        }
        // A logout/account change while constructing the snapshot publishes nothing.
        return valid() ? result : new Sections();
    }
}

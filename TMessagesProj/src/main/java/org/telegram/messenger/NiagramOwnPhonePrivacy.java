package org.telegram.messenger;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.tgnet.TLRPC;

/** Local presentation only. Never changes User.phone, contacts, payloads or server privacy. */
public final class NiagramOwnPhonePrivacy {
    public static final String KEY = "NIAGRAM_HIDE_OWN_PHONE_UI";
    private NiagramOwnPhonePrivacy() {}

    public static boolean enabled() { return NiagramConfig.global().getBoolean(KEY, false); }

    public static boolean hidden(TLRPC.User user) {
        return user != null && hiddenUserId(user.id);
    }

    public static boolean hiddenUserId(long userId) {
        if (userId <= 0 || !enabled()) return false;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (config.isClientActivated() && config.getClientUserId() == userId) return true;
        }
        return false;
    }

    public static boolean contactHidden(TLRPC.MessageMedia contact) {
        return contact != null && (hiddenUserId(contact.user_id) || hiddenNumber(contact.phone_number) || containsOwnPhone(contact.vcard));
    }

    private static String digits(CharSequence value) {
        if (value == null) return "";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            int digit = Character.digit(value.charAt(i), 10);
            if (digit >= 0) result.append((char)('0' + digit));
        }
        return result.toString();
    }

    public static boolean hiddenNumber(CharSequence number) {
        if (!enabled()) return false;
        String target = digits(number);
        if (target.length() < 5) return false;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            UserConfig config = UserConfig.getInstance(account);
            if (config.isClientActivated() && target.equals(digits(config.getClientPhone()))) return true;
        }
        return false;
    }

    /** Only for already-rendered contact-card metadata, never arbitrary message text. */
    public static boolean containsOwnPhone(CharSequence contactDetails) {
        if (!enabled() || contactDetails == null) return false;
        // Match a complete phone-like token, not a substring of a longer foreign
        // number, and never join digits across VCard fields or lines.
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < contactDetails.length(); i++) {
            char c = contactDetails.charAt(i);
            int digit = Character.digit(c, 10);
            if (digit >= 0) {
                token.append((char)('0' + digit));
            } else if (c == '+' && token.length() > 0) {
                if (hiddenNumber(token)) return true;
                token.setLength(0);
            } else if (c == ' ' || c == '\t' || c == '-' || c == '(' || c == ')' || c == '.' || c == '/' || Character.getType(c) == Character.SPACE_SEPARATOR) {
                // Ordinary formatting within one phone number.
            } else {
                if (hiddenNumber(token)) return true;
                token.setLength(0);
            }
        }
        return hiddenNumber(token);
    }

    public static String format(TLRPC.User user) {
        return hidden(user) ? LocaleController.getString(R.string.PhoneHidden)
                : PhoneFormat.getInstance().format("+" + (user == null ? "" : user.phone));
    }

    public static String formatNumber(String raw) {
        return hiddenNumber(raw) ? LocaleController.getString(R.string.PhoneHidden) : PhoneFormat.getInstance().format(raw);
    }

    public static void refreshVisibleAccounts() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated()) continue;
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.mainUserInfoChanged);
        }
    }
}

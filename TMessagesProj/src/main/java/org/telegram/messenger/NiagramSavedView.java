package org.telegram.messenger;

import org.telegram.ui.ActionBar.BaseFragment;

/** Explicit Saved view intent, distinct from native empty/loading availability. */
public final class NiagramSavedView {
    private NiagramSavedView() {}
    public static String choiceKey(long owner) { return "niagram_saved_view_chats_owner_" + owner; }
    public static boolean sessionValid(int account, long owner, int login) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || SharedConfig.appLocked
                || UserConfig.selectedAccount != account
                || owner <= 0 || NiagramConfig.accountOff(account)) return false;
        UserConfig user = UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId() == owner && user.loginTime == login;
    }
    public static boolean allowed(BaseFragment host, int account, long owner, int login) {
        return sessionValid(account, owner, login) && host != null && !host.isFinished
                && host.getCurrentAccount() == account && host.getParentActivity() != null;
    }
    public static boolean choose(BaseFragment host, long owner, int login, boolean chats) {
        if (host == null || host.isPaused()) return false;
        int account = host.getCurrentAccount();
        if (!allowed(host, account, owner, login)) return false;
        MessagesController.getInstance(account).setSavedViewAs(chats);
        return true;
    }
}

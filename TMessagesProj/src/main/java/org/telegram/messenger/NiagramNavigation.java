package org.telegram.messenger;

import android.os.Bundle;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.MediaActivity;
import org.telegram.ui.Components.SharedMediaLayout;

/** Saved entry is All messages; its header explicitly opens the native overview. */
public final class NiagramNavigation {
    public static void openSaved(BaseFragment host) { openSaved(host, false); }

    public static void openSaved(BaseFragment host, boolean removeLast) {
        openSaved(host, removeLast, false);
    }

    public static void openSavedOverview(BaseFragment host, boolean removeLast) {
        openSaved(host, removeLast, true);
    }

    private static boolean canOpen(BaseFragment host, int account, long owner, int login) {
        return NiagramSavedView.allowed(host, account, owner, login) && !host.isPaused();
    }

    private static void openSaved(BaseFragment host, boolean removeLast, boolean overview) {
        if (host == null) return;
        final int account = host.getCurrentAccount();
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return;
        final long owner = UserConfig.getInstance(account).getClientUserId();
        final int login = UserConfig.getInstance(account).loginTime;
        if (!canOpen(host, account, owner, login)) return;
        if (NiagramDialogFlags.isHidden(account, owner)) {
            NiagramHiddenChats.open(host, account, session -> {
                if (session.validFor(account) && canOpen(host, account, owner, login)) {
                    showSaved(host, account, owner, login, removeLast, overview);
                }
            });
        } else showSaved(host, account, owner, login, removeLast, overview);
    }

    private static void showSaved(BaseFragment host, int account, long owner, int login,
                                  boolean removeLast, boolean overview) {
        if (!canOpen(host, account, owner, login)) return;
        if (NiagramRestrictedAccess.restricted(account)) {
            if (NiagramRestrictedAccess.canViewDialog(account, owner))
                host.presentFragment(new org.telegram.ui.NiagramRestrictedSavedActivity(account), removeLast);
            return;
        }
        Bundle args = new Bundle();
        BaseFragment screen;
        if (overview && !MessagesController.getInstance(account).getSavedMessagesController()
                .isNiagramUnsupportedConfirmed()) {
            args.putLong("dialog_id", owner);
            args.putInt("start_from", SharedMediaLayout.TAB_SAVED_DIALOGS);
            args.putBoolean("niagram_saved_entry", true);
            args.putLong("niagram_saved_owner", owner);
            args.putInt("niagram_saved_login", login);
            screen = new MediaActivity(args, null);
        } else {
            args.putLong("user_id", owner);
            screen = new ChatActivity(args);
        }
        screen.setCurrentAccount(account);
        host.presentFragment(screen, removeLast);
    }

    private NiagramNavigation() {}
}

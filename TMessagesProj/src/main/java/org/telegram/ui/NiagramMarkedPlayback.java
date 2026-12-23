package org.telegram.ui;

import java.util.function.BooleanSupplier;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;

/** Scope the native player's UID/mid shortcut to this owned local Marked entry. */
public final class NiagramMarkedPlayback {
    private NiagramMarkedPlayback() {}

    private static boolean allowed(int account, long owner, int login, BooleanSupplier owns) {
        if (account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || owner <= 0 || owns == null || !owns.getAsBoolean()) return false;
        UserConfig user = UserConfig.getInstance(account);
        return user.isClientActivated() && UserConfig.selectedAccount == account
                && user.getClientUserId() == owner && user.loginTime == login;
    }

    public static boolean prepare(int account, long owner, int login, MessageObject message, BooleanSupplier owns) {
        if (!allowed(account, owner, login, owns) || message == null || message.messageOwner == null
                || message.currentAccount != account || !message.niagramMarkedSnapshot
                || !(message.isVoice() || message.isMusic() || message.isRoundVideo())) return false;
        MediaController controller = MediaController.getInstance();
        MessageObject playing = controller.getPlayingMessageObject();
        // MediaController's existing shortcut compares UID/mid and event-zero
        // status only. A colliding source/foreign entry must take native cleanup
        // before the real explicit play call, otherwise that shortcut returns the
        // old player without binding this snapshot. Unrelated players are left to
        // the native explicit-play transition, and same-snapshot resumes continue.
        boolean aliases = playing != null && playing.messageOwner != null
                && playing.getDialogId() == message.getDialogId() && playing.getId() == message.getId()
                && ((playing.eventId == 0) == (message.eventId == 0));
        if (aliases && (playing.currentAccount != account || !playing.niagramMarkedSnapshot || playing.eventId != message.eventId)) {
            controller.cleanupPlayer(false, false);
        }
        // Native cleanup can affect synchronous observers, so recheck the owner/login
        // before allowing the caller to start or resume its requested media.
        return allowed(account, owner, login, owns);
    }
}

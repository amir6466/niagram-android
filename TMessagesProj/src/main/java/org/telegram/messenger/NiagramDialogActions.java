package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;
import java.util.List;

/** BGram's original Saved/creator-chat protection, independent of favourites. */
public final class NiagramDialogActions {
    private NiagramDialogActions() {}
    public static boolean allowed(int account, List<Long> ids, boolean clear) {
        if (!NiagramConfig.account(account).getBoolean(clear ? "BIFTOR_HIDE_CHAT_CLEAR_BUTTON" : "BIFTOR_HIDE_CHAT_DELETE_BUTTON", true)) return true;
        UserConfig user = UserConfig.getInstance(account);
        if (!user.isClientActivated() || ids == null || ids.isEmpty()) return false;
        long self = user.getClientUserId();
        for (Long id : ids) {
            if (id == null || id == 0 || id == self) return false;
            if (DialogObject.isChatDialog(id)) {
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-id);
                if (chat != null && chat.creator) return false;
            }
        }
        return true;
    }
}

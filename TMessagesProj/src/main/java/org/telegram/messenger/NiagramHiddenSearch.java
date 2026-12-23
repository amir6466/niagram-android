package org.telegram.messenger;

import java.util.ArrayList;
import org.telegram.tgnet.TLRPC;

/** Original BGram opt-in hidden search preference, without deleting controller/cache data. */
public final class NiagramHiddenSearch {
    private NiagramHiddenSearch() {}

    public static boolean suppressed(int account, long dialogId) {
        if (dialogId == 0 || !NiagramConfig.global().getBoolean("BIFTOR_REMOVE_HIDDEN_CHATS_FROM_SEARCH", false)) return false;
        try { return NiagramDialogFlags.isHidden(account, dialogId); }
        catch (IllegalStateException unavailable) { FileLog.e(unavailable); return true; }
    }

    public static boolean suppressed(int account, Object peer) {
        long id = peer instanceof TLRPC.User ? ((TLRPC.User) peer).id
                : peer instanceof TLRPC.Chat ? -((TLRPC.Chat) peer).id
                : peer instanceof TLRPC.EncryptedChat ? DialogObject.makeEncryptedDialogId(((TLRPC.EncryptedChat) peer).id) : 0;
        return suppressed(account, id);
    }

    public static ArrayList<TLRPC.TL_topPeer> hints(int account) {
        ArrayList<TLRPC.TL_topPeer> result = new ArrayList<>();
        for (TLRPC.TL_topPeer hint : MediaDataController.getInstance(account).hints) {
            if (hint != null && hint.peer != null && !suppressed(account, DialogObject.getPeerDialogId(hint.peer))) result.add(hint);
        }
        return result;
    }
}

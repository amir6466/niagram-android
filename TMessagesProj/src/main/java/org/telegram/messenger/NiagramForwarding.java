package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;
import java.util.HashMap;

/** BGram's attributed/copy, caption and media-group choices; never edits the source messages. */
public final class NiagramForwarding {
    private NiagramForwarding() { }

    public static boolean canRegroup(int account, ArrayList<MessageObject> messages) {
        if (!NiagramAccounts.isValidSlot(account)) return false;
        if (messages == null || messages.size() < 2 || messages.size() > 1000) return false;
        for (MessageObject m : messages) {
            if (m == null || m.currentAccount != account || m.messageOwner == null || !m.isSent()
                    || m.getId() <= 0 || m.deleted || m.niagramMarkedSnapshot || m.isEphemeral()
                    || !m.canForwardMessage() || m.messageOwner.noforwards
                    || MessagesController.getInstance(account).isPeerNoForwards(m.getDialogId())
                    || m.messageOwner.media == null || m.messageOwner.media.ttl_seconds != 0
                    || m.isGif() || m.isAnyKindOfSticker() || m.isVoice() || m.isRoundVideo()
                    || m.isLivePhoto()) return false;
            if (!(m.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto)
                    && !(m.messageOwner.media instanceof TLRPC.TL_messageMediaDocument)) return false;
            if (!(m.messageOwner.media.photo instanceof TLRPC.TL_photo)
                    && !(m.messageOwner.media.document instanceof TLRPC.TL_document)) return false;
        }
        return true;
    }

    private static boolean destinationAllows(int account, long peer, ArrayList<MessageObject> messages) {
        if (DialogObject.isEncryptedDialog(peer) || peer == 0) return false;
        MessagesController mc = MessagesController.getInstance(account);
        if (peer > 0) return mc.getUser(peer) != null;
        TLRPC.Chat chat = mc.getChat(-peer);
        if (chat == null || !ChatObject.canWriteToChat(chat)) return false;
        for (MessageObject m : messages) {
            if (m.isVideo()) { if (!ChatObject.canSendVideo(chat)) return false; }
            else if (m.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto) {
                if (!ChatObject.canSendPhoto(chat)) return false;
            } else if (m.isMusic()) { if (!ChatObject.canSendMusic(chat)) return false; }
            else if (!ChatObject.canSendDocument(chat)) return false;
        }
        return true;
    }

    public static ArrayList<SendMessagesHelper.SendMessageParams> mediaPlan(int account, long peer,
            ArrayList<MessageObject> messages, boolean album, boolean captions, boolean notify,
            MessageObject top, long price, long monoForum) {
        if (!NiagramAccounts.isValidSlot(account)) return null;
        UserConfig config = UserConfig.getInstance(account);
        if (!config.isClientActivated() || NiagramConfig.accountOff(account) || SharedConfig.appLocked
                || !canRegroup(account, messages) || !destinationAllows(account, peer, messages)) return null;
        ArrayList<SendMessagesHelper.SendMessageParams> result = new ArrayList<>();
        long group = 0;
        int groupStart = 0;
        int groupEnd = 0;
        for (int i = 0; i < messages.size(); i++) {
            MessageObject m = messages.get(i);
            // Telegram albums have at most ten items and distinct photo/video, file and music groups.
            int kind = groupKind(m);
            if (i == 0 || i - groupStart == 10 || kind != groupKind(messages.get(i - 1))) {
                groupStart = i;
                groupEnd = i + 1;
                while (groupEnd < messages.size() && groupEnd - i < 10 && groupKind(messages.get(groupEnd)) == kind) groupEnd++;
                do { group = Utilities.random.nextLong(); } while (group == 0);
            }
            HashMap<String, String> params = null;
            if (album && groupEnd - groupStart > 1) {
                params = new HashMap<>();
                params.put("groupId", Long.toString(group));
                if (i + 1 == groupEnd) params.put("final", "1");
            }
            String caption = captions && m.messageOwner.message != null ? m.messageOwner.message : "";
            ArrayList<TLRPC.MessageEntity> entities = captions && m.messageOwner.entities != null
                    ? new ArrayList<>(m.messageOwner.entities) : new ArrayList<>();
            SendMessagesHelper.SendMessageParams p;
            if (m.messageOwner.media.photo instanceof TLRPC.TL_photo) {
                p = SendMessagesHelper.SendMessageParams.of((TLRPC.TL_photo)m.messageOwner.media.photo,
                        null, peer, null, top, caption, entities, null, params, notify, 0, 0, 0, m, false);
            } else {
                p = SendMessagesHelper.SendMessageParams.of((TLRPC.TL_document)m.messageOwner.media.document,
                        null, m.messageOwner.attachPath, peer, null, top, caption, entities,
                        null, params, notify, 0, 0, 0, m, null, false);
            }
            p.hasMediaSpoilers = m.messageOwner.media.spoiler;
            p.invert_media = m.messageOwner.invert_media;
            p.payStars = price;
            p.monoForumPeer = monoForum;
            result.add(p);
        }
        return result;
    }

    private static int groupKind(MessageObject m) {
        return m.messageOwner.media.photo instanceof TLRPC.TL_photo || m.isVideo() ? 0 : m.isMusic() ? 1 : 2;
    }
}

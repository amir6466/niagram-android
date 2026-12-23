package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.SQLite.SQLiteCursor;
import java.util.ArrayList;

/** Original local Marked peer hydration, serialized on this account's real storage queue. */
public final class NiagramMarkedPeerLoader {
    private NiagramMarkedPeerLoader() {}
    public interface Callback { void done(ArrayList<MessageObject> messages, Throwable error); }

    private static boolean owns(int account, long owner, int login) {
        UserConfig user = UserConfig.getInstance(account);
        return owner > 0 && user.isClientActivated() && user.getClientUserId() == owner
                && user.loginTime == login && UserConfig.selectedAccount == account
                && !SharedConfig.appLocked && !NiagramConfig.accountOff(account);
    }

    private static boolean replyPeerMatches(TLRPC.Message source, TLRPC.Message reply, long owner) {
        long expected = MessageObject.getReplyToDialogId(source);
        if (!DialogObject.isEncryptedDialog(expected)) return MessageObject.getDialogId(reply) == expected;
        // Secret replies have user peers on wire, while their storage UID is an encrypted-dialog ID.
        // Derive the other participant from this already-owned snapshot, never a foreign cache row.
        if (expected != source.dialog_id || source.reply_to.reply_to_peer_id != null) return false;
        long author = source.from_id == null ? 0 : source.from_id.user_id;
        long peer = source.peer_id == null ? 0 : source.peer_id.user_id;
        long other = author > 0 && author != owner ? author : peer != owner ? peer : 0;
        if (other <= 0 || reply.peer_id == null || reply.peer_id.user_id != owner && reply.peer_id.user_id != other) return false;
        long replyAuthor = reply.from_id == null ? 0 : reply.from_id.user_id;
        return replyAuthor == owner || replyAuthor == other;
    }

    private static TLRPC.Message cachedReply(MessagesStorage storage, TLRPC.Message source, long owner) throws Exception {
        if (source.reply_to == null || source.reply_to.reply_to_msg_id == 0) return null;
        final int expected = source.reply_to.reply_to_msg_id;
        SQLiteCursor cursor = storage.getDatabase().queryFinalized(
                "SELECT replydata, reply_to_message_id FROM messages_v2 WHERE uid = " + source.dialog_id + " AND mid = " + source.id);
        try {
            if (!cursor.next()) return null;
            int cachedTarget = cursor.intValue(1);
            if (cachedTarget != 0 && cachedTarget != expected) return null;
            NativeByteBuffer data = cursor.byteBufferValue(0);
            if (data == null) return null;
            try {
                TLRPC.Message reply = TLRPC.Message.TLdeserialize(data, data.readInt32(true), true);
                if (reply == null || reply.id != expected || !replyPeerMatches(source, reply, owner)) return null;
                if (data.remaining() > 0) reply.readAttachPath(data, owner);
                // Decoded local copy only. Do not alter primary protected media or expiry fields.
                reply.dialog_id = MessageObject.getReplyToDialogId(source);
                return reply;
            } catch (Throwable malformed) {
                FileLog.e(malformed);
                return null; // Missing/corrupt optional cache must not hide the primary snapshot.
            } finally { data.reuse(); }
        } finally { cursor.dispose(); }
    }

    public static void load(int account, long owner, int login, ArrayList<MessageObject> input, Callback callback) {
        NiagramAccounts.requireSlot(account);
        if (!owns(account, owner, login)) return;
        final ArrayList<MessageObject> snapshots = new ArrayList<>(input);
        for (MessageObject message : snapshots) {
            if (message == null || message.messageOwner == null || message.currentAccount != account || !message.niagramMarkedSnapshot) {
                callback.done(new ArrayList<>(), new IllegalArgumentException("Foreign Marked peer snapshot"));
                return;
            }
        }
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            if (!owns(account, owner, login)) return;
            final ArrayList<TLRPC.User> users = new ArrayList<>();
            final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
            final java.util.IdentityHashMap<MessageObject, TLRPC.Message> replies = new java.util.IdentityHashMap<>();
            Throwable failure = null;
            try {
                ArrayList<Long> userIds = new ArrayList<>();
                ArrayList<Long> chatIds = new ArrayList<>();
                for (MessageObject message : snapshots) {
                    if (!owns(account, owner, login)) return;
                    MessagesStorage.addUsersAndChatsFromMessage(message.messageOwner, userIds, chatIds, null);
                    TLRPC.Message reply = cachedReply(storage, message.messageOwner, owner);
                    if (reply != null) {
                        replies.put(message, reply);
                        MessagesStorage.addUsersAndChatsFromMessage(reply, userIds, chatIds, null);
                    }
                }
                // Native user loading can consume its input list. Each bounded
                // chunk is a copy, and no chat IDs are narrowed to int.
                for (int start = 0; start < userIds.size(); start += 200) {
                    if (!owns(account, owner, login)) return;
                    storage.getUsersInternal(new ArrayList<>(userIds.subList(start, Math.min(start + 200, userIds.size()))), users);
                }
                for (int start = 0; start < chatIds.size(); start += 200) {
                    if (!owns(account, owner, login)) return;
                    StringBuilder ids = new StringBuilder();
                    for (int i = start; i < Math.min(start + 200, chatIds.size()); i++) {
                        if (ids.length() > 0) ids.append(',');
                        ids.append(chatIds.get(i));
                    }
                    storage.getChatsInternal(ids.toString(), chats);
                }
            } catch (Throwable error) { failure = error; FileLog.e(error); }
            final Throwable error = failure;
            AndroidUtilities.runOnUIThread(() -> {
                if (!owns(account, owner, login)) return;
                ArrayList<MessageObject> loaded = new ArrayList<>();
                if (error == null) {
                    MessagesController controller = MessagesController.getInstance(account);
                    controller.putUsers(users, true);
                    controller.putChats(chats, true);
                    // Resolve sender/service text and avatars after native cache
                    // publication, matching the original Marked entry path.
                    for (MessageObject snapshot : snapshots) {
                        // Presentation-only nonserialized reply field, committed after the final owner guard.
                        snapshot.messageOwner.replyMessage = replies.get(snapshot);
                        MessageObject message = new MessageObject(account, snapshot.messageOwner, true, true);
                        message.niagramMarkedSnapshot = true;
                        message.niagramMarkedAdded = snapshot.niagramMarkedAdded;
                        loaded.add(message);
                    }
                }
                callback.done(loaded, error);
            });
        });
    }
}

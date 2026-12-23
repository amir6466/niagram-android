package org.telegram.messenger;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.Collection;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Holds the date and ID of the last confirmed outgoing message in one visible conversation. */
public final class NiagramOwnMessageAge {
    private final int account;
    private final int loginTime;
    private final long userId;
    private final long dialogId;
    private final int topicId;
    private final BooleanSupplier owner;
    private final IntConsumer onDateChanged;
    private final ConnectionsManager connections;
    private final HashSet<Integer> deletedMessageIds = new HashSet<>();
    private int requestId;
    private int generation;
    private int messageId;
    private int date;
    private boolean closed;

    public NiagramOwnMessageAge(int account, long dialogId, int topicId, BooleanSupplier owner, IntConsumer onDateChanged) {
        this.account = NiagramAccounts.requireSlot(account);
        this.dialogId = dialogId;
        this.topicId = topicId;
        this.owner = owner;
        this.onDateChanged = onDateChanged;
        UserConfig user = UserConfig.getInstance(account);
        userId = user.getClientUserId();
        loginTime = user.loginTime;
        connections = ConnectionsManager.getInstance(account);
    }

    private boolean owns() {
        UserConfig user = UserConfig.getInstance(account);
        return !closed && userId > 0 && user.isClientActivated() && user.getClientUserId() == userId
                && user.loginTime == loginTime && UserConfig.selectedAccount == account && !SharedConfig.appLocked
                && !NiagramConfig.accountOff(account) && owner.getAsBoolean();
    }

    public void refresh() {
        if (!owns() || requestId != 0) {
            return;
        }
        TLRPC.InputPeer peer = MessagesController.getInstance(account).getInputPeer(dialogId);
        if (peer == null || peer instanceof TLRPC.TL_inputPeerEmpty) {
            return;
        }
        TLRPC.TL_messages_search request = new TLRPC.TL_messages_search();
        request.peer = peer;
        request.q = "";
        request.from_id = new TLRPC.TL_inputPeerSelf();
        request.saved_reaction = null;
        request.filter = new TLRPC.TL_inputMessagesFilterEmpty();
        request.limit = 8;
        if (topicId != 0) {
            request.flags |= 2;
            request.top_msg_id = topicId;
        }
        final int current = ++generation;
        requestId = connections.sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (generation != current) {
                return;
            }
            requestId = 0;
            if (!owns() || error != null || !(response instanceof TLRPC.messages_Messages)) {
                return;
            }
            for (TLRPC.Message message : ((TLRPC.messages_Messages) response).messages) {
                accept(message);
            }
        }));
    }

    /** Can also be fed an acknowledged send or a matching new-message update. */
    public void accept(TLRPC.Message message) {
        if (!owns() || !matches(message) || deletedMessageIds.contains(message.id)
                || message.date < date || (message.date == date && message.id <= messageId)) {
            return;
        }
        messageId = message.id;
        date = message.date;
        onDateChanged.accept(date);
    }

    private boolean matches(TLRPC.Message message) {
        if (!(message instanceof TLRPC.TL_message) || !message.out || message.id <= 0
                || message.send_state != MessageObject.MESSAGE_SEND_STATE_SENT || message.date <= 0
                || message.date > (long) connections.getCurrentTime() + 60 || MessageObject.getDialogId(message) != dialogId) {
            return false;
        }
        if (message.from_id == null ? !DialogObject.isUserDialog(dialogId) : message.from_id.user_id != userId) {
            return false;
        }
        return topicId == 0 || MessageObject.getTopicId(account, message, true) == topicId;
    }

    public void onDeleted(Collection<Integer> ids) {
        if (!owns()) {
            return;
        }
        deletedMessageIds.addAll(ids);
        boolean selectedDeleted = messageId != 0 && ids.contains(messageId);
        if (!selectedDeleted && requestId == 0) {
            return;
        }
        cancelRequest();
        if (selectedDeleted) {
            messageId = 0;
            date = 0;
            onDateChanged.accept(0);
        }
        refresh();
    }

    public void close() {
        closed = true;
        cancelRequest();
    }

    private void cancelRequest() {
        ++generation;
        if (requestId != 0) {
            connections.cancelRequest(requestId, true);
            requestId = 0;
        }
    }

    public static String format(int seconds) {
        if (seconds < 60) {
            return LocaleController.formatPluralString("Seconds", seconds);
        }
        if (seconds < 3600) {
            return LocaleController.formatPluralString("Minutes", seconds / 60);
        }
        if (seconds < 86400) {
            return LocaleController.formatPluralString("Hours", seconds / 3600);
        }
        return LocaleController.formatPluralString("Days", seconds / 86400);
    }

    public static long nextChangeDelay(int seconds) {
        int interval = seconds < 60 ? 1 : seconds < 3600 ? 60 : seconds < 86400 ? 3600 : 86400;
        return (interval - seconds % interval) * 1000L;
    }
}

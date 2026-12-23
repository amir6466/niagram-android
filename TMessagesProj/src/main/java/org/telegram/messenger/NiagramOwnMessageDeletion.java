package org.telegram.messenger;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.util.SparseArray;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import static org.telegram.messenger.NiagramOwnOutgoingDeletePlan.Audience;
import static org.telegram.messenger.NiagramOwnOutgoingDeletePlan.PeerKind;
import static org.telegram.messenger.NiagramOwnOutgoingDeletePlan.Scope;
import static org.telegram.messenger.NiagramOwnOutgoingDeletePlan.Snapshot;

/** Reviews and deletes only the signed-in owner's verified outgoing message IDs in one ordinary chat. */
public final class NiagramOwnMessageDeletion {
    private static final int BATCH_SIZE = 100;
    private static final int HISTORY_MAX_SCANNED = 5000;
    private static final long SEARCH_TIMEOUT_MS = 25_000L;
    private static final int REQUEST_FLAGS = ConnectionsManager.RequestFlagFailOnServerErrors
            | ConnectionsManager.RequestFlagDoNotWaitFloodWait;
    private static final WeakHashMap<ChatActivity, Object> ACTIVE_FLOWS = new WeakHashMap<>();

    private final ChatActivity host;
    private final Scope scope;
    private final Theme.ResourcesProvider colors;
    private final MessagesController controller;
    private final ConnectionsManager connection;
    private final Object flowToken = new Object();

    private AlertDialog progress;
    private NiagramOwnOutgoingDeletePlan scan;
    private Snapshot reviewed;
    private List<Integer> chosenIds;
    private Audience chosenAudience;
    private boolean usingHistoryFallback;
    private int historyScanned;
    private int searchToken;
    private int searchGeneration;
    private Runnable searchTimeout;
    private int acknowledged;
    private boolean stopAfterBatch;

    private NiagramOwnMessageDeletion(ChatActivity host, Scope scope, Theme.ResourcesProvider colors) {
        this.host = host;
        this.scope = scope;
        this.colors = colors;
        controller = MessagesController.getInstance(scope.account);
        connection = ConnectionsManager.getInstance(scope.account);
    }

    public static void addReviewRow(BaseFragment fragment, LinearLayout options, MessageObject selected,
                                    SparseArray<MessageObject>[] selection, MessageObject.GroupedMessages album,
                                    TLRPC.EncryptedChat encrypted, long mergeDialogId, int topicId, int mode,
                                    boolean[] deleteForEveryone, Theme.ResourcesProvider colors) {
        if (!(fragment instanceof ChatActivity) || album != null || encrypted != null || mergeDialogId != 0
                || topicId != 0 || mode != ChatActivity.MODE_DEFAULT) return;
        if (selected == null && selection != null && selection.length == 2 && selection[0] != null
                && selection[1] != null && selection[0].size() == 1 && selection[1].size() == 0) {
            selected = selection[0].valueAt(0);
        }
        if (selected == null || selected.deleted || selected.currentAccount != fragment.getCurrentAccount()) return;
        ChatActivity host = (ChatActivity) fragment;
        int account = host.getCurrentAccount();
        long dialog = host.getDialogId();
        UserConfig user = UserConfig.getInstance(account);
        long owner = user.getClientUserId();
        int login = user.loginTime;
        if (owner <= 0 || login <= 0 || !user.isClientActivated()) return;
        PeerKind kind = allowedPeer(MessagesController.getInstance(account), owner, dialog);
        if (kind == null || !ownedRow(selected.messageOwner, kind, dialog, owner)) return;
        Audience defaultAudience = kind == PeerKind.SUPERGROUP ? Audience.EVERYONE : Audience.THIS_ACCOUNT;
        NiagramOwnMessageDeletion preview = new NiagramOwnMessageDeletion(host,
                new Scope(account, owner, login, kind, dialog, defaultAudience), colors);
        if (!preview.eligibleFor(selected.messageOwner, defaultAudience)) return;
        MessageObject anchor = selected;
        TextSettingsCell review = new TextSettingsCell(options.getContext(), colors);
        review.setText(LocaleController.getString(R.string.NiagramOwnDeleteReview), false);
        review.setBackground(Theme.getSelectorDrawable(false));
        options.addView(review, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        review.setOnClickListener(v -> {
            Audience initial = kind == PeerKind.SUPERGROUP || deleteForEveryone[0] ? Audience.EVERYONE : Audience.THIS_ACCOUNT;
            NiagramOwnMessageDeletion flow = new NiagramOwnMessageDeletion(host,
                    new Scope(account, owner, login, kind, dialog, initial), colors);
            if (!flow.currentChat() || anchor.deleted || !flow.eligibleFor(anchor.messageOwner, Audience.THIS_ACCOUNT)) return;
            Dialog current = host.getVisibleDialog();
            if (current == null || !current.isShowing()) return;
            ACTIVE_FLOWS.put(host, flow.flowToken);
            current.dismiss();
            AndroidUtilities.runOnUIThread(flow::beginScan, 60);
        });
    }

    private static PeerKind allowedPeer(MessagesController controller, long owner, long dialog) {
        if (dialog == 0 || dialog == owner || DialogObject.isEncryptedDialog(dialog)) return null;
        if (dialog > 0) {
            TLRPC.User user = controller.getUser(dialog);
            return user != null && !user.min && !user.bot && !UserObject.isService(dialog)
                    && !UserObject.isDeleted(user) && !UserObject.isReplyUser(user) && !UserObject.isAnonymous(user)
                    ? PeerKind.PRIVATE : null;
        }
        TLRPC.Chat chat = controller.getChat(-dialog);
        if (chat == null || chat.min || chat.migrated_to != null || ChatObject.isNotInChat(chat)
                || ChatObject.isForum(chat) || ChatObject.isMonoForum(chat)) return null;
        if (!ChatObject.isChannel(chat)) return PeerKind.BASIC_GROUP;
        return chat.megagroup && !chat.broadcast ? PeerKind.SUPERGROUP : null;
    }

    private static PeerKind kind(TLRPC.Peer peer) {
        if (peer instanceof TLRPC.TL_peerUser) return PeerKind.PRIVATE;
        if (peer instanceof TLRPC.TL_peerChat) return PeerKind.BASIC_GROUP;
        if (peer instanceof TLRPC.TL_peerChannel) return PeerKind.SUPERGROUP;
        return null;
    }

    private static boolean ownedRow(TLRPC.Message message, PeerKind kind, long dialog, long owner) {
        if (message == null || message.id <= 0 || !message.out || kind(message.peer_id) != kind
                || DialogObject.getPeerDialogId(message.peer_id) != dialog) return false;
        if (message.from_id != null) {
            return message.from_id instanceof TLRPC.TL_peerUser && message.from_id.user_id == owner;
        }
        return kind == PeerKind.PRIVATE && dialog > 0 && dialog != owner && message instanceof TLRPC.TL_message
                && !message.post && message.saved_peer_id == null && message.guestchat_via_from == null
                && message.via_business_bot_id == 0;
    }

    private boolean matchesInputPeer(TLRPC.InputPeer peer) {
        if (DialogObject.getPeerDialogId(peer) != scope.dialogId) return false;
        switch (scope.peerKind) {
            case PRIVATE: return peer instanceof TLRPC.TL_inputPeerUser;
            case BASIC_GROUP: return peer instanceof TLRPC.TL_inputPeerChat;
            case SUPERGROUP: return peer instanceof TLRPC.TL_inputPeerChannel;
            default: return false;
        }
    }

    private boolean eligibleFor(TLRPC.Message message, Audience audience) {
        if (!(message instanceof TLRPC.TL_message) || message.post || message.isThreadMessage
                || message.send_state != MessageObject.MESSAGE_SEND_STATE_SENT || message.quick_reply_shortcut_id != 0
                || message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)
                || MessageObject.isEphemeral(message) || message.ttl != 0 || message.ttl_period != 0
                || message.destroyTime != 0 || message.expire_date != 0 || message.video_processing_pending
                || message.saved_peer_id != null || message.guestchat_via_from != null || message.via_business_bot_id != 0
                || message.suggested_post != null || message.paid_message_stars != 0 || message.paid_suggested_post_stars
                || message.paid_suggested_post_ton) return false;
        TLRPC.MessageMedia media = message.media;
        if (media != null && (media.ttl_seconds != 0 || media instanceof TLRPC.TL_messageMediaStory
                || media instanceof TLRPC.TL_messageMediaStory_layer162 || media instanceof TLRPC.TL_messageMediaGiveaway
                || media instanceof TLRPC.TL_messageMediaGiveawayResults || media instanceof TLRPC.TL_messageMediaPaidMedia
                || media instanceof TLRPC.TL_messageMediaInvoice || media instanceof TLRPC.TL_messageMediaDice
                || media instanceof TLRPC.TL_messageMediaUnsupported)) return false;
        TLRPC.Chat chat = scope.dialogId < 0 ? controller.getChat(-scope.dialogId) : null;
        if (!MessageObject.canDeleteMessage(scope.account, false, message, chat)) return false;
        if (audience == Audience.EVERYONE && scope.peerKind != PeerKind.SUPERGROUP) {
            int limit = scope.peerKind == PeerKind.PRIVATE ? controller.revokeTimePmLimit : controller.revokeTimeLimit;
            long age = (long) connection.getCurrentTime() - message.date;
            if (message.date <= 0 || age < 0 || age > limit) return false;
        }
        return true;
    }

    private boolean ownsLogin() {
        UserConfig current = UserConfig.getInstance(scope.account);
        return current.isClientActivated() && current.getClientUserId() == scope.ownerId && current.loginTime == scope.loginTime;
    }

    private boolean currentChat() {
        Activity activity = host.getParentActivity();
        return ownsLogin() && UserConfig.selectedAccount == scope.account && !SharedConfig.appLocked
                && !ApplicationLoader.mainInterfacePaused && !host.isFinished && !host.isPaused()
                && activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && host.getParentLayout() != null && host.getParentLayout().getLastFragment() == host
                && host.getCurrentAccount() == scope.account && host.getDialogId() == scope.dialogId
                && host.getTopicId() == 0 && host.getChatMode() == ChatActivity.MODE_DEFAULT
                && allowedPeer(controller, scope.ownerId, scope.dialogId) == scope.peerKind;
    }

    private boolean active() {
        return ACTIVE_FLOWS.get(host) == flowToken && currentChat();
    }

    private void beginScan() {
        if (!active() || !openProgress(false)) return;
        usingHistoryFallback = false;
        historyScanned = 0;
        scan = new NiagramOwnOutgoingDeletePlan(scope);
        fetchNextPage(++searchGeneration);
    }

    private void fetchNextPage(int generation) {
        if (!active() || scan == null) {
            cancelSearch();
            closeProgress();
            return;
        }
        TLRPC.InputPeer peer = controller.getInputPeer(scope.dialogId);
        if (!matchesInputPeer(peer)) {
            scanFailed(R.string.NiagramOwnDeleteUnverified);
            return;
        }
        TLObject request;
        if (usingHistoryFallback) {
            TLRPC.TL_messages_getHistory history = new TLRPC.TL_messages_getHistory();
            history.peer = peer;
            history.offset_id = scan.nextOffset();
            history.limit = NiagramOwnOutgoingDeletePlan.PAGE_SIZE;
            request = history;
        } else {
            TLRPC.TL_messages_search search = new TLRPC.TL_messages_search();
            search.peer = peer;
            search.from_id = new TLRPC.TL_inputPeerSelf();
            search.saved_reaction = null;
            search.q = "";
            search.filter = new TLRPC.TL_inputMessagesFilterEmpty();
            search.offset_id = scan.nextOffset();
            search.limit = NiagramOwnOutgoingDeletePlan.PAGE_SIZE;
            request = search;
        }
        final int offsetUsed = scan.nextOffset();
        searchToken = connection.sendRequest(request, (result, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (generation != searchGeneration) return;
            clearSearchTimeout();
            searchToken = 0;
            if (!active() || scan == null) {
                cancelSearch();
                closeProgress();
                return;
            }
            if (error != null) {
                if (!usingHistoryFallback && scope.peerKind != PeerKind.SUPERGROUP && offsetUsed == 0) {
                    usingHistoryFallback = true;
                    historyScanned = 0;
                    fetchNextPage(generation);
                    return;
                }
                scanFailedWithDetail(formatRpcError(error));
                return;
            }
            if (!(result instanceof TLRPC.messages_Messages)) {
                scanFailed(R.string.NiagramOwnDeleteUnverified);
                return;
            }
            handlePage(offsetUsed, (TLRPC.messages_Messages) result, generation);
        }), REQUEST_FLAGS);
        if (searchToken == 0) {
            scanFailed(R.string.NiagramOwnDeleteUnverified);
            return;
        }
        connection.bindRequestToGuid(searchToken, host.getClassGuid());
        scheduleSearchTimeout(generation);
    }

    private void clearSearchTimeout() {
        if (searchTimeout != null) {
            AndroidUtilities.cancelRunOnUIThread(searchTimeout);
            searchTimeout = null;
        }
    }

    private void scheduleSearchTimeout(int generation) {
        clearSearchTimeout();
        searchTimeout = () -> {
            searchTimeout = null;
            if (generation != searchGeneration) return;
            if (!usingHistoryFallback && scan != null && scan.rowsSeen() == 0 && scope.peerKind != PeerKind.SUPERGROUP) {
                if (searchToken != 0) connection.cancelRequest(searchToken, true);
                searchToken = 0;
                usingHistoryFallback = true;
                historyScanned = 0;
                fetchNextPage(generation);
                return;
            }
            scanFailed(R.string.NiagramOwnDeleteTimeout);
        };
        AndroidUtilities.runOnUIThread(searchTimeout, SEARCH_TIMEOUT_MS);
    }

    private static String formatRpcError(TLRPC.TL_error error) {
        String base = LocaleController.getString(R.string.NiagramOwnDeleteUnverified);
        if (error == null || error.text == null || error.text.isEmpty()) return base;
        String safe = error.text.replace('\n', ' ').replace('\r', ' ');
        return base + "\n(" + safe + ")";
    }

    private void scanFailedWithDetail(CharSequence message) {
        cancelSearch();
        closeProgress();
        showNotice(message);
    }

    private void handlePage(int offset, TLRPC.messages_Messages result, int generation) {
        if (result.messages == null) {
            scanFailed(R.string.NiagramOwnDeleteUnverified);
            return;
        }
        if (result.search_flood != null && result.search_flood.wait_till > 0 && result.messages.isEmpty()) {
            int waitSec = Math.max(1, result.search_flood.wait_till - connection.getCurrentTime());
            String msg = LocaleController.formatString(R.string.NiagramOwnDeleteFloodWait, waitSec);
            scanFailedWithDetail(msg);
            return;
        }
        if (!usingHistoryFallback && offset == 0 && result.messages.isEmpty() && scope.peerKind != PeerKind.SUPERGROUP) {
            usingHistoryFallback = true;
            historyScanned = 0;
            fetchNextPage(generation);
            return;
        }

        List<NiagramOwnOutgoingDeletePlan.Row> rows = new ArrayList<>(result.messages.size());
        int pageMinId = Integer.MAX_VALUE;
        for (TLRPC.Message message : result.messages) {
            if (message == null || message.id <= 0) continue;
            if (message.id < pageMinId) pageMinId = message.id;
            if (!ownedRow(message, scope.peerKind, scope.dialogId, scope.ownerId)) {
                continue;
            }
            boolean forMe = scope.peerKind != PeerKind.SUPERGROUP && eligibleFor(message, Audience.THIS_ACCOUNT);
            boolean forAll = eligibleFor(message, Audience.EVERYONE);
            rows.add(new NiagramOwnOutgoingDeletePlan.Row(message.id, scope.peerKind, scope.dialogId,
                    scope.ownerId, true, forMe, forAll));
        }
        if (usingHistoryFallback) {
            historyScanned += result.messages.size();
        }
        boolean morePossible = !result.messages.isEmpty()
                && (!usingHistoryFallback || historyScanned < HISTORY_MAX_SCANNED)
                && result.search_flood == null;
        int minIdPassed = pageMinId == Integer.MAX_VALUE ? 0 : pageMinId;
        switch (scan.accept(offset, result.inexact || result.search_flood != null, rows, minIdPassed, morePossible)) {
            case SCANNING:
                if (progress != null) {
                    int seen = usingHistoryFallback ? historyScanned : scan.rowsSeen();
                    progress.setMessage(LocaleController.formatString(
                            R.string.NiagramOwnDeleteScanning, seen, scan.eligibleCount()));
                }
                fetchNextPage(generation);
                break;
            case COMPLETE:
            case EMPTY:
                Snapshot snapshot = scan.snapshot();
                scan = null;
                closeProgress();
                if (snapshot == null || snapshot.isEmpty()) {
                    showNotice(LocaleController.getString(R.string.NiagramOwnDeleteEmpty));
                } else {
                    reviewed = snapshot;
                    showConfirmation();
                }
                break;
            case ABORTED:
                scanFailed(R.string.NiagramOwnDeleteUnverified);
                break;
        }
    }

    private void showConfirmation() {
        if (!active() || reviewed == null) return;
        String title = scope.dialogId > 0 ? UserObject.getUserName(controller.getUser(scope.dialogId))
                : controller.getChat(-scope.dialogId).title;
        title = title.replace('\n', ' ').replace('\r', ' ');

        if (scope.peerKind == PeerKind.SUPERGROUP) {
            String message = LocaleController.formatString(R.string.NiagramOwnDeleteCount,
                    reviewed.idsForEveryone.size(), title, LocaleController.getString(R.string.NiagramOwnDeleteEveryone));
            if (reviewed.skipped > 0) {
                message += "\n\n" + LocaleController.formatString(R.string.NiagramOwnDeleteSkipped, reviewed.skipped);
            }
            if (reviewed.inexact) {
                message += "\n\n" + LocaleController.getString(R.string.NiagramOwnDeleteInexactNote);
            }
            AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), colors)
                    .setTitle(LocaleController.getString(R.string.NiagramOwnDeleteTitle))
                    .setMessage(message)
                    .setPositiveButton(LocaleController.getString(R.string.Delete), (d, i) ->
                            startSelectedDeletion(reviewed.idsForEveryone, Audience.EVERYONE))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .create();
            if (host.showDialog(dialog) == null) return;
            TextView button = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (button != null) button.setTextColor(Theme.getColor(Theme.key_text_RedBold, colors));
            return;
        }

        int meCount = reviewed.idsForMe.size();
        int allCount = reviewed.idsForEveryone.size();
        String body = LocaleController.formatString(R.string.NiagramOwnDeleteChoiceBody, title, meCount, allCount);
        if (reviewed.skipped > 0) {
            body += "\n\n" + LocaleController.formatString(R.string.NiagramOwnDeleteSkipped, reviewed.skipped);
        }
        if (reviewed.inexact || usingHistoryFallback) {
            body += "\n\n" + LocaleController.getString(R.string.NiagramOwnDeleteInexactNote);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(host.getParentActivity(), colors)
                .setTitle(LocaleController.getString(R.string.NiagramOwnDeleteTitle))
                .setMessage(body);
        if (allCount > 0) {
            builder.setPositiveButton(LocaleController.formatString(R.string.NiagramOwnDeleteBtnEveryone, allCount),
                    (d, i) -> startSelectedDeletion(reviewed.idsForEveryone, Audience.EVERYONE));
        }
        if (meCount > 0) {
            if (allCount > 0) {
                builder.setNeutralButton(LocaleController.formatString(R.string.NiagramOwnDeleteBtnMe, meCount),
                        (d, i) -> startSelectedDeletion(reviewed.idsForMe, Audience.THIS_ACCOUNT));
            } else {
                builder.setPositiveButton(LocaleController.formatString(R.string.NiagramOwnDeleteBtnMe, meCount),
                        (d, i) -> startSelectedDeletion(reviewed.idsForMe, Audience.THIS_ACCOUNT));
            }
        }
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        if (host.showDialog(dialog) == null) return;
        TextView pos = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (pos != null) pos.setTextColor(Theme.getColor(Theme.key_text_RedBold, colors));
    }

    private void startSelectedDeletion(List<Integer> ids, Audience audience) {
        if (ids == null || ids.isEmpty() || !active()) return;
        chosenIds = new ArrayList<>(ids);
        chosenAudience = audience;
        acknowledged = 0;
        stopAfterBatch = false;
        if (!openProgress(true)) return;
        deleteNext();
    }

    private boolean openProgress(boolean deleting) {
        if (progress != null) return false;
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), colors)
                .setTitle(LocaleController.getString(R.string.NiagramOwnDeleteTitle))
                .setMessage(LocaleController.getString(deleting ? R.string.NiagramOwnDeleteWorking : R.string.Loading))
                .setNegativeButton(LocaleController.getString(deleting ? R.string.NiagramOwnDeleteStop : R.string.Cancel), null)
                .create();
        progress = dialog;
        if (host.showDialog(dialog, dismissed -> {
            if (progress != dismissed) return;
            progress = null;
            if (deleting) stopAfterBatch = true;
            else cancelSearch();
        }) == null) {
            progress = null;
            return false;
        }
        dialog.setCanceledOnTouchOutside(false);
        return true;
    }

    private void closeProgress() {
        AlertDialog dialog = progress;
        progress = null;
        if (dialog != null) dialog.dismiss();
    }

    private void cancelSearch() {
        searchGeneration++;
        clearSearchTimeout();
        if (searchToken != 0) connection.cancelRequest(searchToken, true);
        searchToken = 0;
        if (scan != null) scan.cancel();
        scan = null;
    }

    private void scanFailed(int reason) {
        cancelSearch();
        closeProgress();
        showNotice(LocaleController.getString(reason));
    }

    private void deleteNext() {
        if (!active() || stopAfterBatch || chosenIds == null || acknowledged == chosenIds.size()) {
            finishDeletion();
            return;
        }
        int end = acknowledged + Math.min(BATCH_SIZE, chosenIds.size() - acknowledged);
        ArrayList<Integer> ids = new ArrayList<>(chosenIds.subList(acknowledged, end));
        TLObject request;
        if (scope.peerKind == PeerKind.SUPERGROUP) {
            TLRPC.InputChannel peer = controller.getInputChannel(-scope.dialogId);
            if (!(peer instanceof TLRPC.TL_inputChannel) || peer.channel_id != -scope.dialogId) {
                finishDeletion();
                return;
            }
            TLRPC.TL_channels_deleteMessages delete = new TLRPC.TL_channels_deleteMessages();
            delete.channel = peer;
            delete.id = ids;
            request = delete;
        } else {
            TLRPC.TL_messages_deleteMessages delete = new TLRPC.TL_messages_deleteMessages();
            delete.id = ids;
            delete.revoke = chosenAudience == Audience.EVERYONE;
            request = delete;
        }
        connection.sendRequest(request, (result, error) -> {
            if (error != null || !(result instanceof TLRPC.TL_messages_affectedMessages)) {
                AndroidUtilities.runOnUIThread(this::finishDeletion);
                return;
            }
            TLRPC.TL_messages_affectedMessages affected = (TLRPC.TL_messages_affectedMessages) result;
            reconcileAcknowledged(ids, affected, () -> {
                acknowledged += ids.size();
                if (progress != null && chosenIds != null) {
                    progress.setMessage(LocaleController.formatString(
                            R.string.NiagramOwnDeleteWorkingCount, acknowledged, chosenIds.size()));
                }
                deleteNext();
            });
        }, REQUEST_FLAGS);
    }

    private void reconcileAcknowledged(ArrayList<Integer> ids, TLRPC.TL_messages_affectedMessages affected, Runnable complete) {
        if (!ownsLogin()) {
            AndroidUtilities.runOnUIThread(complete);
            return;
        }
        long channel = scope.peerKind == PeerKind.SUPERGROUP ? -scope.dialogId : 0;
        if (channel != 0) controller.processNewChannelDifferenceParams(affected.pts, affected.pts_count, channel);
        else controller.processNewDifferenceParams(-1, affected.pts, -1, affected.pts_count);
        MessagesStorage storage = MessagesStorage.getInstance(scope.account);
        storage.getStorageQueue().postRunnable(() -> {
            if (ownsLogin()) {
                ArrayList<Long> dialogs = storage.markMessagesAsDeleted(scope.dialogId, ids, false, false, 0, 0);
                storage.deletePushMessages(scope.dialogId, ids);
                storage.updateDialogsWithDeletedMessages(scope.dialogId, channel, ids, dialogs);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (ownsLogin()) {
                    controller.markDialogMessageAsDeleted(scope.dialogId, ids);
                    if (channel == 0) {
                        for (int id : ids) {
                            MessageObject cached = controller.dialogMessagesByIds.get(id);
                            if (cached != null && cached.currentAccount == scope.account && cached.getDialogId() == scope.dialogId) {
                                cached.deleted = true;
                            }
                        }
                    }
                    NotificationCenter.getInstance(scope.account).postNotificationName(NotificationCenter.messagesDeleted,
                            ids, channel, false, false, false, 0);
                }
                complete.run();
            });
        });
    }

    private void finishDeletion() {
        closeProgress();
        int total = chosenIds == null ? 0 : chosenIds.size();
        String message = acknowledged == total
                ? LocaleController.formatString(R.string.NiagramOwnDeleteComplete, acknowledged)
                : LocaleController.formatString(R.string.NiagramOwnDeletePartial, acknowledged, total);
        showNotice(message);
    }

    private void showNotice(CharSequence text) {
        if (!active()) return;
        host.showDialog(new AlertDialog.Builder(host.getParentActivity(), colors)
                .setTitle(LocaleController.getString(R.string.NiagramOwnDeleteTitle))
                .setMessage(text)
                .setPositiveButton(LocaleController.getString(R.string.OK), null)
                .create());
    }
}

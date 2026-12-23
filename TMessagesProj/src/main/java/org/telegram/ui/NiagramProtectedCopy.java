package org.telegram.ui;

import android.os.Bundle;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramAccounts;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.util.ArrayList;

/** User-requested copies of ordinary cloud content use independent native upload requests. */
public final class NiagramProtectedCopy {
    private NiagramProtectedCopy() {}

    public static boolean eligible(int account, MessageObject source) {
        if (!NiagramAccounts.isValidSlot(account) || source == null || source.currentAccount != account
                || !(source.messageOwner instanceof TLRPC.TL_message) || source.getId() <= 0
                || !source.isSent() || source.deleted || source.niagramMarkedSnapshot || source.isEphemeral()
                || source.isSecretMedia() || source.isVoiceOnce() || source.isRoundOnce()
                || source.isSponsored() || source.isPaidSuggestedPostProtected()
                || source.type == MessageObject.TYPE_PAID_MEDIA || source.messageOwner.rich_message != null
                || DialogObject.isEncryptedDialog(source.getDialogId())
                || source.getDialogId() == 777000 || source.getDialogId() == UserObject.VERIFY
                || source.messageOwner.ttl != 0 || source.messageOwner.ttl_period != 0
                || source.messageOwner.destroyTimeMillis != 0 || source.messageOwner.expire_date != 0
                || source.messageOwner.destroyTime != 0 || source.messageOwner.niagramMarkedEncryptedCache
                || source.messageOwner.niagramMarkedOncePhoto) return false;
        TLRPC.Message message = source.messageOwner;
        if (message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)) return false;
        if (!TextUtils.isEmpty(MessagesController.getInstance(account).getRestrictionReason(message.restriction_reason))) return false;
        TLRPC.MessageMedia media = message.media;
        if (media != null && media.ttl_seconds != 0) return false;
        if (media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage) {
            return !TextUtils.isEmpty(message.message);
        }
        if (media instanceof TLRPC.TL_messageMediaPhoto) return media.photo instanceof TLRPC.TL_photo;
        return media instanceof TLRPC.TL_messageMediaDocument && media.document instanceof TLRPC.TL_document
                && media.document.key == null && !source.isLivePhoto();
    }

    public static void open(ChatActivity host, MessageObject source, boolean toSavedMessages) {
        if (!ownsHost(host) || !eligible(host.getCurrentAccount(), source) || source.getDialogId() != host.getDialogId()) return;
        final Copy copy;
        try {
            copy = new Copy(host, source);
        } catch (RuntimeException invalid) {
            error(host, R.string.ErrorOccurred);
            return;
        }
        if (copy.hasMedia() && copy.file == null) {
            error(host, R.string.NiagramCopyDownloadFirst);
            return;
        }
        if (toSavedMessages) {
            copy.send(host, copy.owner, 0, true, 0, 0);
            return;
        }
        Bundle arguments = new Bundle();
        arguments.putBoolean("onlySelect", true);
        arguments.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        arguments.putBoolean("allowSwitchAccount", false);
        arguments.putBoolean("closeFragment", false);
        arguments.putBoolean("resetDelegate", false);
        DialogsActivity picker = new DialogsActivity(arguments);
        picker.setCurrentAccount(copy.account);
        picker.setDelegate((fragment, dids, message, param, notify, date, repeat, topics) -> {
            if (!copy.live() || dids == null || dids.size() != 1 || !TextUtils.isEmpty(message)) return false;
            long peer = dids.get(0).dialogId;
            long topic = dids.get(0).topicId;
            if (!copy.destinationAllows(peer, topic)) {
                error(picker, R.string.NiagramCopyDestinationUnavailable);
                return false;
            }
            copy.send(picker, peer, topic, notify, date, repeat);
            return true;
        });
        host.presentFragment(picker);
    }

    private static boolean ownsHost(BaseFragment host) {
        return host != null && !host.isFinished && host.getParentActivity() != null
                && host.getCurrentAccount() == UserConfig.selectedAccount && NiagramRestrictedAccess.fullUi()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private static void error(BaseFragment host, int resource) {
        if (ownsHost(host)) BulletinFactory.of(host).createErrorBulletin(LocaleController.getString(resource)).show();
    }

    static TLRPC.TL_document uploadDocument(TLRPC.Document source) {
        TLRPC.TL_document upload = new TLRPC.TL_document();
        upload.file_reference = new byte[0];
        upload.date = source.date;
        upload.mime_type = source.mime_type;
        upload.size = source.size;
        upload.attributes = new ArrayList<>(source.attributes);
        return upload;
    }

    private static final class Copy {
        final int account;
        final long owner;
        final ChatActivity host;
        final MessageObject source;
        final TLRPC.Message message;
        final NiagramRestrictedAccess.Token lease;
        final File file;
        final long fileSize, fileModified;
        boolean started;

        Copy(ChatActivity host, MessageObject source) {
            this.host = host;
            this.source = source;
            account = host.getCurrentAccount();
            owner = UserConfig.getInstance(account).getClientUserId();
            lease = NiagramRestrictedAccess.capture(account);
            SerializedData out = new SerializedData();
            SerializedData in = null;
            try {
                source.messageOwner.serializeToStream(out);
                byte[] bytes = out.toByteArray();
                if (bytes.length > 4 * 1024 * 1024) throw new IllegalArgumentException("Message snapshot too large");
                in = new SerializedData(bytes);
                message = TLRPC.Message.TLdeserialize(in, in.readInt32(true), true);
                if (message == null) throw new IllegalArgumentException("Missing copy snapshot");
            } finally {
                out.cleanup();
                if (in != null) in.cleanup();
            }
            File path = hasMedia() ? FileLoader.getInstance(account).getPathToMessage(source.messageOwner) : null;
            file = path != null && path.isFile() && path.length() > 0 && !path.getName().endsWith(".enc") ? path : null;
            fileSize = file == null ? 0 : file.length();
            fileModified = file == null ? 0 : file.lastModified();
        }

        boolean live() {
            return ownsHost(host) && UserConfig.getInstance(account).getClientUserId() == owner
                    && NiagramRestrictedAccess.current(lease) && !NiagramConfig.accountOff(account)
                    && source.getDialogId() == host.getDialogId() && eligible(account, source);
        }

        boolean hasMedia() {
            return message.media instanceof TLRPC.TL_messageMediaPhoto || message.media instanceof TLRPC.TL_messageMediaDocument;
        }

        boolean destinationAllows(long peer, long topic) {
            if (!live() || peer == 0 || DialogObject.isEncryptedDialog(peer)) return false;
            MessagesController controller = MessagesController.getInstance(account);
            if (DialogObject.isUserDialog(peer)) {
                TLRPC.User user = peer == owner ? UserConfig.getInstance(account).getCurrentUser() : controller.getUser(peer);
                if (topic != 0 || user == null || UserObject.isDeleted(user)) return false;
                TLRPC.UserFull full = controller.getUserFull(peer);
                return !(source.isVoice() || source.isRoundVideo()) || full == null || !full.voice_messages_forbidden;
            }
            TLRPC.Chat chat = controller.getChat(-peer);
            if (chat == null || !ChatObject.canWriteToChat(chat) || topic != 0 || chat.forum || chat.monoforum) return false;
            if (message.media instanceof TLRPC.TL_messageMediaPhoto) return ChatObject.canSendPhoto(chat);
            if (source.isAnyKindOfSticker()) return ChatObject.canSendStickers(chat);
            if (source.isVoice()) return ChatObject.canSendVoice(chat);
            if (source.isRoundVideo()) return ChatObject.canSendRoundVideo(chat);
            if (source.isVideo()) return ChatObject.canSendVideo(chat);
            if (source.isMusic()) return ChatObject.canSendMusic(chat);
            return hasMedia() ? ChatObject.canSendDocument(chat) : ChatObject.canSendPlain(chat);
        }

        void send(BaseFragment surface, long peer, long topic, boolean notify, int date, int repeat) {
            if (started || !ownsHost(surface) || !destinationAllows(peer, topic)) return;
            AlertsCreator.ensurePaidMessageConfirmation(account, peer, 1, price -> {
                if (started || !ownsHost(surface) || !destinationAllows(peer, topic)) return;
                started = true;
                if (!hasMedia()) {
                    enqueue(surface, peer, notify, date, repeat, price, null, null, null);
                    return;
                }
                if (!fileUnchanged()) {
                    started = false;
                    error(surface, R.string.NiagramCopyDownloadFirst);
                    return;
                }
                BulletinFactory.of(surface).createSimpleBulletin(R.drawable.msg_copy, LocaleController.getString(R.string.NiagramCopyPreparing)).show();
                Utilities.globalQueue.postRunnable(() -> {
                    File independent = null;
                    TLRPC.TL_photo photo = null;
                    TLRPC.TL_document document = null;
                    try {
                        if (!live()) return;
                        if (!fileUnchanged()) throw new IllegalStateException("Source download changed");
                        if (message.media instanceof TLRPC.TL_messageMediaPhoto) {
                            photo = SendMessagesHelper.getInstance(account).generatePhotoSizes(file.getAbsolutePath(), null);
                            if (photo == null) throw new IllegalStateException("Photo preparation failed");
                        } else {
                            independent = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE),
                                    "niagram_copy_" + java.util.UUID.randomUUID() + "_" + file.getName());
                            if (!AndroidUtilities.copyFile(file, independent)) throw new IllegalStateException("File copy failed");
                            if (independent.length() != fileSize || !fileUnchanged()) throw new IllegalStateException("Source download changed during copy");
                            document = uploadDocument(message.media.document);
                        }
                        TLRPC.TL_photo readyPhoto = photo;
                        TLRPC.TL_document readyDocument = document;
                        File readyFile = independent;
                        AndroidUtilities.runOnUIThread(() -> {
                            if (!ownsHost(surface) || !destinationAllows(peer, topic)) {
                                if (readyFile != null) readyFile.delete();
                                return;
                            }
                            enqueue(surface, peer, notify, date, repeat, price, readyPhoto, readyDocument, readyFile);
                        });
                    } catch (Exception failed) {
                        if (independent != null) independent.delete();
                        AndroidUtilities.runOnUIThread(() -> {
                            started = false;
                            error(surface, R.string.ErrorOccurred);
                        });
                    }
                });
            });
        }

        private boolean fileUnchanged() {
            return file != null && file.isFile() && file.length() == fileSize && fileSize > 0
                    && file.lastModified() == fileModified;
        }

        private void enqueue(BaseFragment surface, long peer, boolean notify, int date, int repeat, long price,
                             TLRPC.TL_photo photo, TLRPC.TL_document document, File file) {
            if (!live() || !ownsHost(surface) || !destinationAllows(peer, 0)) return;
            String body = message.message == null ? "" : message.message;
            ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>(message.entities);
            SendMessagesHelper.SendMessageParams params;
            if (photo != null) {
                params = SendMessagesHelper.SendMessageParams.of(photo, null, peer, null, null, body, entities,
                        null, null, notify, date, repeat, 0, null, false);
            } else if (document != null) {
                params = SendMessagesHelper.SendMessageParams.of(document, null, file.getAbsolutePath(), peer, null, null,
                        body, entities, null, null, notify, date, repeat, 0, null, null, false);
            } else {
                params = SendMessagesHelper.SendMessageParams.of(body, peer, null, null, null, false, entities,
                        null, null, notify, date, repeat, null, false);
            }
            params.payStars = price;
            params.hasMediaSpoilers = message.media != null && message.media.spoiler;
            params.invert_media = message.invert_media;
            SendMessagesHelper.getInstance(account).sendMessage(params);
            BulletinFactory.of(surface).createSimpleBulletin(R.drawable.msg_copy, LocaleController.getString(R.string.NiagramCopyQueued)).show();
            if (surface instanceof DialogsActivity) surface.finishFragment();
        }
    }
}

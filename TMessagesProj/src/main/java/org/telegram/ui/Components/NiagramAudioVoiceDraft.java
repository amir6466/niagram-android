package org.telegram.ui.Components;

import android.content.DialogInterface;
import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Supplier;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.utils.recorder.audio.NiagramMp3VoiceConverter;

/** One local MP3 conversion draft. Choosing Convert never invokes a send delegate. */
final class NiagramAudioVoiceDraft {
    static final int BUTTON_ID = 1079;
    private final ChatAttachAlert parent;
    private final ChatAttachAlertAudioLayout layout;
    private final Supplier<MediaController.AudioEntry> selected;
    private final Runnable update;
    private final int account, login;
    private final long owner, dialog;
    private long generation = 1;
    private boolean requested;
    private NiagramMp3VoiceConverter.Job job;
    private NiagramMp3VoiceConverter.Result result;
    private MediaController.AudioEntry source;
    private MessageObject prepared;
    private AlertDialog progress;

    NiagramAudioVoiceDraft(ChatAttachAlert parent, ChatAttachAlertAudioLayout layout,
            Supplier<MediaController.AudioEntry> selected, Runnable update) {
        this.parent = parent; this.layout = layout; this.selected = selected; this.update = update;
        account = parent.currentAccount;
        UserConfig user = UserConfig.getInstance(account);
        owner = user.getClientUserId(); login = user.loginTime; dialog = parent.getDialogId();
    }

    private boolean owns() {
        UserConfig user = UserConfig.getInstance(account);
        return parent.currentAccount == account && UserConfig.selectedAccount == account && owner > 0
                && user.isClientActivated() && user.getClientUserId() == owner && user.loginTime == login
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(account)
                && parent.isShowing() && parent.getCurrentAttachLayout() == layout && parent.getDialogId() == dialog
                && parent.baseFragment instanceof ChatActivity && !parent.baseFragment.isFinished
                && parent.baseFragment.getCurrentAccount() == account && parent.baseFragment.getParentActivity() != null;
    }

    private boolean voiceAllowed() {
        if (!(parent.baseFragment instanceof ChatActivity)) return false;
        ChatActivity chat = (ChatActivity) parent.baseFragment;
        TLRPC.UserFull user = chat.getCurrentUserInfo();
        return ChatObject.canSendVoice(chat.getCurrentChat()) && (user == null || !user.voice_messages_forbidden);
    }

    private MediaController.AudioEntry eligible() {
        if (!owns() || !voiceAllowed() || parent.isStoryAudioPicker || parent.isPollAttach || parent.getEditingMessageObject() != null) return null;
        MediaController.AudioEntry entry = selected.get();
        if (entry == null || entry.path == null || !entry.path.toLowerCase(Locale.ROOT).endsWith(".mp3")
                || entry.messageObject == null || entry.messageObject.currentAccount != account) return null;
        File file = new File(entry.path);
        return file.isFile() && file.canRead() && file.length() > 0
                && file.length() <= NiagramMp3VoiceConverter.MAX_INPUT_BYTES ? entry : null;
    }

    boolean available() { return owns() && (requested && selected.get() == source || eligible() != null); }
    boolean isBusy() { return job != null; }
    int label() { return isBusy() ? R.string.NiagramMp3VoiceConverting : result != null ? R.string.NiagramMp3VoiceReady
            : requested ? R.string.NiagramMp3VoiceFailedRestore : R.string.NiagramMp3VoiceConvert; }
    long sendToken() { return requested ? generation : 0; }

    MessageObject message(MediaController.AudioEntry entry) {
        return result != null && prepared != null && source == entry ? prepared : entry.messageObject;
    }

    void selectionChanged() {
        if (source != null && selected.get() != source) clear();
    }

    void press() {
        if (job != null) return;
        if (requested && owns() && selected.get() == source) { clear(); update.run(); return; }
        MediaController.AudioEntry entry = eligible();
        if (entry == null) return;
        clear(); source = entry; requested = true;
        final long request = generation;
        progress = new AlertDialog.Builder(layout.getContext())
                .setTitle(LocaleController.getString(R.string.NiagramMp3VoiceConverting))
                .setMessage(LocaleController.getString(R.string.NiagramMp3VoiceInfo))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, which) -> { clear(); update.run(); })
                .create();
        progress.setOnCancelListener(d -> { clear(); update.run(); });
        progress.show();
        job = NiagramMp3VoiceConverter.start(new File(entry.path), FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), new NiagramMp3VoiceConverter.Callback() {
            @Override public void complete(NiagramMp3VoiceConverter.Result ready) {
                if (request != generation || !owns() || selected.get() != entry) {
                    ready.close(); if (request == generation) clear(); return;
                }
                job = null; dismissProgress();
                if (eligible() != entry) {
                    ready.close();
                    showError(!voiceAllowed() ? R.string.NiagramMp3VoiceNotAllowed : R.string.NiagramMp3VoiceError);
                    update.run(); return;
                }
                result = ready;
                prepared = build(entry, ready);
                update.run();
            }
            @Override public void failed() {
                if (request != generation) return;
                job = null; dismissProgress();
                if (owns()) showError(R.string.NiagramMp3VoiceError);
                update.run();
            }
        });
        update.run();
    }

    boolean approveSend(ArrayList<MessageObject> messages, long token) {
        if (token == 0) return !requested;
        if (token != generation || !owns() || result == null || prepared == null || selected.get() != source
                || messages.size() != 1 || messages.get(0) != prepared || !result.getFile().isFile()) return false;
        if (!voiceAllowed()) {
            showError(R.string.NiagramMp3VoiceNotAllowed);
            return false;
        }
        result.retainForSend();
        result = null; source = null; prepared = null; requested = false; generation++;
        return true;
    }

    private MessageObject build(MediaController.AudioEntry entry, NiagramMp3VoiceConverter.Result ready) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.out = true; message.id = entry.messageObject.getId();
        message.peer_id = new TLRPC.TL_peerUser(); message.peer_id.user_id = owner;
        message.from_id = new TLRPC.TL_peerUser(); message.from_id.user_id = owner;
        message.date = (int) (System.currentTimeMillis() / 1000); message.message = "";
        message.attachPath = ready.getFile().getAbsolutePath();
        message.media = new TLRPC.TL_messageMediaDocument(); message.media.flags |= 3;
        TLRPC.TL_document document = new TLRPC.TL_document(); message.media.document = document;
        document.id = 0; document.access_hash = 0; document.file_reference = new byte[0];
        document.date = message.date; document.mime_type = "audio/ogg"; document.size = ready.getFile().length();
        TLRPC.TL_documentAttributeAudio audio = new TLRPC.TL_documentAttributeAudio();
        audio.voice = true; audio.duration = ready.getDurationSeconds(); audio.waveform = ready.getWaveform(); audio.flags |= 4;
        document.attributes.add(audio);
        TLRPC.TL_documentAttributeFilename filename = new TLRPC.TL_documentAttributeFilename(); filename.file_name = "voice.ogg";
        document.attributes.add(filename);
        message.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA | TLRPC.MESSAGE_FLAG_HAS_FROM_ID;
        MessageObject object = new MessageObject(account, message, false, true);
        object.attachPathExists = true;
        return object;
    }

    private void dismissProgress() {
        AlertDialog dialog = progress; progress = null;
        if (dialog != null) dialog.dismiss();
    }

    private void showError(int text) {
        new AlertDialog.Builder(layout.getContext()).setTitle(LocaleController.getString(R.string.AppName))
                .setMessage(LocaleController.getString(text))
                .setPositiveButton(LocaleController.getString(R.string.OK), null).show();
    }

    void clear() {
        generation++;
        if (job != null) job.cancel(); job = null;
        dismissProgress();
        if (result != null) result.close(); result = null; prepared = null; source = null; requested = false;
    }
}

package org.telegram.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.PhonebookShareAlert;
import org.telegram.ui.Components.StickersAlert;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Native type actions from BGram's Marked viewer (f8), scoped to its owning account. */
public final class NiagramMarkedTypeActions {
    private final BaseFragment host;
    private final int account;
    private final long owner;
    private final int login;
    private final BooleanSupplier owns;
    private final Function<MessageObject, File> localFileResolver;

    public NiagramMarkedTypeActions(BaseFragment host, int account, long owner, int login,
            BooleanSupplier owns, Function<MessageObject, File> localFileResolver) {
        this.host = host;
        this.account = account;
        this.owner = owner;
        this.login = login;
        this.owns = owns;
        this.localFileResolver = localFileResolver;
    }

    private boolean allowed(MessageObject message) {
        if (message == null || message.messageOwner == null || !message.niagramMarkedSnapshot
                || message.currentAccount != account || owner <= 0 || host.getParentActivity() == null
                || host.getCurrentAccount() != account || UserConfig.selectedAccount != account
                || !owns.getAsBoolean()) {
            return false;
        }
        UserConfig config = UserConfig.getInstance(account);
        return config.getClientUserId() == owner && config.loginTime == login;
    }

    /** False deliberately leaves ordinary photo/video/GIF, voice and music with the Activity. */
    public boolean openSpecial(MessageObject message) {
        if (!allowed(message)) return false;
        if (message.isSticker() || message.isAnimatedSticker()) {
            openStickers(message);
            return true;
        }
        if (message.type == 4) {
            if (AndroidUtilities.isMapsInstalled(host) && allowed(message)) {
                LocationActivity fragment = new LocationActivity(0);
                fragment.setCurrentAccount(account);
                fragment.setMessageObject(message);
                host.presentFragment(fragment);
            }
            return true;
        }
        if (message.type == 12) {
            openContact(message);
            return true;
        }
        if ((message.type == 9 || message.type == 0) && themeName(message)) {
            // Original image/body click falls back to the document opener if preview fails.
            return applyFile(message, true, false);
        }
        return false;
    }

    /** Replaces the Activity's generic Save/Share/GIF block; Copy/Remove/ShowInChat stay there. */
    public void appendMenu(MessageObject message, ArrayList<CharSequence> labels,
            ArrayList<Runnable> actions) {
        if (!allowed(message)) return;
        int type = classify(message);
        if (type == 3) {
            TLRPC.MessageMedia media = message.messageOwner.media;
            if (media instanceof TLRPC.TL_messageMediaWebPage && media.webpage != null
                    && MessageObject.isNewGifDocument(media.webpage.document)) {
                add(labels, actions, R.string.SaveToGIFs, message, () -> saveGif(message));
            }
        } else if (type == 4) {
            if (message.isVideo()) {
                add(labels, actions, R.string.SaveToGallery, message, () -> save(message, 1));
                addShare(labels, actions, message);
            } else if (message.isMusic()) {
                add(labels, actions, R.string.SaveToMusic, message, () -> save(message, 3));
                addShare(labels, actions, message);
            } else if (message.getDocument() != null) {
                if (MessageObject.isNewGifDocument(message.getDocument())) {
                    add(labels, actions, R.string.SaveToGIFs, message, () -> saveGif(message));
                }
                addDownloads(labels, actions, message);
                addShare(labels, actions, message);
            } else {
                add(labels, actions, R.string.SaveToGallery, message, () -> save(message, 0));
            }
        } else if (type == 5 || type == 10) {
            add(labels, actions, type == 10 ? R.string.ApplyThemeFile : R.string.ApplyLocalizationFile,
                    message, () -> applyFile(message, type == 10));
            addDownloads(labels, actions, message);
            addShare(labels, actions, message);
        } else if (type == 6) {
            add(labels, actions, R.string.SaveToGallery, message, () -> save(message, 0));
            addDownloads(labels, actions, message);
            addShare(labels, actions, message);
        } else if (type == 7) {
            add(labels, actions, message.isMask() ? R.string.AddToMasks : R.string.AddToStickers,
                    message, () -> openStickers(message));
        } else if (type == 8) {
            TLRPC.MessageMedia media = message.messageOwner.media;
            TLRPC.User user = MessagesController.getInstance(account).getUser(media.user_id);
            if (user != null && user.id != owner
                    && ContactsController.getInstance(account).contactsDict.get(user.id) == null) {
                add(labels, actions, R.string.AddContactTitle, message, () -> addContact(message));
            }
            if (!org.telegram.messenger.NiagramOwnPhonePrivacy.contactHidden(media) && !TextUtils.isEmpty(media.phone_number)) {
                add(labels, actions, R.string.Copy, message,
                        () -> { if (!org.telegram.messenger.NiagramOwnPhonePrivacy.contactHidden(media)) AndroidUtilities.addToClipboard(media.phone_number); });
                add(labels, actions, R.string.Call, message, () -> dial(message));
            }
        }
    }

    // BGram f8:getMessageType. In release builds round video has no export menu.
    private int classify(MessageObject message) {
        if (message.type == 6) return -1;
        if (message.type == 10 || message.type == 11 || message.type == 16) {
            return message.getId() == 0 ? -1 : 1;
        }
        if (message.isVoice()) return 2;
        if (message.isSticker() || message.isAnimatedSticker()) {
            TLRPC.InputStickerSet set = message.getInputStickerSet();
            MediaDataController data = MediaDataController.getInstance(account);
            if (set instanceof TLRPC.TL_inputStickerSetID && !data.isStickerPackInstalled(set.id)
                    || set instanceof TLRPC.TL_inputStickerSetShortName
                    && !data.isStickerPackInstalled(set.short_name)) return 7;
        } else if ((!message.isRoundVideo() || BuildVars.DEBUG_VERSION)
                && (message.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto
                || message.getDocument() != null || message.isMusic() || message.isVideo())) {
            if (localFile(message) != null) {
                TLRPC.Document doc = message.getDocument();
                if (doc == null || doc.mime_type == null) return 4;
                if (themeName(message)) return 10;
                String mime = doc.mime_type;
                if (mime.endsWith("/xml")) return 5;
                return mime.endsWith("/png") || mime.endsWith("/jpg") || mime.endsWith("/jpeg") ? 6 : 4;
            }
        } else {
            if (message.type == 12) return 8;
            if (message.isMediaEmpty()) return 3;
        }
        return 2;
    }

    private boolean themeName(MessageObject message) {
        String name = message.getDocumentName();
        return name != null && name.toLowerCase(Locale.ROOT).endsWith("attheme");
    }

    private File localFile(MessageObject message) {
        if (!allowed(message)) return null;
        File file = localFileResolver.apply(message);
        return file != null && file.isFile() ? file : null;
    }

    private void add(ArrayList<CharSequence> labels, ArrayList<Runnable> actions, int label,
            MessageObject message, Runnable action) {
        labels.add(LocaleController.getString(label));
        actions.add(() -> {
            if (allowed(message)) {
                try {
                    action.run();
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        });
    }

    private void addDownloads(ArrayList<CharSequence> labels, ArrayList<Runnable> actions,
            MessageObject message) {
        add(labels, actions, R.string.SaveToDownloads, message,
                () -> save(message, message.isMusic() ? 3 : 2));
    }

    private void addShare(ArrayList<CharSequence> labels, ArrayList<Runnable> actions,
            MessageObject message) {
        add(labels, actions, R.string.ShareFile, message, () -> share(message));
    }

    private void openStickers(MessageObject message) {
        if (!allowed(message) || message.getInputStickerSet() == null) return;
        host.showDialog(new StickersAlert(host.getParentActivity(), host, message.getInputStickerSet(),
                null, null, host.getResourceProvider(), false));
    }

    private void applyFile(MessageObject message, boolean theme) {
        applyFile(message, theme, true);
    }

    private boolean applyFile(MessageObject message, boolean theme, boolean reportError) {
        File file = localFile(message);
        if (file == null) return false;
        boolean applied = false;
        if (theme) {
            Theme.ThemeInfo info = Theme.applyThemeFile(file, message.getDocumentName(), null, true);
            if (info != null) {
                ThemePreviewActivity preview = new ThemePreviewActivity(info);
                preview.setCurrentAccount(account);
                host.presentFragment(preview);
                applied = true;
            }
        } else if (LocaleController.getInstance().applyLanguageFile(file, account)) {
            LanguageSelectActivity fragment = new LanguageSelectActivity();
            fragment.setCurrentAccount(account);
            host.presentFragment(fragment);
            applied = true;
        }
        if (!applied && reportError && allowed(message)) {
            host.showDialog(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                    .setTitle(LocaleController.getString(R.string.AppName))
                    .setMessage(LocaleController.getString(theme ? R.string.IncorrectTheme : R.string.IncorrectLocalization))
                    .setPositiveButton(LocaleController.getString(R.string.OK), null).create());
        }
        return applied;
    }

    private void save(MessageObject message, int kind) {
        File file = localFile(message);
        if (file == null) return;
        if ((Build.VERSION.SDK_INT <= 28 || BuildVars.NO_SCOPED_STORAGE)
                && host.getParentActivity().checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != 0) {
            host.getParentActivity().requestPermissions(
                    new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 4);
            return;
        }
        TLRPC.Document doc = message.getDocument();
        String name = doc == null ? null : FileLoader.getDocumentFileName(doc);
        if (kind >= 2 && TextUtils.isEmpty(name)) name = message.getFileName();
        MediaController.saveFile(file.getAbsolutePath(), host.getParentActivity(), kind,
                kind >= 2 ? name : null, kind >= 2 && doc != null ? doc.mime_type : null);
    }

    private void share(MessageObject message) {
        File file = localFile(message);
        if (file == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        String mime = message.getMimeType();
        intent.setType(TextUtils.isEmpty(mime) ? "application/octet-stream" : mime);
        intent.putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(host.getParentActivity(),
                ApplicationLoader.applicationContext.getPackageName() + ".provider", file));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        host.startActivityForResult(Intent.createChooser(intent,
                LocaleController.getString(R.string.ShareFile)), 500);
    }

    private void saveGif(MessageObject message) {
        TLRPC.Document doc = message.getDocument();
        if (doc == null && message.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage
                && message.messageOwner.media.webpage != null) {
            doc = message.messageOwner.media.webpage.document;
        }
        if (doc != null && MessageObject.isNewGifDocument(doc)) {
            MessagesController.getInstance(account).saveGif(message, doc);
        }
    }

    public boolean pressInstant(MessageObject message, int type) {
        if (!allowed(message) || message.type != 12) return false;
        if (type == ChatMessageCell.INSTANT_BUTTON_TYPE_CONTACT_VIEW) {
            openContact(message);
        } else if (type == ChatMessageCell.INSTANT_BUTTON_TYPE_CONTACT_ADD) {
            addContact(message);
        } else if (type == ChatMessageCell.INSTANT_BUTTON_TYPE_CONTACT_SEND_MESSAGE) {
            long id = message.messageOwner.media.user_id;
            if (id != 0) {
                Bundle args = new Bundle();
                args.putLong("user_id", id);
                ChatActivity chat = new ChatActivity(args);
                chat.setCurrentAccount(account);
                host.presentFragment(chat);
            }
        } else {
            return false;
        }
        return true;
    }

    /** Opens the native vCard sheet; no contact is added without that sheet's user action. */
    public void openContact(MessageObject message) {
        if (!allowed(message) || message.type != 12) return;
        TLRPC.MessageMedia media = message.messageOwner.media;
        TLRPC.User user = MessagesController.getInstance(account).getUser(media.user_id);
        File file = null;
        try {
            if (!TextUtils.isEmpty(media.vcard)) {
                File directory = AndroidUtilities.getSharingDirectory();
                if (!directory.isDirectory() && !directory.mkdirs()) return;
                file = File.createTempFile("marked-vcard-", ".vcf", directory);
                try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                    writer.write(media.vcard);
                }
            }
            if (file != null || !TextUtils.isEmpty(media.phone_number)) {
                if (allowed(message)) {
                    host.showDialog(new PhonebookShareAlert(host, null, user, null, file,
                            media.phone_number, media.first_name, media.last_name, host.getResourceProvider()));
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            // The native constructor consumes and deletes its temporary import file synchronously.
            if (file != null && file.exists()) file.delete();
        }
    }

    private void addContact(MessageObject message) {
        if (!allowed(message) || message.type != 12) return;
        Bundle args = new Bundle();
        args.putLong("user_id", message.messageOwner.media.user_id);
        args.putString("phone", message.messageOwner.media.phone_number);
        args.putBoolean("addContact", true);
        ContactAddActivity fragment = new ContactAddActivity(args);
        fragment.setCurrentAccount(account);
        host.presentFragment(fragment);
    }

    private void dial(MessageObject message) {
        if (!allowed(message) || org.telegram.messenger.NiagramOwnPhonePrivacy.contactHidden(message.messageOwner.media) || TextUtils.isEmpty(message.messageOwner.media.phone_number)) return;
        Intent intent = new Intent(Intent.ACTION_DIAL,
                Uri.fromParts("tel", message.messageOwner.media.phone_number, null));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        host.startActivityForResult(intent, 500);
    }
}

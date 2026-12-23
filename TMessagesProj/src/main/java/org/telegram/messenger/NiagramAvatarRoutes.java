package org.telegram.messenger;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.PhotoViewer;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.Cells.DialogCell;

/** Original BGram six avatar actions; the row's account, cell identity and owner remain bound. */
public final class NiagramAvatarRoutes {
    private NiagramAvatarRoutes() {}

    public static boolean handle(DialogsActivity host, DialogCell cell, int action) {
        if (action < 0 || action > 5) return false;
        final int account = host.getCurrentAccount();
        final long dialog = cell.getDialogId();
        final UserConfig config = UserConfig.getInstance(account);
        if (!valid(host, cell, account, dialog, config.getClientUserId(), config.loginTime)) return true;
        if (action == 1) return host.showChatPreview(cell);
        final MessagesController controller = MessagesController.getInstance(account);
        TLRPC.EncryptedChat encrypted = DialogObject.isEncryptedDialog(dialog)
                ? controller.getEncryptedChat(DialogObject.getEncryptedChatId(dialog)) : null;
        final long userId = encrypted != null ? encrypted.user_id : DialogObject.isUserDialog(dialog) ? dialog : 0;
        final TLRPC.User user = userId != 0 ? controller.getUser(userId) : null;
        final TLRPC.Chat chat = DialogObject.isChatDialog(dialog) ? controller.getChat(-dialog) : null;
        if (action == 0) {
            Bundle args = new Bundle();
            if (user != null) { args.putLong("user_id", user.id); args.putBoolean("my_profile", user.id == config.getClientUserId()); }
            else if (chat != null) args.putLong("chat_id", chat.id); else return true;
            if (encrypted != null) args.putLong("dialog_id", dialog);
            ProfileActivity profile = new ProfileActivity(args); profile.setCurrentAccount(account); host.presentFragment(profile);
        } else if (action == 2) {
            TLRPC.FileLocation location = user != null && user.photo != null ? user.photo.photo_big
                    : chat != null && chat.photo != null ? chat.photo.photo_big : null;
            if (location == null) return true;
            int dc = user != null ? user.photo.dc_id : chat.photo.dc_id;
            if (dc != 0) location.dc_id = dc;
            final long owner = config.getClientUserId(); final int login = config.loginTime;
            PhotoViewer viewer = PhotoViewer.getInstance(); viewer.setParentActivity(host);
            viewer.openPhoto(location, new PhotoViewer.EmptyPhotoViewerProvider() {
                @Override public PhotoViewer.PlaceProviderObject getPlaceForPhoto(MessageObject message, TLRPC.FileLocation target, int index, boolean preview, boolean closing) {
                    if (target == null || !valid(host, cell, account, dialog, owner, login)
                            || target.local_id != location.local_id || target.volume_id != location.volume_id || target.dc_id != location.dc_id) return null;
                    int[] xy = new int[2]; cell.getLocationInWindow(xy);
                    PhotoViewer.PlaceProviderObject place = new PhotoViewer.PlaceProviderObject();
                    place.viewX = xy[0]; place.viewY = xy[1]; place.parentView = cell; place.imageReceiver = cell.avatarImage;
                    place.dialogId = user != null ? user.id : -chat.id; place.thumb = place.imageReceiver.getBitmapSafe();
                    place.size = -1; place.radius = cell.avatarImage.getRoundRadius(); place.scale = cell.getScaleX();
                    return place;
                }
                @Override public void willHidePhotoViewer() {
                    if (valid(host, cell, account, dialog, owner, login)) cell.avatarImage.setVisible(true, true);
                }
            });
        } else if (action == 3) {
            Bundle args = new Bundle();
            if (encrypted != null) args.putInt("enc_id", encrypted.id);
            else if (user != null) args.putLong("user_id", user.id);
            else if (chat != null) args.putLong("chat_id", chat.id); else return true;
            if (cell.getMessageId() != 0) args.putInt("message_id", cell.getMessageId());
            if (controller.checkCanOpenChat(args, host)) { ChatActivity screen = new ChatActivity(args); screen.setCurrentAccount(account); host.presentFragment(screen); }
        } else {
            String username = user != null ? user.username : chat != null ? chat.username : null;
            if (TextUtils.isEmpty(username)) return true;
            String text = action == 4 ? "@" + username : "https://" + controller.linkPrefix + "/" + username;
            AndroidUtilities.addToClipboard(text);
            Toast.makeText(host.getParentActivity(), action == 4 ? text + " " + LocaleController.getString(R.string.BiftorCopiedToClipBoard)
                    : LocaleController.getString(R.string.LinkCopied) + " " + text, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private static boolean valid(DialogsActivity host, DialogCell cell, int account, long dialog, long owner, int login) {
        UserConfig config = UserConfig.getInstance(account);
        return !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && UserConfig.selectedAccount == account && !NiagramConfig.accountOff(account)
                && !host.isFinished && host.getParentActivity() != null && cell.isAttachedToWindow()
                && cell.getNiagramAccount() == account && cell.getDialogId() == dialog && !cell.isDialogFolder()
                && host.getCurrentAccount() == account && config.isClientActivated() && owner > 0
                && config.getClientUserId() == owner && config.loginTime == login;
    }
}

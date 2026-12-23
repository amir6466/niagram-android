package org.telegram.ui.Components;

import android.app.Activity;
import android.view.View;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import java.util.concurrent.atomic.AtomicBoolean;

/** Original internal/external/ask preference; current protected-media viewer stays native. */
public final class NiagramVideoPlayback {
    private NiagramVideoPlayback() {}

    public static boolean intercept(BaseFragment host, MessageObject message, Runnable internal) {
        int mode = NiagramConfig.global().getInt("BIFTOR_PLAY_VIDEO_CONFIG", 0);
        if (mode != 1 && mode != 2 || host == null || message == null || message.messageOwner == null || !message.isVideo()
                || message.isRoundVideo() || message.isSecretMedia()
                || message.messageOwner.noforwards || message.niagramMarkedSnapshot
                || MessagesController.getInstance(message.currentAccount).isPeerNoForwards(message.getDialogId())) return false;
        Activity activity = host.getParentActivity(); View root = host.getFragmentView();
        int account = host.getCurrentAccount(); UserConfig user = UserConfig.getInstance(account);
        long owner = user.getClientUserId(); int login = user.loginTime;
        java.util.function.BooleanSupplier valid = () -> !SharedConfig.appLocked && !host.isFinished
                && host.getParentActivity() == activity && activity != null && !activity.isFinishing()
                && host.getFragmentView() == root && root != null && host.getCurrentAccount() == account
                && message.currentAccount == account && user.isClientActivated() && owner > 0
                && user.getClientUserId() == owner && user.loginTime == login
                && (host.getActionBar() == null || !host.getActionBar().isActionModeShowed());
        if (!valid.getAsBoolean()) return true;
        Runnable external = () -> {
            if (!valid.getAsBoolean()) return;
            try { AndroidUtilities.openForView(message, activity, host.getResourceProvider(), false); }
            catch (Exception e) { FileLog.e(e); }
        };
        if (mode == 1) external.run();
        else {
            AtomicBoolean consumed = new AtomicBoolean();
            host.showDialog(new AlertDialog.Builder(activity)
                    .setTitle(LocaleController.getString(R.string.BiftorOpenVideoBy))
                    .setMessage(LocaleController.getString(R.string.BiftorDoYouWantPlayWithExPlayer))
                    .setPositiveButton(LocaleController.getString(R.string.OK), (dialog, which) -> {
                        if (consumed.compareAndSet(false, true)) external.run();
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), (dialog, which) -> {
                        if (consumed.compareAndSet(false, true) && valid.getAsBoolean()) internal.run();
                    }).create());
        }
        return true;
    }
}

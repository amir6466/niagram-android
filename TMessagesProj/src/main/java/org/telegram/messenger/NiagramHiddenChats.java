package org.telegram.messenger;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.NiagramHiddenPasscodeView;

/** Identity-bound entry into the original separate hidden-chat area. */
public final class NiagramHiddenChats {
    private NiagramHiddenChats() {}

    public interface Unlocked { void run(Session session); }

    public static final class Session {
        public final int account;
        private final long owner;
        private final int loginTime;

        private Session(int account) {
            this.account = account;
            UserConfig config = UserConfig.getInstance(account);
            this.owner = config.getClientUserId();
            this.loginTime = config.loginTime;
        }

        public boolean validFor(int account) {
            if (this.account != account || UserConfig.selectedAccount != account || SharedConfig.appLocked) return false;
            UserConfig config = UserConfig.getInstance(account);
            return config.isClientActivated() && config.getClientUserId() == owner && config.loginTime == loginTime;
        }
    }

    public static void open(BaseFragment host, int account, Unlocked unlocked) {
        NiagramAccounts.requireSlot(account);
        if (host == null || unlocked == null || host.getParentActivity() == null || SharedConfig.appLocked) return;
        UserConfig config = UserConfig.getInstance(account);
        if (!config.isClientActivated() || config.getClientUserId() <= 0 || UserConfig.selectedAccount != account) return;
        Session session = new Session(account);
        NiagramHiddenPasscode.load();
        if (NiagramHiddenPasscode.hash.isEmpty()) {
            if (session.validFor(account)) unlocked.run(session);
            return;
        }
        Activity activity = host.getParentActivity();
        NiagramHiddenPasscodeView view = new NiagramHiddenPasscodeView(activity);
        Dialog dialog = new Dialog(activity) {
            @Override protected void onStop() {
                view.dispose();
                super.onStop();
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setContentView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        view.setDelegate(() -> {
            // Dismiss also disposes fingerprint/retry callbacks; the immutable session is rechecked afterwards.
            dialog.dismiss();
            if (host.getParentActivity() == activity && !activity.isFinishing() && session.validFor(account)) unlocked.run(session);
        });
        dialog.show();
        if (window != null) window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        view.N(true, true);
    }
}

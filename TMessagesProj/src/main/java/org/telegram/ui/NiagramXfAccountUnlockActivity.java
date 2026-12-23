package org.telegram.ui;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Components.EditTextBoldCursor;

import java.util.Arrays;

/** Typed account admission only; this view never issues native primary/restricted-profile grants. */
public final class NiagramXfAccountUnlockActivity extends BaseFragment {
    private final NiagramXfPasscodes.Target target;
    private final long actorOwner;
    private final int actorLogin;
    private final boolean actorActive;
    private final long epoch;
    private final String binding;
    private final Runnable admitted;
    private final Runnable cancelled;
    private EditTextBoldCursor credential;
    private TextView feedback;
    private boolean verifying;
    private long retryUntil;

    public NiagramXfAccountUnlockActivity(NiagramXfPasscodes.Target target, Runnable admitted) {
        this(target, admitted, null);
    }
    public NiagramXfAccountUnlockActivity(NiagramXfPasscodes.Target target, Runnable admitted, Runnable cancelled) {
        super(); setCurrentAccount(UserConfig.selectedAccount);
        UserConfig actor = UserConfig.getInstance(currentAccount);
        actorOwner = actor.getClientUserId(); actorLogin = actor.loginTime; actorActive = actor.isClientActivated();
        this.target = target; this.admitted = admitted; this.cancelled = cancelled;
        epoch = NiagramRestrictedAccess.epoch(); binding = NiagramRestrictedUnlockStore.primaryBinding();
    }
    private static boolean matches(NiagramXfPasscodes.Target value) {
        NiagramXfPasscodes.Target now = value == null ? null : NiagramXfPasscodes.Target.capture(value.account);
        return now != null && now.owner == value.owner && now.login == value.login;
    }
    private boolean owns() {
        UserConfig actor = getUserConfig();
        return !isFinished && currentAccount == UserConfig.selectedAccount && actorOwner == actor.getClientUserId()
                && actorLogin == actor.loginTime && actorActive == actor.isClientActivated() && matches(target)
                && epoch == NiagramRestrictedAccess.epoch() && binding.equals(NiagramRestrictedUnlockStore.primaryBinding())
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && (!NiagramConfig.accountOff(currentAccount) || NiagramXfPasscodes.accountAdmissionPresentation())
                && NiagramRestrictedAccess.nativeFullUiRole();
    }
    public boolean ownsAccountAuthentication() { return owns(); }
    private void cancelAdmission() { if (cancelled != null) cancelled.run(); else finishFragment(); }
    @Override public boolean onBackPressed(boolean invoked) { if (invoked) cancelAdmission(); return false; }
    @Override public boolean onFragmentCreate() {
        return admitted != null && NiagramXfPasscodes.supported() && owns() && NiagramXfPasscodes.needsCode(target.account) && super.onFragmentCreate();
    }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back); actionBar.setTitle(NiagramXfPasscodeSettingsActivity.text("NiagramXfAccountCodeTitle"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) cancelAdmission(); }
        });
        LinearLayout content = new LinearLayout(context); content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        int padding = AndroidUtilities.dp(20); content.setPadding(padding, padding, padding, padding);
        NiagramXfPasscodeSettingsActivity.paragraph(content, NiagramXfPasscodeSettingsActivity.text("NiagramXfEnterAccountCode"));
        credential = NiagramXfPasscodeSettingsActivity.password(context, NiagramXfPasscodeSettingsActivity.text("NiagramXfEnterAccountCode"));
        content.addView(credential, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(56)));
        feedback = NiagramXfPasscodeSettingsActivity.paragraph(content, "");
        NiagramXfPasscodeSettingsActivity.button(content, LocaleController.getString(R.string.Done), this::verify);
        if (!NiagramConfig.accountOff(currentAccount)) NiagramXfPasscodeSettingsActivity.button(content, NiagramXfPasscodeSettingsActivity.text("NiagramXfManageAccountCode"), () -> {
            if (owns() && !verifying) presentFragment(new NiagramXfPasscodeSettingsActivity(currentAccount, target.account, () -> {
                retryUntil = 0; if (feedback != null) feedback.setText("");
            }));
        });
        fragmentView = content; return fragmentView;
    }
    private void verify() {
        if (!owns() || isPaused() || getParentActivity() == null || verifying || SystemClock.elapsedRealtime() < retryUntil) return;
        char[] code = new char[credential.length()]; credential.getText().getChars(0, code.length, code, 0);
        if (code.length == 0) return;
        credential.setText(""); verifying = true;
        NiagramXfPasscodes.verifyAccount(target, code, (status, grant, retry) -> {
            verifying = false;
            if (!owns() || isPaused() || getParentActivity() == null) { retire(); return; }
            if (status == NiagramXfPasscodes.Status.OK && NiagramXfPasscodes.consumeAccountGrant(grant)) {
                admitted.run(); retire();
            } else {
                retryUntil = SystemClock.elapsedRealtime() + retry;
                feedback.setText(NiagramXfPasscodeSettingsActivity.text(retry > 0 ? "NiagramXfCodeRetry" : "NiagramXfCodeError"));
            }
        });
        Arrays.fill(code, '\0');
    }
    private void retire() { if (credential != null) credential.setText(""); if (parentLayout != null && parentLayout.getLastFragment() == this) finishFragment(); else removeSelfFromStack(); }
    @Override public void onResume() { super.onResume(); if (!owns()) retire(); }
    @Override public void onPause() { if (credential != null) credential.setText(""); super.onPause(); }
    @Override public void onFragmentDestroy() { if (credential != null) credential.setText(""); super.onFragmentDestroy(); }
}

package org.telegram.ui;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.PasscodeView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Separate account or emergency-code configuration behind native primary-only confirmation. */
public final class NiagramXfPasscodeSettingsActivity extends BaseFragment {
    private final long owner, epoch;
    private final int login;
    private final String binding;
    private final NiagramXfPasscodes.Target target;
    private final boolean panic;
    private final Runnable changed;
    private final List<NiagramXfPasscodes.Target> selected = new ArrayList<>();
    private NiagramAppUnlockVerifier.Grant primary;
    private FrameLayout container;
    private PasscodeView confirmation;
    private EditTextBoldCursor credential, again;
    private boolean hidden, saving;

    /** targetAccount=-1 configures emergency logout; otherwise configures that captured account identity. */
    public NiagramXfPasscodeSettingsActivity(int account, int targetAccount, Runnable changed) {
        super(); setCurrentAccount(account);
        UserConfig user = UserConfig.getInstance(account);
        owner = user.getClientUserId(); login = user.loginTime;
        epoch = NiagramRestrictedAccess.epoch(); binding = NiagramRestrictedUnlockStore.primaryBinding();
        panic = targetAccount == -1; target = panic ? null : NiagramXfPasscodes.Target.capture(targetAccount);
        this.changed = changed;
    }
    private boolean owns() {
        UserConfig user = getUserConfig();
        return !isFinished && currentAccount == UserConfig.selectedAccount && owner > 0 && user.isClientActivated()
                && owner == user.getClientUserId() && login == user.loginTime && epoch == NiagramRestrictedAccess.epoch()
                && binding.equals(NiagramRestrictedUnlockStore.primaryBinding()) && !SharedConfig.appLocked
                && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(currentAccount)
                && NiagramRestrictedAccess.nativeFullUiRole();
    }
    public boolean ownsAccountAuthentication() { return owns(); }
    public boolean ownsAccountAuthenticationModal() { return editing(); }
    private void showAccountAuthDialog(android.app.Dialog dialog) {
        if (NiagramRestrictedUi.authorizeAccountModal(this, dialog)) showDialog(dialog);
    }
    private boolean editing() { return owns() && !saving && NiagramRestrictedAccess.validConfirmation(primary); }
    @Override public boolean onFragmentCreate() {
        return NiagramXfPasscodes.supported() && !SharedConfig.passcodeHash.isEmpty() && (panic || target != null)
                && owns() && super.onFragmentCreate();
    }
    static String text(String key) { return LocaleController.getString(key); }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(text(panic ? "NiagramXfPanicCodeTitle" : "NiagramXfAccountCodeTitle"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        container = new FrameLayout(context);
        container.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        confirmation = new PasscodeView(context, LocaleController.getString(R.string.NiagramRestrictedConfirmPrimary),
                LocaleController.getString(R.string.NiagramRestrictedPrimaryInfo)) {
            @Override protected boolean isAppLock() { return false; }
        };
        confirmation.setDelegate(view -> {
            NiagramAppUnlockVerifier.Grant grant = view.getNiagramVerifiedGrant();
            if (owns() && NiagramRestrictedAccess.validConfirmation(grant)) {
                primary = grant;
                AndroidUtilities.runOnUIThread(() -> { if (editing()) showEditor(context); else finishFragment(); });
            }
        });
        container.addView(confirmation, new FrameLayout.LayoutParams(-1, -1));
        fragmentView = container; confirmation.onShow(false, false); return fragmentView;
    }
    private void showEditor(Context context) {
        container.removeAllViews(); confirmation = null;
        ScrollView scroll = new ScrollView(context); scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(context); content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int padding = AndroidUtilities.dp(20); content.setPadding(padding, padding, padding, padding); scroll.addView(content);
        paragraph(content, text(panic ? "NiagramXfPanicCodeInfo" : "NiagramXfAccountCodeInfo"));
        if (panic) {
            for (NiagramXfPasscodes.Target stored : NiagramXfPasscodes.panicTargets(primary)) {
                NiagramXfPasscodes.Target fresh = NiagramXfPasscodes.Target.capture(stored.account);
                if (fresh != null && same(fresh, stored)) selected.add(fresh);
            }
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                NiagramXfPasscodes.Target available = NiagramXfPasscodes.Target.capture(account);
                if (available == null) continue;
                TextCheckCell row = new TextCheckCell(context);
                row.setTextAndCheck(accountName(available), contains(available), true);
                row.setOnClickListener(v -> {
                    if (!editing()) return;
                    if (contains(available)) selected.removeIf(t -> same(t, available)); else selected.add(available);
                    row.setChecked(contains(available));
                }); content.addView(row);
            }
        } else {
            paragraph(content, accountName(target));
            hidden = NiagramXfPasscodes.accountHidden(primary, target);
            TextCheckCell row = new TextCheckCell(context);
            row.setTextAndCheck(text("NiagramXfHideLockedAccount"), hidden, true);
            row.setOnClickListener(v -> { if (editing()) { hidden = !hidden; row.setChecked(hidden); } }); content.addView(row);
        }
        credential = password(context, text("NiagramXfNewCode")); content.addView(credential, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(56)));
        again = password(context, text("NiagramXfRepeatCode")); content.addView(again, new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(56)));
        button(content, LocaleController.getString(R.string.Save), () -> save(context));
        button(content, LocaleController.getString(R.string.Disable), () -> {
            if (!editing()) { finishFragment(); return; }
            if (panic) confirmDanger(context, true, () -> clear(true)); else clear(false);
        });
        container.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    }
    private static boolean same(NiagramXfPasscodes.Target a, NiagramXfPasscodes.Target b) {
        return a.account == b.account && a.owner == b.owner && a.login == b.login;
    }
    private boolean contains(NiagramXfPasscodes.Target target) {
        for (NiagramXfPasscodes.Target value : selected) if (same(value, target)) return true;
        return false;
    }
    static String accountName(NiagramXfPasscodes.Target target) {
        return UserObject.getUserName(UserConfig.getInstance(target.account).getCurrentUser());
    }
    static EditTextBoldCursor password(Context context, String hint) {
        EditTextBoldCursor field = new EditTextBoldCursor(context); field.setSingleLine(true); field.setTextSize(16);
        field.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        field.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText)); field.setHint(hint);
        field.setInputType(SharedConfig.passcodeType == SharedConfig.PASSCODE_TYPE_PIN
                ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setTransformationMethod(PasswordTransformationMethod.getInstance());
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(SharedConfig.passcodeType == SharedConfig.PASSCODE_TYPE_PIN ? 4 : 128)});
        return field;
    }
    static TextView paragraph(LinearLayout parent, String value) {
        TextView view = new TextView(parent.getContext()); view.setText(value); view.setTextSize(15);
        view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        view.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12)); parent.addView(view); return view;
    }
    static void button(LinearLayout parent, String label, Runnable action) {
        TextView view = paragraph(parent, label); view.setMinHeight(AndroidUtilities.dp(48));
        view.setFocusable(true);
        view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText)); view.setOnClickListener(v -> action.run());
    }
    private void save(Context context) {
        if (!editing()) { wipe(); finishFragment(); return; }
        char[] first = new char[credential.length()], second = new char[again.length()];
        credential.getText().getChars(0, first.length, first, 0); again.getText().getChars(0, second.length, second, 0);
        boolean valid = Arrays.equals(first, second) && first.length >= 4 && (!panic || !selected.isEmpty());
        Arrays.fill(first, '\0'); Arrays.fill(second, '\0');
        if (!valid) { error(NiagramXfPasscodes.Status.FAILED); return; }
        if (panic) confirmDanger(context, false, this::commit); else commit();
    }
    private void commit() {
        if (!editing()) { wipe(); finishFragment(); return; }
        char[] code = new char[credential.length()]; credential.getText().getChars(0, code.length, code, 0);
        saving = true; wipe();
        if (panic) NiagramXfPasscodes.configurePanic(primary, new ArrayList<>(selected), code, true, this::completed);
        else NiagramXfPasscodes.configureAccount(primary, target, code, hidden, this::completed);
        Arrays.fill(code, '\0');
    }
    private void clear(boolean confirmed) {
        if (!editing()) { finishFragment(); return; } saving = true; wipe();
        if (panic) NiagramXfPasscodes.clearPanic(primary, confirmed, this::completed);
        else NiagramXfPasscodes.clearAccount(primary, target, this::completed);
    }
    private void confirmDanger(Context context, boolean disabling, Runnable action) {
        if (!editing()) return;
        StringBuilder names = new StringBuilder(text(disabling ? "NiagramXfPanicDisableConfirm" : "NiagramXfPanicEnableConfirm"));
        for (NiagramXfPasscodes.Target value : selected) names.append('\n').append(accountName(value));
        showAccountAuthDialog(new AlertDialog.Builder(context).setTitle(text("NiagramXfPanicCodeTitle")).setMessage(names.toString())
                .setPositiveButton(LocaleController.getString(R.string.OK), (dialog, which) -> { if (editing()) action.run(); })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
    }
    private void completed(NiagramXfPasscodes.Status status) {
        saving = false; if (isFinished) return;
        if (status == NiagramXfPasscodes.Status.OK && owns()) { if (changed != null) changed.run(); retire(); }
        else if (!owns() || status == NiagramXfPasscodes.Status.DENIED || !NiagramRestrictedAccess.validConfirmation(primary)) retire();
        else error(status);
    }
    private void error(NiagramXfPasscodes.Status status) {
        if (getParentActivity() == null) return;
        showAccountAuthDialog(new AlertDialog.Builder(getParentActivity()).setTitle(text(panic ? "NiagramXfPanicCodeTitle" : "NiagramXfAccountCodeTitle"))
                .setMessage(text(status == NiagramXfPasscodes.Status.COLLISION ? "NiagramXfCodeCollision" : "NiagramXfCodeError"))
                .setPositiveButton(LocaleController.getString(R.string.OK), null).create());
    }
    private void wipe() { if (credential != null) credential.setText(""); if (again != null) again.setText(""); }
    private void retire() { wipe(); if (parentLayout != null && parentLayout.getLastFragment() == this) finishFragment(); else removeSelfFromStack(); }
    @Override public void onResume() { super.onResume(); if (!owns()) retire(); else if (confirmation != null) confirmation.onResume(); }
    @Override public void onPause() { wipe(); if (confirmation != null) confirmation.onPause(); super.onPause(); }
    @Override public void onFragmentDestroy() { wipe(); selected.clear(); if (confirmation != null) confirmation.dismiss(); super.onFragmentDestroy(); }
}

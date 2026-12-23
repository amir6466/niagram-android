package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;

/** Official per-account content setting; only confirmed server state is displayed. */
public final class NiagramXfContentSettingsActivity extends BaseFragment {
    private NiagramRestrictedAccess.Token token;
    private long owner;
    private int login, generation;
    private boolean loading, saving;
    private TL_account.contentSettings confirmed;
    private TextCheckCell toggle;
    private TextInfoPrivacyCell info;

    private static String tr(String fa, String en) {
        return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? fa : en;
    }
    @Override public boolean onFragmentCreate() {
        owner = getUserConfig().getClientUserId();
        login = getUserConfig().loginTime;
        token = NiagramRestrictedAccess.capture(currentAccount);
        return owner > 0 && NiagramRestrictedAccess.current(token)
                && NiagramRestrictedAccess.fullUi() && super.onFragmentCreate();
    }
    private boolean live() {
        return !isFinished && !isPaused() && getParentActivity() != null
                && currentAccount == UserConfig.selectedAccount && getUserConfig().isClientActivated()
                && getUserConfig().getClientUserId() == owner && getUserConfig().loginTime == login
                && NiagramRestrictedAccess.current(token) && NiagramRestrictedAccess.fullUi()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !NiagramConfig.accountOff(currentAccount);
    }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("فیلتر محتوای حساس", "Sensitive content filtering"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        toggle = new TextCheckCell(context);
        toggle.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        list.addView(toggle);
        info = new TextInfoPrivacyCell(context);
        list.addView(info);
        toggle.setOnClickListener(v -> change());
        info.setOnClickListener(v -> { if (live() && !loading && !saving) load(); });
        fragmentView = list;
        render();
        return list;
    }
    @Override public void onResume() { super.onResume(); if (toggle != null && !saving) load(); }
    @Override public void onPause() { generation++; loading = false; super.onPause(); }
    @Override public void onFragmentDestroy() { generation++; super.onFragmentDestroy(); }
    private void render() {
        if (toggle == null) return;
        boolean available = confirmed != null && confirmed.sensitive_can_change && !loading && !saving;
        toggle.setTextAndCheck(tr("غیرفعال‌کردن فیلتر محتوای حساس", "Disable sensitive content filtering"),
                confirmed != null && confirmed.sensitive_enabled, false);
        toggle.setEnabled(available);
        toggle.setAlpha(available ? 1f : .5f);
        info.setText(loading ? tr("در حال دریافت وضعیت از تلگرام…", "Loading the setting from Telegram…")
                : saving ? tr("در انتظار پاسخ تلگرام…", "Waiting for Telegram…")
                : confirmed == null ? tr("وضعیت دریافت نشد؛ برای تلاش دوباره اینجا بزنید.", "The setting could not be loaded. Tap here to retry.")
                : !confirmed.sensitive_can_change ? tr("تلگرام تغییر این گزینه را برای این حساب مجاز نکرده است.", "Telegram does not allow this account to change this setting.")
                : tr("این تنظیم رسمی حساب است و روی دستگاه‌های دیگر هم اثر دارد. نتیجه پس از تأیید سرور نمایش داده می‌شود.",
                     "This official account setting also affects other devices. The result is displayed after server confirmation."));
    }
    private void load() {
        if (!live() || loading || saving) return;
        loading = true;
        confirmed = null;
        int requestGeneration = ++generation;
        render();
        getMessagesController().invalidateContentSettings();
        getMessagesController().getContentSettings(settings -> {
            if (!live() || requestGeneration != generation) return;
            loading = false;
            confirmed = settings;
            render();
        });
    }
    private void change() {
        if (!live() || loading || saving || confirmed == null || !confirmed.sensitive_can_change) return;
        boolean requested = !confirmed.sensitive_enabled;
        saving = true;
        int requestGeneration = ++generation;
        render();
        TL_account.setContentSettings request = new TL_account.setContentSettings();
        request.sensitive_enabled = requested;
        int requestId = getConnectionsManager().sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            // A successful explicit change may complete after navigation; invalidate only its captured controller.
            getMessagesController().invalidateContentSettings();
            saving = false;
            if (!live()) return;
            if (requestGeneration != generation) { load(); return; }
            if (error != null) BulletinFactory.showError(error);
            else if (!(response instanceof TLRPC.TL_boolTrue)) {
                confirmed = null;
                render();
                return;
            }
            load();
        }));
        getConnectionsManager().bindRequestToGuid(requestId, classGuid);
    }
}

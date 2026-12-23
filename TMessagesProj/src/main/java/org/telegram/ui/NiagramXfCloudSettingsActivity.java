package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;

/** Explicit current-account cloud actions; the existing local backup UI is preserved. */
public final class NiagramXfCloudSettingsActivity extends BaseFragment {
    private NiagramXfCloud cloud;
    private org.telegram.ui.Components.NiagramXfLocalSettings local;
    private LinearLayout list;
    private long uid;
    private int login;
    private String remote = "";
    private static String tr(String fa, String en) { return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? fa : en; }
    @Override public boolean onFragmentCreate() { uid = getUserConfig().getClientUserId(); login = getUserConfig().loginTime; if (uid <= 0) return false; cloud = NiagramXfCloud.get(currentAccount); local = new org.telegram.ui.Components.NiagramXfLocalSettings(this); return super.onFragmentCreate(); }
    private boolean live() { return !isFinished && !isPaused() && getParentActivity() != null && getUserConfig().isClientActivated() && getUserConfig().getClientUserId() == uid && getUserConfig().loginTime == login && currentAccount == UserConfig.selectedAccount && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(currentAccount) && NiagramRestrictedAccess.fullUi(); }
    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back); actionBar.setTitle(tr("همگام‌سازی ابری تنظیمات", "Settings cloud sync"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() { @Override public void onItemClick(int id) { if (id == -1) finishFragment(); } });
        ScrollView scroll = new ScrollView(context); list = new LinearLayout(context); list.setOrientation(LinearLayout.VERTICAL); list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite)); scroll.addView(list); fragmentView = scroll; refresh(); return scroll;
    }
    private void header(String text) { HeaderCell c = new HeaderCell(list.getContext()); c.setText(text); list.addView(c); }
    private TextSettingsCell row(String label, String value, Runnable action) { TextSettingsCell c = new TextSettingsCell(list.getContext()); c.setTextAndValue(label, value, true); list.addView(c); c.setOnClickListener(v -> { if (live() && !cloud.busy()) action.run(); }); return c; }
    private void toggle(String label, boolean checked, Runnable action) { TextCheckCell c = new TextCheckCell(list.getContext()); c.setTextAndCheck(label, checked, true); list.addView(c); c.setOnClickListener(v -> { if (live()) { action.run(); refresh(); } }); }
    private String date(long time) { return time > 0 ? java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(time)) : tr("ندارد", "None"); }
    private void refresh() {
        if (list == null) return; list.removeAllViews(); header(tr("حساب فعلی", "Current account") + " · " + uid);
        row(tr("مقصد", "Destination"), "NextAloneBot · 1433866570", () -> info(tr("تنظیمات به فضای ابری بات تلگرام این حساب ارسال می‌شود. نشست، رمز قفل و فعال‌سازی پلاگین پشتیبان‌گیری نمی‌شوند. این قالب مستقل Niagram است؛ از تنظیمات Nagram خوانده یا روی آن نوشته نمی‌شود.", "Settings are sent to this account's Telegram bot storage. Sessions, passcodes and plugin activation are excluded. This Niagram format neither reads nor overwrites Nagram settings.")));
        row(tr("حفاظت انتقال", "Payload protection"), tr("gzip/Base64؛ بدون رمزگذاری جدا", "gzip/Base64; no extra encryption"), () -> info(tr("بات/سرویس میزبان ممکن است محتوای تنظیمات را در اختیار داشته باشد. کلیدهای API در صورت روشن‌بودن گزینه زیر همراه تنظیمات هستند. آخرین انتشار موفق نشانگر جاری را جایگزین می‌کند؛ سرور CAS یا تراکنش چنددستگاهی ندارد.", "The bot/storage service may access settings content. API keys are included when the option below is enabled. The last published marker wins; the server does not provide multi-device CAS or transactions.")));
        toggle(tr("شامل کلیدهای API", "Include API keys"), cloud.includeApiKeys(), () -> cloud.setIncludeApiKeys(!cloud.includeApiKeys()));
        toggle(tr("همگام‌سازی خودکار", "Automatic sync"), cloud.autoSync(), () -> {
            if (cloud.autoSync()) cloud.setAutoSync(false);
            else showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("همگام‌سازی خودکار", "Automatic sync")).setMessage(tr("پس از تغییر تنظیمات و با این حساب فعال، تنظیمات به بات بالا ارسال شوند؟", "Send changed settings to the bot above while this account is active?")).setNegativeButton(LocaleController.getString(R.string.Cancel), null).setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> { if (live()) { cloud.setAutoSync(true); refresh(); } }).create());
        });
        row(tr("آخرین ارسال این دستگاه", "Last upload from this device"), date(cloud.lastUpload()), () -> {});
        row(tr("نسخهٔ ابری", "Cloud backup"), remote.isEmpty() ? tr("هنوز بررسی نشده", "Not checked") : remote, () -> action(false));
        header(tr("عملیات", "Actions"));
        row(tr("بررسی نسخهٔ ابری", "Check cloud backup"), "", () -> action(false));
        row(tr("ارسال تنظیمات فعلی", "Upload current settings"), cloud.busy() ? tr("در حال اجرا", "Working") : "", () -> confirm(tr("ارسال تنظیمات", "Upload settings"), () -> { cloud.upload(cloud.includeApiKeys(), callback(false)); refresh(); }));
        row(tr("بازیابی روی این دستگاه", "Restore on this device"), "", () -> confirm(tr("تنظیمات ذخیره‌شدهٔ همین حساب روی تنظیمات فعلی اعمال شوند؟ برای اعمال کامل، راه‌اندازی دوباره لازم است.", "Apply this account's saved settings? A restart is required for all settings to take effect."), () -> { cloud.restore(callback(true)); refresh(); }));
        row(tr("حذف نسخهٔ ابری", "Delete cloud backup"), "", () -> confirm(tr("نسخهٔ ابری این حساب حذف شود؟ تنظیمات محلی باقی می‌مانند.", "Delete this account's cloud backup? Local settings remain."), () -> { cloud.clear(callback(false)); refresh(); }));
        row(tr("لغو عملیات", "Cancel operation"), "", () -> {}).setOnClickListener(v -> { if (live()) { cloud.cancel(); refresh(); } });
        header(tr("فایل محلی", "Local file"));row(tr("خروجی فایل تنظیمات", "Export settings file"), ".niagram-xf-settings.json", local::backup);row(tr("ورود فایل تنظیمات", "Import settings file"), "", local::chooseImport);
    }
    private void action(boolean unused) { cloud.check((result, error) -> { if (!live()) return; remote = error == null ? date(Long.parseLong(result)) : tr("نسخهٔ معتبر پیدا نشد", "No valid backup"); refresh(); if (error != null) info(error); }); refresh(); }
    private NiagramXfCloud.Callback callback(boolean restored) { return (result, error) -> { if (!live()) return; refresh(); if (error != null) info(tr("عملیات کامل نشد: ", "Operation did not finish: ") + error); else if (restored) showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("بازیابی کامل شد", "Restore complete")).setMessage(tr("برای اعمال کامل تنظیمات، برنامه را ببندید و دوباره باز کنید.", "Close and reopen the app for all settings to take effect.")).setPositiveButton(LocaleController.getString(R.string.OK), null).create()); else info(tr("انجام شد", "Done")); }; }
    private void info(String message) { if (live()) showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(message).setPositiveButton(LocaleController.getString(R.string.OK), null).create()); }
    private void confirm(String message, Runnable task) { if (live()) showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(tr("تنظیمات ابری", "Cloud settings")).setMessage(message).setNegativeButton(LocaleController.getString(R.string.Cancel), null).setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> { if (live()) task.run(); }).create()); }
    @Override public void onPause() { if (cloud != null) cloud.cancel(); super.onPause(); }
    @Override public void onResume() { super.onResume(); if (local != null) local.resume(); }
    @Override public void onActivityResultFragment(int request,int result,android.content.Intent data){if(local!=null&&local.result(request,result,data))return;super.onActivityResultFragment(request,result,data);}
    @Override public void onFragmentDestroy() { if (cloud != null) cloud.cancel(); if (local != null) local.close(); super.onFragmentDestroy(); }
}

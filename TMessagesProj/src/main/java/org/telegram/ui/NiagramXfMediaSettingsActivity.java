package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.NiagramXfMedia;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;

/** Settings for implemented media consumers. Opening this page never installs defaults. */
public final class NiagramXfMediaSettingsActivity extends BaseFragment {
    private final boolean viewerMenuOnly;
    private NiagramRestrictedAccess.Token access;
    private long uid;
    private int login;
    private LinearLayout list;

    public NiagramXfMediaSettingsActivity() { this(false); }
    private NiagramXfMediaSettingsActivity(boolean viewerMenuOnly) { this.viewerMenuOnly = viewerMenuOnly; }
    private static String tr(String fa, String en) { return NiagramXfMedia.label(fa, en); }
    private static String onOff(boolean value) { return value ? tr("روشن", "On") : tr("خاموش", "Off"); }
    private static String nativeValue(String value) { return tr("بومی", "Native") + " (" + value + ")"; }

    @Override
    public boolean onFragmentCreate() {
        uid = getUserConfig().getClientUserId();
        login = getUserConfig().loginTime;
        access = NiagramRestrictedAccess.capture(currentAccount);
        return uid > 0 && currentAccount == UserConfig.selectedAccount
                && NiagramRestrictedAccess.current(access) && NiagramRestrictedAccess.fullUi()
                && super.onFragmentCreate();
    }

    private boolean ownerCurrent() {
        return !isFinished && currentAccount == UserConfig.selectedAccount
                && getUserConfig().getClientUserId() == uid && getUserConfig().loginTime == login
                && NiagramRestrictedAccess.current(access) && NiagramRestrictedAccess.fullUi();
    }

    private boolean live() { return ownerCurrent() && !isPaused() && getParentActivity() != null; }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(viewerMenuOnly ? tr("منوی نمایشگر رسانه", "Media viewer menu") : tr("رسانه و دوربین", "Media and camera"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        scroll.addView(list);
        fragmentView = scroll;
        refresh();
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!ownerCurrent()) { finishFragment(); return; }
        if (list != null) refresh();
    }

    private void header(String title) {
        HeaderCell row = new HeaderCell(list.getContext());
        row.setText(title);
        list.addView(row);
    }

    private void info(String text) {
        TextInfoPrivacyCell row = new TextInfoPrivacyCell(list.getContext());
        row.setText(text);
        list.addView(row);
    }

    private void row(String title, String value, Runnable click) {
        TextSettingsCell row = new TextSettingsCell(list.getContext());
        row.setTextAndValue(title, value, true);
        list.addView(row);
        row.setOnClickListener(v -> { if (live()) click.run(); });
    }

    private void choose(String title, CharSequence[] choices, java.util.function.IntConsumer selected) {
        if (!live()) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setItems(choices, (dialog, which) -> {
            if (!live()) return;
            selected.accept(which);
            if (ownerCurrent() && list != null) refresh();
        });
        builder.setNegativeButton(tr("لغو", "Cancel"), null);
        showDialog(builder.create());
    }

    private void bool(String key, String title, boolean fallback) {
        SharedPreferences preferences = NiagramXfMedia.preferences();
        boolean value = NiagramXfMedia.bool(key, fallback);
        row(title, preferences.contains(key) ? onOff(value) : nativeValue(onOff(fallback)), () ->
                choose(title, new CharSequence[]{nativeValue(onOff(fallback)), onOff(false), onOff(true)}, choice -> {
                    SharedPreferences.Editor editor = NiagramXfMedia.preferences().edit();
                    if (choice == 0) editor.remove(key); else editor.putBoolean(key, choice == 2);
                    editor.apply();
                    NiagramXfMedia.onSettingChanged(key);
                }));
    }

    private void cameraApi() {
        String title = tr("نوع دوربین پیام ویدیویی", "Video message camera type");
        Boolean value = NiagramXfMedia.cameraApiOverride();
        row(title, value == null ? tr("بومی", "Native") : value ? "Camera 2" : "Camera 1", () ->
                choose(title, new CharSequence[]{tr("بومی", "Native"), "Camera 1", "Camera 2"}, choice ->
                        NiagramXfMedia.setCameraApi(choice == 0 ? null : choice == 2)));
    }

    private void cameraFace() {
        String title = tr("دوربین پیام ویدیویی", "Video message camera");
        CharSequence[] values = {tr("بومی؛ انتخاب قبلی هر حساب", "Native; previous choice for this account"), tr("جلو", "Front"), tr("عقب", "Rear"), tr("هر بار بپرس", "Ask each time")};
        row(title, values[NiagramXfMedia.roundCameraMode() + 1].toString(), () -> choose(title, values, choice -> {
            SharedPreferences.Editor editor = NiagramXfMedia.preferences().edit();
            if (choice == 0) editor.remove("videoMessagesCamera"); else editor.putInt("videoMessagesCamera", choice - 1);
            editor.apply();
        }));
    }

    private void seek() {
        String key = "doubleTapSeekDuration";
        String title = tr("پرش با لمس دوگانه", "Double-tap seek");
        CharSequence[] values = {nativeValue(tr("۱۰ ثانیه", "10 seconds")), tr("۵ ثانیه", "5 seconds"), tr("۱۰ ثانیه", "10 seconds"), tr("۱۵ ثانیه", "15 seconds"), tr("۳۰ ثانیه", "30 seconds")};
        int value = NiagramXfMedia.integer(key, 1);
        int index = NiagramXfMedia.preferences().contains(key) ? (value >= 0 && value <= 3 ? value + 1 : 2) : 0;
        row(title, values[index].toString(), () -> choose(title, values, choice -> {
            SharedPreferences.Editor editor = NiagramXfMedia.preferences().edit();
            if (choice == 0) editor.remove(key); else editor.putInt(key, choice - 1);
            editor.apply();
        }));
    }

    private void dualCamera() {
        String title = tr("دوربین دوگانهٔ پیام ویدیویی", "Dual camera for video messages");
        boolean configured = MessagesController.getGlobalMainSettings().contains("rounddual_available");
        boolean value = NiagramXfMedia.roundDualAvailable();
        row(title, configured ? onOff(value) : nativeValue(onOff(value)), () ->
                choose(title, new CharSequence[]{tr("بومی؛ تشخیص دستگاه", "Native; device support"), onOff(false), onOff(true)}, choice -> {
                    if (choice == 0) MessagesController.getGlobalMainSettings().edit().remove("rounddual_available").apply();
                    else NiagramXfMedia.setRoundDual(choice == 2);
                    if (choice == 2 && !NiagramXfMedia.roundDualAvailable()) {
                        Toast.makeText(getParentActivity(), tr("دوربین دوگانه در این دستگاه در دسترس نیست.", "Dual camera is unavailable on this device."), Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    private void viewerMenu() {
        header(tr("گزینه‌های منوی رسانه", "Media menu actions"));
        bool("MediaViewerMenuItemForward", tr("ارسال با نام فرستنده", "Forward with sender"), false);
        bool("MediaViewerMenuItemNoQuoteForward", tr("ارسال بدون نام فرستنده", "Forward without sender"), false);
        bool("MediaViewerMenuItemCopyFrame", tr("کپی فریم ویدیو", "Copy video frame"), false);
        bool("MediaViewerMenuItemCopyPhoto", tr("کپی عکس", "Copy photo"), false);
        bool("MediaViewerMenuItemSetProfilePhoto", tr("انتخاب برای عکس نمایه", "Set as profile photo"), false);
        bool("MediaViewerMenuItemScanQRCode", tr("خواندن QR", "Read QR code"), false);
        info(tr("هر گزینه فقط برای رسانهٔ مجاز و موجود نمایش داده می‌شود. انتخاب عکس نمایه، پیش‌نمایش و تأیید ارسال را باز می‌کند.", "Actions appear only for eligible, available media. Setting a profile photo opens the native preview and confirmation."));
    }

    private void refresh() {
        list.removeAllViews();
        if (viewerMenuOnly) { viewerMenu(); return; }
        header(tr("رسانه", "Media"));
        bool("alwaysSendInHD", tr("شروع انتخاب عکس با کیفیت HD", "Start photo selection in HD"), false);
        bool("hidePhotoCounter", tr("پنهان‌کردن شمارندهٔ عکس", "Hide photo counter"), false);
        bool("ShowSmallGIF", tr("نمایش GIF کوچک", "Display smaller GIFs"), false);
        bool("TakeGIFasVideo", tr("کنترل GIF مانند ویدیو", "Show GIF video controls"), false);
        bool("AutoPauseVideo", tr("توقف ویدیو هنگام خروج موقت", "Pause video while temporarily away"), false);
        seek();
        bool("DisablePreviewVideoSoundShortcut", tr("غیرفعال‌کردن میان‌بر ولوم برای پیش‌نمایش", "Disable volume-key preview shortcut"), false);
        bool("showSpoilersDirectly", tr("نمایش مستقیم اسپویلر عادی", "Reveal ordinary spoilers directly"), false);
        info(tr("اسپویلر عادی با این انتخاب باز می‌شود؛ محتوای حساس و پوشش فیلترهای محلی حفظ می‌شوند.", "This reveals ordinary spoilers. Sensitive content and local filter masks remain protected."));
        row(tr("منوی نمایشگر رسانه", "Media viewer menu"), "", () -> {
            NiagramXfMediaSettingsActivity page = new NiagramXfMediaSettingsActivity(true);
            page.setCurrentAccount(currentAccount);
            presentFragment(page);
        });
        header(tr("دوربین", "Camera"));
        cameraApi();
        cameraFace();
        bool("MoveAttachCameraToBottom", tr("میان‌بر دوربین در نوار پایین پیوست", "Move attachment camera to bottom bar"), false);
        bool("rememberLastUsedCamera", tr("به‌خاطر سپردن آخرین دوربین گالری", "Remember gallery camera choice"), false);
        bool("staticZoom", tr("حفظ زوم دوربین گالری", "Keep gallery camera zoom"), false);
        info(tr("نوع دوربین در ضبط تازه اعمال می‌شود. انتخاب بومی، انتخاب قبلی هر حساب را حفظ می‌کند.", "Camera type applies to a newly opened recorder. Native keeps the previous camera choice for each account."));
        header(tr("قابلیت‌های دستگاه", "Device capabilities"));
        bool("extendedFramesPerSecond", tr("درخواست نرخ فریم گسترده", "Request extended frame rate"), true);
        bool("cameraStabilization", tr("لرزش‌گیر دوربین", "Camera stabilization"), false);
        dualCamera();
        info(tr("نرخ فریم و لرزش‌گیر فقط در دوربین سازگار اعمال می‌شوند. انتخاب بومی، رفتار فعلی دستگاه را نگه می‌دارد.", "Frame rate and stabilization depend on camera support. Native retains the current device behavior."));
        header(tr("صدا", "Audio"));
        bool("DontAutoPlayNextVoice", tr("پخش‌نکردن خودکار پیام صوتی بعدی", "Do not autoplay the next voice message"), false);
        bool("DisableProximityEvents", tr("نادیده‌گرفتن حسگر مجاورت", "Ignore proximity sensor"), false);
    }
}

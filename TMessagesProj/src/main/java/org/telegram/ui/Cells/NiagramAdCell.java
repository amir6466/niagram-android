package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import org.json.JSONObject;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/** Original BGram y.a/y.b row geometry, themes and labels. */
public final class NiagramAdCell extends FrameLayout {
    private final TextView title, subtitle, label;
    private final BackupImageView image;
    private final BaseFragment host;
    private final int account;
    private final long owner;
    private final int login;
    private boolean promotion;

    public NiagramAdCell(Context context, BaseFragment host, int account) {
        super(context); this.host = host; this.account = account;
        UserConfig user = UserConfig.getInstance(account); owner = user.getClientUserId(); login = user.loginTime;
        setWillNotDraw(false);
        image = new BackupImageView(context); image.getImageReceiver().setCurrentAccount(account); image.setRoundRadius(AndroidUtilities.dp(8));
        addView(image, LayoutHelper.createFrame(48, 48, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, LocaleController.isRTL ? 0 : 14, 0, LocaleController.isRTL ? 14 : 0, 0));
        title = new TextView(context); title.setSingleLine(true); title.setTypeface(AndroidUtilities.bold()); title.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        addView(title, LayoutHelper.createFrame(-1, -2, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP, LocaleController.isRTL ? 48 : 74, 10, LocaleController.isRTL ? 74 : 48, 0));
        subtitle = new TextView(context); subtitle.setMaxLines(2); subtitle.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        addView(subtitle, LayoutHelper.createFrame(-1, -2, Gravity.TOP, LocaleController.isRTL ? 14 : 74, 34, LocaleController.isRTL ? 74 : 14, 0));
        label = new TextView(context); label.setTextSize(13); label.setGravity(Gravity.CENTER); label.setPadding(AndroidUtilities.dp(2), AndroidUtilities.dp(2), AndroidUtilities.dp(2), AndroidUtilities.dp(2));
        label.setText(LocaleController.getString(R.string.BiftorAdsTypeAdMob));
        addView(label, LayoutHelper.createFrame(-2, -2, (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP, LocaleController.isRTL ? 14 : 0, 10, LocaleController.isRTL ? 0 : 14, 0));
        setOnClickListener(v -> {
            if (!valid() || !NiagramAds.dialogVisible(account)) return;
            if (NiagramAds.dialogType() == 1) {
                JSONObject data = NiagramAds.promotion();
                if (data != null && !data.optString("d").isEmpty()) {
                    org.telegram.messenger.browser.Browser.openUrl(host.getParentActivity(), data.optString("d"));
                    NiagramAds.reward(account);
                }
            } else NiagramAds.show(account, true, host.getParentActivity());
        });
        update();
    }

    private boolean valid() {
        UserConfig user = UserConfig.getInstance(account);
        return !SharedConfig.appLocked && !host.isFinished && host.getCurrentAccount() == account
                && (host.getActionBar() == null || !host.getActionBar().isActionModeShowed())
                && user.isClientActivated() && owner > 0 && owner == user.getClientUserId() && login == user.loginTime;
    }

    public void update() {
        promotion = NiagramAds.dialogType() == 1;
        JSONObject data = promotion ? NiagramAds.promotion() : null;
        title.setTextColor(Theme.getColor(Theme.key_chats_name)); subtitle.setTextColor(Theme.getColor(Theme.key_chats_message));
        label.setTextColor(Theme.getColor(Theme.key_chats_unreadCounterText));
        label.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(5), Theme.getColor(Theme.key_chats_unreadCounterMuted)));
        title.setTextSize(SharedConfig.useThreeLinesLayout ? 16 : 17); subtitle.setTextSize(SharedConfig.useThreeLinesLayout ? 15 : 16);
        title.setText(data == null ? LocaleController.formatString("BiftorAdsHideFor", R.string.BiftorAdsHideFor, LocaleController.formatTTLString((int) Math.min(Integer.MAX_VALUE, Math.max(0, NiagramAds.duration() / 1000)))) : data.optString("a", LocaleController.getString(R.string.BiftorAdsTitle)));
        subtitle.setText(data == null ? "" : data.optString("b", LocaleController.getString(R.string.BiftorAdsSubTitle)));
        subtitle.setVisibility(promotion ? View.VISIBLE : View.GONE); image.setVisibility(promotion ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams t = (FrameLayout.LayoutParams) title.getLayoutParams();
        t.gravity = (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | (promotion ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        t.topMargin = promotion ? AndroidUtilities.dp(10) : 0;
        t.leftMargin = AndroidUtilities.dp(LocaleController.isRTL ? promotion ? 48 : 5 : 74); t.rightMargin = AndroidUtilities.dp(LocaleController.isRTL ? 74 : promotion ? 48 : 5);
        title.setLayoutParams(t);
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) label.getLayoutParams();
        l.gravity = (LocaleController.isRTL ? (promotion ? Gravity.LEFT : Gravity.RIGHT) : (promotion ? Gravity.RIGHT : Gravity.LEFT)) | (promotion ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        l.topMargin = promotion ? AndroidUtilities.dp(10) : 0;
        l.leftMargin = (promotion ? LocaleController.isRTL : !LocaleController.isRTL) ? AndroidUtilities.dp(14) : 0;
        l.rightMargin = (promotion ? !LocaleController.isRTL : LocaleController.isRTL) ? AndroidUtilities.dp(14) : 0; label.setLayoutParams(l);
        if (NiagramFonts.enabled()) { label.setTypeface(AndroidUtilities.getTypeface("fonts/rlight.ttf")); subtitle.setTypeface(AndroidUtilities.getTypeface("fonts/rlight.ttf")); }
        if (data != null) {
            String icon = data.optString("c");
            if (icon.isEmpty() || icon.equals("bgram")) image.setImageDrawable(getContext().getPackageManager().getApplicationIcon(getContext().getApplicationInfo()));
            else image.setImage(icon, "48_48", null);
        }
        setBackgroundColor(Theme.getColor(Theme.key_chats_pinnedOverlay)); requestLayout();
    }
    @Override protected void onMeasure(int width, int height) {
        int dp = promotion ? SharedConfig.useThreeLinesLayout ? 78 : 72 : SharedConfig.useThreeLinesLayout ? 39 : 36;
        super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(width), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(dp) + 1, MeasureSpec.EXACTLY));
    }
    @Override protected void onDraw(Canvas canvas) {
        canvas.drawLine(LocaleController.isRTL ? 0 : AndroidUtilities.dp(72), getMeasuredHeight() - 1,
                getMeasuredWidth() - (LocaleController.isRTL ? AndroidUtilities.dp(72) : 0), getMeasuredHeight() - 1, Theme.dividerPaint);
    }
}

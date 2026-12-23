package org.telegram.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramProxyVpn;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.niagram.NiagramTorController;
import org.telegram.messenger.niagram.NiagramTorProtocol;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;

public final class NiagramTorSettingsActivity extends BaseFragment {
    private final boolean startOnOpen;
    private final Runnable update = this::updateRows;
    private NotificationCenter.ObserversGroup vpnObservers;
    private long owner;
    private int login;
    private boolean started;
    private LinearLayout content;
    private TextCheckCell enabled;
    private TextCheckCell connectOnNotification;
    private TextSettingsCell status;
    private TextSettingsCell retry;
    private TextSettingsCell stop;

    public NiagramTorSettingsActivity(int account, boolean startOnOpen) {
        setCurrentAccount(account);
        this.startOnOpen = startOnOpen;
    }

    @Override public boolean onFragmentCreate() {
        owner = getUserConfig().getClientUserId();
        login = getUserConfig().loginTime;
        return ownsScreen() && super.onFragmentCreate();
    }

    private boolean ownsScreen() {
        return currentAccount == UserConfig.selectedAccount && !SharedConfig.appLocked
                && !NiagramConfig.accountOff(currentAccount) && getUserConfig().isClientActivated()
                && getUserConfig().getClientUserId() == owner && getUserConfig().loginTime == login;
    }

    @Override public View createView(Context context) {
        NiagramTorController.initialize();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.NiagramTor));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });

        FrameLayout root = new FrameLayout(context);
        fragmentView = root;
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        ScrollView scroll = new ScrollView(context);
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);

        enabled = new TextCheckCell(context);
        enabled.setOnClickListener(view -> {
            if (!ownsScreen()) return;
            if (NiagramTorController.requested()) NiagramTorController.stop();
            else NiagramTorController.start(currentAccount);
        });
        add(enabled);
        connectOnNotification = new TextCheckCell(context);
        connectOnNotification.setOnClickListener(view -> {
            if (!ownsScreen()) return;
            boolean selected = NiagramConfig.global().getBoolean(NiagramTorController.CONNECT_ON_NOTIFICATION, false);
            NiagramConfig.global().edit().putBoolean(NiagramTorController.CONNECT_ON_NOTIFICATION, !selected).apply();
            updateRows();
        });
        add(connectOnNotification);
        status = new TextSettingsCell(context);
        add(status);
        TextSettingsCell method = new TextSettingsCell(context);
        method.setTextAndValue(LocaleController.getString(R.string.NiagramTorConnectionMethod),
                LocaleController.getString(R.string.NiagramTorDirect), true);
        add(method);
        retry = new TextSettingsCell(context);
        retry.setText(LocaleController.getString(R.string.NiagramTorRetry), true);
        retry.setOnClickListener(view -> {
            if (ownsScreen()) NiagramTorController.start(currentAccount);
        });
        add(retry);
        stop = new TextSettingsCell(context);
        stop.setText(LocaleController.getString(R.string.NiagramTorStopRestore), false);
        stop.setOnClickListener(view -> { if (ownsScreen()) NiagramTorController.stop(); });
        add(stop);

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            TextSettingsCell addTile = new TextSettingsCell(context);
            addTile.setText(LocaleController.getString(R.string.NiagramTorAddTile), false);
            addTile.setOnClickListener(view -> {
                if (!ownsScreen() || getParentActivity() == null) return;
                android.app.StatusBarManager manager = getParentActivity().getSystemService(android.app.StatusBarManager.class);
                if (manager == null) return;
                try {
                    manager.requestAddTileService(new android.content.ComponentName(context,
                                    org.telegram.messenger.niagram.NiagramTorTile.class),
                            LocaleController.getString(R.string.NiagramTor),
                            android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_niagram_tor_tile),
                            getParentActivity().getMainExecutor(), result -> updateRows());
                } catch (RuntimeException ignored) { updateRows(); }
            });
            add(addTile);
        }
        TextView extrasInfo = new TextView(context);
        extrasInfo.setTextSize(13);
        extrasInfo.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        extrasInfo.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        extrasInfo.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(12));
        extrasInfo.setText(LocaleController.getString(R.string.NiagramTorNotificationAndTileInfo));
        content.addView(extrasInfo, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView info = new TextView(context);
        info.setTextSize(13);
        info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        info.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        info.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(12));
        info.setText(LocaleController.getString(NiagramTorController.supported()
                ? R.string.NiagramTorInfo : R.string.NiagramTorRequiresAndroid7));
        content.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        updateRows();
        return root;
    }

    private void add(View view) {
        view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        content.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private void updateRows() {
        if (enabled == null) return;
        int state = NiagramTorController.state();
        boolean requested = NiagramTorController.requested();
        boolean supported = NiagramTorController.supported();
        boolean vpnBlocked = NiagramProxyVpn.blocksProxy();
        boolean shadowsocksActive = org.telegram.messenger.niagram.NiagramShadowsocksController.hasLease();
        boolean xrayActive = org.telegram.messenger.niagram.NiagramXrayController.hasLease();
        connectOnNotification.setTextAndCheck(LocaleController.getString(R.string.NiagramTorConnectOnNotification),
                NiagramConfig.global().getBoolean(NiagramTorController.CONNECT_ON_NOTIFICATION, false), true);
        connectOnNotification.setEnabled(supported);
        enabled.setTextAndCheck(LocaleController.getString(R.string.NiagramTorEnable), requested, true);
        enabled.setEnabled(supported && !vpnBlocked && !shadowsocksActive && !xrayActive && state != NiagramTorProtocol.STOPPING
                && (!NiagramTorController.hasLease() || requested));
        int text;
        switch (state) {
            case NiagramTorProtocol.ON: text = R.string.NiagramTorConnected; break;
            case NiagramTorProtocol.STARTING: text = R.string.NiagramTorStarting; break;
            case NiagramTorProtocol.STOPPING: text = R.string.NiagramTorStopping; break;
            case NiagramTorProtocol.FAILED:
                text = requested ? R.string.NiagramTorInterrupted : R.string.NiagramTorRestoreFailed;
                break;
            default: text = R.string.NiagramTorOff;
        }
        if (shadowsocksActive) text = R.string.NiagramTorAnotherTransport;
        if (xrayActive) text = R.string.NiagramXrayActive;
        if (supported && vpnBlocked) text = R.string.NiagramTorBlockedByVpn;
        status.setTextAndValue(LocaleController.getString(R.string.NiagramTorStatus), LocaleController.getString(text), true);
        retry.setVisibility(NiagramTorController.canRetry(currentAccount) ? View.VISIBLE : View.GONE);
        stop.setVisibility(NiagramTorController.hasLease() ? View.VISIBLE : View.GONE);
    }

    @Override public void onResume() {
        super.onResume();
        if (!ownsScreen()) { finishFragment(); return; }
        NiagramTorController.addListener(update);
        org.telegram.messenger.niagram.NiagramXrayController.addListener(update);
        if (vpnObservers == null) {
            vpnObservers = NotificationCenter.getGlobalInstance()
                    .createObserversGroup((id, account, args) -> updateRows())
                    .add(NotificationCenter.proxySettingsChanged);
        }
        updateRows();
    }

    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (startOnOpen && !started && ownsScreen()) {
            started = true;
            NiagramTorController.start(currentAccount);
        }
    }

    @Override public void onPause() {
        NiagramTorController.removeListener(update);
        org.telegram.messenger.niagram.NiagramXrayController.removeListener(update);
        if (vpnObservers != null) {
            vpnObservers.removeAllObservers();
            vpnObservers = null;
        }
        super.onPause();
    }
}

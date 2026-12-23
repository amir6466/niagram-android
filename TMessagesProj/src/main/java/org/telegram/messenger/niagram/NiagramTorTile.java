package org.telegram.messenger.niagram;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramProxyVpn;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;

/** System Quick Settings entry. All transport changes use the existing main-process lease owner. */
public final class NiagramTorTile extends TileService {
    private final Runnable update = this::updateTile;
    private NotificationCenter.ObserversGroup observers;
    private boolean listening;

    public static void requestUpdate() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null || Build.VERSION.SDK_INT < 24) return;
        try {
            requestListeningState(context, new ComponentName(context, NiagramTorTile.class));
        } catch (RuntimeException ignored) {
            // The user may not have added the tile, or the system may have unbound it.
        }
    }

    @Override public void onStartListening() {
        super.onStartListening();
        ApplicationLoader.postInitApplication();
        NiagramTorController.initialize();
        if (!listening) {
            listening = true;
            NiagramTorController.addListener(update);
            NiagramXrayController.addListener(update);
            observers = NotificationCenter.getGlobalInstance()
                    .createObserversGroup((id, account, args) -> updateTile())
                    .add(NotificationCenter.proxySettingsChanged);
        }
        updateTile();
    }

    @Override public void onStopListening() {
        if (listening) { NiagramTorController.removeListener(update); NiagramXrayController.removeListener(update); }
        listening = false;
        if (observers != null) { observers.removeAllObservers(); observers = null; }
        super.onStopListening();
    }

    @Override public void onDestroy() {
        onStopListening();
        super.onDestroy();
    }

    private static boolean validAccount(int account) {
        return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                && UserConfig.getInstance(account).isClientActivated() && !NiagramConfig.accountOff(account);
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        final int account = UserConfig.selectedAccount;
        final int state = NiagramTorController.state();
        final boolean unavailable = !NiagramTorController.supported() || !validAccount(account)
                || NiagramProxyVpn.blocksProxy() || NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease()
                || state == NiagramTorProtocol.STOPPING;
        final boolean active = !unavailable && NiagramTorController.connected();
        tile.setState(unavailable ? Tile.STATE_UNAVAILABLE : active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(LocaleController.getString(R.string.NiagramTor));
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_niagram_tor_tile));
        int label = NiagramProxyVpn.blocksProxy() ? R.string.NiagramTorBlockedByVpn
                : NiagramXrayController.hasLease() ? R.string.NiagramXrayActive
                : NiagramShadowsocksController.hasLease() ? R.string.NiagramTorAnotherTransport
                : SharedConfig.appLocked ? R.string.NiagramTorTileUnlock
                : state == NiagramTorProtocol.STARTING ? R.string.NiagramTorStarting
                : active ? R.string.NiagramTorConnected
                : state == NiagramTorProtocol.FAILED ? R.string.NiagramTorInterrupted : R.string.NiagramTorOff;
        tile.setContentDescription(LocaleController.getString(R.string.NiagramTor) + ", " + LocaleController.getString(label));
        if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(LocaleController.getString(label));
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        ApplicationLoader.postInitApplication();
        final int account = UserConfig.selectedAccount;
        if (!validAccount(account)) { updateTile(); return; }
        final long owner = UserConfig.getInstance(account).getClientUserId();
        final int login = UserConfig.getInstance(account).loginTime;
        Runnable toggle = () -> {
            if (isLocked() || account != UserConfig.selectedAccount || !validAccount(account)
                    || UserConfig.getInstance(account).getClientUserId() != owner
                    || UserConfig.getInstance(account).loginTime != login) { updateTile(); return; }
            if (SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter) {
                openUnlockScreen();
                return;
            }
            if (NiagramProxyVpn.blocksProxy() || NiagramShadowsocksController.hasLease() || NiagramXrayController.hasLease()
                    || NiagramTorController.state() == NiagramTorProtocol.STOPPING) {
                updateTile();
                return;
            }
            NiagramTorController.initialize();
            if (NiagramTorController.requested()) NiagramTorController.stop();
            else NiagramTorController.start(account);
            updateTile();
        };
        if (isLocked()) unlockAndRun(toggle);
        else toggle.run();
    }

    @SuppressWarnings("deprecation")
    private void openUnlockScreen() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (intent == null) return;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 44725, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            } else startActivityAndCollapse(intent);
        } catch (RuntimeException unavailable) { updateTile(); }
    }
}

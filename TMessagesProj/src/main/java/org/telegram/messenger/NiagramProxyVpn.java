package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Looper;

import org.telegram.messenger.niagram.NiagramTorController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.WebProxyConnectionTester;

/** Disables app proxies when Android routes Niagram through its default VPN. */
public final class NiagramProxyVpn {
    private static final String KEY = "BIFTOR_DISABLE_PROXY_WHEN_VPN";
    private static volatile boolean monitoring;
    private static boolean wasBlocked;

    private NiagramProxyVpn() {}

    public static boolean enabled() {
        return NiagramConfig.global().getBoolean(KEY, false);
    }

    public static void setEnabled(boolean enabled) {
        NiagramConfig.global().edit().putBoolean(KEY, enabled).apply();
        onNetworkChanged();
    }

    public static boolean shouldDisable(boolean optedIn, boolean proxyEnabled, boolean vpn) {
        return optedIn && proxyEnabled && vpn;
    }

    public static boolean blocksProxy() {
        if (ApplicationLoader.applicationContext == null || !enabled()) {
            return false;
        }
        try {
            ConnectivityManager manager = (ConnectivityManager) ApplicationLoader.applicationContext
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            Network network = manager == null ? null : manager.getActiveNetwork();
            NetworkCapabilities capabilities = network == null ? null : manager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static boolean allowProxy(boolean requested) {
        return requested && !blocksProxy();
    }

    public static void onStartup() {
        monitoring = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                ConnectivityManager manager = (ConnectivityManager) ApplicationLoader.applicationContext
                        .getSystemService(Context.CONNECTIVITY_SERVICE);
                if (manager != null) {
                    manager.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                        @Override public void onAvailable(Network network) { onNetworkChanged(); }
                        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) { onNetworkChanged(); }
                        @Override public void onLost(Network network) { onNetworkChanged(); }
                    });
                }
            } catch (RuntimeException unavailable) {
                // The app's existing connectivity receiver also calls onNetworkChanged().
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            refresh();
        } else {
            onNetworkChanged();
        }
    }

    public static void onNetworkChanged() {
        // Read the current default network on the app thread, outside the Android callback.
        if (monitoring) {
            AndroidUtilities.runOnUIThread(NiagramProxyVpn::refresh);
        }
    }

    private static void refresh() {
        boolean blocked = blocksProxy();
        boolean changed = blocked != wasBlocked;
        wasBlocked = blocked;
        if (blocked) {
            SharedPreferences proxy = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
            boolean proxyWasEnabled = proxy.getBoolean("proxy_enabled", false);
            if (org.telegram.messenger.niagram.NiagramXrayController.hasLease()) {
                org.telegram.messenger.niagram.NiagramXrayController.stopForVpn();
            }
            if (org.telegram.messenger.niagram.NiagramShadowsocksController.hasLease()) {
                org.telegram.messenger.niagram.NiagramShadowsocksController.stopForVpn();
            }
            if (NiagramTorController.hasLease()) {
                NiagramTorController.stopForVpn();
            }
            if (proxy.getBoolean("proxy_enabled", false) && !NiagramTorController.hasLease()
                    && !org.telegram.messenger.niagram.NiagramShadowsocksController.hasLease()
                    && !org.telegram.messenger.niagram.NiagramXrayController.hasLease()) {
                proxy.edit().putBoolean("proxy_enabled", false).apply();
            }
            if (changed || proxyWasEnabled) {
                ConnectionsManager.setProxySettings(false, null);
                WebProxyConnectionTester.getInstance().stopForVpn();
            }
            changed |= proxyWasEnabled;
        }
        if (changed) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        }
    }
}

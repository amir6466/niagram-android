package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.SystemClock;
import org.telegram.tgnet.ConnectionsManager;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/** BGram probe queue and five-mode chooser, using current native proxy transport. UI-thread owner. */
public class ProxyRotationController implements NotificationCenter.NotificationCenterDelegate {
    private static final ProxyRotationController INSTANCE = new ProxyRotationController();
    // Retained ABI for current callers. The classic BGram chooser has no timeout slider.
    public static final int DEFAULT_TIMEOUT_INDEX = 1;
    public static final List<Integer> ROTATION_TIMEOUTS = Arrays.asList(5, 10, 15, 30, 60);
    private final ArrayDeque<SharedConfig.ProxyInfo> pending = new ArrayDeque<>();
    private final IdentityHashMap<SharedConfig.ProxyInfo, Probe> probes = new IdentityHashMap<>();
    private int generation, ownerAccount, ownerLogin;
    private long ownerUid;
    private boolean ownerActivated, checking, initialized, completing;
    private Runnable scheduled;

    private final class Probe {
        final SharedConfig.ProxyInfo proxy;
        final org.telegram.utils.proxy.ProxySettings settings;
        final int token;
        int attempts;
        long started;
        Runnable timeout;
        Probe(SharedConfig.ProxyInfo proxy) { this.proxy = proxy; settings = proxy.settings; token = generation; }
    }
    public static void init() { INSTANCE.initInternal(); }
    public static void recheck(boolean force) { INSTANCE.check(force); }
    public static void modeChanged() {
        INSTANCE.cancel();
        if (NiagramProxySwitching.mode() != 0) INSTANCE.check(true);
    }
    private boolean accountOwns() {
        if (ownerAccount != UserConfig.selectedAccount || NiagramConfig.accountOff(ownerAccount)) return false;
        UserConfig user = UserConfig.getInstance(ownerAccount);
        return user.getClientUserId() == ownerUid && user.loginTime == ownerLogin && user.isClientActivated() == ownerActivated;
    }
    private boolean canContinue() { return checking && SharedConfig.isProxyEnabled() && accountOwns(); }
    private void cancel() {
        ++generation;
        if (scheduled != null) { AndroidUtilities.cancelRunOnUIThread(scheduled); scheduled = null; }
        for (Probe probe : probes.values()) {
            if (probe.timeout != null) AndroidUtilities.cancelRunOnUIThread(probe.timeout);
            if (probe.proxy.settings == probe.settings) probe.proxy.checking = false;
        }
        probes.clear(); pending.clear(); checking = false;
    }
    private void check(boolean force) {
        if (checking || org.telegram.messenger.niagram.NiagramXrayController.hasLease() || org.telegram.messenger.niagram.NiagramTorController.hasLease()
                || !SharedConfig.isProxyEnabled() || SharedConfig.proxyList.isEmpty()) return;
        cancel();
        ownerAccount = UserConfig.selectedAccount;
        NiagramAccounts.requireSlot(ownerAccount);
        if (NiagramConfig.accountOff(ownerAccount)) return;
        UserConfig user = UserConfig.getInstance(ownerAccount);
        ownerUid = user.getClientUserId(); ownerLogin = user.loginTime; ownerActivated = user.isClientActivated();
        checking = true;
        long now = SystemClock.elapsedRealtime();
        for (SharedConfig.ProxyInfo proxy : new ArrayList<>(SharedConfig.proxyList)) {
            if (proxy == null || proxy.checking) continue;
            if (!force && proxy.availableCheckTime > 0 && now - proxy.availableCheckTime >= 0
                    && now - proxy.availableCheckTime < 240000) continue;
            pending.add(proxy);
        }
        pump();
    }
    private void pump() {
        if (!canContinue()) { cancel(); return; }
        while (probes.size() < 3 && !pending.isEmpty()) {
            SharedConfig.ProxyInfo proxy = pending.remove();
            if (!SharedConfig.proxyList.contains(proxy) || proxy.checking) continue;
            Probe probe = new Probe(proxy); probes.put(proxy, probe); proxy.checking = true;
            start(probe);
        }
        if (pending.isEmpty() && probes.isEmpty()) complete();
    }
    private boolean live(Probe probe) {
        return probe.token == generation && probes.get(probe.proxy) == probe
                && probe.proxy.settings == probe.settings && SharedConfig.proxyList.contains(probe.proxy);
    }
    private void start(Probe probe) {
        if (!live(probe) || !canContinue()) { cancel(); return; }
        final int attempt = ++probe.attempts;
        probe.started = SystemClock.elapsedRealtime();
        probe.timeout = () -> result(probe, attempt, -1);
        AndroidUtilities.runOnUIThread(probe.timeout, 4000);
        long id = ConnectionsManager.getInstance(ownerAccount).checkProxy(probe.settings,
                ping -> AndroidUtilities.runOnUIThread(() -> result(probe, attempt, ping)));
        // The current native WEB tester returns zero while completing asynchronously.
        if (id == 0 && probe.settings.getType() != org.telegram.utils.proxy.ProxySettings.Type.WEB) result(probe, attempt, -1);
    }
    private void result(Probe probe, int attempt, long ping) {
        if (probe.token != generation || probes.get(probe.proxy) != probe || attempt != probe.attempts) return;
        if (probe.proxy.settings != probe.settings || !SharedConfig.proxyList.contains(probe.proxy)) {
            probes.remove(probe.proxy);
            if (probe.timeout != null) AndroidUtilities.cancelRunOnUIThread(probe.timeout);
            probe.proxy.checking = false;
            if (probe.proxy.settings != probe.settings) {
                probe.proxy.available = false; probe.proxy.ping = 0; probe.proxy.niagramConnectingSpeed = -1;
            }
            pump(); return;
        }
        if (!canContinue()) { cancel(); return; }
        if (probe.timeout != null) { AndroidUtilities.cancelRunOnUIThread(probe.timeout); probe.timeout = null; }
        if (ping < 0 && probe.attempts < 2) { start(probe); return; }
        probes.remove(probe.proxy);
        SharedConfig.ProxyInfo proxy = probe.proxy;
        proxy.availableCheckTime = SystemClock.elapsedRealtime(); proxy.checking = false;
        proxy.available = ping >= 0; proxy.ping = ping >= 0 ? ping : 0;
        proxy.niagramConnectingSpeed = ping >= 0 ? Math.max(0, SystemClock.elapsedRealtime() - probe.started) : -1;
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyCheckDone, proxy);
        pump();
    }
    private void complete() {
        if (!canContinue()) { cancel(); return; }
        checking = false;
        SharedConfig.ProxyInfo target = NiagramProxySwitching.choose(NiagramProxySwitching.mode(), SharedConfig.proxyList);
        if (target == null || target == SharedConfig.currentProxy || !SharedConfig.isProxyEnabled() || !accountOwns()
                || !SharedConfig.proxyList.contains(target)) return;
        SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
        target.settings.toSharedPreferences(editor);
        // Automatic checks never turn a user-disabled proxy back on.
        if (!editor.commit() || !SharedConfig.isProxyEnabled() || !accountOwns()) return;
        SharedConfig.currentProxy = target;
        completing = true;
        try {
            ConnectionsManager.setProxySettings(true, target.settings);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyChangedByRotation);
        } finally { completing = false; }
    }
    private void initInternal() {
        if (initialized) return;
        initialized = true;
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++)
            NotificationCenter.getInstance(i).addObserver(this, NotificationCenter.didUpdateConnectionState);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxyCheckDone);
        if (NiagramProxySwitching.mode() != 0) check(false);
    }
    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) {
            if (!completing) cancel();
        } else if (id == NotificationCenter.didUpdateConnectionState && account == UserConfig.selectedAccount) {
            if (checking && !accountOwns()) cancel();
            if (NiagramProxySwitching.mode() == 0 || !SharedConfig.isProxyEnabled()) { cancel(); return; }
            int state = ConnectionsManager.getInstance(account).getConnectionState();
            if (state == ConnectionsManager.ConnectionStateConnectingToProxy || state == ConnectionsManager.ConnectionStateConnecting) {
                if (scheduled == null && !checking) {
                    scheduled = () -> { scheduled = null; check(true); };
                    AndroidUtilities.runOnUIThread(scheduled, 1000);
                }
            } else cancel();
        } else if (id == NotificationCenter.proxyCheckDone && !checking && !completing && NiagramProxySwitching.mode() != 0) {
            // A visible native proxy list may have completed the checks before this queue.
            for (SharedConfig.ProxyInfo proxy : SharedConfig.proxyList) if (proxy.checking) return;
            if (SharedConfig.isProxyEnabled()) check(false);
        }
    }
}

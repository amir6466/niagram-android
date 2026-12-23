package org.telegram.messenger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Original BGram five-mode selection, isolated from native connection operations. */
public final class NiagramProxySwitching {
    public static final String KEY = "BIFTOR_PROXY_SWITCHING_CONFIG";
    private NiagramProxySwitching() {}
    public static int mode() {
        int mode = NiagramConfig.global().getInt(KEY, 0);
        return mode >= 0 && mode <= 4 ? mode : 0;
    }
    private static Comparator<SharedConfig.ProxyInfo> order(boolean speed) {
        return (a, b) -> a.available != b.available ? a.available ? -1 : 1
                : a.available ? Long.compare(speed ? a.niagramConnectingSpeed : a.ping,
                        speed ? b.niagramConnectingSpeed : b.ping) : 0;
    }
    public static SharedConfig.ProxyInfo choose(int mode, List<SharedConfig.ProxyInfo> source) {
        if (mode <= 0 || mode > 4 || source == null || source.isEmpty()) return null;
        ArrayList<SharedConfig.ProxyInfo> sorted = new ArrayList<>();
        for (SharedConfig.ProxyInfo proxy : source) if (proxy != null) sorted.add(proxy);
        if (sorted.isEmpty()) return null;
        sorted.sort(order(false));
        sorted.sort(order(true));
        ArrayList<SharedConfig.ProxyInfo> candidates = new ArrayList<>();
        if (mode == 2) candidates.add(sorted.get(0));
        else {
            candidates.addAll(sorted.subList(0, Math.min(4, sorted.size())));
            // This return is present in both original Java and exact smali y4().
            // Retain it rather than silently inventing a new "best proxy" algorithm.
            if (mode == 4 && candidates.size() >= 4) return null;
            if (mode != 4) {
                // The original sorts the already speed-ordered list again: stable ties matter.
                sorted.sort(order(false));
                candidates.add(sorted.get(0));
            }
        }
        SharedConfig.ProxyInfo selected = null;
        for (SharedConfig.ProxyInfo proxy : candidates) {
            // Failed or unfinished native checks are not usable connection candidates.
            if (!proxy.available || proxy.checking || proxy.ping < 0) continue;
            if (selected == null || proxy.ping < selected.ping) selected = proxy;
        }
        return selected;
    }
}

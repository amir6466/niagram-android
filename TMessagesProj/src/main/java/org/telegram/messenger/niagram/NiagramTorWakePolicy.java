package org.telegram.messenger.niagram;

/** BGram's notification wake selector, with the existing Niagram account/VPN policy. */
final class NiagramTorWakePolicy {
    private NiagramTorWakePolicy() {}

    static boolean mayWake(boolean enabled, boolean requested, boolean sourceValid,
                           boolean ownerValid, boolean appLocked, boolean vpnBlocked,
                           int connectionState) {
        return (enabled || requested) && sourceValid && ownerValid && !appLocked && !vpnBlocked
                && (connectionState == 1 || connectionState == 4);
    }
}

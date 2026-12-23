package org.telegram.messenger.niagram;
/** Compare-and-restore decisions, independent of Android persistence and native networking. */
public final class NiagramShadowsocksLeasePolicy {
    private NiagramShadowsocksLeasePolicy() { }
    public static boolean owns(boolean sameIdentity,int currentPort,int committedPort,int pendingPort) {
        return sameIdentity && currentPort>0 && currentPort<=65535 && (currentPort==committedPort || currentPort==pendingPort);
    }
    public static boolean accept(long currentEpoch,long callbackEpoch,String expected,String received) {
        return currentEpoch==callbackEpoch && expected!=null && !expected.isEmpty() && expected.equals(received);
    }
    public static boolean restoreRotation(boolean wasEnabled,boolean manualOverride,boolean currentEnabled) {
        return wasEnabled && !manualOverride && !currentEnabled;
    }
}

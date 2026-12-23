package org.telegram.messenger;

/** Small selectors that reuse the existing Niagram/native storage owner and consumers. */
public final class NiagramXfNativeControls {
    private NiagramXfNativeControls() {}
    public static int performanceChoiceFromNative(boolean forceHigh, int nativeClass) {
        if (forceHigh) return 1;
        switch (nativeClass) {
            case SharedConfig.PERFORMANCE_CLASS_HIGH: return 1;
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE: return 2;
            case SharedConfig.PERFORMANCE_CLASS_LOW: return 3;
            default: return 0;
        }
    }
    public static int performanceChoice() {
        return performanceChoiceFromNative(NiagramConfig.global().getBoolean("BIFTOR_DISABLE_DEVICE_PERFORMANCE_DETECT", false),
                MessagesController.getGlobalMainSettings().getInt("overrideDevicePerformanceClass", -1));
    }
    public static void setPerformanceChoice(int choice) {
        if (choice < 0 || choice > 3 || !NiagramRestrictedAccess.fullUi()) return;
        // The previous High-only alias takes precedence in the native getter. An explicit selection replaces that alias.
        NiagramConfig.global().edit().putBoolean("BIFTOR_DISABLE_DEVICE_PERFORMANCE_DETECT", false).apply();
        int nativeClass = choice == 1 ? SharedConfig.PERFORMANCE_CLASS_HIGH : choice == 2
                ? SharedConfig.PERFORMANCE_CLASS_AVERAGE : choice == 3 ? SharedConfig.PERFORMANCE_CLASS_LOW : -1;
        SharedConfig.overrideDevicePerformanceClass(nativeClass);
    }
}

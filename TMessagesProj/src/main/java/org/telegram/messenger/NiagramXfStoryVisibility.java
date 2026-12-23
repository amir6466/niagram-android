package org.telegram.messenger;
import android.content.SharedPreferences;
/** Cached normal-interface story visibility, independent from Ghost Mode or server state. */
public final class NiagramXfStoryVisibility {
    private NiagramXfStoryVisibility() {}
    private static volatile boolean initialized;
    private static volatile int mode;
    private static final SharedPreferences.OnSharedPreferenceChangeListener LISTENER = (prefs, key) -> {
        if (key == null || "DisableStories".equals(key) || "HideStoriesFromHeader".equals(key)) refresh(prefs);
    };
    private static void refresh(SharedPreferences prefs) {
        mode = (prefs.getBoolean("DisableStories", false) ? 1 : 0)
                | (prefs.getBoolean("HideStoriesFromHeader", false) ? 2 : 0);
    }
    private static synchronized void initialize() {
        if (initialized || ApplicationLoader.applicationContext == null) return;
        SharedPreferences prefs = NiagramXfConfig.global();
        prefs.registerOnSharedPreferenceChangeListener(LISTENER);
        refresh(prefs);
        initialized = true;
    }
    public static boolean disabled() { if (!initialized) initialize(); return (mode & 1) != 0; }
    public static boolean headerHidden() { if (!initialized) initialize(); return mode != 0; }
}

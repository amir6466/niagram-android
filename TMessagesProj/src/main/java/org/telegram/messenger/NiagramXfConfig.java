package org.telegram.messenger;

import android.content.SharedPreferences;
import java.util.concurrent.atomic.AtomicInteger;

/** New settings have a dedicated store; existing BGram preference owners remain unchanged. */
public final class NiagramXfConfig {
    private static final AtomicInteger REVISION = new AtomicInteger(1);
    private static final SharedPreferences.OnSharedPreferenceChangeListener LISTENER = (prefs, key) -> REVISION.incrementAndGet();
    private static volatile SharedPreferences attached;

    private NiagramXfConfig() {}

    public static SharedPreferences global() {
        SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("niagram_xf_v1", 0);
        if (attached != prefs) {
            synchronized (NiagramXfConfig.class) {
                if (attached != prefs) {
                    prefs.registerOnSharedPreferenceChangeListener(LISTENER);
                    attached = prefs;
                }
            }
        }
        return prefs;
    }

    public static int globalRevision() {
        global();
        return REVISION.get();
    }

    public static boolean globalBool(String key, boolean fallback) {
        return global().getBoolean(key, fallback);
    }

    public static int globalInt(String key, int fallback) {
        return global().getInt(key, fallback);
    }

    public static String globalString(String key, String fallback) {
        return global().getString(key, fallback);
    }
}

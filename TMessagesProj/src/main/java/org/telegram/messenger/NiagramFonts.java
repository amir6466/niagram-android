package org.telegram.messenger;

import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import java.io.File;
import java.util.HashMap;

/** BGram's original global font preferences and private Fonts directory. */
public final class NiagramFonts {
    private static final HashMap<String, Typeface> cache = new HashMap<>();
    private NiagramFonts() {}

    public static boolean enabled() {
        return ApplicationLoader.applicationContext != null
                && NiagramConfig.global().getBoolean("BIFTOR_ENABLE_CUSTOM_FONT", false);
    }

    public static String preference(String asset) {
        String name = asset.substring(asset.lastIndexOf('/') + 1);
        switch (name) {
            case "rmedium.ttf": case "rbold.ttf": case "rextrabold.ttf": case "rcondensedbold.ttf":
                return "BIFTOR_BOLD_FONT";
            case "ritalic.ttf": case "rmediumitalic.ttf": return "BIFTOR_ITALIC_FONT";
            case "rmono.ttf": case "rmono_var.ttf": return "BIFTOR_MONO_FONT";
            case "rlight.ttf": return "BIFTOR_LIGHT_FONT";
            default: return null; // Modern icon, currency and article fonts retain their own glyphs.
        }
    }

    public static File file(String name) {
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")
                || name.equals(".") || name.equals("..")) return null;
        File directory = new File(ApplicationLoader.getFilesDirFixed(), "Fonts");
        File result = new File(directory, name);
        try {
            return result.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile()) ? result : null;
        } catch (Exception e) { return null; }
    }

    public static Typeface typeface(String asset) {
        String preference = preference(asset);
        if (preference == null) return AndroidUtilities.getTypeface(asset, false);
        SharedPreferences settings = NiagramConfig.global();
        boolean system = settings.getBoolean("BIFTOR_ENABLE_SYSTEM_CUSTOM_FONT", false);
        String name = settings.getString(preference, "");
        File file = file(name);
        if (!system && (file == null || !file.isFile())) return AndroidUtilities.getTypeface(asset, false);
        String bold = settings.getString("BIFTOR_SYSTEM_BOLD_FONT", "sans-serif-medium");
        String light = settings.getString("BIFTOR_SYSTEM_LIGHT_FONT", "sans-serif");
        String key = asset + '|' + system + '|' + name + '|' + bold + '|' + light
                + '|' + (file == null ? 0 : file.lastModified());
        synchronized (cache) {
            Typeface face = cache.get(key);
            if (face != null) return face;
            try {
                if (system) {
                    if (asset.contains("medium") && asset.contains("italic")) face = Typeface.create(bold, Typeface.ITALIC);
                    else if (preference.equals("BIFTOR_BOLD_FONT")) face = Typeface.create(bold, Typeface.NORMAL);
                    else if (asset.contains("italic")) face = Typeface.create((Typeface) null, Typeface.ITALIC);
                    else if (asset.contains("mono")) face = Typeface.MONOSPACE;
                    else face = Typeface.create(light, Typeface.NORMAL);
                } else if (Build.VERSION.SDK_INT >= 26) {
                    Typeface.Builder builder = new Typeface.Builder(file);
                    if (name.contains("medium")) builder.setWeight(700);
                    if (name.contains("italic")) builder.setItalic(true);
                    face = builder.build();
                } else face = Typeface.createFromFile(file);
                if (face != null) cache.put(key, face);
                return face;
            } catch (Exception e) {
                FileLog.e(e);
                return AndroidUtilities.getTypeface(asset, false);
            }
        }
    }

    public static void invalidate() {
        synchronized (cache) { cache.clear(); }
        AndroidUtilities.clearNiagramTypefaceCache();
    }
}

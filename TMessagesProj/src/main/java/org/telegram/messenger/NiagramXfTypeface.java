package org.telegram.messenger;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;

import java.util.HashMap;
import java.util.Locale;

/** Optional system families for text assets; icon, currency and article fonts stay native. */
public final class NiagramXfTypeface {
    private static final HashMap<String, Typeface> cache = new HashMap<>();
    private static Boolean mediumSupported;
    private static String testedLanguage;

    private NiagramXfTypeface() {}

    public static synchronized void clear() {
        cache.clear();
        mediumSupported = null;
        testedLanguage = null;
    }

    public static synchronized Typeface forAsset(String asset) {
        String language = Locale.getDefault().getLanguage();
        if (ApplicationLoader.applicationContext != null) {
            Locale configured = ApplicationLoader.applicationContext.getResources().getConfiguration().locale;
            if (configured != null) language = configured.getLanguage();
        }
        if (!language.equals(testedLanguage)) {
            cache.clear();
            mediumSupported = null;
            testedLanguage = language;
        }
        boolean forceWeight = NiagramXfConfig.globalBool("forceFontWeightFallback", false);
        String key = asset + '|' + forceWeight;
        Typeface cached = cache.get(key);
        if (cached != null) return cached;
        Typeface face;
        switch (asset) {
            case "fonts/rmedium.ttf":
            case "fonts/rmediumitalic.ttf":
                boolean italic = asset.contains("italic");
                if (forceWeight) face = weighted(700, italic);
                else {
                    if (mediumSupported == null) mediumSupported = supportsMedium(language);
                    face = mediumSupported
                            ? Typeface.create("sans-serif-medium", italic ? Typeface.ITALIC : Typeface.NORMAL)
                            : Typeface.create("sans-serif", italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
                }
                break;
            case "fonts/rextrabold.ttf":
                face = weighted(800, false);
                break;
            case "fonts/rcondensedbold.ttf":
                face = Typeface.create("sans-serif-condensed", Typeface.BOLD);
                break;
            case "fonts/ritalic.ttf":
                face = weighted(400, true);
                break;
            case "fonts/rmono.ttf":
                face = Typeface.MONOSPACE;
                break;
            case "fonts/rregular.ttf":
                face = Typeface.SANS_SERIF;
                break;
            default:
                return null;
        }
        if (face != null) cache.put(key, face);
        return face;
    }

    private static Typeface weighted(int weight, boolean italic) {
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(Typeface.SANS_SERIF, weight, italic);
        if (weight == 700) return Typeface.create("sans-serif", italic ? Typeface.BOLD_ITALIC : Typeface.BOLD);
        return Typeface.create(weight == 800 ? "sans-serif-black" : "sans-serif", italic ? Typeface.ITALIC : Typeface.NORMAL);
    }

    private static boolean supportsMedium(String language) {
        String text = "zh".equals(language) || "ja".equals(language) || "ko".equals(language) ? "你好"
                : "fa".equals(language) || "ar".equals(language) ? "مرحبا"
                : "he".equals(language) || "iw".equals(language) ? "שלום"
                : "th".equals(language) ? "สวัสดี" : "hi".equals(language) ? "नमस्ते"
                : "ru".equals(language) || "uk".equals(language) || "be".equals(language) ? "Привет" : "R";
        Bitmap normal = null;
        Bitmap medium = null;
        try {
            normal = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
            medium = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888);
            Paint paint = new Paint();
            paint.setTextSize(20);
            paint.setTypeface(null);
            new Canvas(normal).drawText(text, 0, 40, paint);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            new Canvas(medium).drawText(text, 0, 40, paint);
            return !normal.sameAs(medium);
        } catch (Throwable error) {
            FileLog.e(error);
            return false;
        } finally {
            if (normal != null) normal.recycle();
            if (medium != null) medium.recycle();
        }
    }
}

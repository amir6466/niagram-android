package org.telegram.messenger;

import android.content.SharedPreferences;

/** Local presentation preferences for ordinary stickers. No message or server flags change. */
public final class NiagramXfStickers {
    public static final String SIZE = "stickerSize";
    public static final String HIDE_TIME = "HideTimeForSticker";
    public static final String HIDE_GREETING = "DontSendGreetingSticker";
    public static final String HIDE_GROUP = "hideGroupSticker";
    public static final String RECENT_COUNT = "maxRecentStickerCount";
    public static final String SHAPE = "StickerShape";
    public static final int SHAPE_DEFAULT = 0;
    public static final int SHAPE_ROUNDED = 1;
    public static final int SHAPE_MESSAGE = 2;
    public static final int ROUNDED_RADIUS_DP = 6;
    public static final int PICKER_RADIUS_DP = 4;

    private NiagramXfStickers() {}

    private static SharedPreferences prefs() {
        return NiagramXfConfig.global();
    }

    public static float size() {
        try {
            return normalizeSize(prefs().getFloat(SIZE, 14f));
        } catch (ClassCastException ignored) {
            return 14f;
        }
    }

    public static float normalizeSize(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 14f : Math.max(2f, Math.min(20f, value));
    }

    public static float sizeFactor(boolean tablet) {
        float value = size();
        return tablet ? 0.4f + (value - 14f) / 40f : 0.5f + (value - 14f) / 30f;
    }

    private static boolean bool(String key) {
        try {
            return prefs().getBoolean(key, false);
        } catch (ClassCastException ignored) {
            return false;
        }
    }

    public static boolean hideTime() {
        return bool(HIDE_TIME);
    }

    /** Unset stays false to preserve 106's visible, user-tappable greeting sticker. */
    public static boolean suppressGreeting() {
        return bool(HIDE_GREETING);
    }

    public static boolean hideGroupSticker() {
        return bool(HIDE_GROUP);
    }

    /** Keep each native caller's previous limit until the user explicitly selects a count. */
    public static int recentLimit(int nativeFallback, int serverMaximum) {
        SharedPreferences preferences = prefs();
        if (!preferences.contains(RECENT_COUNT)) {
            return nativeFallback;
        }
        final int value;
        try {
            value = preferences.getInt(RECENT_COUNT, 20);
        } catch (ClassCastException ignored) {
            return nativeFallback;
        }
        int bounded = Math.max(20, Math.min(200, value));
        return serverMaximum < 0 ? bounded : Math.min(bounded, serverMaximum);
    }

    public static int shape() {
        try {
            int value = prefs().getInt(SHAPE, SHAPE_DEFAULT);
            return value >= SHAPE_DEFAULT && value <= SHAPE_MESSAGE ? value : SHAPE_DEFAULT;
        } catch (ClassCastException ignored) {
            return SHAPE_DEFAULT;
        }
    }

    public static int pickerRadiusDp() {
        return shape() == SHAPE_DEFAULT ? 0 : PICKER_RADIUS_DP;
    }

    public static long layoutFingerprint() {
        return (Float.floatToIntBits(size()) & 0xffffffffL) | ((long) shape() << 32);
    }
}

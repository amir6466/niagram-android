package org.telegram.messenger;

/** Original BGram per-account JPEG quality and full-width photo preferences. */
public final class NiagramPhotoOptions {
    private NiagramPhotoOptions() {}

    public static int quality(int account) {
        float value = NiagramConfig.account(account).getFloat("BIFTOR_SENDING_PHOTO_QUALITY", 87f);
        if (Float.isNaN(value) || Float.isInfinite(value)) value = 87f;
        return (int) Math.max(20f, Math.min(100f, value));
    }

    public static boolean fullWidth(int account) {
        return NiagramConfig.account(account).getBoolean("BIFTOR_FULL_WIDTH_PHOTO", true);
    }

    public static float widthFraction(int account) {
        float value = NiagramConfig.account(account).getFloat("BIFTOR_FULL_WIDTH_PHOTO_THRESHOLD", .84f);
        if (Float.isNaN(value) || Float.isInfinite(value)) value = .84f;
        return Math.max(.46f, Math.min(.96f, value));
    }
}

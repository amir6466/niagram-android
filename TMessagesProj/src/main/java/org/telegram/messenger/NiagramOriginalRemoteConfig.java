package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONObject;
import org.telegram.tgnet.SerializedData;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Original BGram public advertising parameters, never application credentials or updates. */
public final class NiagramOriginalRemoteConfig {
    private static boolean loaded, loading;
    private static long lastAttempt = -1;
    private NiagramOriginalRemoteConfig() {}

    // UI-thread entry, as are the existing advertising placements.
    public static void ensureLoaded() {
        if (!loaded) {
            loaded = true;
            apply(NiagramConfig.global().getString("BIFTOR_DOWNLOADED_PARAMS", null), false);
        }
        long now = SystemClock.elapsedRealtime();
        if (loading || lastAttempt >= 0 && now - lastAttempt < 300000) return;
        loading = true;
        lastAttempt = now;
        android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
                String encoded = null;
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL("https://api.github.com/repos/BGramApp/BGramFiles/contents/BGramParams").openConnection();
                    connection.setConnectTimeout(10000); connection.setReadTimeout(10000);
                    connection.setInstanceFollowRedirects(false);
                    connection.setRequestProperty("Accept", "application/vnd.github.v3.raw");
                    int status = connection.getResponseCode();
                    if (status >= 200 && status < 300 && connection.getContentLength() <= 1048576) {
                        try (java.io.InputStream in = connection.getInputStream()) {
                        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[4096]; int count;
                        while ((count = in.read(buffer)) != -1) {
                            if (bytes.size() + count > 1048576) throw new IOException("Original config is too large");
                            bytes.write(buffer, 0, count);
                        }
                        encoded = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                        }
                    }
                } catch (Exception ignored) {}
                finally { if (connection != null) connection.disconnect(); }
                final String result = encoded;
                AndroidUtilities.runOnUIThread(() -> {
                    loading = false;
                    if (apply(result, true)) NiagramAds.originalConfigurationChanged();
                });
        });
    }

    static boolean apply(String encoded, boolean save) {
        if (encoded == null || encoded.isEmpty() || encoded.length() > 1048576) return false;
        SerializedData data = null;
        try {
            data = new SerializedData(Base64.decode(encoded, Base64.DEFAULT));
            JSONObject object = new JSONObject(data.readString(true));
            SharedPreferences.Editor editor = NiagramConfig.global().edit();
            writeAdvertising(object, editor);
            if (save) editor.putString("BIFTOR_DOWNLOADED_PARAMS", encoded);
            editor.apply();
            return true;
        } catch (Exception ignored) { return false; }
        finally { if (data != null) data.cleanup(); }
    }

    static void writeAdvertising(JSONObject object, SharedPreferences.Editor editor) throws Exception {
        // z1.t1(length,start) spells consecutive letters: exact original parameter names.
        int dialog = object.has("abcdefgh") ? object.getInt("abcdefgh") : 0;
        int drawer = object.has("bcdefghi") ? object.getInt("bcdefghi") : 0;
        long interval = object.has("cdefghij") ? object.getLong("cdefghij") : 86400000L;
        boolean reward = !object.has("defghijk") || object.getBoolean("defghijk");
        String promotion = object.has("abcdefghi") ? object.getString("abcdefghi") : null;
        String message = object.has("abcdefghij") ? object.getString("abcdefghij") : null;
        String channel = object.has("bcdefghijk") ? object.getString("bcdefghijk") : null;
        editor.putInt("LLPwWXc", dialog).putInt("MKlsqs", drawer)
                .putLong("IopWax", interval).putBoolean("LLPwExWXc", reward);
        // Missing optional strings preserve the previous values, as in the original parser.
        if (promotion != null) editor.putString("QlkMCPl", promotion);
        if (message != null) editor.putString("mLqpzSlkn", message);
        if (channel != null) editor.putString("Lwszqpnsla", channel);
    }
}

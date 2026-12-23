package org.telegram.messenger;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Public About resources used by the original BGram. No app-update or installation route. */
public final class NiagramSupportClient implements Closeable {
    public enum Page { CHANGELOG, CREDITS, GROUPS }
    public static final String GUIDE = "https://telegra.ph/BGram-01-01";
    public static final String ORIGINAL_STORE = "https://play.google.com/store/apps/details?id=org.telegram.BifToGram";
    private static final int MAX_BYTES = 1048576;
    private volatile boolean closed;
    private volatile HttpURLConnection connection;
    private volatile InputStream input;

    public static String endpoint(Page page, String language) {
        if (page == null) throw new IllegalArgumentException("Missing About page");
        boolean russian = language != null && language.replace("local_", "").toLowerCase(java.util.Locale.US).startsWith("ru");
        String file = page == Page.GROUPS ? "BGram_Group_Channel.json"
                : (page == Page.CHANGELOG ? "BGramChanglog" : "BGramCredits") + (russian ? "_RU" : "") + ".txt";
        return "https://api.github.com/repos/BGramApp/BGramFiles/contents/" + file;
    }

    public String read(Page page, String language, BooleanSupplier active) throws IOException {
        if (!owns(active)) throw new IOException("Retired About request");
        HttpURLConnection opened = (HttpURLConnection) new URL(endpoint(page, language)).openConnection();
        connection = opened;
        try {
            if (!owns(active)) throw new IOException("Retired About request");
            opened.setConnectTimeout(10000);
            opened.setReadTimeout(10000);
            opened.setInstanceFollowRedirects(false);
            opened.setRequestProperty("Accept", "application/vnd.github.v3.raw");
            if (opened.getResponseCode() != 200 || opened.getContentLength() > MAX_BYTES)
                throw new IOException("About resource unavailable");
            try (InputStream stream = opened.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                input = stream;
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (!owns(active)) throw new IOException("Retired About request");
                    if (bytes.size() + count > MAX_BYTES) throw new IOException("About resource too large");
                    bytes.write(buffer, 0, count);
                }
                if (!owns(active) || bytes.size() == 0) throw new IOException("Empty About resource");
                try {
                    return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
                } catch (CharacterCodingException error) { throw new IOException("Invalid About text", error); }
            }
        } finally {
            input = null;
            opened.disconnect();
            if (connection == opened) connection = null;
        }
    }

    private boolean owns(BooleanSupplier active) { return !closed && active != null && active.getAsBoolean(); }

    public static String channel(String text) throws Exception {
        JSONObject object = object(text);
        String value = object.getString("Channel");
        if (value.startsWith("@")) value = value.substring(1);
        if (!value.matches("[A-Za-z0-9_]{1,64}")) throw new IOException("Invalid support channel");
        return value;
    }

    public static final class Group {
        public final String language, target;
        Group(String language, String target) { this.language = language; this.target = target; }
    }
    public static List<Group> groups(String text) throws Exception {
        JSONObject object = object(text);
        ArrayList<Group> groups = new ArrayList<>();
        // Preserve the exact order of the original supporting-groups sheet.
        for (String language : new String[]{"EN", "RU", "UZ", "FA", "AR", "ES", "IT"}) {
            String value = object.optString("Group" + language, "");
            if (value.isEmpty() || value.equals("not ready")) continue;
            boolean valid = value.startsWith("@") ? value.substring(1).matches("[A-Za-z0-9_]{1,64}")
                    : value.matches("[A-Za-z0-9_-]{1,256}");
            if (valid) groups.add(new Group(language, value));
        }
        return groups;
    }

    private static JSONObject object(String text) throws Exception {
        if (text == null || text.length() > MAX_BYTES) throw new IOException("Invalid support response");
        // Original group/channel resources are a flat object. Bound depth before parsing.
        int depth = 0; boolean string = false, escape = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (string) {
                if (escape) escape = false; else if (c == '\\') escape = true; else if (c == '"') string = false;
            } else if (c == '"') string = true;
            else if (c == '{' || c == '[') { if (++depth > 16) throw new IOException("Invalid support response"); }
            else if (c == '}' || c == ']') { if (--depth < 0) throw new IOException("Invalid support response"); }
        }
        if (depth != 0 || string) throw new IOException("Invalid support response");
        return new JSONObject(text);
    }

    @Override public void close() {
        closed = true;
        InputStream stream = input;
        if (stream != null) try { stream.close(); } catch (IOException ignored) {}
        HttpURLConnection active = connection;
        if (active != null) active.disconnect();
    }
}

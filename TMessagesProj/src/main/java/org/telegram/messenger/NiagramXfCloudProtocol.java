package org.telegram.messenger;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Settings-only wire format. Unique chunks are published before one commit marker. */
public final class NiagramXfCloudProtocol {
    public static final int MAX_BYTES = 4 * 1024 * 1024, CHUNK_CHARS = 3000, MAX_CHUNKS = 512;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private NiagramXfCloudProtocol() {}

    public static final class Snapshot {
        public final long owner, timestamp;
        public final String generation, digest;
        public final List<String> chunks;
        Snapshot(long owner, long timestamp, String generation, String digest, List<String> chunks) {
            this.owner = owner; this.timestamp = timestamp; this.generation = generation; this.digest = digest;
            this.chunks = Collections.unmodifiableList(chunks);
        }
        public String key(int index) { if (index < 0 || index >= chunks.size()) throw new IllegalArgumentException("chunk"); return "niagram_xf_v1_" + owner + "_" + generation + "_" + index; }
        public String marker() {
            JsonObject j = new JsonObject(); j.addProperty("version", 1); j.addProperty("owner", owner);
            j.addProperty("timestamp", timestamp); j.addProperty("generation", generation);
            j.addProperty("encoding", "gzip_base64_v1"); j.addProperty("count", chunks.size()); j.addProperty("sha256", digest); return j.toString();
        }
    }
    public static String markerKey(long owner) { if (owner <= 0) throw new IllegalArgumentException("owner"); return "niagram_xf_v1_" + owner + "_current"; }
    public static Snapshot encode(long owner, long timestamp, String generation, String json) throws IOException {
        validateIdentity(owner, timestamp, generation);
        byte[] raw = json.getBytes(StandardCharsets.UTF_8);
        if (raw.length == 0 || raw.length > MAX_BYTES) throw new IOException("Backup size limit");
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(zipped)) { gz.write(raw); }
        String encoded = base64(zipped.toByteArray());
        if (encoded.length() > CHUNK_CHARS * MAX_CHUNKS) throw new IOException("Backup chunk limit");
        ArrayList<String> chunks = new ArrayList<>();
        for (int i = 0; i < encoded.length(); i += CHUNK_CHARS) chunks.add(encoded.substring(i, Math.min(encoded.length(), i + CHUNK_CHARS)));
        return new Snapshot(owner, timestamp, generation, hash(raw), chunks);
    }
    public static Snapshot parseMarker(long owner, String text) throws IOException {
        if (text == null || text.length() > 2048) throw new IOException("Missing backup marker");
        try {
            JsonObject j = JsonParser.parseString(text).getAsJsonObject();
            if (j.size() != 7 || !"1".equals(j.get("version").getAsString()) || !Long.toString(owner).equals(j.get("owner").getAsString()) || !"gzip_base64_v1".equals(j.get("encoding").getAsString())) throw new IOException("Backup format/account mismatch");
            String stamp=j.get("timestamp").getAsString(), countText=j.get("count").getAsString();
            if(!stamp.matches("[1-9][0-9]{0,17}")||!countText.matches("[1-9][0-9]{0,2}"))throw new IOException("Invalid manifest integer");
            long timestamp = Long.parseLong(stamp); String generation = j.get("generation").getAsString();
            validateIdentity(owner, timestamp, generation);
            int count = Integer.parseInt(countText); String digest = j.get("sha256").getAsString();
            if (count < 1 || count > MAX_CHUNKS || !digest.matches("[a-f0-9]{64}")) throw new IOException("Invalid backup manifest");
            return new Snapshot(owner, timestamp, generation, digest, new ArrayList<>(Collections.nCopies(count, "")));
        } catch (IOException e) { throw e; } catch (RuntimeException e) { throw new IOException("Invalid backup marker", e); }
    }
    public static String decode(Snapshot manifest, List<String> chunks) throws IOException {
        if (chunks.size() != manifest.chunks.size()) throw new IOException("Missing backup chunks");
        StringBuilder encoded = new StringBuilder();
        for (String chunk : chunks) { if (chunk == null || chunk.isEmpty() || chunk.length() > CHUNK_CHARS) throw new IOException("Invalid backup chunk"); encoded.append(chunk); }
        byte[] packed = unbase64(encoded.toString()); ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(packed))) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = gz.read(buffer)) != -1) { if (n > MAX_BYTES - raw.size()) throw new IOException("Backup decompression limit"); raw.write(buffer, 0, n); }
        }
        if (!hash(raw.toByteArray()).equals(manifest.digest)) throw new IOException("Backup checksum mismatch");
        return new String(raw.toByteArray(), StandardCharsets.UTF_8);
    }
    public static String archive(long owner, Map<String, ? extends Map<String, ?>> stores) throws IOException {
        if (owner <= 0 || stores.size() != 3 || !stores.keySet().containsAll(java.util.Arrays.asList("global", "account", "xf"))) throw new IOException("Invalid backup stores");
        JsonObject root = new JsonObject(); root.addProperty("format", "niagram-settings-v1"); root.addProperty("owner", owner);
        JsonObject data = new JsonObject();
        for (Map.Entry<String, ? extends Map<String, ?>> entry : new TreeMap<>(stores).entrySet()) data.addProperty(entry.getKey(), base64(NiagramSettingsBackupCodec.encode(entry.getValue())));
        root.add("stores", data); String json = root.toString(); if (json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new IOException("Backup size limit"); return json;
    }
    public static Map<String, Map<String, Object>> readArchive(long owner, String json) throws IOException {
        if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new IOException("Backup size limit");
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.size() != 3 || !"niagram-settings-v1".equals(root.get("format").getAsString()) || !Long.toString(owner).equals(root.get("owner").getAsString())) throw new IOException("Backup account/format mismatch");
            JsonObject data = root.getAsJsonObject("stores");
            if (data.size() != 3 || !data.keySet().containsAll(java.util.Arrays.asList("global", "account", "xf"))) throw new IOException("Unexpected backup namespace");
            Map<String, Map<String, Object>> stores = new TreeMap<>();
            for (Map.Entry<String, JsonElement> e : data.entrySet()) stores.put(e.getKey(), NiagramSettingsBackupCodec.decode(unbase64(e.getValue().getAsString())));
            return stores;
        } catch (IOException e) { throw e; } catch (RuntimeException e) { throw new IOException("Invalid settings archive", e); }
    }
    public static boolean protectedKey(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        return k.startsWith("niagram_") || k.startsWith("__niagram_") || k.contains("passcode") || k.contains("password") || k.contains("authkey") || k.contains("sessions") || k.equals("biftor_set_account_off") || k.startsWith("xf_cloud_") || k.startsWith("plugins");
    }
    public static boolean apiKey(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        return k.contains("apikey") || k.contains("api_key") || k.contains("token") || k.contains("accountid") || k.endsWith("key") || k.contains("services") || k.contains("profiles");
    }
    private static void validateIdentity(long owner, long timestamp, String generation) throws IOException { if (owner <= 0 || timestamp <= 0 || generation == null || !generation.matches("[a-f0-9]{32}")) throw new IOException("Invalid backup identity"); }
    private static String hash(byte[] bytes) throws IOException {
        try { byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes); StringBuilder b = new StringBuilder(); for (byte v : hash) b.append(String.format(java.util.Locale.US, "%02x", v & 255)); return b.toString(); } catch (java.security.GeneralSecurityException e) { throw new IOException(e); }
    }
    public static String base64(byte[] bytes) {
        StringBuilder out = new StringBuilder((bytes.length + 2) / 3 * 4);
        for (int i = 0; i < bytes.length; i += 3) { int a = bytes[i] & 255, b = i + 1 < bytes.length ? bytes[i + 1] & 255 : 0, c = i + 2 < bytes.length ? bytes[i + 2] & 255 : 0; out.append(ALPHABET.charAt(a >> 2)).append(ALPHABET.charAt(((a & 3) << 4) | (b >> 4))).append(i + 1 < bytes.length ? ALPHABET.charAt(((b & 15) << 2) | (c >> 6)) : '=').append(i + 2 < bytes.length ? ALPHABET.charAt(c & 63) : '='); }
        return out.toString();
    }
    public static byte[] unbase64(String text) throws IOException {
        if (text == null || text.length() % 4 != 0 || text.length() > MAX_BYTES * 2 || !text.matches("[A-Za-z0-9+/]*={0,2}")) throw new IOException("Invalid base64");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < text.length(); i += 4) { int a = ALPHABET.indexOf(text.charAt(i)), b = ALPHABET.indexOf(text.charAt(i + 1)); int c = text.charAt(i + 2) == '=' ? 0 : ALPHABET.indexOf(text.charAt(i + 2)), d = text.charAt(i + 3) == '=' ? 0 : ALPHABET.indexOf(text.charAt(i + 3)); if (a < 0 || b < 0 || c < 0 || d < 0 || (text.charAt(i + 2) == '=' && text.charAt(i + 3) != '=') || (i + 4 < text.length() && text.charAt(i + 3) == '=')) throw new IOException("Invalid base64 padding"); out.write((a << 2) | (b >> 4)); if (text.charAt(i + 2) != '=') out.write((b << 4) | (c >> 2)); if (text.charAt(i + 3) != '=') out.write((c << 6) | d); }
        byte[] bytes = out.toByteArray(); if (!base64(bytes).equals(text)) throw new IOException("Noncanonical base64"); return bytes;
    }
}

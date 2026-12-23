package org.telegram.messenger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Bounded HTTP protocols shared by translation, explicit AI requests and transcription. */
public final class NiagramXfApi {
    public static final int OPENAI = 0, CLAUDE = 1, GEMINI = 2;
    public static final int MAX_TEXT = 32768, MAX_REPLY = 262144, MAX_RESPONSE_BYTES = 2097152;
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), runnable -> { Thread t = new Thread(runnable, "Niagram-XF-HTTP"); t.setDaemon(true); return t; });
    private static final java.util.concurrent.ScheduledExecutorService TIMEOUTS = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "Niagram-XF-timeout"); t.setDaemon(true); return t; });

    private NiagramXfApi() {}

    public static final class Profile {
        public final int protocol;
        public final String base, model, key;
        public final float temperature;
        public final boolean reasoning;
        public Profile(int protocol, String base, String model, String key, float temperature, boolean reasoning) {
            if (protocol < OPENAI || protocol > GEMINI) throw new IllegalArgumentException("Unknown protocol");
            this.protocol = protocol;
            this.base = normalizeBase(base, protocol);
            this.model = clean(model, 256);
            this.key = clean(key, 4096);
            this.temperature = finite(temperature) ? Math.max(0f, Math.min(2f, temperature)) : Float.NaN;
            this.reasoning = reasoning;
        }
        public void requireCredentials() {
            if (key.isEmpty()) throw new IllegalArgumentException("API key is required");
            if (model.isEmpty()) throw new IllegalArgumentException("Model is required");
        }
    }

    public static final class Message {
        public final String role, text, mime;
        public final byte[] image;
        public Message(String role, String text) { this(role, text, null, null); }
        public Message(String role, String text, byte[] image, String mime) {
            if (!"system".equals(role) && !"user".equals(role) && !"assistant".equals(role)) throw new IllegalArgumentException("Invalid role");
            if (text == null || text.length() > MAX_TEXT) throw new IllegalArgumentException("Message is too long");
            if (image != null && (image.length > 4 * 1024 * 1024 || mime == null || !mime.matches("image/(png|jpeg|webp)"))) throw new IllegalArgumentException("Unsupported image");
            this.role = role; this.text = text; this.image = image == null ? null : image.clone(); this.mime = mime;
        }
    }

    public static final class Request {
        public final String url, method, body;
        public final Map<String, String> headers;
        public final boolean stream;
        public final int protocol, timeoutMs;
        public Request(String url, String method, String body, Map<String, String> headers, boolean stream, int protocol, int timeoutMs) {
            validateUrl(url);
            this.url = url; this.method = method; this.body = body;
            this.headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
            this.stream = stream; this.protocol = protocol; this.timeoutMs = Math.max(1000, Math.min(180000, timeoutMs));
        }
    }

    public static final class Reply {
        public final int status;
        public final String body;
        public Reply(int status, String body) { this.status = status; this.body = body; }
    }

    public interface Callback {
        default void chunk(String text) {}
        void complete(String text, String error);
    }
    public interface Transport { Reply execute(Request request, Job job, Callback callback) throws Exception; }

    public static final class Job implements AutoCloseable {
        private final AtomicBoolean closed = new AtomicBoolean();
        private final BooleanSupplier owner;
        private volatile HttpURLConnection connection;
        private volatile Thread thread;
        private volatile boolean timedOut;
        private Job(BooleanSupplier owner) { this.owner = owner; }
        public boolean live() {
            if(closed.get())return false;
            try { if(owner.getAsBoolean())return !closed.get(); } catch (RuntimeException ignored) {}
            close();return false;
        }
        public void requireLive() throws java.io.IOException { if (timedOut || !live()) throw new java.io.IOException("Request cancelled"); }
        @Override public synchronized void close() {
            closed.set(true);
            HttpURLConnection c = connection; if (c != null) c.disconnect();
            Thread t = thread; if (t != null) t.interrupt();
        }
        private synchronized void attach() { thread = Thread.currentThread(); }
        private synchronized void detach() { thread = null; }
        private synchronized void timeout() { if (thread == null) return; timedOut = true; HttpURLConnection c = connection; if (c != null) c.disconnect(); thread.interrupt(); }
    }

    public static String normalizeBase(String raw, int protocol) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("API URL is required");
        if (!value.contains("://")) value = "https://" + value;
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        if (protocol == OPENAI && value.toLowerCase(java.util.Locale.ROOT).endsWith("/chat/completions")) value = value.substring(0, value.length() - 17);
        if (protocol == GEMINI && value.endsWith("/openai")) value = value.substring(0, value.length() - 7);
        validateUrl(value);
        try { if (new URI(value).getRawQuery() != null) throw new IllegalArgumentException("API base must not contain a query"); } catch (java.net.URISyntaxException impossible) { throw new IllegalArgumentException("Invalid API URL"); }
        return value;
    }

    private static void validateUrl(String value) {
        try {
            URI uri = new URI(value);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getHost().isEmpty() || uri.getUserInfo() != null || uri.getFragment() != null) throw new IllegalArgumentException("Invalid API URL");
        } catch (java.net.URISyntaxException e) { throw new IllegalArgumentException("Invalid API URL"); }
    }

    private static String clean(String s, int max) {
        s = s == null ? "" : s.trim();
        if (s.length() > max || s.indexOf('\r') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid configuration");
        return s;
    }

    public static Map<String, String> headers(Profile p) {
        Map<String, String> headers = new LinkedHashMap<>(); headers.put("Content-Type", "application/json");
        if (p.protocol == CLAUDE) { headers.put("x-api-key", p.key); headers.put("anthropic-version", "2023-06-01"); }
        else if (p.protocol == GEMINI) headers.put("x-goog-api-key", p.key);
        else headers.put("Authorization", "Bearer " + p.key);
        return headers;
    }

    public static Request models(Profile p) { if (p.key.isEmpty()) throw new IllegalArgumentException("API key is required"); return new Request(p.base + "/models", "GET", null, headers(p), false, p.protocol, 20000); }

    public static Request chat(Profile p, List<Message> messages, boolean stream) {
        p.requireCredentials();
        if (messages == null || messages.isEmpty() || messages.size() > 34) throw new IllegalArgumentException("Invalid conversation");
        JsonObject body = new JsonObject(); JsonArray conversation = new JsonArray(); StringBuilder system = new StringBuilder();
        int total = 0;
        for (Message m : messages) {
            total += m.text.length(); if (total > 65536) throw new IllegalArgumentException("Conversation is too long");
            if (m.role.equals("system") && p.protocol != OPENAI) { if (system.length() > 0) system.append('\n'); system.append(m.text); continue; }
            JsonObject item = new JsonObject();
            item.addProperty("role", p.protocol == GEMINI && m.role.equals("assistant") ? "model" : m.role);
            if (p.protocol == GEMINI) {
                JsonArray parts = new JsonArray(); JsonObject text = new JsonObject(); text.addProperty("text", m.text); parts.add(text);
                if (m.image != null) { JsonObject image = new JsonObject(), inline = new JsonObject(); inline.addProperty("mimeType", m.mime); inline.addProperty("data", encode64(m.image)); image.add("inlineData", inline); parts.add(image); }
                item.add("parts", parts);
            } else if (m.image == null) item.addProperty("content", m.text);
            else {
                JsonArray parts = new JsonArray(); JsonObject text = new JsonObject(); text.addProperty("type", "text"); text.addProperty("text", m.text); parts.add(text);
                JsonObject image = new JsonObject();
                if (p.protocol == CLAUDE) { image.addProperty("type", "image"); JsonObject source = new JsonObject(); source.addProperty("type", "base64"); source.addProperty("media_type", m.mime); source.addProperty("data", encode64(m.image)); image.add("source", source); }
                else { image.addProperty("type", "image_url"); JsonObject url = new JsonObject(); url.addProperty("url", "data:" + m.mime + ";base64," + encode64(m.image)); image.add("image_url", url); }
                parts.add(image); item.add("content", parts);
            }
            conversation.add(item);
        }
        String url;
        if (p.protocol == GEMINI) {
            body.add("contents", conversation);
            if (system.length() > 0) { JsonObject instruction = new JsonObject(), text = new JsonObject(); JsonArray parts = new JsonArray(); text.addProperty("text", system.toString()); parts.add(text); instruction.add("parts", parts); body.add("systemInstruction", instruction); }
            JsonObject generation = new JsonObject(); generation.addProperty("maxOutputTokens", 4096); if (finite(p.temperature)) generation.addProperty("temperature", p.temperature); body.add("generationConfig", generation);
            String model = p.model.startsWith("models/") ? p.model.substring(7) : p.model;
            url = p.base + "/models/" + encode(model) + (stream ? ":streamGenerateContent?alt=sse" : ":generateContent");
        } else {
            body.addProperty("model", p.model); body.add("messages", conversation); body.addProperty("stream", stream);
            if (p.protocol == CLAUDE) {
                body.addProperty("max_tokens", 4096); if (system.length() > 0) body.addProperty("system", system.toString());
                if (p.reasoning) { JsonObject thinking = new JsonObject(); thinking.addProperty("type", "enabled"); thinking.addProperty("budget_tokens", 1024); body.add("thinking", thinking); }
                else if (finite(p.temperature)) body.addProperty("temperature", p.temperature);
            } else {
                if (finite(p.temperature) && supportsTemperature(p.model)) body.addProperty("temperature", p.temperature);
                if(!p.reasoning)NiagramXfReasoning.disable(body,p.base,p.model);
            }
            url = p.base + (p.protocol == CLAUDE ? "/messages" : "/chat/completions");
        }
        return new Request(url, "POST", body.toString(), headers(p), stream, p.protocol, 60000);
    }

    public static boolean supportsTemperature(String model) { String m = model.toLowerCase(java.util.Locale.ROOT); return !(m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.startsWith("gpt-5") || m.startsWith("gpt-6")); }
    private static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }
    public static String encode(String text) { try { return URLEncoder.encode(text, "UTF-8").replace("+", "%20"); } catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); } }
    public static String encode64(byte[] data) {
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        char[] result = new char[((data.length + 2) / 3) * 4]; int out = 0;
        for (int i = 0; i < data.length; i += 3) {
            int count = Math.min(3, data.length - i), word = (data[i] & 255) << 16;
            if (count > 1) word |= (data[i + 1] & 255) << 8; if (count > 2) word |= data[i + 2] & 255;
            result[out++] = alphabet[(word >>> 18) & 63]; result[out++] = alphabet[(word >>> 12) & 63];
            result[out++] = count > 1 ? alphabet[(word >>> 6) & 63] : '='; result[out++] = count > 2 ? alphabet[word & 63] : '=';
        }
        return new String(result);
    }

    public static String parseText(String json, int protocol, boolean delta) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject(); StringBuilder result = new StringBuilder();
        if (protocol == GEMINI) {
            JsonArray candidates = array(root, "candidates"); if (candidates.size() == 0) return "";
            JsonObject content = object(candidates.get(0).getAsJsonObject(), "content");
            for (JsonElement e : array(content, "parts")) { JsonObject p = e.getAsJsonObject(); if (!bool(p, "thought")) result.append(string(p, "text")); }
        } else if (protocol == CLAUDE) {
            if (delta) { JsonObject d = object(root, "delta"); if ("text_delta".equals(string(d, "type"))) result.append(string(d, "text")); }
            else for (JsonElement e : array(root, "content")) { JsonObject p = e.getAsJsonObject(); if ("text".equals(string(p, "type"))) result.append(string(p, "text")); }
        } else {
            JsonArray choices = array(root, "choices"); if (choices.size() == 0) return "";
            JsonElement content = object(choices.get(0).getAsJsonObject(), delta ? "delta" : "message").get("content");
            if (content != null && content.isJsonPrimitive()) result.append(content.getAsString());
            else if (content != null && content.isJsonArray()) for (JsonElement e : content.getAsJsonArray()) if (e.isJsonObject()) result.append(string(e.getAsJsonObject(), "text"));
        }
        if (result.length() > MAX_REPLY) throw new IllegalArgumentException("Response is too large");
        return delta?result.toString():NiagramXfReasoning.strip(result.toString());
    }

    public static List<String> parseModels(String json, int protocol) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject(); JsonArray data = array(root, protocol == GEMINI ? "models" : "data");
        java.util.TreeSet<String> ids = new java.util.TreeSet<>();
        for (JsonElement e : data) if (e.isJsonObject()) { String id = string(e.getAsJsonObject(), protocol == GEMINI ? "name" : "id"); if (id.startsWith("models/")) id = id.substring(7); if (!id.isEmpty() && id.length() <= 256) ids.add(id); if (ids.size() >= 5000) break; }
        return new ArrayList<>(ids);
    }

    public static Job execute(Request request, BooleanSupplier owner, Callback callback) { return execute(request, owner, callback, NiagramXfApi::http); }
    public static Job execute(Request request, BooleanSupplier owner, Callback callback, Transport transport) {
        if (request == null || owner == null || callback == null || transport == null) throw new IllegalArgumentException();
        Job job = new Job(owner);
        AtomicBoolean terminal = new AtomicBoolean();
        Callback once = new Callback() {
            public void chunk(String text) { if (!terminal.get() && !job.timedOut && job.live()) callback.chunk(text); }
            public void complete(String text, String error) { if (job.live() && terminal.compareAndSet(false, true)) callback.complete(text, error); }
        };
        try { WORK.execute(() -> {
            job.attach();
            java.util.concurrent.ScheduledFuture<?> timeout = TIMEOUTS.schedule(job::timeout, request.timeoutMs + 15000L, TimeUnit.MILLISECONDS);
            try {
                job.requireLive();
                Callback guarded = new Callback() { public void chunk(String text) { once.chunk(text); } public void complete(String text, String error) {} };
                Reply reply = transport.execute(request, job, guarded); job.requireLive();
                if (reply.status < 200 || reply.status >= 300) once.complete(null, "HTTP " + reply.status);
                else once.complete(reply.body, null);
            } catch (Exception e) { once.complete(null, job.timedOut ? "Request timed out" : e instanceof IllegalArgumentException ? "Invalid service response" : "Request failed"); }
            finally { timeout.cancel(false); job.detach(); HttpURLConnection c = job.connection; job.connection = null; if (c != null) c.disconnect(); Thread.interrupted(); }
        }); } catch (java.util.concurrent.RejectedExecutionException e) { once.complete(null, "Too many active requests"); }
        return job;
    }

    private static Reply http(Request request, Job job, Callback callback) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URI(request.url).toURL().openConnection(); job.connection = connection;
        connection.setConnectTimeout(15000); connection.setReadTimeout(request.timeoutMs); connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(request.method); for (Map.Entry<String,String> header : request.headers.entrySet()) connection.setRequestProperty(header.getKey(), header.getValue());
        job.requireLive();
        if (request.body != null) { byte[] body = request.body.getBytes(StandardCharsets.UTF_8); if (body.length > 24 * 1024 * 1024) throw new IllegalArgumentException("Request is too large"); connection.setDoOutput(true); connection.setFixedLengthStreamingMode(body.length); try (OutputStream output = connection.getOutputStream()) { for (int at = 0; at < body.length; at += 8192) { job.requireLive(); output.write(body, at, Math.min(8192, body.length - at)); } } }
        int status = connection.getResponseCode(); InputStream input = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
        if (input == null) return new Reply(status, "");
        input = new java.io.FilterInputStream(input) {
            private int remaining = MAX_RESPONSE_BYTES;
            @Override public int read(byte[] b, int off, int len) throws java.io.IOException { job.requireLive(); int n = super.read(b, off, Math.min(len, remaining + 1)); if (n > 0 && (remaining -= n) < 0) throw new java.io.IOException("Response is too large"); return n; }
            @Override public int read() throws java.io.IOException { job.requireLive(); int value = super.read(); if (value >= 0 && --remaining < 0) throw new java.io.IOException("Response is too large"); return value; }
        };
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(request.timeoutMs);
        if (request.stream && status >= 200 && status < 300) {
            StringBuilder full = new StringBuilder(); int bytes = 0;NiagramXfReasoning.Filter filter=new NiagramXfReasoning.Filter();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line; while ((line = reader.readLine()) != null) {
                    job.requireLive(); if (System.nanoTime() > deadline) throw new java.io.IOException("Timeout");
                    bytes += line.length(); if (bytes > MAX_RESPONSE_BYTES) throw new java.io.IOException("Response is too large");
                    if (!line.startsWith("data:")) continue; String data = line.substring(5).trim(); if (data.equals("[DONE]")) break;
                    if (data.isEmpty()) continue; String delta = filter.feed(parseText(data, request.protocol, true));
                    if (full.length() + delta.length() > MAX_REPLY) throw new java.io.IOException("Response is too large");
                    full.append(delta); if (!delta.isEmpty()) callback.chunk(full.toString());
                }
            }
            String tail=filter.flush();if(full.length()+tail.length()>MAX_REPLY)throw new java.io.IOException("Response is too large");full.append(tail);return new Reply(status, full.toString());
        }
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count; while ((count = stream.read(buffer)) != -1) { job.requireLive(); if (System.nanoTime() > deadline || output.size() + count > MAX_RESPONSE_BYTES) throw new java.io.IOException("Response exceeded limits"); output.write(buffer, 0, count); }
            return new Reply(status, output.toString(StandardCharsets.UTF_8.name()));
        }
    }

    public static JsonObject object(JsonObject root, String key) { JsonElement e = root.get(key); return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject(); }
    public static JsonArray array(JsonObject root, String key) { JsonElement e = root.get(key); return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray(); }
    public static String string(JsonObject root, String key) { JsonElement e = root.get(key); return e != null && e.isJsonPrimitive() ? e.getAsString() : ""; }
    private static boolean bool(JsonObject root, String key) { JsonElement e = root.get(key); return e != null && e.isJsonPrimitive() && e.getAsBoolean(); }
}

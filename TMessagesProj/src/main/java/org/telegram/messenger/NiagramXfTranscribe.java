package org.telegram.messenger;

import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.widget.Toast;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.TranscribeButton;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Explicit external STT for unprotected, already downloaded ordinary voice/round messages. */
public final class NiagramXfTranscribe {
    public static final int AUTO = 0, TELEGRAM = 1, WORKERS = 2, GEMINI = 3, OPENAI = 4;
    public static final int CHAT_AUDIO = 0, TRANSCRIPTIONS = 1;
    public static final int MAX_AUDIO = 16 * 1024 * 1024, MAX_RESPONSE = 2 * 1024 * 1024;
    public static final int TIMEOUT_MS = 120000;
    public static final String PROVIDER = "TranscribeProvider", EXTERNAL_AUTO = "TranscribeExternalAuto";
    public static final String CF_ACCOUNT = "TranscribeProviderCfAccountID", CF_TOKEN = "TranscribeProviderCfApiToken";
    public static final String GEMINI_KEY = "TranscribeProviderGeminiApiKey", GEMINI_PROMPT = "TranscribeProviderGeminiPrompt";
    public static final String GEMINI_MODEL = "TranscribeProviderGeminiModel";
    public static final String OPENAI_BASE = "TranscribeProviderOpenAiApiBase", OPENAI_MODEL = "TranscribeProviderOpenAiModel";
    public static final String OPENAI_KEY = "TranscribeProviderOpenAiApiKey", OPENAI_PROMPT = "TranscribeProviderOpenAiPrompt";
    public static final String OPENAI_PROTOCOL = "TranscribeProviderOpenAiProtocol";
    public static final String DEFAULT_GEMINI_MODEL = "gemini-flash-latest";
    public static final String DEFAULT_PROMPT = "Your task is to create a detailed, verbatim transcription of the provided audio, formatted like closed captions for the hard of hearing. Follow these instructions strictly:\n\n"
            + "1.  **Transcribe Speech:** Transcribe all spoken dialogue verbatim. Do NOT include speaker names or labels (like \"Speaker 1:\", \"Person A:\", etc.).\n"
            + "2.  **Include Sounds:** Include relevant non-speech sounds, actions, and descriptions in square brackets `[]`.\n"
            + "3.  **Format Sounds:** Place bracketed sound descriptions on their own line when they occur between dialogue segments, or inline within the dialogue when appropriate.\n"
            + "4.  **Output Only:** Output ONLY the formatted transcription. Do not include any introductory text, explanations, or anything other than the transcription.\n\n"
            + "**Example Output Format:**\n"
            + "[footsteps approaching]\nDid you hear that?\n[distant siren wailing]\nHear what? I didn't hear anything except that siren.\n"
            + "No, before that. A kind of scraping sound. [chair creaks]\n[sighs] You're probably just imagining things again.\n"
            + "[knocking on door]\nSee! I told you!";
    private static final Gson GSON = new Gson();
    private static final ConcurrentHashMap<String, Job> JOBS = new ConcurrentHashMap<>();
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), r -> { Thread t = new Thread(r, "Niagram-XF-STT"); t.setDaemon(true); return t; });
    private static final java.util.concurrent.ScheduledExecutorService WATCH = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Niagram-XF-STT-watch"); t.setDaemon(true); return t;
    });

    private NiagramXfTranscribe() {}

    private static String text(SharedPreferences p, String key, String fallback) {
        try { String value = p.getString(key, fallback); return value == null ? fallback : value.trim(); }
        catch (ClassCastException ignored) { return fallback; }
    }
    private static int integer(SharedPreferences p, String key, int fallback) {
        try { return p.getInt(key, fallback); } catch (ClassCastException ignored) { return fallback; }
    }
    private static boolean bool(SharedPreferences p, String key) {
        try { return p.getBoolean(key, false); } catch (ClassCastException ignored) { return false; }
    }

    public static final class Profile {
        public final int provider, protocol;
        public final String base, model, key, prompt, account;
        public Profile(int provider, int protocol, String base, String model, String key, String prompt, String account) {
            if (provider < WORKERS || provider > OPENAI) throw new IllegalArgumentException("Select an external speech provider");
            if (protocol != CHAT_AUDIO && protocol != TRANSCRIPTIONS) throw new IllegalArgumentException("Unknown audio protocol");
            this.provider = provider; this.protocol = protocol;
            this.key = headerValue(key, 4096);
            this.model = headerValue(model, 256);
            this.account = headerValue(account, 128);
            this.prompt = prompt == null || prompt.trim().isEmpty() ? DEFAULT_PROMPT : prompt.trim();
            if (this.prompt.length() > 8192 || this.prompt.indexOf('\0') >= 0) throw new IllegalArgumentException("Speech prompt is too long");
            if (this.key.isEmpty()) throw new IllegalArgumentException("Speech provider credentials are missing");
            if (provider == OPENAI) {
                this.base = normalizeBase(base);
                if (this.model.isEmpty()) throw new IllegalArgumentException("Speech model is required");
            } else {
                this.base = "";
                if (provider == WORKERS && !this.account.matches("[A-Za-z0-9_-]{1,128}")) throw new IllegalArgumentException("Invalid Cloudflare account ID");
                if (provider == GEMINI && !this.model.matches("[A-Za-z0-9_.-]{1,256}")) throw new IllegalArgumentException("Invalid Gemini model");
            }
        }
        boolean same(Profile other) {
            return other != null && provider == other.provider && protocol == other.protocol && base.equals(other.base)
                    && model.equals(other.model) && key.equals(other.key) && prompt.equals(other.prompt) && account.equals(other.account);
        }
    }

    private static Profile configured(SharedPreferences p, int provider) {
        if (provider == WORKERS) return new Profile(provider, CHAT_AUDIO, "", "", text(p, CF_TOKEN, ""), "", text(p, CF_ACCOUNT, ""));
        if (provider == GEMINI) {
            String key = text(p, GEMINI_KEY, "");
            if (key.isEmpty()) {
                for (String candidate : text(p, "LlmProviderGeminiKey", "").split(",")) if (!candidate.trim().isEmpty()) { key = candidate.trim(); break; }
            }
            return new Profile(provider, CHAT_AUDIO, "", text(p, GEMINI_MODEL, DEFAULT_GEMINI_MODEL), key, text(p, GEMINI_PROMPT, ""), "");
        }
        return new Profile(provider, integer(p, OPENAI_PROTOCOL, CHAT_AUDIO), text(p, OPENAI_BASE, ""), text(p, OPENAI_MODEL, ""), text(p, OPENAI_KEY, ""), text(p, OPENAI_PROMPT, ""), "");
    }

    /** Native106 is the default. Auto external resolution requires its own explicit opt-in. */
    static Profile resolve(SharedPreferences p, boolean premium) {
        int provider = integer(p, PROVIDER, AUTO);
        if (provider >= WORKERS && provider <= OPENAI) return configured(p, provider);
        if (provider != AUTO || premium || !bool(p, EXTERNAL_AUTO)) return null;
        for (int candidate : new int[]{GEMINI, OPENAI, WORKERS}) {
            try { return configured(p, candidate); } catch (IllegalArgumentException ignored) {}
        }
        return null;
    }

    public static boolean eligible(MessageObject message) {
        if (message == null || message.messageOwner == null || !(message.isVoice() || message.isRoundVideo())
                || !message.isSent() || message.getId() <= 0 || message.isNiagramDeleted() || message.deleted
                || message.isQuickReply() || message.isRepostPreview || message.isSponsored()
                || message.isVoiceOnce() || message.isRoundOnce() || message.isSecretMedia() || message.isEphemeralAndNotWelcome()
                || message.messageOwner instanceof TLRPC.TL_message_secret || message.messageOwner.noforwards
                || message.messageOwner.ttl != 0 || message.messageOwner.ttl_period != 0
                || MessageObject.getMedia(message.messageOwner) == null || MessageObject.getMedia(message.messageOwner).ttl_seconds != 0
                || MessageObject.getMedia(message.messageOwner) instanceof TLRPC.TL_messageMediaWebPage
                || DialogObject.isEncryptedDialog(message.getDialogId()) || message.getDocument() == null) return false;
        int account = message.currentAccount;
        long dialog = message.getDialogId();
        return NiagramRestrictedAccess.canExport(account, dialog) && NiagramRestrictedAccess.canViewDialog(account, dialog)
                && !NiagramDialogFlags.isHidden(account, dialog);
    }

    public static boolean enabled(MessageObject message) {
        if (!eligible(message)) return false;
        try {
            return resolve(NiagramXfConfig.global(), UserConfig.getInstance(message.currentAccount).isPremium()) != null;
        } catch (IllegalArgumentException ignored) { return false; }
    }

    private static String position(MessageObject message) {
        return message.currentAccount + ":" + message.getDialogId() + ":" + message.getId();
    }
    public static boolean isRunning(MessageObject message) {
        if (message == null) return false;
        Job job = JOBS.get(position(message));
        return job != null && !job.cancelled;
    }
    public static void cancel(MessageObject message) {
        if (message == null) return;
        Job job = JOBS.remove(position(message));
        if (job != null) { job.stop(); changed(message); }
    }

    /** Called only by an explicit native transcribe-button tap; never downloads a file. */
    public static boolean tryHandle(MessageObject message, boolean open, BooleanSupplier scene) {
        if (message == null) return false;
        if (isRunning(message)) { cancel(message); return true; }
        if (!open || !eligible(message)) return false;
        if (message.messageOwner.voiceTranscriptionFinal && message.messageOwner.voiceTranscription != null
                && !message.messageOwner.voiceTranscription.isEmpty()) return false; // Native cached text opening remains native.
        final Profile profile;
        try { profile = resolve(NiagramXfConfig.global(), UserConfig.getInstance(message.currentAccount).isPremium()); }
        catch (IllegalArgumentException invalid) { error(invalid.getMessage()); return true; }
        if (profile == null) return false;
        File file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        if ((file == null || !file.isFile()) && message.messageOwner.attachPath != null && !message.messageOwner.attachPath.isEmpty()) file = new File(message.messageOwner.attachPath);
        if (file == null || !file.isFile() || !file.canRead()) { error("ابتدا پیام صوتی را دانلود کنید."); return true; }
        if (file.length() <= 0 || file.length() > MAX_AUDIO) { error("فایل صوتی باید حداکثر ۱۶ مگابایت باشد."); return true; }
        final Job job = new Job(message, profile, scene);
        if (JOBS.putIfAbsent(job.position, job) != null) return true;
        final File input = file;
        changed(message);
        try {
            job.watch = WATCH.scheduleAtFixedRate(() -> {
                if (!job.ownerLive() || System.nanoTime() >= job.deadline) {
                    job.timedOut = System.nanoTime() >= job.deadline;
                    job.stop();
                }
            }, 250, 250, TimeUnit.MILLISECONDS);
            WORK.execute(() -> execute(job, input));
        } catch (RuntimeException busy) {
            JOBS.remove(job.position, job); job.stop(); changed(message); error("درخواست‌های تبدیل گفتار در حال اجرا هستند؛ دوباره تلاش کنید.");
        }
        return true;
    }

    private static final class Job {
        final MessageObject message;
        final TLRPC.Message original;
        final Profile profile;
        final BooleanSupplier scene;
        final NiagramRestrictedAccess.Token token;
        final long documentId;
        final int editDate;
        final int selectedProvider;
        final boolean externalAuto;
        final String position;
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        volatile boolean cancelled, timedOut;
        volatile HttpURLConnection connection;
        volatile Thread thread;
        volatile ScheduledFuture<?> watch;
        Job(MessageObject message, Profile profile, BooleanSupplier scene) {
            this.message = message; this.original = message.messageOwner; this.profile = profile; this.scene = scene;
            token = NiagramRestrictedAccess.capture(message.currentAccount);
            documentId = message.getDocument().id; editDate = message.messageOwner.edit_date;
            selectedProvider = integer(NiagramXfConfig.global(), PROVIDER, AUTO);
            externalAuto = bool(NiagramXfConfig.global(), EXTERNAL_AUTO);
            position = NiagramXfTranscribe.position(message);
        }
        boolean ownerLive() {
            try {
                return NiagramRestrictedAccess.current(token) && eligible(message) && message.messageOwner == original
                        && position.equals(NiagramXfTranscribe.position(message))
                        && message.messageOwner.edit_date == editDate && message.getDocument().id == documentId
                        && selectedProvider == integer(NiagramXfConfig.global(), PROVIDER, AUTO)
                        && externalAuto == bool(NiagramXfConfig.global(), EXTERNAL_AUTO)
                        && scene.getAsBoolean() && profile.same(resolve(NiagramXfConfig.global(), UserConfig.getInstance(message.currentAccount).isPremium()));
            } catch (RuntimeException stale) { return false; }
        }
        void check() throws IOException {
            if (cancelled || Thread.currentThread().isInterrupted() || !ownerLive() || System.nanoTime() >= deadline) throw new IOException("Speech request cancelled or expired");
        }
        void stop() {
            final HttpURLConnection c;
            synchronized (this) {
                cancelled = true;
                c = connection;
                Thread t = thread; if (t != null) t.interrupt();
            }
            if (c != null) c.disconnect();
            ScheduledFuture<?> w = watch; if (w != null) w.cancel(false);
        }
    }

    private static void execute(Job job, File file) {
        job.thread = Thread.currentThread();
        String result = null, failure = null;
        try {
            job.check();
            long sourceLength = file.length(), sourceModified = file.lastModified();
            if (sourceLength <= 0 || sourceLength > MAX_AUDIO) throw new IOException("Audio file exceeds 16 MiB");
            byte[] wav = decodeWav(file, job);
            if (file.length() != sourceLength || file.lastModified() != sourceModified) throw new IOException("Audio file changed during decoding");
            job.check();
            Payload payload = payload(job.profile, wav, "audio/wav");
            HttpURLConnection connection = (HttpURLConnection) new java.net.URL(payload.url).openConnection();
            job.connection = connection;
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000); connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", payload.contentType);
            if (job.profile.provider == GEMINI) connection.setRequestProperty("x-goog-api-key", job.profile.key);
            else connection.setRequestProperty("Authorization", "Bearer " + job.profile.key);
            connection.setFixedLengthStreamingMode(payload.length());
            try (OutputStream stream = new BufferedOutputStream(connection.getOutputStream(), 16384)) { payload.write(stream, job::check); }
            job.check();
            int status = connection.getResponseCode();
            InputStream source = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            String response;
            try (InputStream stream = source) { response = readResponse(stream, job::check); }
            job.check();
            if (status < 200 || status >= 300) throw new IOException("Speech provider HTTP " + status);
            result = NiagramRustBridge.normalizeTranscript(parseResponse(job.profile, response));
        } catch (Exception failed) {
            if (job.timedOut) failure = "مهلت ۱۲۰ ثانیه‌ای تبدیل گفتار تمام شد.";
            else if (!job.cancelled) failure = failed instanceof IOException || failed instanceof IllegalArgumentException ? failed.getMessage() : "قالب صوتی یا پاسخ سرویس پشتیبانی نشد.";
        } finally {
            HttpURLConnection c = job.connection; if (c != null) c.disconnect();
            job.connection = null;
            ScheduledFuture<?> w = job.watch; if (w != null) w.cancel(false);
            synchronized (job) {
                job.thread = null;
                Thread.interrupted();
            }
        }
        final String text = result, issue = failure;
        AndroidUtilities.runOnUIThread(() -> {
            boolean stillOwned = job.ownerLive();
            JOBS.remove(job.position, job);
            if (!stillOwned) {
                if (NiagramRestrictedAccess.current(job.token)) changed(job.message);
                return;
            }
            if (text != null && !job.cancelled) {
                TLRPC.Message message = job.message.messageOwner;
                message.voiceTranscription = text;
                message.voiceTranscriptionId = 0; // Local result has no Telegram server transcription ID/rating entitlement.
                message.voiceTranscriptionOpen = true; message.voiceTranscriptionFinal = true;
                TranscribeButton.openVideoTranscription(job.message);
                MessagesStorage.getInstance(job.message.currentAccount).updateMessageVoiceTranscription(job.message.getDialogId(), job.message.getId(), text, message, job::ownerLive);
                NotificationCenter.getInstance(job.message.currentAccount).postNotificationName(NotificationCenter.voiceTranscriptionUpdate,
                        job.message, (Long) 0L, text, (Boolean) true, (Boolean) true);
            } else {
                changed(job.message);
                if (issue != null) error(issue.replace(job.profile.key, "[redacted]"));
            }
        });
    }

    private static void changed(MessageObject message) {
        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getInstance(message.currentAccount).postNotificationName(NotificationCenter.voiceTranscriptionUpdate, message));
    }
    private static void error(String issue) {
        String safe = issue == null ? "تبدیل گفتار ناموفق بود." : issue;
        if (safe.length() > 300) safe = safe.substring(0, 300);
        final String message = safe;
        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ApplicationLoader.applicationContext, message, Toast.LENGTH_LONG).show());
    }

    private static String headerValue(String value, int max) {
        value = value == null ? "" : value.trim();
        if (value.length() > max || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid speech provider configuration");
        return value;
    }
    static String normalizeBase(String value) {
        value = headerValue(value, 4096);
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        for (String suffix : new String[]{"/chat/completions", "/audio/transcriptions"}) if (value.endsWith(suffix)) value = value.substring(0, value.length() - suffix.length());
        try {
            URI uri = new URI(value);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) throw new IllegalArgumentException("Invalid speech API URL");
        } catch (java.net.URISyntaxException invalid) { throw new IllegalArgumentException("Invalid speech API URL"); }
        return value;
    }

    interface Check { void run() throws IOException; }
    static final class Payload {
        final String url, contentType;
        final byte[] prefix, audio, suffix;
        final boolean base64;
        Payload(String url, String contentType, String prefix, byte[] audio, String suffix, boolean base64) {
            this.url = url; this.contentType = contentType; this.prefix = prefix.getBytes(StandardCharsets.UTF_8);
            this.audio = audio; this.suffix = suffix.getBytes(StandardCharsets.UTF_8); this.base64 = base64;
        }
        long length() { return prefix.length + (base64 ? ((audio.length + 2L) / 3L) * 4L : audio.length) + suffix.length; }
        void write(OutputStream stream, Check check) throws IOException {
            check.run(); stream.write(prefix);
            if (base64) writeBase64(audio, stream, check);
            else for (int offset = 0; offset < audio.length; offset += 16384) { check.run(); stream.write(audio, offset, Math.min(16384, audio.length - offset)); }
            stream.write(suffix); check.run();
        }
    }

    static Payload payload(Profile profile, byte[] wav, String mime) {
        if (!"audio/wav".equals(mime) || !isPcmWav(wav)) throw new IllegalArgumentException("Input must be a real PCM16 WAV");
        String prompt = GSON.toJson(profile.prompt), model = GSON.toJson(profile.model);
        if (profile.provider == WORKERS) return new Payload("https://api.cloudflare.com/client/v4/accounts/" + profile.account + "/ai/run/@cf/openai/whisper-large-v3-turbo", "application/json", "{\"audio\":\"", wav, "\"}", true);
        if (profile.provider == GEMINI) return new Payload("https://generativelanguage.googleapis.com/v1beta/models/" + profile.model + ":generateContent", "application/json",
                "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":" + prompt + "},{\"inlineData\":{\"mimeType\":\"audio/wav\",\"data\":\"", wav, "\"}}]}]}", true);
        if (profile.protocol == TRANSCRIPTIONS) {
            String boundary = "NiagramXf" + UUID.randomUUID().toString().replace("-", "");
            String prefix = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n" + profile.model
                    + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\n" + profile.prompt
                    + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"response_format\"\r\n\r\njson"
                    + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"audio.wav\"\r\nContent-Type: audio/wav\r\n\r\n";
            return new Payload(profile.base + "/audio/transcriptions", "multipart/form-data; boundary=" + boundary, prefix, wav, "\r\n--" + boundary + "--\r\n", false);
        }
        String modalities = profile.model.toLowerCase(java.util.Locale.ROOT).startsWith("gpt") ? ",\"modalities\":[\"text\"]" : "";
        return new Payload(profile.base + "/chat/completions", "application/json", "{\"model\":" + model
                + ",\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":" + prompt
                + "},{\"type\":\"input_audio\",\"input_audio\":{\"format\":\"wav\",\"data\":\"", wav, "\"}}]}]" + modalities + "}", true);
    }

    static void writeBase64(byte[] data, OutputStream target, Check check) throws IOException {
        final byte[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".getBytes(StandardCharsets.US_ASCII);
        byte[] buffer = new byte[16384]; int used = 0;
        for (int i = 0; i < data.length; i += 3) {
            if (used == buffer.length) { check.run(); target.write(buffer); used = 0; }
            int a = data[i] & 255, b = i + 1 < data.length ? data[i + 1] & 255 : 0, c = i + 2 < data.length ? data[i + 2] & 255 : 0;
            buffer[used++] = alphabet[a >>> 2]; buffer[used++] = alphabet[(a & 3) << 4 | b >>> 4];
            buffer[used++] = i + 1 < data.length ? alphabet[(b & 15) << 2 | c >>> 6] : (byte) '=';
            buffer[used++] = i + 2 < data.length ? alphabet[c & 63] : (byte) '=';
        }
        check.run(); target.write(buffer, 0, used);
    }

    static String parseResponse(Profile profile, String body) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            String result = "";
            if (profile.provider == WORKERS) {
                if (!root.has("success") || !root.get("success").getAsBoolean()) throw new IOException("Workers AI returned an error");
                result = root.getAsJsonObject("result").get("text").getAsString();
            } else if (profile.provider == GEMINI) {
                JsonArray candidates = root.getAsJsonArray("candidates");
                JsonObject first = candidates.get(0).getAsJsonObject();
                JsonArray parts = first.getAsJsonObject("content").getAsJsonArray("parts");
                StringBuilder text = new StringBuilder();
                for (JsonElement part : parts) if (part.isJsonObject() && part.getAsJsonObject().has("text")
                        && !(part.getAsJsonObject().has("thought") && part.getAsJsonObject().get("thought").getAsBoolean())) text.append(part.getAsJsonObject().get("text").getAsString());
                result = text.toString();
            } else if (profile.protocol == TRANSCRIPTIONS) result = root.get("text").getAsString();
            else {
                JsonElement content = root.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content");
                if (content.isJsonPrimitive()) result = content.getAsString();
                else if (content.isJsonArray()) {
                    StringBuilder text = new StringBuilder();
                    for (JsonElement part : content.getAsJsonArray()) if (part.isJsonObject() && part.getAsJsonObject().has("text")) text.append(part.getAsJsonObject().get("text").getAsString());
                    result = text.toString();
                }
            }
            result = result.trim();
            if (result.isEmpty() || result.length() > 262144) throw new IOException("Speech provider returned no usable transcription");
            return result;
        } catch (RuntimeException malformed) { throw new IOException("Speech provider returned an invalid response"); }
    }

    static String readResponse(InputStream input, Check check) throws IOException {
        if (input == null) throw new IOException("Speech provider returned an empty response");
        ByteArrayOutputStream result = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) {
            check.run(); if (result.size() + count > MAX_RESPONSE) throw new IOException("Speech response is too large");
            result.write(buffer, 0, count);
        }
        return new String(result.toByteArray(), StandardCharsets.UTF_8);
    }

    private static byte[] decodeWav(File input, Job job) throws IOException {
        MediaExtractor extractor = new MediaExtractor(); MediaCodec decoder = null; boolean started = false;
        try {
            extractor.setDataSource(input.getAbsolutePath());
            MediaFormat format = null; String mime = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i); String kind = candidate.getString(MediaFormat.KEY_MIME);
                if (kind != null && kind.startsWith("audio/")) { extractor.selectTrack(i); format = candidate; mime = kind; break; }
            }
            if (format == null) throw new IOException("No decodable audio track");
            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            format.setInteger("pcm-encoding", AudioFormat.ENCODING_PCM_16BIT);
            decoder = MediaCodec.createDecoderByType(mime); decoder.configure(format, null, null, 0); decoder.start(); started = true;
            ByteArrayOutputStream pcm = new ByteArrayOutputStream(); MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            byte[] transfer = new byte[8192];
            while (!outputDone) {
                job.check();
                if (!inputDone) {
                    int index = decoder.dequeueInputBuffer(10000);
                    if (index >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(index);
                        if (buffer == null) throw new IOException("Audio decoder input unavailable");
                        buffer.clear(); int count = extractor.readSampleData(buffer, 0);
                        if (count < 0) { decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true; }
                        else { decoder.queueInputBuffer(index, 0, count, Math.max(0, extractor.getSampleTime()), 0); extractor.advance(); }
                    }
                }
                int index = decoder.dequeueOutputBuffer(info, 10000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat output = decoder.getOutputFormat();
                    sampleRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (output.containsKey("pcm-encoding") && output.getInteger("pcm-encoding") != AudioFormat.ENCODING_PCM_16BIT) throw new IOException("Decoder did not produce PCM16");
                } else if (index >= 0) {
                    try {
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                            if (pcm.size() + info.size > MAX_AUDIO - 44) throw new IOException("Decoded audio exceeds 16 MiB");
                            ByteBuffer buffer = decoder.getOutputBuffer(index);
                            if (buffer == null) throw new IOException("Audio decoder output unavailable");
                            buffer.position(info.offset); buffer.limit(info.offset + info.size);
                            while (buffer.hasRemaining()) { job.check(); int count = Math.min(buffer.remaining(), transfer.length); buffer.get(transfer, 0, count); pcm.write(transfer, 0, count); }
                        }
                        outputDone = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    } finally { decoder.releaseOutputBuffer(index, false); }
                }
            }
            return pcmWav(pcm.toByteArray(), sampleRate, channels);
        } catch (RuntimeException codecFailure) { throw new IOException("Audio decoder could not read this format", codecFailure); }
        finally {
            if (decoder != null) { try { if (started) decoder.stop(); } catch (RuntimeException ignored) {} decoder.release(); }
            extractor.release();
        }
    }

    static byte[] pcmWav(byte[] pcm, int sampleRate, int channels) {
        if (pcm == null || pcm.length == 0 || pcm.length > MAX_AUDIO - 44 || sampleRate < 8000 || sampleRate > 192000
                || channels < 1 || channels > 8 || pcm.length % (channels * 2) != 0) throw new IllegalArgumentException("Invalid or oversized PCM16 audio");
        ByteBuffer result = ByteBuffer.allocate(44 + pcm.length).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        result.put(new byte[]{'R','I','F','F'}).putInt(36 + pcm.length).put(new byte[]{'W','A','V','E','f','m','t',' '});
        result.putInt(16).putShort((short) 1).putShort((short) channels).putInt(sampleRate).putInt(sampleRate * channels * 2);
        result.putShort((short) (channels * 2)).putShort((short) 16).put(new byte[]{'d','a','t','a'}).putInt(pcm.length).put(pcm);
        return result.array();
    }
    static boolean isPcmWav(byte[] wav) {
        if (wav == null || wav.length < 46 || wav.length > MAX_AUDIO) return false;
        ByteBuffer b = ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int channels = b.getShort(22), rate = b.getInt(24), align = b.getShort(32);
        return channels >= 1 && channels <= 8 && rate >= 8000 && rate <= 192000 && align == channels * 2
                && b.getInt(28) == rate * channels * 2 && (wav.length - 44) % align == 0
                && b.getInt(0) == 0x46464952 && b.getInt(4) == wav.length - 8 && b.getInt(8) == 0x45564157
                && b.getInt(12) == 0x20746d66 && b.getInt(16) == 16 && b.getShort(20) == 1 && b.getShort(34) == 16
                && b.getInt(36) == 0x61746164 && b.getInt(40) == wav.length - 44;
    }
}

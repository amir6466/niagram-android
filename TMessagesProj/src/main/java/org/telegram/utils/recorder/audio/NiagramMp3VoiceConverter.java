package org.telegram.utils.recorder.audio;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.SystemClock;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Offline MP3 -> genuine mono Ogg/Opus. Never records a microphone or sends a message. */
public final class NiagramMp3VoiceConverter {
    public static final long MAX_INPUT_BYTES = 128L * 1024 * 1024;
    public static final long MAX_DURATION_US = 30L * 60 * 1000000;
    private static final long MAX_OUTPUT_BYTES = 16L * 1024 * 1024;
    private static final long MAX_WORK_MS = 5L * 60 * 1000;
    private static final int MAX_CODEC_BUFFER = 4 * 1024 * 1024;
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS,
            new SynchronousQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "NiagramMp3Voice");
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
    static { WORKER.allowCoreThreadTimeOut(true); }

    private NiagramMp3VoiceConverter() {}
    public interface Callback {
        void complete(Result result);
        void failed();
    }

    public static final class Result implements AutoCloseable {
        private final File file;
        private final long samples;
        private final byte[] waveform;
        private final AtomicBoolean owned = new AtomicBoolean(true);
        private Result(File file, long samples, byte[] waveform) {
            this.file = file; this.samples = samples; this.waveform = waveform.clone();
        }
        public File getFile() { return file; }
        public double getDurationSeconds() { return samples / 48000.0; }
        public byte[] getWaveform() { return waveform.clone(); }
        /** Call only when explicit native Send accepts ownership of the prepared file. */
        public void retainForSend() { owned.set(false); }
        @Override public void close() { if (owned.compareAndSet(true, false)) file.delete(); }
    }

    public static final class Job {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        public void cancel() { cancelled.set(true); }
        public boolean isCancelled() { return cancelled.get(); }
        private void check(long started) throws IOException {
            if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new IOException("Conversion cancelled");
            if (SystemClock.elapsedRealtime() - started > MAX_WORK_MS) throw new IOException("Conversion time limit reached");
        }
    }

    public static Job start(File source, File cacheDirectory, Callback callback) {
        if (source == null || cacheDirectory == null || callback == null) throw new IllegalArgumentException();
        Job job = new Job();
        try {
            WORKER.execute(() -> {
                Result result = null;
                try { result = convert(source, cacheDirectory, job); }
                catch (Exception failure) { /* UI reports a localized error, without exposing a private path. */ }
                final Result ready = result;
                AndroidUtilities.runOnUIThread(() -> {
                    if (job.isCancelled()) { if (ready != null) ready.close(); return; }
                    if (ready == null) callback.failed();
                    else {
                        try { callback.complete(ready); }
                        catch (RuntimeException failure) { ready.close(); throw failure; }
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            AndroidUtilities.runOnUIThread(() -> { if (!job.isCancelled()) callback.failed(); });
        }
        return job;
    }

    private static Result convert(File original, File directory, Job job) throws IOException {
        final long started = SystemClock.elapsedRealtime();
        final File source = original.getCanonicalFile();
        if (!source.isFile() || !source.canRead() || source.length() < 1 || source.length() > MAX_INPUT_BYTES) {
            throw new IOException("Invalid MP3 file");
        }
        final long sourceLength = source.length(), sourceModified = source.lastModified();
        final File cache = directory.getCanonicalFile();
        if (!cache.isDirectory()) throw new IOException("Audio cache unavailable");
        File output = File.createTempFile("niagram-mp3-voice-", ".ogg", cache);
        MediaExtractor extractor = null;
        MediaCodec decoder = null;
        AudioRecorderNative encoder = null;
        boolean decoderStarted = false, success = false;
        try {
            job.check(started);
            extractor = new MediaExtractor();
            extractor.setDataSource(source.getAbsolutePath());
            MediaFormat format = null;
            int track = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                if ("audio/mpeg".equals(candidate.getString(MediaFormat.KEY_MIME))) {
                    format = candidate; track = i; break;
                }
            }
            if (format == null) throw new IOException("MP3 audio track unavailable");
            if (format.containsKey(MediaFormat.KEY_DURATION) && format.getLong(MediaFormat.KEY_DURATION) > MAX_DURATION_US) {
                throw new IOException("Audio duration limit reached");
            }
            extractor.selectTrack(track);
            if (Build.VERSION.SDK_INT >= 24) format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            decoder = MediaCodec.createDecoderByType("audio/mpeg");
            decoder.configure(format, null, null, 0);
            decoder.start(); decoderStarted = true;
            encoder = AudioRecorderNative.create(output, NiagramPcmToMono.OUTPUT_RATE, null, 0, 0);
            if (encoder == null) throw new IOException("Opus encoder unavailable");
            final AudioRecorderNative writer = encoder;
            final ByteBuffer frame = ByteBuffer.allocateDirect(960 * 2).order(ByteOrder.LITTLE_ENDIAN);
            NiagramPcmToMono.Sink sink = sample -> {
                frame.putShort(sample);
                if (!frame.hasRemaining()) {
                    job.check(started);
                    if (writer.writeFrame(frame, frame.position()) == 0) throw new IOException("Opus encoding failed");
                    frame.clear();
                }
            };
            NiagramPcmToMono pcm = pcm(format, sink);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEnd = false, outputEnd = false;
            long lastProgress = started;
            while (!outputEnd) {
                job.check(started);
                if (SystemClock.elapsedRealtime() - lastProgress > 30000) throw new IOException("Audio decoder stalled");
                if (!inputEnd) {
                    int index = decoder.dequeueInputBuffer(10000);
                    if (index >= 0) {
                        ByteBuffer input = decoder.getInputBuffer(index);
                        if (input == null || input.capacity() > MAX_CODEC_BUFFER) throw new IOException("Invalid decoder input buffer");
                        input.clear();
                        int size = extractor.readSampleData(input, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnd = true;
                        } else {
                            if (size > input.capacity()) throw new IOException("Oversize MP3 frame");
                            long presentation = Math.max(0, extractor.getSampleTime());
                            decoder.queueInputBuffer(index, 0, size, presentation, 0);
                            extractor.advance();
                        }
                        lastProgress = SystemClock.elapsedRealtime();
                    }
                }
                int index = decoder.dequeueOutputBuffer(info, 10000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat changed = decoder.getOutputFormat();
                    int rate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    int encoding = changed.containsKey(MediaFormat.KEY_PCM_ENCODING) ? changed.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                    if (!pcm.formatMatches(rate, channels, encoding)) {
                        if (pcm.getOutputSamples() != 0) throw new IOException("Decoded audio format changed during playback");
                        pcm = pcm(changed, sink);
                    }
                    lastProgress = SystemClock.elapsedRealtime();
                } else if (index >= 0) {
                    try {
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            ByteBuffer buffer = decoder.getOutputBuffer(index);
                            if (buffer == null || info.offset < 0 || info.size > MAX_CODEC_BUFFER
                                    || info.size > buffer.capacity() - info.offset) throw new IOException("Invalid decoded PCM buffer");
                            buffer.limit(info.offset + info.size); buffer.position(info.offset);
                            pcm.append(buffer);
                        }
                        outputEnd = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        lastProgress = SystemClock.elapsedRealtime();
                    } finally { decoder.releaseOutputBuffer(index, false); }
                }
                if (output.length() > MAX_OUTPUT_BYTES) throw new IOException("Encoded audio limit reached");
            }
            pcm.finish();
            if (frame.position() > 0 && writer.writeFrame(frame, frame.position()) == 0) throw new IOException("Opus tail encoding failed");
            job.check(started);
            boolean finalized = encoder.finish(); encoder = null;
            if (!finalized || output.length() < 1 || output.length() > MAX_OUTPUT_BYTES
                    || MediaController.isOpusFile(output.getAbsolutePath()) != 1) throw new IOException("Invalid Opus output");
            byte[] waveform = AudioRecorderNative.getWaveform(output.getAbsolutePath());
            job.check(started);
            if (waveform == null || waveform.length < 1 || waveform.length > 128) throw new IOException("Voice waveform unavailable");
            if (source.length() != sourceLength || source.lastModified() != sourceModified) throw new IOException("Input file changed during conversion");
            success = true;
            return new Result(output, pcm.getOutputSamples(), waveform);
        } finally {
            if (decoder != null) {
                if (decoderStarted) try { decoder.stop(); } catch (Exception ignored) {}
                try { decoder.release(); } catch (Exception ignored) {}
            }
            if (extractor != null) try { extractor.release(); } catch (Exception ignored) {}
            try { if (encoder != null) encoder.recycle(); }
            finally { if (!success) output.delete(); }
        }
    }

    private static NiagramPcmToMono pcm(MediaFormat format, NiagramPcmToMono.Sink sink) {
        int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING) ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        return new NiagramPcmToMono(rate, channels, encoding, rate * (MAX_DURATION_US / 1000000), sink);
    }
}

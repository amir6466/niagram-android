package org.telegram.utils.recorder.audio;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Stateful little-endian PCM downmix/resampling. Decoder buffer boundaries do not reset phase. */
final class NiagramPcmToMono {
    static final int OUTPUT_RATE = 48000;
    interface Sink { void sample(short value) throws IOException; }

    private final int rate, channels, encoding, frameBytes;
    private final long maximumFrames;
    private final Sink sink;
    private final byte[] partial = new byte[8];
    private int partialCount;
    private long frames, nextNumerator, outputSamples;
    private short previous;
    private boolean finished;

    NiagramPcmToMono(int rate, int channels, int encoding, long maximumFrames, Sink sink) {
        if (rate < 8000 || rate > OUTPUT_RATE || channels < 1 || channels > 2
                || (encoding != 2 && encoding != 4) || maximumFrames < 1 || sink == null) {
            throw new IllegalArgumentException("Unsupported decoded PCM format");
        }
        this.rate = rate;
        this.channels = channels;
        this.encoding = encoding;
        this.maximumFrames = maximumFrames;
        this.sink = sink;
        frameBytes = channels * (encoding == 4 ? 4 : 2);
    }

    boolean formatMatches(int rate, int channels, int encoding) {
        return this.rate == rate && this.channels == channels && this.encoding == encoding;
    }

    void append(ByteBuffer input) throws IOException {
        if (finished) throw new IllegalStateException("PCM stream already finished");
        while (input.hasRemaining()) {
            int count = Math.min(input.remaining(), frameBytes - partialCount);
            input.get(partial, partialCount, count);
            partialCount += count;
            if (partialCount == frameBytes) {
                if (frames >= maximumFrames) throw new IOException("Audio duration limit reached");
                int mono = readSample(0);
                if (channels == 2) mono = (mono + readSample(encoding == 4 ? 4 : 2)) / 2;
                accept((short) mono);
                partialCount = 0;
            }
        }
    }

    private int readSample(int offset) throws IOException {
        int bits = (partial[offset] & 255) | ((partial[offset + 1] & 255) << 8);
        if (encoding == 2) return (short) bits;
        bits |= ((partial[offset + 2] & 255) << 16) | ((partial[offset + 3] & 255) << 24);
        float value = Float.intBitsToFloat(bits);
        if (Float.isNaN(value) || Float.isInfinite(value)) throw new IOException("Invalid decoded PCM value");
        value = Math.max(-1f, Math.min(1f, value));
        return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value * 32768f)));
    }

    private void accept(short value) throws IOException {
        long index = frames++;
        if (index == 0) {
            emit(value);
        } else {
            while (nextNumerator <= index * OUTPUT_RATE) {
                long fraction = nextNumerator - (index - 1) * OUTPUT_RATE;
                long mixed = (long) previous * (OUTPUT_RATE - fraction) + (long) value * fraction;
                emit((short) (mixed / OUTPUT_RATE));
            }
        }
        previous = value;
    }

    private void emit(short value) throws IOException {
        sink.sample(value);
        outputSamples++;
        nextNumerator += rate;
    }

    void finish() throws IOException {
        if (finished) throw new IllegalStateException("PCM stream already finished");
        finished = true;
        if (partialCount != 0 || frames == 0) throw new IOException("Incomplete or empty decoded audio");
        // Hold only the final fractional sample interval; total sample count preserves duration.
        while (nextNumerator < frames * OUTPUT_RATE) emit(previous);
    }

    long getOutputSamples() { return outputSamples; }
}

package org.telegram.messenger;

import android.media.AudioRecord;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.NoiseSuppressor;

/** Original BGram recording preferences. Each set of effects owns one recorder. */
public final class NiagramRecording {
    private NiagramRecording() {}

    public static int sampleRate() {
        int value = NiagramConfig.global().getInt("BIFTOR_AUDIO_BITRATE", 48000);
        return value == 16000 || value == 32000 ? value : 48000;
    }

    public static boolean enhanced() {
        return NiagramConfig.global().getBoolean("BIFTOR_AUDIO_ENHANCE", false);
    }

    // The upstream V2/RNNoise engine is explicitly fixed at 48 kHz. The existing
    // legacy engine already supports the original three rates, pause and trim.
    public static boolean needsLegacyRecorder() {
        return sampleRate() != 48000 || enhanced();
    }

    public static boolean effectsAvailable() {
        try {
            return AutomaticGainControl.isAvailable() || NoiseSuppressor.isAvailable()
                    || AcousticEchoCanceler.isAvailable();
        } catch (Exception e) { return false; }
    }

    public static final class Effects {
        private AutomaticGainControl gain;
        private NoiseSuppressor noise;
        private AcousticEchoCanceler echo;

        public synchronized void attach(AudioRecord recorder) {
            release();
            if (recorder == null || !enhanced()) return;
            int session = recorder.getAudioSessionId();
            try { if (AutomaticGainControl.isAvailable()) { gain = AutomaticGainControl.create(session); enable(gain); } }
            catch (Exception e) { FileLog.e(e); }
            try { if (NoiseSuppressor.isAvailable()) { noise = NoiseSuppressor.create(session); enable(noise); } }
            catch (Exception e) { FileLog.e(e); }
            try { if (AcousticEchoCanceler.isAvailable()) { echo = AcousticEchoCanceler.create(session); enable(echo); } }
            catch (Exception e) { FileLog.e(e); }
        }

        private static void enable(AudioEffect effect) {
            if (effect != null) effect.setEnabled(true);
        }

        private static void dispose(AudioEffect effect) {
            if (effect != null) try { effect.release(); } catch (Exception e) { FileLog.e(e); }
        }

        public synchronized void release() {
            dispose(gain); dispose(noise); dispose(echo);
            gain = null; noise = null; echo = null;
        }
    }
}

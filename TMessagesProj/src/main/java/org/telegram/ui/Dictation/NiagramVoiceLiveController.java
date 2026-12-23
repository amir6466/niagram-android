package org.telegram.ui.Dictation;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.NiagramRustBridge;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

/**
 * Dual-engine live voice-to-text bar shown while recording a voice message:
 * 1) Primary (when Telegram tinyasr models are available): taps MediaController's PCM stream
 *    through Rust PCM16->16kHz downsampling directly into DictationRecognizer/tinyasr (no second mic).
 * 2) Fallback (when server models are unavailable on this client): shows a "Live text" button that
 *    cleanly stops MediaController's mic and streams live text via Android SpeechRecognizer
 *    (preferring on-device recognition on Android 12+).
 */
public final class NiagramVoiceLiveController implements DictationRecognizer.Listener {

    public interface Delegate {
        void onSendAsText(String normalizedText);
        /** Called before starting Android SpeechRecognizer so MediaController releases the microphone. */
        void onReleaseRecorderForSpeech();
    }

    private static final int MODE_NONE = 0;
    private static final int MODE_TINYASR = 1;
    private static final int MODE_PROMPT_ANDROID = 2;
    private static final int MODE_ANDROID_LISTENING = 3;
    private static final int MODE_READY = 4;

    private final Context context;
    private final View enterView;
    private final ViewGroup overlayHost;
    private final Theme.ResourcesProvider rp;
    private final Delegate delegate;
    private final int account;
    private final long dialogId;

    private int mode = MODE_NONE;
    private volatile boolean active;
    private int generation;
    private DictationAudio audio;
    private DictationRecognizer recognizer;
    private SpeechRecognizer speechRecognizer;
    private String liveText = "";
    private String committedPrefix = "";
    private String statusMessage = "";
    private boolean userDismissed;

    private LinearLayout bar;
    private TextView transcriptView;
    private TextView actionButton;
    private ImageView closeButton;
    private final View.OnLayoutChangeListener layoutListener = (v, l, t, r, b, ol, ot, or, ob) -> updateBottomMargin();

    private final Runnable downloadsChanged = () -> {
        if (active && mode == MODE_TINYASR && TextUtils.isEmpty(liveText)) {
            updateStatusText();
        }
    };

    public NiagramVoiceLiveController(
            Context context,
            View enterView,
            ViewGroup overlayHost,
            Theme.ResourcesProvider resourcesProvider,
            int account,
            long dialogId,
            Delegate delegate) {
        this.context = context;
        this.enterView = enterView;
        this.overlayHost = overlayHost;
        this.rp = resourcesProvider;
        this.account = account;
        this.dialogId = dialogId;
        this.delegate = delegate;
    }

    public static boolean isAndroidOnDeviceAvailable(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false;
        }
        try {
            return SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static boolean isAndroidSpeechAvailable(Context context) {
        if (context == null) {
            return false;
        }
        if (isAndroidOnDeviceAvailable(context)) {
            return true;
        }
        try {
            return SpeechRecognizer.isRecognitionAvailable(context);
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static String engineStatusText(Context context) {
        if (DictationAsr.isSupported()) {
            return LocaleController.getString(R.string.SpeechToTextEngineTinyAsr);
        }
        if (isAndroidOnDeviceAvailable(context)) {
            return LocaleController.getString(R.string.SpeechToTextEngineAndroidOnDevice);
        }
        if (isAndroidSpeechAvailable(context)) {
            return LocaleController.getString(R.string.SpeechToTextEngineAndroidSystem);
        }
        return LocaleController.getString(R.string.SpeechToTextEngineUnavailable);
    }

    public boolean isActive() {
        return active;
    }

    /** True while Android's SpeechRecognizer owns the bar independently of MediaController's recorder. */
    public boolean isStandaloneSpeechActive() {
        return mode == MODE_ANDROID_LISTENING || mode == MODE_READY;
    }

    public String currentText() {
        return liveText;
    }

    /** Attaches tinyasr tap (if server models exist) or shows the "Live text" Android trigger bar. */
    public boolean start() {
        if (active) {
            stop(true);
        }
        if (overlayHost == null || enterView == null || !DictationAsr.isLiveText()) {
            return false;
        }
        userDismissed = false;
        liveText = "";
        committedPrefix = "";
        statusMessage = "";

        if (DictationAsr.isSupported()) {
            return startTinyAsr();
        }
        if (!isAndroidSpeechAvailable(context)) {
            return false;
        }
        mode = MODE_PROMPT_ANDROID;
        active = true;
        ensureBar();
        updateStatusText();
        showBar();
        return true;
    }

    private boolean startTinyAsr() {
        final int ticket = ++generation;
        mode = MODE_TINYASR;
        active = true;

        final DictationAudio extAudio = DictationAudio.external();
        audio = extAudio;
        final DictationRecognizer rec = new DictationRecognizer(context, account, dialogId, Dictation.isSimulated(), this);
        rec.useExternalAudio(extAudio);
        rec.setForceDownload(true);
        recognizer = rec;
        rec.prepareCapture();

        MediaController.setLivePcmListener(account, (pcm, length, srcSampleRate) -> {
            if (!active || ticket != generation || mode != MODE_TINYASR || extAudio.isStopped()) {
                return;
            }
            byte[] pcm16k = NiagramRustBridge.downsamplePcm16To16k(pcm, length, srcSampleRate);
            if (pcm16k != null && pcm16k.length >= 2) {
                extAudio.push(pcm16k, pcm16k.length);
            }
        });

        ensureBar();
        updateStatusText();
        showBar();

        DictationAsr.removeListener(downloadsChanged);
        DictationAsr.addListener(downloadsChanged);

        try {
            rec.start();
        } catch (Throwable t) {
            FileLog.e("VoiceLive: tinyasr failed to start", t);
            MediaController.clearLivePcmListener(account);
            DictationAsr.removeListener(downloadsChanged);
            recognizer = null;
            if (audio != null) {
                try { audio.stop(); } catch (Throwable ignore) { }
                audio = null;
            }
            if (isAndroidSpeechAvailable(context)) {
                mode = MODE_PROMPT_ANDROID;
                updateStatusText();
                return true;
            }
            stop(true);
            return false;
        }
        return true;
    }

    private void switchToAndroidSpeech() {
        if (!isAndroidSpeechAvailable(context)) {
            statusMessage = LocaleController.getString(R.string.SpeechToTextEngineUnavailable);
            updateStatusText();
            return;
        }
        // Release MediaController's AudioRecord cleanly before opening Android SpeechRecognizer.
        stopTinyAsrResources();
        mode = MODE_ANDROID_LISTENING;
        active = true;
        statusMessage = "";
        if (delegate != null) {
            delegate.onReleaseRecorderForSpeech();
        }
        ensureBar();
        updateStatusText();
        showBar();

        // Give AudioRecord ~120 ms to release on older HALs.
        final int ticket = ++generation;
        AndroidUtilities.runOnUIThread(() -> {
            if (!active || ticket != generation || mode != MODE_ANDROID_LISTENING) {
                return;
            }
            beginAndroidRecognition(ticket);
        }, 120);
    }

    private void beginAndroidRecognition(int ticket) {
        releaseAndroidRecognizer();
        try {
            boolean onDevice = isAndroidOnDeviceAvailable(context);
            SpeechRecognizer sr = onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    : SpeechRecognizer.createSpeechRecognizer(context);
            speechRecognizer = sr;
            sr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (ticket != generation || !active) return;
                    statusMessage = LocaleController.getString(R.string.SpeechToTextListening);
                    updateStatusText();
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onError(int error) {
                    if (ticket != generation || !active) return;
                    String label = speechErrorLabel(error);
                    if (!TextUtils.isEmpty(liveText.trim())) {
                        mode = MODE_READY;
                        statusMessage = "";
                    } else {
                        mode = MODE_READY;
                        statusMessage = LocaleController.formatString(R.string.SpeechToTextAndroidError, label);
                    }
                    releaseAndroidRecognizer();
                    updateStatusText();
                }
                @Override public void onResults(Bundle results) {
                    if (ticket != generation || !active) return;
                    String chunk = bestResult(results);
                    if (!TextUtils.isEmpty(chunk)) {
                        liveText = mergeText(committedPrefix, chunk);
                        committedPrefix = liveText;
                    }
                    mode = MODE_READY;
                    statusMessage = TextUtils.isEmpty(liveText.trim())
                            ? LocaleController.getString(R.string.SpeechToTextNoText)
                            : "";
                    releaseAndroidRecognizer();
                    updateStatusText();
                }
                @Override public void onPartialResults(Bundle partialResults) {
                    if (ticket != generation || !active) return;
                    String chunk = bestResult(partialResults);
                    if (!TextUtils.isEmpty(chunk)) {
                        liveText = mergeText(committedPrefix, chunk);
                        statusMessage = "";
                        updateStatusText();
                    }
                }
                @Override public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            if (onDevice) {
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            }
            String langTag = resolvePreferredSpeechLanguage();
            if (!TextUtils.isEmpty(langTag)) {
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag);
            }
            sr.startListening(intent);
        } catch (Throwable t) {
            FileLog.e("VoiceLive: Android SpeechRecognizer start failed", t);
            releaseAndroidRecognizer();
            mode = MODE_READY;
            statusMessage = LocaleController.formatString(
                    R.string.SpeechToTextAndroidError,
                    t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            updateStatusText();
        }
    }

    private String resolvePreferredSpeechLanguage() {
        try {
            ArrayList<String> kbd = DictationLanguages.keyboard(context);
            if (kbd != null && !kbd.isEmpty()) {
                for (String tag : kbd) {
                    if (tag != null && tag.toLowerCase(java.util.Locale.ROOT).startsWith("fa")) {
                        return "fa-IR";
                    }
                }
            }
            String appLang = LocaleController.getInstance().getCurrentLocale().getLanguage();
            if (appLang != null && appLang.startsWith("fa")) {
                return "fa-IR";
            }
        } catch (Throwable ignore) { }
        return null;
    }

    private static String bestResult(Bundle bundle) {
        if (bundle == null) return "";
        ArrayList<String> matches = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (matches == null || matches.isEmpty()) return "";
        String first = matches.get(0);
        return first == null ? "" : first.trim();
    }

    private static String mergeText(String prefix, String chunk) {
        if (TextUtils.isEmpty(prefix)) return chunk;
        if (TextUtils.isEmpty(chunk)) return prefix;
        return prefix + " " + chunk;
    }

    private static String speechErrorLabel(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_AUDIO: return "audio";
            case SpeechRecognizer.ERROR_CLIENT: return "client";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "permission";
            case SpeechRecognizer.ERROR_NETWORK: return "network";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "timeout";
            case SpeechRecognizer.ERROR_NO_MATCH: return "no match";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "busy";
            case SpeechRecognizer.ERROR_SERVER: return "server";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "silence";
            case 12: return "language unavailable";
            case 13: return "language not supported";
            default: return String.valueOf(error);
        }
    }

    private void stopTinyAsrResources() {
        MediaController.clearLivePcmListener(account);
        DictationAsr.removeListener(downloadsChanged);
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Throwable ignore) { }
            recognizer = null;
        }
        if (audio != null) {
            try { audio.stop(); } catch (Throwable ignore) { }
            audio = null;
        }
    }

    private void releaseAndroidRecognizer() {
        SpeechRecognizer sr = speechRecognizer;
        speechRecognizer = null;
        if (sr != null) {
            try { sr.cancel(); } catch (Throwable ignore) { }
            try { sr.destroy(); } catch (Throwable ignore) { }
        }
    }

    /** Stops live audio capture & recognizer; keeps bar visible only if {@code hideBar == false} and text exists. */
    public void stop(boolean hideBar) {
        generation++;
        final boolean wasActive = active;
        active = false;
        stopTinyAsrResources();
        releaseAndroidRecognizer();
        if (hideBar || !wasActive || TextUtils.isEmpty(liveText.trim())) {
            mode = MODE_NONE;
            liveText = "";
            committedPrefix = "";
            statusMessage = "";
            hideBar();
        } else {
            mode = MODE_READY;
            updateStatusText();
        }
    }

    /** Called when voice recording pauses; keeps any live text visible for "Send as text". */
    public void onRecordingPaused() {
        if (active && TextUtils.isEmpty(liveText.trim())) {
            updateStatusText();
        }
    }

    public void destroy() {
        stop(true);
        if (enterView != null) {
            enterView.removeOnLayoutChangeListener(layoutListener);
        }
        if (bar != null) {
            AndroidUtilities.removeFromParent(bar);
            bar = null;
        }
        transcriptView = null;
        actionButton = null;
        closeButton = null;
    }

    private void onActionClicked() {
        if (mode == MODE_PROMPT_ANDROID) {
            switchToAndroidSpeech();
            return;
        }
        String raw = liveText == null ? "" : liveText.trim();
        if (!raw.isEmpty()) {
            String normalized = NiagramRustBridge.normalizeTranscript(raw);
            if (TextUtils.isEmpty(normalized)) {
                normalized = raw;
            }
            stop(true);
            if (delegate != null) {
                delegate.onSendAsText(normalized);
            }
            return;
        }
        if (mode == MODE_ANDROID_LISTENING && speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Throwable ignore) {
                releaseAndroidRecognizer();
                mode = MODE_READY;
                updateStatusText();
            }
        }
    }

    private void ensureBar() {
        if (bar != null) {
            updateColors();
            if (bar.getParent() != overlayHost) {
                AndroidUtilities.removeFromParent(bar);
                overlayHost.addView(bar, LayoutHelper.createFrame(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                        Gravity.BOTTOM, 10, 0, 10, Math.max(dp(64), enterView.getHeight() + dp(8))));
            }
            enterView.removeOnLayoutChangeListener(layoutListener);
            enterView.addOnLayoutChangeListener(layoutListener);
            return;
        }
        bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(8), dp(8), dp(8));
        bar.setElevation(dp(4));
        bar.setClickable(true);
        bar.setVisibility(View.GONE);

        transcriptView = new TextView(context);
        transcriptView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        transcriptView.setMaxLines(4);
        transcriptView.setEllipsize(TextUtils.TruncateAt.START);
        transcriptView.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        bar.addView(transcriptView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 0, 0, 8, 0));

        actionButton = new TextView(context);
        actionButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        actionButton.setTypeface(AndroidUtilities.bold());
        actionButton.setSingleLine(true);
        actionButton.setPadding(dp(12), dp(6), dp(12), dp(6));
        actionButton.setOnClickListener(v -> onActionClicked());
        bar.addView(actionButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 4, 0));

        closeButton = new ImageView(context);
        closeButton.setScaleType(ImageView.ScaleType.CENTER);
        closeButton.setImageResource(R.drawable.ic_close_white);
        closeButton.setContentDescription(LocaleController.getString(R.string.Close));
        closeButton.setOnClickListener(v -> {
            userDismissed = true;
            stop(true);
        });
        bar.addView(closeButton, LayoutHelper.createLinear(32, 32, Gravity.CENTER_VERTICAL));

        updateColors();
        overlayHost.addView(bar, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.BOTTOM, 10, 0, 10, Math.max(dp(64), enterView.getHeight() + dp(8))));
        enterView.addOnLayoutChangeListener(layoutListener);
    }

    public void updateColors() {
        if (bar == null) {
            return;
        }
        int bg = Theme.getColor(Theme.key_windowBackgroundWhite, rp);
        int stroke = Theme.getColor(Theme.key_divider, rp);
        GradientDrawable card = new GradientDrawable();
        card.setColor(bg);
        card.setCornerRadius(dp(18));
        card.setStroke(dp(0.75f), Theme.multAlpha(stroke, 0.7f));
        bar.setBackground(card);

        if (transcriptView != null) {
            boolean hasWords = !TextUtils.isEmpty(liveText.trim());
            transcriptView.setTextColor(Theme.getColor(
                    hasWords ? Theme.key_windowBackgroundWhiteBlackText : Theme.key_windowBackgroundWhiteGrayText, rp));
        }
        if (actionButton != null) {
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(Theme.getColor(Theme.key_featuredStickers_addButton, rp));
            pill.setCornerRadius(dp(14));
            actionButton.setBackground(pill);
            actionButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText, rp));
        }
        if (closeButton != null) {
            closeButton.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, rp));
            closeButton.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, rp), Theme.RIPPLE_MASK_CIRCLE_20DP));
        }
    }

    private void updateBottomMargin() {
        if (bar == null || enterView == null) {
            return;
        }
        ViewGroup.LayoutParams raw = bar.getLayoutParams();
        if (!(raw instanceof FrameLayout.LayoutParams)) {
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
        int want = Math.max(dp(64), enterView.getHeight() + dp(8));
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want;
            bar.setLayoutParams(lp);
        }
    }

    private void showBar() {
        if (bar == null || userDismissed) {
            return;
        }
        updateBottomMargin();
        bar.bringToFront();
        if (bar.getVisibility() != View.VISIBLE) {
            bar.setAlpha(0f);
            bar.setTranslationY(dp(8));
            bar.setVisibility(View.VISIBLE);
            bar.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }
    }

    private void hideBar() {
        if (enterView != null) {
            enterView.removeOnLayoutChangeListener(layoutListener);
        }
        if (bar != null && bar.getVisibility() != View.GONE) {
            bar.animate().cancel();
            bar.setVisibility(View.GONE);
        }
    }

    private void updateStatusText() {
        if (transcriptView == null || actionButton == null) {
            return;
        }
        String trimmed = liveText == null ? "" : liveText.trim();
        if (mode == MODE_PROMPT_ANDROID) {
            transcriptView.setText(!TextUtils.isEmpty(statusMessage)
                    ? statusMessage
                    : LocaleController.getString(R.string.SpeechToTextTapToDictate));
            transcriptView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
            actionButton.setText(LocaleController.getString(R.string.SpeechToTextConvertToText));
            actionButton.setVisibility(View.VISIBLE);
            return;
        }
        if (!trimmed.isEmpty()) {
            transcriptView.setText(trimmed);
            transcriptView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
            actionButton.setText(LocaleController.getString(R.string.SpeechToTextSendAsText));
            actionButton.setVisibility(View.VISIBLE);
            return;
        }
        if (!TextUtils.isEmpty(statusMessage)) {
            transcriptView.setText(statusMessage);
        } else {
            long[] p = new long[2];
            if (mode == MODE_TINYASR && DictationAsr.missingProgress(p)) {
                String progress = LocaleController.formatString(
                        R.string.SpeechToTextDownloadProgress,
                        Math.round(p[0] / 1048576.0),
                        Math.max(1, Math.round(p[1] / 1048576.0)));
                transcriptView.setText(LocaleController.getString(R.string.SpeechToTextDownloadingModel) + " " + progress);
            } else {
                transcriptView.setText(LocaleController.getString(R.string.SpeechToTextListening));
            }
        }
        transcriptView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        if (mode == MODE_ANDROID_LISTENING) {
            actionButton.setText(LocaleController.getString(R.string.SpeechToTextStopDictate));
            actionButton.setVisibility(View.VISIBLE);
        } else {
            actionButton.setVisibility(View.GONE);
        }
    }

    @Override
    public void onLevel(float level) {}

    @Override
    public void onText(String full) {
        onText(full, -1);
    }

    @Override
    public void onText(String full, int stable) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!active || userDismissed || mode != MODE_TINYASR) {
                return;
            }
            liveText = full == null ? "" : full;
            statusMessage = "";
            updateStatusText();
            showBar();
        });
    }

    @Override
    public void onStopped(String full, String error) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!active || mode != MODE_TINYASR) {
                return;
            }
            if (!TextUtils.isEmpty(full)) {
                liveText = full;
            }
            stopTinyAsrResources();
            if (error != null) {
                FileLog.d("VoiceLive: tinyasr stopped with error: " + error);
            }
            if (!userDismissed && TextUtils.isEmpty(liveText.trim()) && isAndroidSpeechAvailable(context)) {
                mode = MODE_PROMPT_ANDROID;
                updateStatusText();
                showBar();
                return;
            }
            active = false;
            if (userDismissed || TextUtils.isEmpty(liveText.trim())) {
                mode = MODE_NONE;
                hideBar();
            } else {
                mode = MODE_READY;
                updateStatusText();
            }
        });
    }
}

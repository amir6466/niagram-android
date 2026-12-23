package org.telegram.messenger;

/** Thin JNI entry point to Niagram's native Rust core (`libniagram_rust.a`). */
public final class NiagramRustBridge {
    private NiagramRustBridge() { }

    public static native int nativeAbiVersion();
    public static native String nativeEngineTag();
    public static native String nativeNormalizeTranscript(String text);
    public static native String nativeMaskZalgo(String text);
    public static native boolean nativeShouldSendSilently(int policy, int ghostActiveFlags);
    public static native boolean nativeResolveSendNotify(int policy, int ghostActiveFlags, int manualChoice, boolean isSelfChat, boolean isChannelSilentPref);
    public static native long nativeDraftFingerprint(String text, long extra);
    public static native boolean nativeCanApplyDraftResult(
            int reqAccount, long reqDialog, int reqLogin, long reqRevision, long reqSnapshotHash,
            int curAccount, long curDialog, int curLogin, long curRevision, long curSnapshotHash,
            boolean active);
    public static native int nativeResolveDoubleTapRoute(
            int action, boolean hasOrdinaryMessage, boolean canReactQuick, boolean canOpenMenu,
            boolean canTranslate, boolean canTranslateAi, boolean canReply, boolean canSave,
            boolean canRepost, boolean canRepeatCopy, boolean canEdit, boolean isTodo,
            boolean canDelete, boolean canReadReceipt);
    public static native long nativeComputeIosInputGeometry(
            boolean enabled, boolean isNormal, int sendWidth, int defaultHeight,
            int minInputHeight, int leftInset, int extraPad, boolean hasDraftTranslate);
    public static native boolean nativeShouldConfirmLink(
            boolean isInternalUrl, boolean ask, boolean isMailto,
            boolean mustNotConfirmNative, boolean skipOrdinary, boolean confirmAll);
    public static native boolean nativeShouldShowUrlInAlert(
            boolean isPunycode, boolean isMailto, boolean mustNotConfirmNative,
            boolean skipOrdinary, boolean confirmAll);
    public static native long nativeClassifyRoundId(long userId);
    public static native int nativeCompareContactsByIdAge(long idA, long idB);
    public static native int nativeCompareContactsByRoundId(long idA, long idB);
    public static native String nativeFormatContactExportRow(
            int format, int rank, long userId, String name, String username, String phone, boolean isPremium);
    public static native byte[] nativeDownsamplePcm16To16k(byte[] pcm, int length, int sampleRate);

    public static String engineTagOrFallback() {
        try {
            String tag = nativeEngineTag();
            return tag != null ? tag : "niagram-rust (unavailable)";
        } catch (Throwable ignore) {
            return "niagram-rust (unavailable)";
        }
    }

    public static String normalizeTranscript(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        try {
            String out = nativeNormalizeTranscript(text);
            return out != null ? out : text;
        } catch (Throwable ignore) {
            return text;
        }
    }

    public static String maskZalgo(String text) {
        if (text == null || text.length() < 4 || text.length() > 2048) {
            return text;
        }
        try {
            String out = nativeMaskZalgo(text);
            return out != null ? out : text;
        } catch (Throwable ignore) {
            return text;
        }
    }

    public static boolean shouldSendSilently(int policy, int ghostActiveFlags) {
        try {
            return nativeShouldSendSilently(policy, ghostActiveFlags);
        } catch (Throwable ignore) {
            return policy == 1 || (policy == 2 && (ghostActiveFlags & 0x1F) != 0);
        }
    }

    public static boolean resolveSendNotify(int policy, int ghostActiveFlags, int manualChoice, boolean isSelfChat, boolean isChannelSilentPref) {
        try {
            return nativeResolveSendNotify(policy, ghostActiveFlags, manualChoice, isSelfChat, isChannelSilentPref);
        } catch (Throwable ignore) {
            if (manualChoice == 1) return false;
            if (manualChoice == 2) return true;
            if (isSelfChat) return true;
            if (isChannelSilentPref) return false;
            return !(policy == 1 || (policy == 2 && (ghostActiveFlags & 0x1F) != 0));
        }
    }

    public static long draftFingerprint(String text, long extra) {
        try {
            return nativeDraftFingerprint(text == null ? "" : text, extra);
        } catch (Throwable ignore) {
            long hash = 0xcbf29ce484222325L;
            String value = text == null ? "" : text;
            int len = value.length();
            for (int i = 0; i < 8; i++) {
                hash ^= ((long) len >>> (i * 8)) & 0xFFL;
                hash *= 0x100000001b3L;
            }
            for (int i = 0; i < 8; i++) {
                hash ^= (extra >>> (i * 8)) & 0xFFL;
                hash *= 0x100000001b3L;
            }
            for (int i = 0; i < len; i++) {
                int u = value.charAt(i);
                hash ^= (u & 0xFFL);
                hash *= 0x100000001b3L;
                hash ^= ((u >>> 8) & 0xFFL);
                hash *= 0x100000001b3L;
            }
            return hash;
        }
    }

    public static boolean canApplyDraftResult(
            int reqAccount, long reqDialog, int reqLogin, long reqRevision, long reqSnapshotHash,
            int curAccount, long curDialog, int curLogin, long curRevision, long curSnapshotHash,
            boolean active) {
        try {
            return nativeCanApplyDraftResult(
                    reqAccount, reqDialog, reqLogin, reqRevision, reqSnapshotHash,
                    curAccount, curDialog, curLogin, curRevision, curSnapshotHash, active);
        } catch (Throwable ignore) {
            return active && reqAccount >= 0 && reqAccount == curAccount && reqDialog != 0 && reqDialog == curDialog
                    && reqLogin > 0 && reqLogin == curLogin && reqRevision == curRevision && reqSnapshotHash == curSnapshotHash;
        }
    }

    public static int resolveDoubleTapRoute(
            int action, boolean hasOrdinaryMessage, boolean canReactQuick, boolean canOpenMenu,
            boolean canTranslate, boolean canTranslateAi, boolean canReply, boolean canSave,
            boolean canRepost, boolean canRepeatCopy, boolean canEdit, boolean isTodo,
            boolean canDelete, boolean canReadReceipt) {
        try {
            return nativeResolveDoubleTapRoute(
                    action, hasOrdinaryMessage, canReactQuick, canOpenMenu,
                    canTranslate, canTranslateAi, canReply, canSave,
                    canRepost, canRepeatCopy, canEdit, isTodo,
                    canDelete, canReadReceipt);
        } catch (Throwable ignore) {
            if (action == 0) return 0;
            if (action < 0 || action == 1) return canReactQuick ? 1 : 0;
            if (action == 2) return canOpenMenu ? 2 : 0;
            if (!hasOrdinaryMessage) return 0;
            switch (action) {
                case 3: return canTranslate ? 3 : 0;
                case 4: return canReply ? 4 : 0;
                case 5: return canSave ? 5 : 0;
                case 6: return canRepost ? 6 : 0;
                case 7: return canRepeatCopy ? 7 : 0;
                case 8: return canEdit ? (isTodo ? 12 : 8) : 0;
                case 9: return canTranslateAi ? 9 : 0;
                case 10: return canDelete ? 10 : 0;
                case 11: return canReadReceipt ? 11 : 0;
                default: return 0;
            }
        }
    }

    public static long computeIosInputGeometry(
            boolean enabled, boolean isNormal, int sendWidth, int defaultHeight,
            int minInputHeight, int leftInset, int extraPad, boolean hasDraftTranslate) {
        try {
            return nativeComputeIosInputGeometry(
                    enabled, isNormal, sendWidth, defaultHeight,
                    minInputHeight, leftInset, extraPad, hasDraftTranslate);
        } catch (Throwable ignore) {
            if (!enabled) return 0L;
            int defH = Math.max(1, defaultHeight);
            int minH = Math.max(1, minInputHeight);
            int safeSend = Math.max(sendWidth, defH);
            int leftMargin = isNormal ? Math.max(0, leftInset) : 0;
            int rightMargin = isNormal ? defH : minH;
            int extraSend = Math.max(0, safeSend - (defH + Math.max(0, extraPad)));
            int draftTranslateWidth = hasDraftTranslate ? defH : 0;
            int editRightMin = (defH + 1) + extraSend + draftTranslateWidth;
            long sideVisible = isNormal ? 1L : 0L;
            return (Math.max(0, Math.min(65535, leftMargin)) & 0xFFFFL)
                    | ((Math.max(0, Math.min(65535, rightMargin)) & 0xFFFFL) << 16)
                    | ((Math.max(0, Math.min(65535, editRightMin)) & 0xFFFFL) << 32)
                    | (sideVisible << 48);
        }
    }

    public static boolean shouldConfirmLink(
            boolean isInternalUrl, boolean ask, boolean isMailto,
            boolean mustNotConfirmNative, boolean skipOrdinary, boolean confirmAll) {
        try {
            return nativeShouldConfirmLink(isInternalUrl, ask, isMailto, mustNotConfirmNative, skipOrdinary, confirmAll);
        } catch (Throwable ignore) {
            if (isMailto) return false;
            if (mustNotConfirmNative) return confirmAll;
            if (confirmAll) return true;
            return !(isInternalUrl || !ask || skipOrdinary);
        }
    }

    public static boolean shouldShowUrlInAlert(
            boolean isPunycode, boolean isMailto, boolean mustNotConfirmNative,
            boolean skipOrdinary, boolean confirmAll) {
        try {
            return nativeShouldShowUrlInAlert(isPunycode, isMailto, mustNotConfirmNative, skipOrdinary, confirmAll);
        } catch (Throwable ignore) {
            if (isMailto) return false;
            if (confirmAll) return true;
            if (skipOrdinary || mustNotConfirmNative) return false;
            return isPunycode;
        }
    }

    public static long classifyRoundId(long userId) {
        try {
            return nativeClassifyRoundId(userId);
        } catch (Throwable ignore) {
            if (userId <= 0) return 0L;
            String s = Long.toString(userId);
            int len = s.length();
            int flags = 0;
            int score = 0;
            if (len <= 7) { flags |= 1; score += (8 - len) * 5; }
            int maxRun = 1, curRun = 1, maxAsc = 1, curAsc = 1, maxDesc = 1, curDesc = 1;
            int mask = 1 << (s.charAt(0) - '0');
            for (int i = 1; i < len; i++) {
                char p = s.charAt(i - 1), c = s.charAt(i);
                mask |= 1 << (c - '0');
                curRun = (c == p) ? curRun + 1 : 1;
                if (curRun > maxRun) maxRun = curRun;
                curAsc = (c == p + 1) ? curAsc + 1 : 1;
                if (curAsc > maxAsc) maxAsc = curAsc;
                curDesc = (p == c + 1) ? curDesc + 1 : 1;
                if (curDesc > maxDesc) maxDesc = curDesc;
            }
            if (len >= 2 && maxRun == len) { flags |= 2; score += 55; }
            else if (maxRun >= 3) { flags |= 2; score += maxRun * 7; }
            int tz = 0;
            for (int i = len - 1; i >= 0 && s.charAt(i) == '0'; i--) tz++;
            if (tz >= 3 || (tz == 2 && len <= 6)) { flags |= 4; score += tz * 9; }
            int maxSeq = Math.max(maxAsc, maxDesc);
            if (len >= 4 && maxSeq == len) { flags |= 8; score += 45; }
            else if (maxSeq >= 5) { flags |= 8; score += maxSeq * 6; }
            boolean pal = len >= 4;
            for (int i = 0; i < len / 2 && pal; i++) if (s.charAt(i) != s.charAt(len - 1 - i)) pal = false;
            if (pal) { flags |= 16; score += 38; }
            boolean periodic = false;
            for (int p = 2; p <= len / 2 && len >= 4 && !periodic; p++) {
                if (len % p != 0) continue;
                boolean ok = true;
                for (int i = p; i < len; i++) if (s.charAt(i) != s.charAt(i - p)) { ok = false; break; }
                if (ok) periodic = true;
            }
            boolean pairs = len >= 4 && len % 2 == 0;
            for (int i = 0; i < len && pairs; i += 2) if (s.charAt(i) != s.charAt(i + 1)) pairs = false;
            boolean two = len >= 5 && Integer.bitCount(mask) <= 2;
            if (periodic || pairs || two) { flags |= 32; score += periodic ? 36 : pairs ? 30 : 22; }
            int clamped = flags != 0 ? Math.max(1, Math.min(100, score)) : 0;
            return (flags & 0xFFFFL) | ((clamped & 0xFFFFL) << 16) | ((len & 0xFFFFL) << 32);
        }
    }

    public static int compareContactsByIdAge(long idA, long idB) {
        try {
            return nativeCompareContactsByIdAge(idA, idB);
        } catch (Throwable ignore) {
            if (idA > 0 && idB <= 0) return -1;
            if (idA <= 0 && idB > 0) return 1;
            if (idA <= 0) return 0;
            return Long.compare(idA, idB);
        }
    }

    public static int compareContactsByRoundId(long idA, long idB) {
        try {
            return nativeCompareContactsByRoundId(idA, idB);
        } catch (Throwable ignore) {
            long pa = classifyRoundId(idA), pb = classifyRoundId(idB);
            boolean ra = (pa & 0xFFFFL) != 0, rb = (pb & 0xFFFFL) != 0;
            if (ra != rb) return ra ? -1 : 1;
            if (!ra) return 0;
            long sa = (pa >> 16) & 0xFFFFL, sb = (pb >> 16) & 0xFFFFL;
            return sa != sb ? Long.compare(sb, sa) : compareContactsByIdAge(idA, idB);
        }
    }

    public static String formatContactExportRow(
            int format, int rank, long userId, String name, String username, String phone, boolean isPremium) {
        String safeName = name == null ? "" : name;
        String safeUser = username == null ? "" : username;
        String safePhone = phone == null ? "" : phone;
        try {
            String out = nativeFormatContactExportRow(format, rank, userId, safeName, safeUser, safePhone, isPremium);
            if (out != null && !out.isEmpty()) return out;
        } catch (Throwable ignore) { }
        long packed = classifyRoundId(userId);
        int flags = (int) (packed & 0xFFFFL);
        int score = (int) ((packed >> 16) & 0xFFFFL);
        int digits = (int) ((packed >> 32) & 0xFFFFL);
        boolean round = flags != 0;
        if (format == 1) {
            StringBuilder sb = new StringBuilder();
            sb.append('#').append(Math.max(0, rank)).append(" | ID: ").append(userId).append(" (").append(digits).append("d)");
            if (round) sb.append(" [ROUND ").append(score).append(']');
            sb.append(" | ").append(safeName.replace('\n', ' ').replace('\r', ' '));
            if (!safeUser.isEmpty()) sb.append(" | @").append(safeUser);
            if (!safePhone.isEmpty()) sb.append(" | ").append(safePhone);
            if (isPremium) sb.append(" | Premium");
            return sb.toString();
        }
        return Math.max(0, rank) + "," + userId + "," + digits + "," + round + "," + score + ",,"
                + safeName.replace("\"", "\"\"") + "," + safeUser + "," + safePhone + "," + isPremium;
    }

    public static byte[] downsamplePcm16To16k(byte[] pcm, int length, int sampleRate) {
        if (pcm == null || length < 2 || sampleRate < 16000) {
            return new byte[0];
        }
        int bounded = Math.min(length, pcm.length) & ~1;
        if (bounded < 2) {
            return new byte[0];
        }
        try {
            byte[] out = nativeDownsamplePcm16To16k(pcm, bounded, sampleRate);
            if (out != null) {
                return out;
            }
        } catch (Throwable ignore) { }
        if (sampleRate == 16000) {
            byte[] copy = new byte[bounded];
            System.arraycopy(pcm, 0, copy, 0, bounded);
            return copy;
        }
        int inSamples = bounded / 2;
        if (sampleRate % 16000 == 0) {
            int ratio = sampleRate / 16000;
            int outSamples = inSamples / ratio;
            byte[] out = new byte[outSamples * 2];
            for (int i = 0; i < outSamples; i++) {
                int sum = 0;
                int base = i * ratio * 2;
                for (int j = 0; j < ratio; j++) {
                    int off = base + j * 2;
                    short s = (short) ((pcm[off] & 0xFF) | (pcm[off + 1] << 8));
                    sum += s;
                }
                int avg = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sum / ratio));
                out[i * 2] = (byte) (avg & 0xFF);
                out[i * 2 + 1] = (byte) ((avg >> 8) & 0xFF);
            }
            return out;
        }
        return new byte[0];
    }
}

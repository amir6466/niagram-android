package org.telegram.messenger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** BGram hidden-chat password encoding and retry schedule; no account credentials. */
public final class NiagramPasscodeCodec {
    private NiagramPasscodeCodec() {}

    public static String saltedHash(String password, byte[] salt) {
        if (password == null || salt == null || salt.length != 16) throw new IllegalArgumentException("Password/salt required");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            digest.update(password.getBytes(StandardCharsets.UTF_8));
            digest.update(salt);
            return hex(digest.digest(), true);
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    public static boolean matches(String password, byte[] salt, String hash) {
        if (password == null || hash == null || hash.isEmpty() || salt == null) return false;
        if (salt.length != 0 && salt.length != 16) return false;
        String expected;
        try {
            expected = salt.length == 16 ? saltedHash(password, salt)
                    : hex(MessageDigest.getInstance("MD5").digest(password.getBytes(StandardCharsets.UTF_8)), false);
        } catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), hash.getBytes(StandardCharsets.US_ASCII));
    }

    private static String hex(byte[] bytes, boolean upper) {
        char[] digits = (upper ? "0123456789ABCDEF" : "0123456789abcdef").toCharArray();
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 255;
            result[i * 2] = digits[value >>> 4];
            result[i * 2 + 1] = digits[value & 15];
        }
        return new String(result);
    }

    public static long retryDelay(int tries) {
        return tries < 3 ? 0 : tries >= 8 ? 30000 : (tries - 2) * 5000L;
    }

    public static long remaining(long retryMillis, long lastUptime, long now) {
        if (retryMillis <= 0) return 0;
        // A new boot restarts the remaining interval, never subtracts a negative uptime.
        long elapsed = now >= lastUptime && lastUptime >= 0 ? now - lastUptime : 0;
        return elapsed >= retryMillis ? 0 : retryMillis - elapsed;
    }
}

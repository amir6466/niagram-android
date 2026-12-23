package org.telegram.messenger;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Versioned slow verifier; no provider pin, credential logging or legacy-digest fallback. API 26+. */
public final class NiagramRestrictedKdf {
    public static final int VERSION = 1, ITERATIONS = 600000;
    public static final int MIN_ITERATIONS = 600000, MAX_ITERATIONS = 1200000;
    public static final class Record {
        public final int version, iterations;
        private final byte[] salt, hash;
        public Record(int version, int iterations, byte[] salt, byte[] hash) {
            if (version != VERSION || iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS
                    || salt == null || salt.length != 32 || hash == null || hash.length != 32)
                throw new IllegalArgumentException("Invalid secondary verifier metadata");
            this.version=version;this.iterations=iterations;this.salt=salt.clone();this.hash=hash.clone();
        }
        public byte[] salt() { return salt.clone(); }
        public byte[] hash() { return hash.clone(); }
    }
    private NiagramRestrictedKdf() {}
    public static Record create(char[] credential) throws GeneralSecurityException {
        byte[] salt = new byte[32]; new SecureRandom().nextBytes(salt);
        byte[] hash = derive(credential, salt, ITERATIONS);
        try { return new Record(VERSION, ITERATIONS, salt, hash); }
        finally { Arrays.fill(hash, (byte) 0); }
    }
    public static boolean verify(char[] credential, Record record) throws GeneralSecurityException {
        if (record == null) return false;
        byte[] actual = derive(credential, record.salt, record.iterations);
        try { return MessageDigest.isEqual(record.hash, actual); }
        finally { Arrays.fill(actual, (byte) 0); }
    }
    private static byte[] derive(char[] credential, byte[] salt, int iterations) throws GeneralSecurityException {
        if (credential == null || credential.length < 1 || credential.length > 128) throw new IllegalArgumentException("Credential length");
        PBEKeySpec spec = new PBEKeySpec(credential, salt, iterations, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
}

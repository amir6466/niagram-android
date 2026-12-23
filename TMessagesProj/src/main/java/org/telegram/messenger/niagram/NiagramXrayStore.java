package org.telegram.messenger.niagram;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.UserConfig;

/** Device-wide encrypted profile. A stored profile alone never starts a transport. */
public final class NiagramXrayStore {
    private static final String ALIAS = "niagram.classic.xray.v1";
    private static final String SHARED_FILE = "shared_profile.bin";
    private static final byte[] SHARED_AAD = "niagram_xray:shared_profile:v2".getBytes(StandardCharsets.UTF_8);
    private static final int LEGACY_VERSION = 1;
    private static final int SHARED_VERSION = 2;

    private NiagramXrayStore() {}

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) {
            SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
            if (existing != null) {
                return existing;
            }
        } else if (create) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            return generator.generateKey();
        }
        throw new KeyStoreException("Xray key unavailable");
    }

    private static AtomicFile file(String name) throws IOException {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            throw new IOException("Xray storage unavailable");
        }
        File directory = new File(context.getNoBackupFilesDir(), "niagram_xray");
        if (directory.exists() && !directory.isDirectory()) {
            throw new IOException("Xray storage unavailable");
        }
        return new AtomicFile(new File(directory, name));
    }

    private static void requireCurrent(int slot, NiagramRestrictedAccess.Token origin) {
        if (origin == null || origin.account != slot || !NiagramXrayController.canEdit(slot)
                || !NiagramRestrictedAccess.current(origin)) {
            throw new SecurityException("Xray account");
        }
    }

    private static void requireStopped() throws IOException {
        if (NiagramXrayController.hasLease()) {
            throw new IOException("Xray connection active");
        }
    }

    public static void save(int slot, String source, NiagramRestrictedAccess.Token origin) throws Exception {
        synchronized (NiagramRestrictedAccess.class) {
            requireCurrent(slot, origin);
            requireStopped();
            NiagramXrayProfile profile = NiagramXrayProfile.parse(source);
            writeShared(file(SHARED_FILE), profile.source, slot, origin);
        }
    }

    public static void delete(int slot, NiagramRestrictedAccess.Token origin) throws Exception {
        synchronized (NiagramRestrictedAccess.class) {
            requireCurrent(slot, origin);
            requireStopped();
            // Mark this explicit removal atomically so that old account files cannot resurrect the profile.
            writeShared(file(SHARED_FILE), null, slot, origin);
        }
    }

    public static NiagramXrayProfile load(int slot) throws Exception {
        synchronized (NiagramRestrictedAccess.class) {
            if (!NiagramXrayController.canEdit(slot)) {
                throw new SecurityException("Xray account");
            }
            NiagramRestrictedAccess.Token origin = NiagramRestrictedAccess.capture(slot);
            requireCurrent(slot, origin);
            AtomicFile shared = file(SHARED_FILE);
            NiagramXrayProfile profile;
            try {
                profile = readProfile(shared, SHARED_VERSION, SHARED_AAD);
            } catch (FileNotFoundException absent) {
                profile = migrate(shared, slot, origin);
            }
            requireCurrent(slot, origin);
            if (profile == null) {
                throw new FileNotFoundException("Xray profile not configured");
            }
            return profile;
        }
    }

    private static boolean eligibleLegacyAccount(int slot) {
        return slot >= 0 && slot < UserConfig.MAX_ACCOUNT_COUNT
                && !NiagramConfig.accountOff(slot)
                && NiagramRestrictedAccess.mode(slot) == NiagramRestrictedAccess.Mode.FULL
                && UserConfig.getInstance(slot).isClientActivated()
                && UserConfig.getInstance(slot).getClientUserId() > 0;
    }

    private static NiagramXrayProfile readLegacy(int slot) throws Exception {
        UserConfig account = UserConfig.getInstance(slot);
        String owner = slot + ":" + account.getClientUserId() + ":" + account.loginTime;
        return readProfile(file("profile_" + slot + ".bin"), LEGACY_VERSION, owner.getBytes(StandardCharsets.UTF_8));
    }

    private static NiagramXrayProfile migrate(AtomicFile shared, int slot, NiagramRestrictedAccess.Token origin) throws Exception {
        int runningSlot = NiagramXrayController.legacyProfileAccount();
        if (runningSlot >= 0) {
            // Prefer the profile already serving the route and defer migration if it cannot be verified.
            if (!eligibleLegacyAccount(runningSlot)) {
                throw new IOException("Xray active profile unavailable");
            }
            NiagramXrayProfile profile;
            try {
                profile = readLegacy(runningSlot);
            } catch (FileNotFoundException absent) {
                throw new IOException("Xray active profile unavailable", absent);
            }
            writeShared(shared, profile.source, slot, origin);
            return profile;
        }

        Exception readFailure = null;
        NiagramXrayProfile chosen = null;
        // The selected slot wins. Otherwise use the first readable active slot in stable slot order.
        for (int offset = -1; offset < UserConfig.MAX_ACCOUNT_COUNT; offset++) {
            int candidate = offset < 0 ? slot : offset;
            if ((offset >= 0 && candidate == slot) || !eligibleLegacyAccount(candidate)) {
                continue;
            }
            try {
                chosen = readLegacy(candidate);
                break;
            } catch (FileNotFoundException absent) {
                // Continue looking for a legacy profile in another activated account.
            } catch (SecurityException denied) {
                throw denied;
            } catch (Exception unavailable) {
                if (readFailure == null) {
                    readFailure = unavailable;
                }
            }
        }
        if (chosen != null) {
            writeShared(shared, chosen.source, slot, origin);
        } else if (readFailure != null) {
            throw readFailure;
        }
        // Keep every original file for rollback. A shared record takes precedence from now on.
        return chosen;
    }

    private static FileInputStream openRead(AtomicFile file) throws IOException {
        try {
            return file.openRead();
        } catch (FileNotFoundException absent) {
            File base = file.getBaseFile();
            File parent = base.getParentFile();
            if (base.exists() || new File(base.getPath() + ".bak").exists()
                    || new File(base.getPath() + ".new").exists()
                    || parent.exists() && !parent.canRead()) {
                throw new IOException("Xray profile unreadable", absent);
            }
            throw absent;
        }
    }

    private static NiagramXrayProfile readProfile(AtomicFile file, int version, byte[] aad) throws Exception {
        byte[] iv;
        byte[] encrypted;
        try (DataInputStream in = new DataInputStream(openRead(file))) {
            if (in.readInt() != version || in.readInt() != 12) {
                throw new IOException("Xray profile header");
            }
            iv = new byte[12];
            in.readFully(iv);
            int size = in.readInt();
            if (size < 16 || size > NiagramXrayProfile.MAX_SOURCE * 4 + 16) {
                throw new IOException("Xray profile size");
            }
            encrypted = new byte[size];
            in.readFully(encrypted);
            if (in.read() != -1) {
                throw new IOException("Xray profile trailing data");
            }
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, iv));
        cipher.updateAAD(aad);
        byte[] clear = cipher.doFinal(encrypted);
        try {
            if (version == SHARED_VERSION && clear.length == 0) {
                return null;
            }
            return NiagramXrayProfile.parse(new String(clear, StandardCharsets.UTF_8));
        } finally {
            Arrays.fill(clear, (byte) 0);
        }
    }

    private static void writeShared(AtomicFile file, String source, int slot, NiagramRestrictedAccess.Token origin) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        cipher.updateAAD(SHARED_AAD);
        byte[] clear = source == null ? new byte[0] : source.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted;
        try {
            encrypted = cipher.doFinal(clear);
        } finally {
            Arrays.fill(clear, (byte) 0);
        }

        requireCurrent(slot, origin);
        File directory = file.getBaseFile().getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Xray storage unavailable");
        }
        FileOutputStream stream = file.startWrite();
        try {
            DataOutputStream out = new DataOutputStream(stream);
            out.writeInt(SHARED_VERSION);
            out.writeInt(cipher.getIV().length);
            out.write(cipher.getIV());
            out.writeInt(encrypted.length);
            out.write(encrypted);
            out.flush();
            file.finishWrite(stream);
        } catch (Exception failure) {
            file.failWrite(stream);
            throw failure;
        }

        NiagramXrayProfile stored = readProfile(file, SHARED_VERSION, SHARED_AAD);
        if (source == null ? stored != null : stored == null || !source.equals(stored.source)) {
            throw new IOException("Xray profile write failed");
        }
    }
}

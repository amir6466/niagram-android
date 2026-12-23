package org.telegram.messenger;

import java.io.File;
import org.telegram.tgnet.TLRPC;

/** Accepted1.1 encrypted local cache lookup; no decryption/export/copy here. */
public final class NiagramMarkedMedia {
    private NiagramMarkedMedia() {}

    public static File getPathToMessage(int account, TLRPC.Message message) {
        return getPathToMessage(account, message, true);
    }

    public static File getPathToMessage(int account, TLRPC.Message message, boolean databaseQueue) {
        File plain = FileLoader.getInstance(account).getPathToMessage(message, databaseQueue);
        if (message == null || !message.niagramMarkedEncryptedCache) return plain;
        if (message.niagramMarkedAccount != account || message.niagramMarkedOwner <= 0
                || !UserConfig.getInstance(account).isClientActivated()
                || UserConfig.getInstance(account).getClientUserId() != message.niagramMarkedOwner) {
            // A retired snapshot must not resolve to the next owner of the same slot.
            return new File(FileLoader.getInternalCacheDir(), ".niagram-inactive-snapshot/" + plain.getName());
        }
        return preferEncrypted(plain, FileLoader.getInternalCacheDir());
    }

    public static File preferEncrypted(File plain, File keyDirectory) {
        if (plain == null || plain.isFile()) return plain;
        File encrypted = new File(plain.getAbsolutePath() + ".enc");
        File key = new File(keyDirectory, plain.getName() + ".enc.key");
        // Native EncryptedFileInputStream/EncryptedFileDataSource consume32-byte key+16-byte IV.
        return encrypted.isFile() && key.isFile() && key.length() >= 48 ? encrypted : plain;
    }
}

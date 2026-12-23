package org.telegram.messenger;

import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/** Relative public-media folders only. No arbitrary storage path or media-lifetime override. */
public final class NiagramXfSavePaths {
    private NiagramXfSavePaths() {}

    public static String folder(String legacy, MessageObject message) {
        String base = base(NiagramXfConfig.globalString("customSavePath", null), legacy);
        if (!NiagramXfConfig.globalBool("SaveToChatSubfolder", false) || message == null || message.messageOwner == null
                || message.currentAccount < 0 || message.currentAccount >= UserConfig.MAX_ACCOUNT_COUNT
                || DialogObject.isEncryptedDialog(message.getDialogId()) || message.isSecretMedia()
                || message.messageOwner.noforwards) return base;
        TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (media != null && media.ttl_seconds > 0) return base;
        long peer = message.getDialogId();
        String name = null;
        if (DialogObject.isUserDialog(peer)) {
            TLRPC.User user = MessagesController.getInstance(message.currentAccount).getUser(peer);
            if (user != null) name = UserObject.getUserName(user);
        } else {
            TLRPC.Chat chat = MessagesController.getInstance(message.currentAccount).getChat(-peer);
            if (chat != null) name = chat.title;
        }
        String chat = chatName(name, peer);
        return base == null || base.length() == 0 ? chat : base + File.separator + chat;
    }

    static String base(String configured, String legacy) {
        if (configured == null) return legacy;
        String value = configured.trim();
        if (value.length() == 0) return "";
        if (value.length() > 255 || value.equals(".") || value.equals("..") || !value.matches("[A-Za-z0-9._ -]+")) return legacy;
        return value;
    }

    static String chatName(String name, long peer) {
        String value = name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFKC);
        value = value.replaceAll("[\\u200B-\\u206F]", "");
        value = value.replaceAll("[\\p{Cc}\\p{Cf}\\\\/:*?\"<>|]", "_");
        value = value.trim().replaceAll("^\\.+|\\.+$", "");
        if (value.length() == 0) return Long.toString(peer);
        int end = 0, bytes = 0;
        while (end < value.length()) {
            int codePoint = value.codePointAt(end);
            int next = end + Character.charCount(codePoint);
            int size = value.substring(end, next).getBytes(StandardCharsets.UTF_8).length;
            if (bytes + size > 240) break;
            bytes += size;
            end = next;
        }
        String result = value.substring(0, end).trim().replaceAll("[ .]+$", "");
        return result.length() == 0 ? Long.toString(peer) : result;
    }
}

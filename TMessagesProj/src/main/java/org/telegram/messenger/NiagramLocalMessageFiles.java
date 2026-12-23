package org.telegram.messenger;

import android.content.Context;
import android.util.SparseArray;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;

/** Optional, explicit removal of managed downloads for a confirmed message deletion. */
public final class NiagramLocalMessageFiles {
    private final int account;
    private final long userId;
    private final ArrayList<Target> targets = new ArrayList<>();

    private static final class Target {
        final int directory;
        final long id;
        final int dc;
        final String name;
        final String attachPath;
        final String localPath;

        Target(int directory, long id, int dc, TLObject media, String attachPath, String localPath) {
            this.directory = directory;
            this.id = id;
            this.dc = dc;
            this.name = FileLoader.getAttachFileName(media);
            this.attachPath = attachPath;
            this.localPath = localPath;
        }
    }

    public NiagramLocalMessageFiles(int account, MessageObject selected, SparseArray<MessageObject>[] selection, MessageObject.GroupedMessages group) {
        this.account = account;
        userId = UserConfig.getInstance(account).getClientUserId();
        if (userId == 0) {
            return;
        }
        if (selected != null) {
            if (group != null) {
                for (MessageObject message : group.messages) {
                    add(message);
                }
            } else {
                add(selected);
            }
        } else if (selection != null) {
            for (SparseArray<MessageObject> messages : selection) {
                for (int i = 0; i < messages.size(); ++i) {
                    add(messages.valueAt(i));
                }
            }
        }
    }

    private void add(MessageObject message) {
        if (message == null || message.currentAccount != account || message.getId() <= 0 || message.deleted || message.niagramMarkedSnapshot ||
                message.isEphemeral() || message.isSponsored() || message.isPaidSuggestedPostProtected() ||
                !(message.messageOwner instanceof TLRPC.TL_message) || DialogObject.isEncryptedDialog(message.getDialogId())) {
            return;
        }
        TLRPC.Message owner = message.messageOwner;
        TLRPC.MessageMedia media = owner.media;
        if (media == null || media.ttl_seconds != 0) {
            return;
        }
        if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null && media.photo.sizes != null) {
            TLRPC.PhotoSize photo = FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
            if (photo != null && photo.location != null && photo.location.key == null && photo.size >= 0 &&
                    !(photo instanceof TLRPC.TL_photoStrippedSize) && !(photo instanceof TLRPC.TL_photoPathSize) &&
                    !(photo.location.volume_id == Integer.MIN_VALUE && photo.location.local_id < 0)) {
                add(new Target(FileLoader.MEDIA_DIR_IMAGE, photo.location.volume_id, photo.location.dc_id + (photo.location.local_id << 16), photo, owner.attachPath, null));
            }
        } else if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null) {
            TLRPC.Document document = media.document;
            if (document.id == 0 || document.key != null || document.mime_type == null || MediaDataController.getInstance(account).ringtoneDataStore.contains(document.id)) {
                return;
            }
            int directory = FileLoader.MEDIA_DIR_DOCUMENT;
            if (MessageObject.isVoiceDocument(document)) {
                directory = FileLoader.MEDIA_DIR_AUDIO;
            } else if (MessageObject.isVideoDocument(document)) {
                directory = FileLoader.MEDIA_DIR_VIDEO;
            }
            add(new Target(directory, document.id, document.dc_id, document, owner.attachPath, document.localPath));
        }
    }

    private void add(Target target) {
        if (!target.name.isEmpty() && target.name.equals(new File(target.name).getName()) &&
                !target.name.contains("\\") && !target.name.equals(".") && !target.name.equals("..")) {
            targets.add(target);
        }
    }

    public boolean hasTargets() {
        return !targets.isEmpty();
    }

    public void delete() {
        if (!hasTargets()) {
            return;
        }
        FileLoader loader = FileLoader.getInstance(account);
        loader.getFileLoaderQueue().postRunnable(() -> {
            if (UserConfig.getInstance(account).getClientUserId() != userId) {
                return;
            }
            Context context = ApplicationLoader.applicationContext;
            ArrayList<File> ownedRoots = new ArrayList<>();
            ownedRoots.add(context.getCacheDir());
            ownedRoots.add(new File(context.getFilesDir(), "cache"));
            for (File root : context.getExternalCacheDirs()) {
                ownedRoots.add(root);
            }
            for (File root : context.getExternalFilesDirs(null)) {
                ownedRoots.add(root);
            }
            HashSet<File> files = new HashSet<>();
            for (Target target : targets) {
                File media = FileLoader.checkDirectory(target.directory);
                File cache = FileLoader.checkDirectory(FileLoader.MEDIA_DIR_CACHE);
                collect(files, child(media, target.name), media, ownedRoots, target);
                collect(files, child(cache, target.name), cache, ownedRoots, target);
                if (target.id != 0) {
                    String downloadedPath = loader.getFileDatabase().getDownloadedPath(target.id, target.dc, target.directory);
                    if (downloadedPath != null) {
                        File downloaded = new File(downloadedPath);
                        collect(files, downloaded, FileLoader.checkDirectory(FileLoader.MEDIA_DIR_FILES), ownedRoots, target);
                    }
                }
            }
            for (File file : files) {
                try {
                    if (UserConfig.getInstance(account).getClientUserId() != userId) {
                        return;
                    }
                    if (file.isFile() && file.equals(file.getCanonicalFile()) && !file.delete()) {
                        FileLog.w("Unable to remove selected message download");
                    }
                } catch (IOException | SecurityException e) {
                    FileLog.e(e);
                }
            }
        });
    }

    private static File child(File directory, String name) {
        return directory == null ? null : new File(directory, name);
    }

    private static void collect(HashSet<File> files, File candidate, File directory, ArrayList<File> ownedRoots, Target target) {
        if (candidate == null || directory == null || !candidate.isAbsolute() || candidate.getParentFile() == null) {
            return;
        }
        try {
            File parent = candidate.getParentFile().getCanonicalFile();
            File canonical = candidate.getCanonicalFile();
            if (!directory.getCanonicalFile().equals(parent) || !new File(parent, candidate.getName()).equals(canonical) || !canonical.isFile() ||
                    samePath(canonical, target.attachPath) || samePath(canonical, target.localPath)) {
                return;
            }
            for (File root : ownedRoots) {
                if (root != null) {
                    File owned = root.getCanonicalFile();
                    if (owned.equals(parent) || parent.getPath().startsWith(owned.getPath() + File.separator)) {
                        files.add(canonical);
                        return;
                    }
                }
            }
        } catch (IOException | SecurityException e) {
            FileLog.e(e);
        }
    }

    private static boolean samePath(File candidate, String path) throws IOException {
        return path != null && !path.isEmpty() && candidate.equals(new File(path).getCanonicalFile());
    }
}

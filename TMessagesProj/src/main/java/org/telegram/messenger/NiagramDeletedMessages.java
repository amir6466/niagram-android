package org.telegram.messenger;

import android.content.ContentValues;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import androidx.collection.LongSparseArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Owner-scoped ordinary cloud snapshots, separate from Telegram's message database. */
public final class NiagramDeletedMessages {
    private static final Object LOCK = NiagramRestrictedAccess.class;
    private static final long[] epochs = new long[NiagramAccounts.CAPACITY];
    private static final long[] clearEpochs = new long[NiagramAccounts.CAPACITY];
    static final String SCHEMA = "CREATE TABLE IF NOT EXISTS entries (sequence INTEGER PRIMARY KEY AUTOINCREMENT, dialog INTEGER NOT NULL, mid INTEGER NOT NULL, removed INTEGER NOT NULL, date INTEGER NOT NULL, body TEXT NOT NULL, attachment INTEGER NOT NULL, UNIQUE(dialog,mid))";
    static final String INLINE_SCHEMA = "CREATE TABLE IF NOT EXISTS inline_entries (dialog INTEGER NOT NULL, mid INTEGER NOT NULL, data BLOB NOT NULL, media_path TEXT NOT NULL, preview_path TEXT NOT NULL, PRIMARY KEY(dialog,mid))";
    static final String REMOVED_SCHEMA = "CREATE TABLE IF NOT EXISTS inline_removed (dialog INTEGER NOT NULL, mid INTEGER NOT NULL, PRIMARY KEY(dialog,mid))";
    static final String DIALOG_INDEX="CREATE INDEX IF NOT EXISTS entries_dialog_sequence ON entries(dialog,sequence DESC)";
    private NiagramDeletedMessages() {}

    public static String preferenceKey(long owner) { return "NIAGRAM_KEEP_DELETED_TEXT_" + owner; }

    public static boolean isEnabled(int account) {
        if (!NiagramAccounts.isValidSlot(account)) return false;
        UserConfig user = UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId() > 0
                && NiagramConfig.account(account).getBoolean(preferenceKey(user.getClientUserId()), false);
    }

    public static void setEnabled(int account, boolean enabled) {
        synchronized (LOCK) {
            if (!NiagramAccounts.isValidSlot(account)) return;
            UserConfig user = UserConfig.getInstance(account);
            if (!identity(account, user.getClientUserId(), user.loginTime)) return;
            epochs[account]++;
            NiagramConfig.account(account).edit().putBoolean(preferenceKey(user.getClientUserId()), enabled).apply();
        }
    }

    private static boolean identity(int account, long owner, int login) {
        if (!NiagramAccounts.isValidSlot(account) || owner <= 0 || NiagramConfig.accountOff(account)) return false;
        UserConfig user = UserConfig.getInstance(account);
        return user.isClientActivated() && user.getClientUserId() == owner && user.loginTime == login
                && NiagramRestrictedAccess.mode(account) == NiagramRestrictedAccess.Mode.FULL;
    }

    private static boolean viewer(int account, long owner, int login) {
        return identity(account, owner, login) && UserConfig.selectedAccount == account
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private static File databaseFile(int account, long owner) {
        File directory = ApplicationLoader.getFilesDirFixed();
        if (account != 0) directory = new File(directory, "account" + account);
        return new File(directory, "niagram_deleted_text_" + owner + ".db");
    }

    private static boolean exists(int account, long owner) { return databaseFile(account, owner).isFile(); }

    private static android.database.sqlite.SQLiteDatabase open(int account, long owner) {
        File directory = databaseFile(account, owner).getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IllegalStateException("Archive directory unavailable");
        android.database.sqlite.SQLiteDatabase db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(
                databaseFile(account, owner), null);
        try { db.execSQL(SCHEMA); db.execSQL(INLINE_SCHEMA); db.execSQL(REMOVED_SCHEMA); db.execSQL(DIALOG_INDEX); return db; }
        catch (RuntimeException failure) { db.close(); throw failure; }
    }

    public static Capture captureLease(int account) {
        synchronized (LOCK) {
            if (!isEnabled(account)) return null;
            UserConfig user = UserConfig.getInstance(account);
            return identity(account, user.getClientUserId(), user.loginTime) ? new Capture(account, user) : null;
        }
    }

    static boolean eligible(TLRPC.Message message, long dialog) {
        if (!(message instanceof TLRPC.TL_message) || message.id <= 0 || dialog == 0
                || DialogObject.isEncryptedDialog(dialog) || dialog == 777000 || dialog == UserObject.VERIFY
                || message.from_id != null && message.from_id.user_id == 777000
                || message.ttl != 0 || message.ttl_period != 0 || message.destroyTime != 0
                || message.destroyTimeMillis != 0 || message.expire_date != 0 || MessageObject.isEphemeral(message)
                || message.niagramMarkedEncryptedCache || message.niagramMarkedOncePhoto
                || message.rich_message != null
                || message.action != null && !(message.action instanceof TLRPC.TL_messageActionEmpty)) return false;
        TLRPC.MessageMedia media = message.media;
        if (media != null && media.ttl_seconds != 0) return false;
        return media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage
                || media instanceof TLRPC.TL_messageMediaPhoto && media.photo instanceof TLRPC.TL_photo
                || media instanceof TLRPC.TL_messageMediaDocument && media.document instanceof TLRPC.TL_document && media.document.key == null
                || media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaVenue
                || media instanceof TLRPC.TL_messageMediaContact;
    }

    static boolean inlineEligible(TLRPC.Message message, long dialog) {
        if (!eligible(message, dialog)) return false;
        TLRPC.MessageMedia media = message.media;
        return media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage
                || media instanceof TLRPC.TL_messageMediaPhoto
                || media instanceof TLRPC.TL_messageMediaDocument && (MessageObject.isVoiceMessage(message)
                || MessageObject.isVideoMessage(message) || MessageObject.isMusicMessage(message));
    }

    public static final class Capture {
        private final int account, login;
        private final long owner, epoch;
        private Capture(int account, UserConfig user) {
            this.account = account;
            owner = user.getClientUserId();
            login = user.loginTime;
            epoch = epochs[account];
        }
        private boolean live() {
            synchronized (LOCK) { return epoch == epochs[account] && identity(account, owner, login) && isEnabled(account); }
        }

        public Retained capture(org.telegram.SQLite.SQLiteDatabase source, long channel, ArrayList<Integer> ids) {
                if (!live() || source == null || ids == null || ids.isEmpty() || channel > 0) return null;
                android.database.sqlite.SQLiteDatabase archive = null;
                Retained retained = new Retained(account, owner, login);
                ArrayList<File> createdFiles = new ArrayList<>();
                boolean committed = false;
                try {
                    LinkedHashSet<Integer> unique = new LinkedHashSet<>();
                    for (Integer id : ids) if (id != null && id > 0) unique.add(id);
                    if (unique.isEmpty()) return null;
                    archive = open(account, owner);
                    archive.beginTransaction();
                    ArrayList<Integer> ordered = new ArrayList<>(unique);
                    for (int start = 0; start < ordered.size(); start += 200) {
                        int end = Math.min(start + 200, ordered.size());
                        String placeholders = String.join(",", Collections.nCopies(end - start, "?"));
                        String sql = "SELECT uid, mid, data FROM messages_v2 WHERE COALESCE(ttl,0) = 0 AND "
                                + (channel == 0 ? "is_channel = 0" : "uid = ?") + " AND mid IN(" + placeholders + ")";
                        ArrayList<Object> args = new ArrayList<>();
                        if (channel != 0) args.add(channel);
                        args.addAll(ordered.subList(start, end));
                        SQLiteCursor cursor = source.queryFinalized(sql, args.toArray());
                        try {
                            while (cursor.next()) {
                                if (!live()) break;
                                NativeByteBuffer buffer = cursor.byteBufferValue(2);
                                if (buffer == null) continue;
                                try {
                                    long dialog = cursor.longValue(0);
                                    int mid = cursor.intValue(1);
                                    TLRPC.Message message = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(false), false);
                                    if (message != null) message.readAttachPath(buffer, owner);
                                    if (message == null || message.id != mid || !eligible(message, dialog) || !org.telegram.messenger.NiagramXfSavePolicy.allowed(account,message,dialog,true)) continue;
                                    if (locallyRemoved(archive, dialog, mid)) continue;
                                    String body = message.message == null ? "" : message.message;
                                    boolean attachment = message.media != null && !(message.media instanceof TLRPC.TL_messageMediaEmpty)
                                            && !(message.media instanceof TLRPC.TL_messageMediaWebPage);
                                    if (body.isEmpty() && !attachment) continue;
                                    message.dialog_id = dialog;
                                    Stored stored = inlineEligible(message, dialog) ? readStored(archive, dialog, mid) : null;
                                    if (stored == null && inlineEligible(message, dialog)) {
                                        File primary = receivedMedia(account, message), preview = receivedPreview(account, message);
                                        String mediaPath = copyReceivedFile(account, owner, dialog, mid, primary, createdFiles, this::live);
                                        String previewPath = primary != null && primary.equals(preview) ? mediaPath
                                                : copyReceivedFile(account, owner, dialog, mid, preview, createdFiles, this::live);
                                        stored = new Stored(dialog, mid, serialize(message), mediaPath, previewPath);
                                        ContentValues snapshot = new ContentValues();
                                        snapshot.put("dialog", dialog);
                                        snapshot.put("mid", mid);
                                        snapshot.put("data", stored.data);
                                        snapshot.put("media_path", mediaPath);
                                        snapshot.put("preview_path", previewPath);
                                        if (archive.insertOrThrow("inline_entries", null, snapshot) < 0) throw new IllegalStateException("Snapshot unavailable");
                                    }
                                    ContentValues values = new ContentValues();
                                    values.put("dialog", dialog);
                                    values.put("mid", mid);
                                    values.put("removed", System.currentTimeMillis() / 1000);
                                    values.put("date", message.date);
                                    values.put("body", body);
                                    values.put("attachment", attachment ? 1 : 0);
                                    archive.insertWithOnConflict("entries", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE);
                                    if (stored != null) retained.rows.add(stored);
                                } catch (Exception invalid) {
                                    FileLog.e("Invalid cached row skipped by deleted-message archive");
                                } finally { buffer.reuse(); }
                            }
                        } finally { cursor.dispose(); }
                    }
                    synchronized (LOCK) {
                        if (live()) {
                            archive.setTransactionSuccessful();
                            archive.endTransaction();
                            committed = true;
                        }
                    }
                } catch (Exception unavailable) {
                    FileLog.e("Deleted-message snapshot archive unavailable");
                } finally {
                    if (archive != null) {
                        try { if (archive.inTransaction()) archive.endTransaction(); }
                        catch (RuntimeException failure) { FileLog.e("Deleted-message archive commit unavailable"); }
                        finally { archive.close(); }
                    }
                }
                if (!committed) {
                    for (File file : createdFiles) file.delete();
                    return null;
                }
                HashSet<String> referenced = new HashSet<>();
                for (Stored row : retained.rows) { referenced.add(row.mediaPath); referenced.add(row.previewPath); }
                for (File file : createdFiles) if (!referenced.contains(file.getAbsolutePath())) file.delete();
                return retained.rows.isEmpty() ? null : retained;
        }
    }

    private static final class Stored {
        final long dialog;
        final int mid;
        final byte[] data;
        final String mediaPath, previewPath;
        Stored(long dialog, int mid, byte[] data, String mediaPath, String previewPath) {
            this.dialog = dialog; this.mid = mid; this.data = data;
            this.mediaPath = mediaPath; this.previewPath = previewPath;
        }
        TLRPC.Message message(int account, long owner) {
            SerializedData stream = new SerializedData(data);
            try {
                TLRPC.Message message = TLRPC.Message.TLdeserialize(stream, stream.readInt32(true), true);
                if (!inlineEligible(message, dialog) || message.id != mid) return null;
                message.dialog_id = dialog;
                // A deleted link's text remains copyable without refreshing its preview online.
                if (message.media instanceof TLRPC.TL_messageMediaWebPage) message.media = new TLRPC.TL_messageMediaEmpty();
                message.niagramDeleted = true;
                message.grouped_id = 0; // Each retained attachment needs its own unambiguous trash marker.
                message.unread = false;
                message.media_unread = false;
                message.send_state = 0;
                message.attachPath = ownedFile(account, owner, mediaPath) != null ? mediaPath : "";
                message.niagramDeletedPreviewPath = ownedFile(account, owner, previewPath) != null ? previewPath : "";
                return message;
            } finally { stream.cleanup(); }
        }
    }

    /** Passed only after a successful archive transaction; never contains shared native objects. */
    public static final class Retained {
        private final int account, login;
        private final long owner;
        private final long clearEpoch;
        private final ArrayList<Stored> rows = new ArrayList<>();
        private Retained(int account, long owner, int login) {
            this.account = account; this.owner = owner; this.login = login;
            synchronized (LOCK) { clearEpoch = clearEpochs[account]; }
        }
        public TLRPC.Message find(long dialog, int mid) {
            if (!viewer(account, owner, login)) return null;
            synchronized (LOCK) { if (clearEpoch != clearEpochs[account]) return null; }
            for (Stored stored : rows) if (stored.dialog == dialog && stored.mid == mid) {
                try { return stored.message(account, owner); }
                catch (RuntimeException invalid) { return null; }
            }
            return null;
        }
    }

    private static byte[] serialize(TLRPC.Message message) {
        SerializedData stream = new SerializedData(message.getObjectSize());
        try { message.serializeToStream(stream); return stream.toByteArray(); }
        finally { stream.cleanup(); }
    }

    private static Stored readStored(android.database.sqlite.SQLiteDatabase db, long dialog, int mid) {
        try (android.database.Cursor cursor = db.rawQuery("SELECT data,media_path,preview_path FROM inline_entries WHERE dialog=? AND mid=?", new String[]{Long.toString(dialog), Integer.toString(mid)})) {
            return cursor.moveToFirst() ? new Stored(dialog, mid, cursor.getBlob(0), cursor.getString(1), cursor.getString(2)) : null;
        }
    }

    private static boolean locallyRemoved(android.database.sqlite.SQLiteDatabase db, long dialog, int mid) {
        try (android.database.Cursor cursor = db.rawQuery("SELECT 1 FROM inline_removed WHERE dialog=? AND mid=?", new String[]{Long.toString(dialog), Integer.toString(mid)})) {
            return cursor.moveToFirst();
        }
    }

    private static File mediaDirectory(int account, long owner) {
        File directory = ApplicationLoader.getFilesDirFixed();
        if (account != 0) directory = new File(directory, "account" + account);
        return new File(directory, "niagram_deleted_media_" + owner);
    }

    private static File ownedFile(int account, long owner, String path) {
        if (path == null || path.isEmpty()) return null;
        try {
            File file = new File(path).getCanonicalFile();
            return file.isFile() && file.length() > 0 && file.getParentFile().equals(mediaDirectory(account, owner).getCanonicalFile()) ? file : null;
        } catch (Exception invalid) { return null; }
    }

    /** Native viewers/player can use only this owner's private, already-received copy. */
    public static File getMediaFile(int account, TLRPC.Message message) {
        if (message == null || !message.niagramDeleted || !NiagramAccounts.isValidSlot(account)) return null;
        UserConfig user = UserConfig.getInstance(account);
        return identity(account, user.getClientUserId(), user.loginTime) ? ownedFile(account, user.getClientUserId(), message.attachPath) : null;
    }

    private static File present(File file) {
        return file != null && file.isFile() && file.length() > 0 && !file.getName().endsWith(".enc") ? file : null;
    }

    private static File receivedMedia(int account, TLRPC.Message message) {
        if (message.media instanceof TLRPC.TL_messageMediaWebPage) return null;
        FileLoader loader = FileLoader.getInstance(account);
        File file = present(loader.getPathToMessage(message, false, false));
        if (file != null) return file;
        if (message.attachPath != null && !message.attachPath.isEmpty()) {
            file = present(new File(message.attachPath));
            if (file != null) return file;
        }
        return present(loader.getPathToMessage(message, true, false));
    }

    private static File receivedPreview(int account, TLRPC.Message message) {
        if (message.media instanceof TLRPC.TL_messageMediaWebPage) return null;
        TLRPC.Document document = MessageObject.getDocument(message);
        TLRPC.Photo photo = MessageObject.getPhoto(message);
        if (document == null && photo == null) return null;
        File file = null;
        for (TLRPC.PhotoSize size : document != null ? document.thumbs : photo.sizes) {
            File candidate = present(FileLoader.getInstance(account).getPathToAttach(size, null, false, false));
            if (candidate == null) candidate = present(FileLoader.getInstance(account).getPathToAttach(size, null, true, false));
            if (candidate != null && (file == null || candidate.length() > file.length())) file = candidate;
        }
        return file;
    }

    private static String copyReceivedFile(int account, long owner, long dialog, int mid, File source, ArrayList<File> created, BooleanSupplier permitted) {
        if (source == null || !permitted.getAsBoolean()) return "";
        File temporary = null;
        try {
            File directory = mediaDirectory(account, owner);
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IllegalStateException("Media archive unavailable");
            String name = source.getName();
            int dot = name.lastIndexOf('.');
            String extension = dot >= 0 && name.substring(dot).matches("\\.[A-Za-z0-9]{1,8}") ? name.substring(dot) : ".bin";
            String token = dialog + "_" + mid + "_" + UUID.randomUUID();
            File target = new File(directory, token + extension);
            temporary = new File(directory, token + ".part");
            long expected = source.length(), modified = source.lastModified(), copied = 0;
            try (FileInputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (!permitted.getAsBoolean()) throw new IllegalStateException("Archive capture cancelled");
                    output.write(buffer, 0, read); copied += read;
                }
                if (!permitted.getAsBoolean()) throw new IllegalStateException("Archive capture cancelled");
                output.getFD().sync();
            }
            if (!permitted.getAsBoolean() || expected <= 0 || copied != expected || source.length() != expected || source.lastModified() != modified
                    || temporary.length() != expected || !temporary.renameTo(target)) throw new IllegalStateException("Media copy incomplete");
            created.add(target);
            return target.getAbsolutePath();
        } catch (Exception unavailable) {
            // The TL snapshot/text can still be retained; unavailable full media is never fetched again.
            if (permitted.getAsBoolean()) FileLog.e("Deleted-message local attachment copy unavailable");
            return "";
        } finally {
            if (temporary != null && temporary.exists()) temporary.delete();
        }
    }

    /** Merge presentation rows only, after native history hashes/storage/cursors have been calculated. */
    public static boolean hasInline(int account, long dialog) {
        if (!NiagramAccounts.isValidSlot(account) || dialog == 0 || DialogObject.isEncryptedDialog(dialog)) return false;
        synchronized (LOCK) {
            UserConfig user = UserConfig.getInstance(account);
            if (!identity(account, user.getClientUserId(), user.loginTime)) return false;
            if (!exists(account, user.getClientUserId())) return false;
            android.database.sqlite.SQLiteDatabase db = null;
            try {
                db = open(account, user.getClientUserId());
                try (android.database.Cursor cursor = db.rawQuery("SELECT 1 FROM inline_entries WHERE dialog=? LIMIT 1", new String[]{Long.toString(dialog)})) {
                    return cursor.moveToFirst();
                }
            } catch (Exception unavailable) { return false; }
            finally { if (db != null) db.close(); }
        }
    }

    public static InlinePage mergeHistory(int account, long dialog, ArrayList<MessageObject> objects,
                                    LongSparseArray<TLRPC.User> users, LongSparseArray<TLRPC.Chat> chats,
                                    int maxId, int offsetDate, int loadType, boolean isEnd) {
        if (dialog == 0 || DialogObject.isEncryptedDialog(dialog) || !NiagramAccounts.isValidSlot(account)) return null;
        UserConfig user = UserConfig.getInstance(account);
        long owner = user.getClientUserId();
        int login = user.loginTime;
        synchronized (LOCK) { if (!identity(account, owner, login)) return null; }
        if (!exists(account, owner)) return null;
        int low = Integer.MAX_VALUE, high = 0;
        HashSet<Integer> seen = new HashSet<>();
        for (MessageObject object : objects) {
            seen.add(object.getId());
            if (object.getId() > 0) { low = Math.min(low, object.getId()); high = Math.max(high, object.getId()); }
        }
        // The cursor is independent of native history IDs. Every continuation remains reachable.
        boolean initial = maxId == 0 && offsetDate == 0;
        if (high == 0 && !isEnd && !initial) return null;
        long lower = isEnd && loadType != 1 ? 0 : low;
        long upper = initial ? Integer.MAX_VALUE : high;
        if (high == 0) { lower = 0; upper = maxId > 0 ? maxId : Integer.MAX_VALUE; }
        InlinePage page = readInlinePage(account, owner, login, dialog, lower, upper, (long) Integer.MAX_VALUE + 1, users, chats);
        if (page == null) return null;
        ArrayList<MessageObject> unique = new ArrayList<>();
        for (MessageObject object : page.messages) if (!seen.contains(object.getId())) unique.add(object);
        ArrayList<MessageObject> merged = mergePresentation(objects, unique);
        synchronized (LOCK) {
            if (!identity(account, owner, login) || page.clearEpoch != clearEpochs[account]) return null;
            objects.clear(); objects.addAll(merged);
        }
        return page;
    }

    public static final class InlinePage {
        private final int account, login;
        private final long owner, lower, upper, before;
        private final long clearEpoch;
        public final long dialog;
        public final ArrayList<MessageObject> messages;
        public final boolean hasMore;
        private InlinePage(int account, long owner, int login, long dialog, long lower, long upper, long before, ArrayList<MessageObject> messages, boolean hasMore, long clearEpoch) {
            this.account = account; this.owner = owner; this.login = login; this.dialog = dialog;
            this.lower = lower; this.upper = upper; this.before = before; this.messages = messages; this.hasMore = hasMore;
            this.clearEpoch = clearEpoch;
        }
    }

    public static boolean isCurrent(InlinePage page, int account, long dialog) {
        if (page == null || page.account != account || page.dialog != dialog || !viewer(account, page.owner, page.login)) return false;
        synchronized (LOCK) { return page.clearEpoch == clearEpochs[account]; }
    }

    /** A local single-row erase can renew a continuation, retaining its exact lower/upper/MID cursor. */
    public static InlinePage renewPage(InlinePage page, int account, long dialog) {
        if (page == null || page.account != account || page.dialog != dialog || !viewer(account, page.owner, page.login)) return null;
        synchronized (LOCK) {
            return new InlinePage(account, page.owner, page.login, dialog, page.lower, page.upper, page.before,
                    new ArrayList<>(), page.hasMore, clearEpochs[account]);
        }
    }

    private static InlinePage readInlinePage(int account, long owner, int login, long dialog, long lower, long upper, long before,
                                             LongSparseArray<TLRPC.User> users, LongSparseArray<TLRPC.Chat> chats) {
        if (!identity(account, owner, login) || !exists(account, owner)) return null;
        final long generation;
        synchronized (LOCK) { generation = clearEpochs[account]; }
        android.database.sqlite.SQLiteDatabase db = null;
        try {
            db = open(account, owner);
            ArrayList<MessageObject> objects = new ArrayList<>();
            long next = 0;
            int rows = 0;
            boolean more = false;
            try (android.database.Cursor cursor = db.rawQuery("SELECT mid,data,media_path,preview_path FROM inline_entries WHERE dialog=? AND mid>=? AND mid<=? AND mid<? ORDER BY mid DESC LIMIT 101", new String[]{Long.toString(dialog), Long.toString(lower), Long.toString(upper), Long.toString(before)})) {
                while (cursor.moveToNext()) {
                    if (rows++ == 100) { more = true; break; }
                    int mid = cursor.getInt(0);
                    next = mid;
                    Stored stored = new Stored(dialog, mid, cursor.getBlob(1), cursor.getString(2), cursor.getString(3));
                    try {
                        TLRPC.Message message = stored.message(account, owner);
                        if (message == null) continue;
                        MessageObject object = new MessageObject(account, message, users, chats, true, false);
                        object.attachPathExists = !message.attachPath.isEmpty();
                        object.mediaExists = object.attachPathExists;
                        object.loadingCancelled = true;
                        objects.add(object);
                    } catch (RuntimeException invalid) { FileLog.e("Invalid archived snapshot skipped"); }
                }
            }
            synchronized (LOCK) {
                return identity(account, owner, login) && generation == clearEpochs[account]
                        ? new InlinePage(account, owner, login, dialog, lower, upper, next, objects, more, generation) : null;
            }
        } catch (Exception unavailable) { FileLog.e("Inline deleted history unavailable"); return null; }
        finally { if (db != null) db.close(); }
    }

    /** UI explicitly requests another bounded page; server history/read cursors are untouched. */
    public static void loadMore(InlinePage previous, Utilities.Callback<InlinePage> callback) {
        if (previous == null || !previous.hasMore || callback == null) return;
        MessagesStorage.getInstance(previous.account).getStorageQueue().postRunnable(() -> {
            InlinePage page = readInlinePage(previous.account, previous.owner, previous.login, previous.dialog,
                    previous.lower, previous.upper, previous.before, null, null);
            AndroidUtilities.runOnUIThread(() -> {
                if (isCurrent(previous, previous.account, previous.dialog)) callback.run(page);
            });
        });
    }

    // Inputs stay unmodified; no server/read cursor is derived from this presentation list.
    static ArrayList<MessageObject> mergePresentation(ArrayList<MessageObject> nativeObjects, ArrayList<MessageObject> archived) {
        ArrayList<MessageObject> merged = new ArrayList<>(nativeObjects.size() + archived.size());
        int next = 0;
        for (MessageObject object : nativeObjects) {
            if (object.getId() > 0) while (next < archived.size() && archived.get(next).getId() > object.getId()) merged.add(archived.get(next++));
            merged.add(object);
        }
        while (next < archived.size()) merged.add(archived.get(next++));
        return merged;
    }

    /** Explicit local deletion also removes snapshots so reopening cannot resurrect them. */
    public static void removeLocal(int account, long dialog, ArrayList<Integer> ids, Runnable onRemoved) {
        if (!NiagramAccounts.isValidSlot(account) || ids == null || ids.isEmpty()) return;
        UserConfig user = UserConfig.getInstance(account);
        long owner = user.getClientUserId();
        int login = user.loginTime;
        ArrayList<Integer> copy = new ArrayList<>(ids);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            boolean removed = false;
            synchronized (LOCK) {
                if (identity(account, owner, login)) {
                    if (!exists(account, owner) && !isEnabled(account)) {
                        clearEpochs[account]++;
                        archiveChanged(account, owner, login, dialog, copy, onRemoved);
                        return;
                    }
                    android.database.sqlite.SQLiteDatabase db = null;
                    ArrayList<File> files = new ArrayList<>();
                    try {
                        db = open(account, owner);
                        db.beginTransaction();
                        for (Integer mid : copy) {
                            if (mid == null || mid <= 0) continue;
                            ContentValues intent = new ContentValues();
                            intent.put("dialog", dialog); intent.put("mid", mid);
                            if (!locallyRemoved(db, dialog, mid)) db.insertOrThrow("inline_removed", null, intent);
                            Stored stored = readStored(db, dialog, mid);
                            if (stored != null) {
                                File media = ownedFile(account, owner, stored.mediaPath), preview = ownedFile(account, owner, stored.previewPath);
                                if (media != null) files.add(media);
                                if (preview != null) files.add(preview);
                            }
                            String[] args = {Long.toString(dialog), Integer.toString(mid)};
                            db.delete("inline_entries", "dialog=? AND mid=?", args);
                            db.delete("entries", "dialog=? AND mid=?", args);
                        }
                        db.setTransactionSuccessful();
                        db.endTransaction();
                        clearEpochs[account]++;
                        removed = true;
                        for (File file : files) file.delete();
                    } catch (Exception unavailable) { FileLog.e("Deleted snapshot removal unavailable"); }
                    finally {
                        if (db != null) {
                            try { if (db.inTransaction()) db.endTransaction(); }
                            catch (RuntimeException failedRollback) { FileLog.e("Deleted snapshot rollback unavailable"); }
                            finally { db.close(); }
                        }
                    }
                }
            }
            if (removed) archiveChanged(account, owner, login, dialog, copy, onRemoved);
        });
    }

    private static void archiveChanged(int account, long owner, int login, long dialog, ArrayList<Integer> ids, Runnable callback) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!identity(account, owner, login)) return;
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.niagramDeletedArchiveChanged, owner, login, dialog, ids);
            if (callback != null && viewer(account, owner, login)) callback.run();
        });
    }

    public static final class Entry {
        public long sequence, dialog, removedAt;
        public int messageId, date;
        public String text;
        public boolean attachment;
    }
    public static final class Page {
        public final ArrayList<Entry> entries = new ArrayList<>();
        public long next;
    }

    public static final class Revision {
        private final int account,login;private final long owner,clear,saving;
        private Revision(int account,long owner,int login){this.account=account;this.owner=owner;this.login=login;clear=clearEpochs[account];saving=epochs[account];}
        public boolean current(){synchronized(LOCK){return viewer(account,owner,login)&&clear==clearEpochs[account]&&saving==epochs[account];}}
    }
    public static Revision revision(int account,long owner,int login){synchronized(LOCK){return NiagramAccounts.isValidSlot(account)&&viewer(account,owner,login)?new Revision(account,owner,login):null;}}

    public static final class LocalStats {public long messages,dialogs,bytes;public boolean unavailable;}
    public static void loadStats(int account,long owner,int login,Utilities.Callback<LocalStats> callback){
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(()->{
            LocalStats result=new LocalStats();android.database.sqlite.SQLiteDatabase db=null;
            try{synchronized(LOCK){if(!viewer(account,owner,login))return;if(exists(account,owner)){db=open(account,owner);try(android.database.Cursor c=db.rawQuery("SELECT COUNT(*),COUNT(DISTINCT dialog) FROM entries",null)){if(c.moveToFirst()){result.messages=c.getLong(0);result.dialogs=c.getLong(1);}}result.bytes=databaseFile(account,owner).length();}}}catch(Exception unavailable){result.unavailable=true;}finally{if(db!=null)db.close();}
            AndroidUtilities.runOnUIThread(()->{if(viewer(account,owner,login))callback.run(result);});
        });
    }

    public static void loadPage(int account,long owner,int login,long before,Utilities.Callback<Page> callback){loadPage(account,owner,login,before,0,callback);}
    public static void loadPage(int account, long owner, int login, long before,long scopeDialog, Utilities.Callback<Page> callback) {
        if(scopeDialog!=0&&DialogObject.isEncryptedDialog(scopeDialog))return;
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            Page result = null;
            synchronized (LOCK) {
                if (viewer(account, owner, login) && before >= 0) {
                    android.database.sqlite.SQLiteDatabase db = null;
                    try {
                        result = new Page();
                        if (!exists(account, owner)) {
                            Page empty = result;
                            AndroidUtilities.runOnUIThread(() -> { if (viewer(account, owner, login)) callback.run(empty); });
                            return;
                        }
                        db = open(account, owner);
                        try (android.database.Cursor cursor = db.rawQuery(scopeDialog==0?"SELECT sequence, dialog, mid, removed, date, body, attachment FROM entries WHERE sequence < ? ORDER BY sequence DESC LIMIT 51":"SELECT sequence, dialog, mid, removed, date, body, attachment FROM entries WHERE sequence < ? AND dialog = ? ORDER BY sequence DESC LIMIT 51",
                                scopeDialog==0?new String[]{Long.toString(before == 0 ? Long.MAX_VALUE : before)}:new String[]{Long.toString(before == 0 ? Long.MAX_VALUE : before),Long.toString(scopeDialog)})) {
                            while (cursor.moveToNext()) {
                                if (result.entries.size() == 50) {
                                    result.next = result.entries.get(49).sequence;
                                    break;
                                }
                                Entry entry = new Entry();
                                entry.sequence = cursor.getLong(0);
                                entry.dialog = cursor.getLong(1);
                                entry.messageId = cursor.getInt(2);
                                entry.removedAt = cursor.getLong(3);
                                entry.date = cursor.getInt(4);
                                entry.text = cursor.getString(5);
                                entry.attachment = cursor.getInt(6) != 0;
                                result.entries.add(entry);
                            }
                        }
                    } catch (Exception failure) { result = null; }
                    finally { if (db != null) db.close(); }
                }
            }
            Page page = result;
            AndroidUtilities.runOnUIThread(() -> { if (viewer(account, owner, login)) callback.run(page); });
        });
    }

    public static void clear(int account,long owner,int login,Utilities.Callback<Boolean> callback){clearScoped(account,owner,login,0,null,callback);}
    public static void clearDialog(int account,long owner,int login,long dialog,Utilities.Callback<Boolean> callback){
        if(dialog==0||DialogObject.isEncryptedDialog(dialog))return;
        final NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);
        if(token==null)return;
        clearScoped(account,owner,login,dialog,token,success->{if(NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi())callback.run(success);});
    }
    private static void clearScoped(int account,long owner,int login,long scopeDialog,NiagramRestrictedAccess.Token scopeToken,Utilities.Callback<Boolean> callback){
        synchronized (LOCK) {
            if ((!viewer(account, owner, login)||scopeToken!=null&&(!NiagramRestrictedAccess.current(scopeToken)||!NiagramRestrictedAccess.fullUi()))) return;
            epochs[account]++;
        }
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            boolean cleared = false;
            synchronized (LOCK) {
                if (viewer(account, owner, login)&&(scopeToken==null||NiagramRestrictedAccess.current(scopeToken)&&NiagramRestrictedAccess.fullUi())) {
                    if (!exists(account, owner)) {
                        clearEpochs[account]++;
                        archiveChanged(account, owner, login, scopeDialog, null, () -> callback.run(true));
                        return;
                    }
                    android.database.sqlite.SQLiteDatabase db = null;
                    try {
                        db = open(account, owner);
                        ArrayList<File> files = new ArrayList<>();
                        try (android.database.Cursor cursor = db.rawQuery(scopeDialog==0?"SELECT media_path,preview_path FROM inline_entries":"SELECT media_path,preview_path FROM inline_entries WHERE dialog=?",scopeDialog==0?null:new String[]{Long.toString(scopeDialog)})) {
                            while (cursor.moveToNext()) for (int i = 0; i < 2; i++) {
                                File file = ownedFile(account, owner, cursor.getString(i));
                                if (file != null) files.add(file);
                            }
                        }
                        db.beginTransaction();
                        db.delete("entries",scopeDialog==0?null:"dialog=?",scopeDialog==0?null:new String[]{Long.toString(scopeDialog)});
                        db.delete("inline_entries",scopeDialog==0?null:"dialog=?",scopeDialog==0?null:new String[]{Long.toString(scopeDialog)});
                        db.delete("inline_removed",scopeDialog==0?null:"dialog=?",scopeDialog==0?null:new String[]{Long.toString(scopeDialog)});
                        db.setTransactionSuccessful();
                        db.endTransaction();
                        clearEpochs[account]++;
                        cleared = true;
                        for (File file : files) file.delete();
                    }
                    catch (Exception failure) { FileLog.e("Deleted-message archive clear unavailable"); }
                    finally {
                        if (db != null) {
                            try { if (db.inTransaction()) db.endTransaction(); }
                            catch (RuntimeException failedRollback) { FileLog.e("Deleted archive clear rollback unavailable"); }
                            finally { db.close(); }
                        }
                    }
                }
            }
            boolean success = cleared;
            if (success) archiveChanged(account, owner, login, scopeDialog, null, () -> callback.run(true));
            else AndroidUtilities.runOnUIThread(() -> { if (viewer(account, owner, login)&&(scopeToken==null||NiagramRestrictedAccess.current(scopeToken)&&NiagramRestrictedAccess.fullUi())) callback.run(false); });
        });
    }
}

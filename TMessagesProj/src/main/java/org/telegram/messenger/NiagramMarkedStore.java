package org.telegram.messenger;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** Local message snapshots. No forwarding, history writes, read acknowledgements or expiry tasks. */
public final class NiagramMarkedStore {
    private static final NiagramMarkedStore[] stores = new NiagramMarkedStore[NiagramAccounts.CAPACITY];
    private static final DispatchQueue queue = new DispatchQueue("niagramMarkedSnapshots");
    private final int account;
    private final long owner;
    private SQLiteDatabase database;
    private final ConcurrentHashMap<String, Boolean> markedState = new ConcurrentHashMap<>();
    private volatile long revision;
    private Snapshot pageSnapshot; // accessed only on the Marked storage queue
    private static final String LEGACY_OWNER = "NIAGRAM_MARKS_LEGACY_OWNER_V1";

    public interface Callback<T> {
        void done(T value, Throwable error);
    }

    public static synchronized NiagramMarkedStore getInstance(int account) {
        NiagramAccounts.requireSlot(account);
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0) throw new IllegalStateException("An authenticated account is required");
        if (stores[account] == null || stores[account].owner != owner) {
            NiagramMarkedStore retired = stores[account];
            if (retired != null) queue.postRunnable(retired::close);
            stores[account] = new NiagramMarkedStore(account, owner);
        }
        return stores[account];
    }

    private NiagramMarkedStore(int account, long owner) {
        this.account = account;
        this.owner = owner;
    }

    public boolean ownsCurrentAccount() {
        return UserConfig.getInstance(account).isClientActivated()
                && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private File directory() {
        File directory = ApplicationLoader.getFilesDirFixed();
        return account == 0 ? directory : new File(directory, "account" + account);
    }

    private SQLiteDatabase database() throws Exception {
        if (!ownsCurrentAccount()) throw new IllegalStateException("Account owner changed");
        if (database == null) {
            File directory = directory();
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IllegalStateException("Account directory unavailable");
            database = new SQLiteDatabase(new File(directory, "niagram_marked_" + owner + ".db").getPath());
            database.executeFast("CREATE TABLE IF NOT EXISTS snapshots (uid INTEGER NOT NULL, mid INTEGER NOT NULL, added INTEGER NOT NULL, data BLOB, removed INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(uid, mid))").stepThis().dispose();
            database.executeFast("CREATE TABLE IF NOT EXISTS snapshot_meta (name TEXT PRIMARY KEY, value INTEGER NOT NULL)").stepThis().dispose();
        }
        return database;
    }

    private void close() {
        if (database != null) {
            database.close();
            database = null;
        }
    }

    private static String key(long dialog, int message) {
        return dialog + ":" + message;
    }

    private void requireLogin(int login) {
        if (!ownsCurrentAccount() || UserConfig.getInstance(account).loginTime != login) {
            throw new IllegalStateException("Retired bookmark operation");
        }
    }

    private <T> void deliver(int login, Callback<T> callback, T value, Throwable error) {
        AndroidUtilities.runOnUIThread(() -> {
            if (ownsCurrentAccount() && UserConfig.getInstance(account).loginTime == login) callback.done(value, error);
        });
    }

    public static void pinLegacyOwnersAtStartup() {
        File base = ApplicationLoader.getFilesDirFixed();
        for (int slot = 0; slot < NiagramAccounts.CAPACITY; slot++) {
            File dir = slot == 0 ? base : new File(base, "account" + slot);
            if (!new File(dir, "bgramCache4.db").isFile()) continue;
            android.content.SharedPreferences prefs = NiagramConfig.account(slot);
            if (prefs.contains(LEGACY_OWNER)) continue;
            UserConfig config = UserConfig.getInstance(slot);
            long uid = config.isClientActivated() ? config.getClientUserId() : -1;
            if (!prefs.edit().putLong(LEGACY_OWNER, uid).commit()) {
                // Android can mutate its in-memory map even when disk persistence failed.
                prefs.edit().remove(LEGACY_OWNER).commit();
                FileLog.e(new IllegalStateException("Could not pin original bookmark ownership"));
            }
        }
    }

    public Boolean cachedMarked(long dialog, int mid) {
        return ownsCurrentAccount() ? markedState.get(key(dialog, mid)) : null;
    }

    public void checkMarked(long dialog, int mid, Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            boolean marked = false;
            Throwable failure = null;
            try {
                requireLogin(login);
                marked = readMarked(dialog, mid);
                markedState.put(key(dialog, mid), marked);
            } catch (Throwable error) { failure = error; FileLog.e(error); }
            deliver(login, callback, marked, failure);
        });
    }

    private boolean readMarked(long dialog, int mid) throws Exception {
        SQLiteDatabase db = database();
        SQLiteCursor local = db.queryFinalized("SELECT removed FROM snapshots WHERE uid = " + dialog + " AND mid = " + mid);
        try { if (local.next()) return local.intValue(0) == 0; }
        finally { local.dispose(); }
        SQLiteCursor state = db.queryFinalized("SELECT value FROM snapshot_meta WHERE name = 'legacy_cleared'");
        try { if (state.next() && state.intValue(0) != 0) return false; }
        finally { state.dispose(); }
        if (NiagramConfig.account(account).getLong(LEGACY_OWNER, 0) != owner) return false;
        File file = new File(directory(), "bgramCache4.db");
        if (!file.isFile()) return false;
        SQLiteDatabase legacy = new SQLiteDatabase(file.getPath());
        try {
            if (!legacy.tableExists("bgram_messages_v2")) return false;
            SQLiteCursor row = legacy.queryFinalized("SELECT bgram_flags FROM bgram_messages_v2 WHERE uid = " + dialog + " AND mid = " + mid);
            try { return row.next() && row.intValue(0) == 1; }
            finally { row.dispose(); }
        } finally { legacy.close(); }
    }

    public void toggle(MessageObject message, Callback<Boolean> callback) {
        mutate(message, true, callback);
    }
    public void toggle(MessageObject message,java.util.function.BooleanSupplier dispatchOwner,Callback<Boolean> callback){
        mutate(message,true,dispatchOwner,callback);
    }

    public void put(MessageObject message, Callback<Boolean> callback) {
        mutate(message, false, callback);
    }

    private void mutate(MessageObject message, boolean toggle, Callback<Boolean> callback) {mutate(message,toggle,null,callback);}
    private void mutate(MessageObject message, boolean toggle,java.util.function.BooleanSupplier dispatchOwner,Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        if (message == null || message.currentAccount != account || !ownsCurrentAccount()) {
            callback.done(false, new IllegalArgumentException("Foreign or retired message owner"));
            return;
        }
        // Snapshot on the caller's owner thread before the live message can change.
        final NativeByteBuffer snapshot;
        final long dialog = message.getDialogId();
        final int mid = message.getId();
        try {
            snapshot = new NativeByteBuffer(message.messageOwner.getObjectSize());
            message.messageOwner.serializeToStream(snapshot);
        } catch (Throwable error) {
            callback.done(false, error);
            return;
        }
        queue.postRunnable(() -> {
            Throwable failure = null;
            boolean next = true;
            SQLitePreparedStatement statement = null;
            try {
                requireLogin(login);
                if(dispatchOwner!=null&&!dispatchOwner.getAsBoolean())throw new IllegalStateException("Retired selection bookmark dispatch");
                next = !toggle || !readMarked(dialog, mid);
                statement = database().executeFast(next
                        ? "REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, ?, 0)"
                        : "REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, NULL, 1)");
                statement.bindLong(1, dialog);
                statement.bindInteger(2, mid);
                statement.bindLong(3, System.currentTimeMillis());
                if (next) statement.bindByteBuffer(4, snapshot);
                requireLogin(login);
                if(dispatchOwner!=null&&!dispatchOwner.getAsBoolean())throw new IllegalStateException("Retired selection bookmark commit");
                statement.step();
                markedState.put(key(dialog, mid), next);
                changed();
            } catch (Throwable error) {
                failure = error;
                FileLog.e(error);
            } finally {
                if (statement != null) statement.dispose();
                snapshot.reuse();
            }
            deliver(login, callback, next, failure);
        });
    }

    public void remove(long dialog, int mid, Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            Throwable failure = null;
            SQLitePreparedStatement statement = null;
            try {
                requireLogin(login);
                // A local tombstone hides inherited BGram rows without deleting its original DB.
                statement = database().executeFast("REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, NULL, 1)");
                statement.bindLong(1, dialog);
                statement.bindInteger(2, mid);
                statement.bindLong(3, System.currentTimeMillis());
                requireLogin(login);
                statement.step();
                markedState.put(key(dialog, mid), false);
                changed();
            } catch (Throwable error) {
                failure = error;
                FileLog.e(error);
            } finally {
                if (statement != null) statement.dispose();
            }
            deliver(login, callback, failure == null, failure);
        });
    }

    /** In-memory revision only; the accepted DB and backup formats are unchanged. */
    public long getRevision() { return revision; }

    private void changed() {
        revision++;
        pageSnapshot = null;
        org.telegram.ui.Cells.NiagramMarkedIndicator.onStoreChanged(
                account, owner, UserConfig.getInstance(account).loginTime);
    }

    private int order() {
        return NiagramConfig.account(account).getInt("BIFTOR_MARKED_MESSAGES_ORDER", 0);
    }

    private ArrayList<Entry> readEntries(boolean presentation) throws Exception {
        database();
        LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
        readLegacy(entries, presentation);
        SQLiteCursor cursor = database.queryFinalized("SELECT uid, mid, added, data, removed FROM snapshots");
        try {
            while (cursor.next()) {
                long uid = cursor.longValue(0);
                int mid = cursor.intValue(1);
                String key = key(uid, mid);
                if (cursor.intValue(4) != 0) entries.remove(key);
                else {
                    TLRPC.Message message = read(cursor, 3, uid, mid, presentation);
                    if (message != null) entries.put(key, new Entry(message, cursor.longValue(2)));
                }
            }
        } finally { cursor.dispose(); }
        final int order = order();
        ArrayList<Entry> ordered = new ArrayList<>(entries.values());
        ordered.sort((a, b) -> {
            int compare = Long.compare(order == 0 ? a.added : a.message.date, order == 0 ? b.added : b.message.date);
            if (compare == 0) compare = Integer.compare(a.message.id, b.message.id);
            if (compare == 0) compare = Long.compare(a.message.dialog_id, b.message.dialog_id);
            return compare;
        });
        return ordered;
    }

    private ArrayList<MessageObject> present(ArrayList<Entry> entries, int from, int to) {
        ArrayList<MessageObject> result = new ArrayList<>();
        for (int i = from; i < to; i++) {
            Entry entry = entries.get(i);
            MessageObject message = new MessageObject(account, entry.message, true, true);
            message.niagramMarkedSnapshot = true;
            message.niagramMarkedAdded = entry.added;
            result.add(message);
        }
        return result;
    }

    public void load(Callback<ArrayList<MessageObject>> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            ArrayList<MessageObject> result = new ArrayList<>();
            Throwable failure = null;
            try {
                requireLogin(login);
                ArrayList<Entry> entries = readEntries(true);
                result = present(entries, 0, entries.size());
                requireLogin(login);
            } catch (Throwable error) { failure = error; FileLog.e(error); }
            deliver(login, callback, result, failure);
        });
    }

    private static final class Snapshot {
        final long revision;
        final int login, order;
        final long ordinaryDialog;
        final ArrayList<Entry> entries;
        final java.util.HashSet<String> identities = new java.util.HashSet<>();
        Snapshot(long revision, int login, int order, ArrayList<Entry> entries) {
            this(revision, login, order, entries, 0);
        }
        Snapshot(long revision, int login, int order, ArrayList<Entry> entries, long ordinaryDialog) {
            this.revision = revision; this.login = login; this.order = order; this.entries = entries;
            this.ordinaryDialog = ordinaryDialog;
            for (Entry entry : entries) identities.add(key(entry.message.dialog_id, entry.message.id));
        }
    }

    public static final class PageCursor {
        private final NiagramMarkedStore store;
        private final Snapshot snapshot;
        private final int before;
        private PageCursor(NiagramMarkedStore store, Snapshot snapshot, int before) {
            this.store = store; this.snapshot = snapshot; this.before = before;
        }
    }

    public static final class Page {
        public final ArrayList<MessageObject> messages;
        public final PageCursor next;
        public final int total, order;
        public final long revision;
        private final Snapshot snapshot;
        private Page(ArrayList<MessageObject> messages, PageCursor next, Snapshot snapshot) {
            this.messages = messages; this.next = next; this.snapshot = snapshot;
            total = snapshot.entries.size(); revision = snapshot.revision; order = snapshot.order;
        }
        public boolean contains(long uid, int mid) { return snapshot.identities.contains(key(uid, mid)); }
    }

    /** Original 200-row visual pages. The legacy+overlay snapshot is resolved once per revision. */
    public void loadPage(PageCursor before, Callback<Page> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            Page result = null; Throwable failure = null;
            try {
                requireLogin(login);
                final int currentOrder = order();
                if (pageSnapshot == null || pageSnapshot.login != login || pageSnapshot.revision != revision || pageSnapshot.order != currentOrder) {
                    pageSnapshot = new Snapshot(revision, login, currentOrder, readEntries(true));
                }
                Snapshot snapshot = pageSnapshot;
                int end = snapshot.entries.size();
                if (before != null) {
                    if (before.store != this || before.snapshot != snapshot || before.before < 0 || before.before > end) {
                        throw new IllegalStateException("Retired bookmark page");
                    }
                    end = before.before;
                }
                int start = Math.max(0, end - 200);
                ArrayList<MessageObject> messages = present(snapshot.entries, start, end);
                requireLogin(login);
                result = new Page(messages, start == 0 ? null : new PageCursor(this, snapshot, start), snapshot);
            } catch (Throwable error) { failure = error; FileLog.e(error); }
            deliver(login, callback, result, failure);
        });
    }

    private void requireOrdinaryDialogPolicy(long dialog) {
        if (dialog == 0 || DialogObject.isEncryptedDialog(dialog)
                || MessagesController.getInstance(account).isPeerNoForwards(dialog))
            throw new IllegalStateException("Protected or invalid ordinary bookmark dialog");
    }

    private void requireOrdinaryDialog(int login, long dialog) {
        requireLogin(login);
        requireOrdinaryDialogPolicy(dialog);
    }

    /** Recheck on the UI queue: a peer may become protected after storage work. */
    private <T> void deliverOrdinaryDialog(int login, long dialog, Callback<T> callback, T value, Throwable error) {
        deliver(login, (delivered, failure) -> {
            try {
                requireOrdinaryDialog(login, dialog);
                if (value instanceof Page) for (MessageObject message : ((Page) value).messages) {
                    if (!ordinaryDialogSnapshot(message.messageOwner, dialog))
                        throw new IllegalStateException("Protected nested bookmark peer");
                }
            }
            catch (Throwable retired) { callback.done(null, retired); return; }
            callback.done(delivered, failure);
        }, value, error);
    }

    /** The chat-menu view excludes protected entries BEFORE any display normalization. */
    private boolean ordinaryDialogSnapshot(TLRPC.Message message, long dialog) {
        return message != null && dialog != 0 && !DialogObject.isEncryptedDialog(dialog)
                && message.dialog_id == dialog && ordinaryMarkedContent(message);
    }

    private boolean ordinaryMarkedContent(TLRPC.Message message) {
        java.util.IdentityHashMap<TLRPC.Message, Boolean> seen = new java.util.IdentityHashMap<>();
        int depth = 0;
        for (TLRPC.Message part = message; part != null; part = part.replyMessage) {
            final long peer = MessageObject.getDialogId(part);
            if (++depth > 16 || seen.put(part, true) != null || part.id <= 0
                    || part instanceof TLRPC.TL_message_secret || part instanceof TLRPC.TL_message_secret_layer72
                    || DialogObject.isEncryptedDialog(peer) || part.noforwards
                    || peer != 0 && MessagesController.getInstance(account).isPeerNoForwards(peer)
                    || part.niagramMarkedOncePhoto || part.niagramMarkedEncryptedCache
                    || part.ttl != 0 || part.ttl_period != 0 || part.destroyTime != 0
                    || part.media != null && part.media.ttl_seconds != 0
                    || part.media instanceof TLRPC.TL_messageMediaPaidMedia
                    || part.media instanceof TLRPC.TL_messageMediaStory) return false;
        }
        return message != null;
    }

    public boolean isOrdinaryDialogMessageAllowed(TLRPC.Message message, long dialog) {
        return ownsCurrentAccount() && dialog != 0 && !DialogObject.isEncryptedDialog(dialog)
                && !MessagesController.getInstance(account).isPeerNoForwards(dialog)
                && ordinaryDialogSnapshot(message, dialog);
    }

    private void requireOrdinaryEntriesPolicy(int login, long dialog, ArrayList<Entry> entries) {
        requireOrdinaryDialog(login, dialog);
        for (Entry entry : entries) if (!ordinaryDialogSnapshot(entry.message, dialog))
            throw new IllegalStateException("Protected nested bookmark peer");
        requireOrdinaryDialog(login, dialog);
    }

    private ArrayList<Entry> ordinaryDialogEntries(long dialog) throws Exception {
        requireOrdinaryDialogPolicy(dialog);
        ArrayList<Entry> ordinary = new ArrayList<>();
        for (Entry entry : readEntries(false)) {
            if (ordinaryDialogSnapshot(entry.message, dialog)) ordinary.add(entry);
        }
        requireOrdinaryDialogPolicy(dialog);
        return ordinary;
    }

    /** A cursor belongs to this owner, login, revision, order AND dialog. */
    public void loadOrdinaryDialogPage(long dialog, PageCursor before, Callback<Page> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            Page result = null; Throwable failure = null;
            try {
                requireOrdinaryDialog(login, dialog);
                requireOrdinaryDialogPolicy(dialog);
                final int currentOrder = order();
                Snapshot snapshot;
                int end;
                if (before == null) {
                    snapshot = new Snapshot(revision, login, currentOrder, ordinaryDialogEntries(dialog), dialog);
                    end = snapshot.entries.size();
                } else {
                    snapshot = before.snapshot;
                    if (before.store != this || snapshot.ordinaryDialog != dialog || snapshot.login != login
                            || snapshot.revision != revision || snapshot.order != currentOrder
                            || before.before < 0 || before.before > snapshot.entries.size()) {
                        throw new IllegalStateException("Retired or foreign dialog bookmark page");
                    }
                    end = before.before;
                }
                int start = Math.max(0, end - 200);
                requireOrdinaryEntriesPolicy(login, dialog, snapshot.entries);
                ArrayList<MessageObject> messages = present(snapshot.entries, start, end);
                requireOrdinaryDialog(login, dialog);
                result = new Page(messages, start == 0 ? null : new PageCursor(this, snapshot, start), snapshot);
            } catch (Throwable error) { failure = error; FileLog.e(error); }
            deliverOrdinaryDialog(login, dialog, callback, result, failure);
        });
    }

    /** Remove local ordinary marks in one dialog; native chat history and protected marks remain. */
    public void removeOrdinaryDialog(long dialog, Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            Throwable failure = null; boolean savepoint = false;
            SQLitePreparedStatement statement = null;
            try {
                requireOrdinaryDialog(login, dialog);
                ArrayList<Entry> ordinary = ordinaryDialogEntries(dialog);
                requireOrdinaryDialog(login, dialog);
                SQLiteDatabase db = database();
                db.executeFast("SAVEPOINT niagram_remove_dialog_marks").stepThis().dispose(); savepoint = true;
                statement = db.executeFast("REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, NULL, 1)");
                for (Entry entry : ordinary) {
                    requireOrdinaryDialog(login, dialog);
                    statement.requery();
                    statement.bindLong(1, dialog); statement.bindInteger(2, entry.message.id);
                    statement.bindLong(3, System.currentTimeMillis()); statement.step();
                }
                requireOrdinaryEntriesPolicy(login, dialog, ordinary);
                db.executeFast("RELEASE niagram_remove_dialog_marks").stepThis().dispose(); savepoint = false;
                for (Entry entry : ordinary) markedState.put(key(dialog, entry.message.id), false);
                if (!ordinary.isEmpty()) changed();
            } catch (Throwable error) {
                failure = error; FileLog.e(error);
                if (savepoint) {
                    try {
                        database.executeFast("ROLLBACK TO niagram_remove_dialog_marks").stepThis().dispose();
                        database.executeFast("RELEASE niagram_remove_dialog_marks").stepThis().dispose();
                    } catch (Throwable rollback) { FileLog.e(rollback); close(); }
                }
            } finally { if (statement != null) statement.dispose(); }
            deliverOrdinaryDialog(login, dialog, callback, failure == null, failure);
        });
    }

    private static boolean protectedMedia(TLRPC.Message message) {
        return message.ttl > 0 || message.ttl_period > 0 || message.destroyTime > 0
                || message.media != null && message.media.ttl_seconds > 0;
    }

    /** BGram Update Marked rereads the native cache; it does not request history from the server. */
    public void refreshFromCache(Callback<Integer> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            final ArrayList<Entry> existing;
            final long expectedRevision = revision;
            try { requireLogin(login); existing = readEntries(false); }
            catch (Throwable error) { FileLog.e(error); deliver(login, callback, 0, error); return; }
            MessagesStorage storage = MessagesStorage.getInstance(account);
            storage.getStorageQueue().postRunnable(() -> {
                ArrayList<CacheEntry> updates = new ArrayList<>();
                try {
                    requireLogin(login);
                    for (Entry entry : existing) {
                        // Keep the accepted local timed/once snapshot, including an already expired source.
                        if (protectedMedia(entry.message)) continue;
                        long uid = entry.message.dialog_id; int mid = entry.message.id;
                        SQLiteCursor cursor = storage.getDatabase().queryFinalized(
                                "SELECT data, read_state, send_state, date, ttl FROM messages_v2 WHERE uid = " + uid + " AND mid = " + mid);
                        try {
                            if (!cursor.next()) continue;
                            TLRPC.Message fresh = read(cursor, 0, uid, mid, false);
                            if (fresh == null) continue;
                            MessageObject.setUnreadFlags(fresh, cursor.intValue(1));
                            fresh.send_state = cursor.intValue(2); fresh.date = cursor.intValue(3);
                            fresh.ttl = Math.max(fresh.ttl, cursor.intValue(4));
                            if (protectedMedia(fresh)) continue;
                            org.telegram.tgnet.SerializedData bytes = new org.telegram.tgnet.SerializedData();
                            try { fresh.serializeToStream(bytes); updates.add(new CacheEntry(uid, mid, entry.added, bytes.toByteArray())); }
                            finally { bytes.cleanup(); }
                        } finally { cursor.dispose(); }
                    }
                    requireLogin(login);
                } catch (Throwable error) { FileLog.e(error); deliver(login, callback, 0, error); return; }
                queue.postRunnable(() -> {
                    Throwable failure = null; boolean savepoint = false;
                    SQLitePreparedStatement statement = null;
                    try {
                        requireLogin(login);
                        if (revision != expectedRevision) throw new IllegalStateException("Marked changed during cache update");
                        if (!updates.isEmpty()) {
                            SQLiteDatabase db = database();
                            db.executeFast("SAVEPOINT niagram_refresh_marks").stepThis().dispose(); savepoint = true;
                            statement = db.executeFast("REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, ?, 0)");
                            for (CacheEntry update : updates) {
                                NativeByteBuffer bytes = new NativeByteBuffer(update.data.length);
                                try {
                                    bytes.writeBytes(update.data); statement.requery();
                                    statement.bindLong(1, update.uid); statement.bindInteger(2, update.mid);
                                    statement.bindLong(3, update.added); statement.bindByteBuffer(4, bytes); statement.step();
                                } finally { bytes.reuse(); }
                            }
                            requireLogin(login);
                            db.executeFast("RELEASE niagram_refresh_marks").stepThis().dispose(); savepoint = false;
                            changed();
                        }
                    } catch (Throwable error) {
                        failure = error; FileLog.e(error);
                        if (savepoint) try {
                            database.executeFast("ROLLBACK TO niagram_refresh_marks").stepThis().dispose();
                            database.executeFast("RELEASE niagram_refresh_marks").stepThis().dispose();
                        } catch (Throwable rollback) { FileLog.e(rollback); close(); }
                    } finally { if (statement != null) statement.dispose(); }
                    deliver(login, callback, failure == null ? updates.size() : 0, failure);
                });
            });
        });
    }

    private static final class CacheEntry {
        final long uid, added;
        final int mid;
        final byte[] data;
        CacheEntry(long uid, int mid, long added, byte[] data) {
            this.uid = uid; this.mid = mid; this.added = added; this.data = data;
        }
    }

    private void readLegacy(LinkedHashMap<String, Entry> entries) throws Exception {readLegacy(entries,true);}
    private void readLegacy(LinkedHashMap<String, Entry> entries,boolean presentation) throws Exception {
        SQLiteCursor state = database().queryFinalized("SELECT value FROM snapshot_meta WHERE name = 'legacy_cleared'");
        try {
            if (state.next() && state.intValue(0) != 0) return;
        } finally {
            state.dispose();
        }
        File file = new File(directory(), "bgramCache4.db");
        if (!file.isFile()) return;
        // Only startup can claim an original namespace, before a later login reuses this slot.
        long pinned = NiagramConfig.account(account).getLong(LEGACY_OWNER, 0);
        if (pinned != owner) return;
        SQLiteDatabase legacy = new SQLiteDatabase(file.getPath());
        try {
            if (!legacy.tableExists("bgram_messages_v2")) return;
            SQLiteCursor cursor = legacy.queryFinalized("SELECT uid, mid, date_added, data FROM bgram_messages_v2 WHERE bgram_flags == 1");
            try {
                while (cursor.next()) {
                    long uid = cursor.longValue(0);
                    int mid = cursor.intValue(1);
                    TLRPC.Message message = read(cursor, 3, uid, mid,presentation);
                    if (message != null) entries.put(key(uid, mid), new Entry(message, cursor.longValue(2)));
                }
            } finally {
                cursor.dispose();
            }
        } finally {
            legacy.close();
        }
    }

    private TLRPC.Message read(SQLiteCursor cursor,int column,long uid,int mid)throws Exception{return read(cursor,column,uid,mid,true);}
    private TLRPC.Message read(SQLiteCursor cursor, int column, long uid, int mid,boolean presentation) throws Exception {
        NativeByteBuffer buffer = cursor.byteBufferValue(column);
        if (buffer == null) return null;
        try {
            TLRPC.Message message = TLRPC.Message.TLdeserialize(buffer, buffer.readInt32(true), true);
            if (message == null) throw new IllegalStateException("Unsupported stored snapshot");
            message.readAttachPath(buffer, owner);
            message.id = mid;
            message.dialog_id = uid;
            if (presentation) preparePresentation(message);
            return message;
        } finally {
            buffer.reuse();
        }
    }

    private void preparePresentation(TLRPC.Message message) {
        // Only the deserialized Marked copy is normalized for the local viewer.
        message.niagramMarkedEncryptedCache = (message.ttl > 0 || message.media != null && message.media.ttl_seconds > 0)
                && MessageObject.shouldEncryptPhotoOrVideo(account, message);
        message.niagramMarkedAccount = account;
        message.niagramMarkedOwner = owner;
        message.niagramMarkedOncePhoto = message instanceof TLRPC.TL_message
                && message.media instanceof TLRPC.TL_messageMediaPhoto
                && message.media.ttl_seconds == Integer.MAX_VALUE;
        if (message instanceof TLRPC.TL_message && !message.out && message.media != null
                && message.media.ttl_seconds == Integer.MAX_VALUE
                && (message.media instanceof TLRPC.TL_messageMediaPhoto
                    || message.media instanceof TLRPC.TL_messageMediaDocument && MessageObject.isVideoMessage(message))) {
            // Retain the viewer's screenshot and sharing restrictions for incoming once media.
            message.noforwards = true;
        }
        if (message.media != null) message.media.ttl_seconds = 0;
        message.ttl = 0;
        message.ttl_period = 0;
        message.destroyTime = 0;
    }

    private static final class Entry {
        final TLRPC.Message message;
        final long added;
        Entry(TLRPC.Message message, long added) {
            this.message = message;
            this.added = added;
        }
    }

    public void removeBatch(ArrayList<MessageObject> messages, Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        if (messages == null || messages.isEmpty() || !ownsCurrentAccount()) {
            callback.done(false, new IllegalArgumentException("Empty or retired bookmark selection")); return;
        }
        final ArrayList<long[]> identities = new ArrayList<>();
        for (MessageObject message : messages) {
            if (message == null || message.currentAccount != account || !message.niagramMarkedSnapshot) {
                callback.done(false, new IllegalArgumentException("Foreign bookmark selection")); return;
            }
            identities.add(new long[]{message.getDialogId(), message.getId()});
        }
        queue.postRunnable(() -> {
            Throwable failure = null; boolean savepoint = false;
            SQLitePreparedStatement statement = null;
            try {
                SQLiteDatabase db = database();
                requireLogin(login);
                db.executeFast("SAVEPOINT niagram_remove_marks").stepThis().dispose(); savepoint = true;
                statement = db.executeFast("REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, NULL, 1)");
                for (long[] identity : identities) {
                    statement.requery();
                    statement.bindLong(1, identity[0]); statement.bindInteger(2, (int) identity[1]);
                    statement.bindLong(3, System.currentTimeMillis()); statement.step();
                }
                requireLogin(login);
                db.executeFast("RELEASE niagram_remove_marks").stepThis().dispose(); savepoint = false;
                for (long[] identity : identities) markedState.put(key(identity[0], (int) identity[1]), false);
                changed();
            } catch (Throwable error) {
                failure = error; FileLog.e(error);
                if (savepoint) {
                    try {
                        database.executeFast("ROLLBACK TO niagram_remove_marks").stepThis().dispose();
                        database.executeFast("RELEASE niagram_remove_marks").stepThis().dispose();
                    } catch (Throwable rollback) { FileLog.e(rollback); close(); }
                }
            } finally { if (statement != null) statement.dispose(); }
            deliver(login, callback, failure == null, failure);
        });
    }

    /** Old BGram JSON message backup. The stored wire message is read before display-only presentation changes. */
    public void exportBackup(Callback<String> callback) {
        final int login=UserConfig.getInstance(account).loginTime;
        queue.postRunnable(()->{
            String result=null;Throwable failure=null;
            try {
                if(!ownsCurrentAccount()||UserConfig.getInstance(account).loginTime!=login)throw new IllegalStateException("Retired bookmark export");
                database();LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();readLegacy(entries,false);
                SQLiteCursor cursor=database.queryFinalized("SELECT uid, mid, added, data, removed FROM snapshots");
                try{while(cursor.next()){
                    long uid=cursor.longValue(0);int mid=cursor.intValue(1);String identity=key(uid,mid);
                    if(cursor.intValue(4)!=0)entries.remove(identity);
                    else {TLRPC.Message message=read(cursor,3,uid,mid,false);if(message!=null)entries.put(identity,new Entry(message,cursor.longValue(2)));}
                    if(entries.size()>NiagramSettingsBackupCodec.MAX_ITEMS)throw new java.io.IOException("Too many bookmarks");
                }}finally{cursor.dispose();}
                org.json.JSONArray rows=new org.json.JSONArray();int size=0;
                for(Entry entry:entries.values()){
                    org.telegram.tgnet.SerializedData data=new org.telegram.tgnet.SerializedData();String hex;
                    try{entry.message.serializeToStream(data);hex=Utilities.bytesToHex(data.toByteArray());}finally{data.cleanup();}
                    size+=hex.length();if(size>NiagramSettingsBackupCodec.MAX_STRING_BYTES/2)throw new java.io.IOException("Bookmark backup too large");
                    org.json.JSONObject row=new org.json.JSONObject();row.put("mid",entry.message.id);row.put("uid",entry.message.dialog_id);
                    row.put("data",hex);row.put("date_added",entry.added);row.put("bgram_flags",1);rows.put(row);
                }
                org.json.JSONObject root=new org.json.JSONObject();root.put("count",rows.length());root.put("messages",rows);
                result=root.toString();
                if(!ownsCurrentAccount()||UserConfig.getInstance(account).loginTime!=login)throw new IllegalStateException("Retired bookmark export");
            }catch(Throwable error){failure=error;FileLog.e(error);}
            deliver(login, callback,result,failure);
        });
    }
    public void restoreBackup(String json,long expectedOwner,int expectedLogin,Callback<Boolean> callback) {
        queue.postRunnable(()->{
            Throwable failure=null;boolean savepoint=false;SQLitePreparedStatement statement=null;
            try {
                if(owner!=expectedOwner||!ownsCurrentAccount()||UserConfig.getInstance(account).loginTime!=expectedLogin)throw new IllegalStateException("Retired bookmark restore");
                if(json==null||json.length()>NiagramSettingsBackupCodec.MAX_STRING_BYTES)throw new java.io.IOException("Invalid bookmark backup size");
                org.json.JSONObject root=new org.json.JSONObject(json);org.json.JSONArray rows=root.getJSONArray("messages");
                if(rows.length()>NiagramSettingsBackupCodec.MAX_ITEMS)throw new java.io.IOException("Too many bookmarks");
                ArrayList<Entry> validated=new ArrayList<>();java.util.HashSet<String> identities=new java.util.HashSet<>();
                for(int i=0;i<rows.length();i++){
                    org.json.JSONObject row=rows.getJSONObject(i);String hex=row.getString("data");long uid=NiagramBackupIdentity.longValue(row.get("uid")),storedId=NiagramBackupIdentity.longValue(row.get("mid"));int mid=(int)storedId;
                    if(uid==0||mid==0||hex.length()>NiagramSettingsBackupCodec.MAX_STRING_BYTES||hex.length()%2!=0||!hex.matches("[0-9a-fA-F]+")
                            ||!identities.add(key(uid,mid)))throw new java.io.IOException("Invalid bookmark record");
                    org.telegram.tgnet.SerializedData data=new org.telegram.tgnet.SerializedData(Utilities.hexToBytes(hex));TLRPC.Message message;
                    try{message=TLRPC.Message.TLdeserialize(data,data.readInt32(true),true);
                        if(message==null||message.id!=mid)throw new java.io.IOException("Invalid bookmark message identity");
                        if(data.remaining()>0)message.readAttachPath(data,owner);
                        if(data.remaining()!=0)throw new java.io.IOException("Trailing bookmark bytes");
                    }finally{data.cleanup();}
                    message.dialog_id=uid;validated.add(new Entry(message,row.has("date_added")?NiagramBackupIdentity.longValue(row.get("date_added")):System.currentTimeMillis()/1000));
                }
                SQLiteDatabase db=database();db.executeFast("SAVEPOINT niagram_restore_marks").stepThis().dispose();savepoint=true;
                statement=db.executeFast("REPLACE INTO snapshots(uid, mid, added, data, removed) VALUES(?, ?, ?, ?, 0)");
                for(Entry entry:validated){
                    NativeByteBuffer bytes=new NativeByteBuffer(entry.message.getObjectSize());
                    try{entry.message.serializeToStream(bytes);statement.requery();statement.bindLong(1,entry.message.dialog_id);
                        statement.bindInteger(2,entry.message.id);statement.bindLong(3,entry.added);statement.bindByteBuffer(4,bytes);statement.step();
                    }finally{bytes.reuse();}
                }
                if(!ownsCurrentAccount()||UserConfig.getInstance(account).loginTime!=expectedLogin)throw new IllegalStateException("Retired bookmark commit");
                db.executeFast("RELEASE niagram_restore_marks").stepThis().dispose();savepoint=false;markedState.clear();changed();
            }catch(Throwable error){failure=error;FileLog.e(error);
                if(savepoint)try{database.executeFast("ROLLBACK TO niagram_restore_marks").stepThis().dispose();database.executeFast("RELEASE niagram_restore_marks").stepThis().dispose();}
                catch(Throwable rollback){FileLog.e(rollback);close();}
            }finally{if(statement!=null)statement.dispose();}
            deliver(expectedLogin, callback,failure==null,failure);
        });
    }

    public void removeAll(Callback<Boolean> callback) {
        final int login = UserConfig.getInstance(account).loginTime;
        queue.postRunnable(() -> {
            Throwable failure = null;
            boolean savepoint = false;
            try {
                SQLiteDatabase db = database();
                requireLogin(login);
                db.executeFast("SAVEPOINT niagram_clear_marks").stepThis().dispose();
                savepoint = true;
                db.executeFast("DELETE FROM snapshots").stepThis().dispose();
                db.executeFast("REPLACE INTO snapshot_meta(name, value) VALUES('legacy_cleared', 1)").stepThis().dispose();
                requireLogin(login);
                db.executeFast("RELEASE niagram_clear_marks").stepThis().dispose();
                savepoint = false;
                markedState.clear();
                changed();
            } catch (Throwable error) {
                failure = error;
                FileLog.e(error);
                if (savepoint) {
                    try {
                        database.executeFast("ROLLBACK TO niagram_clear_marks").stepThis().dispose();
                        database.executeFast("RELEASE niagram_clear_marks").stepThis().dispose();
                    } catch (Throwable rollback) {
                        FileLog.e(rollback);
                        close();
                    }
                }
            }
            deliver(login, callback, failure == null, failure);
        });
    }

}

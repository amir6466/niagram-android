package org.telegram.messenger;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_bots;

/** Explicit settings-only cloud backup, bound to one authenticated account identity. */
public final class NiagramXfCloud implements AutoCloseable {
    public interface Callback { void complete(String result, String error); }
    private static final long BOT_ID = 1433866570L;
    private static final String BOT_NAME = "NextAloneBot";
    private static final NiagramXfCloud[] INSTANCES = new NiagramXfCloud[UserConfig.MAX_ACCOUNT_COUNT];
    private final int account, login;
    private final long owner;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Integer> requests = new ArrayList<>();
    private final SharedPreferences global, local, xf;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, k) -> changed(k);
    private int generation;
    private boolean closed, importing, busy;
    private final Runnable auto = () -> { if (live() && autoSync() && !busy) upload(includeApiKeys(), null); };

    private NiagramXfCloud(int account) {
        this.account = account; UserConfig u = UserConfig.getInstance(account); owner = u.getClientUserId(); login = u.loginTime;
        global = NiagramConfig.global(); local = NiagramConfig.account(account); xf = NiagramXfConfig.global();
        global.registerOnSharedPreferenceChangeListener(listener); local.registerOnSharedPreferenceChangeListener(listener); xf.registerOnSharedPreferenceChangeListener(listener);
    }
    public static synchronized NiagramXfCloud get(int account) {
        NiagramAccounts.requireSlot(account); NiagramXfCloud old = INSTANCES[account]; UserConfig u = UserConfig.getInstance(account);
        if (old == null || old.closed || old.owner != u.getClientUserId() || old.login != u.loginTime) { if (old != null) old.close(); INSTANCES[account] = new NiagramXfCloud(account); }
        return INSTANCES[account];
    }
    /** Retire existing listeners/requests without constructing an account-scoped service behind a PIN gate. */
    public static synchronized void retireExisting() {
        for (int i = 0; i < INSTANCES.length; i++) { if (INSTANCES[i] != null) { INSTANCES[i].close(); INSTANCES[i] = null; } }
    }
    public long owner() { return owner; }
    public boolean busy() { return busy; }
    public boolean autoSync() { return xf.getBoolean("xf_cloud_auto_" + owner, false); }
    public boolean includeApiKeys() { return xf.getBoolean("xf_cloud_keys_" + owner, true); }
    public long lastUpload() { return xf.getLong("xf_cloud_uploaded_" + owner, 0); }
    public void setAutoSync(boolean value) { if (!live()) return; cancel(); xf.edit().putBoolean("xf_cloud_auto_" + owner, value).apply(); if (value) main.postDelayed(auto, 1200); }
    public void setIncludeApiKeys(boolean value) { if (live()) { cancel(); xf.edit().putBoolean("xf_cloud_keys_" + owner, value).apply(); } }
    private boolean live() { UserConfig u = UserConfig.getInstance(account); return !closed && owner > 0 && u.isClientActivated() && u.getClientUserId() == owner && u.loginTime == login && UserConfig.selectedAccount == account && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter && !NiagramConfig.accountOff(account) && NiagramRestrictedAccess.fullUi(); }
    private void changed(String key) { if (importing || key == null || NiagramXfCloudProtocol.protectedKey(key)) return; main.removeCallbacks(auto); if (autoSync()) main.postDelayed(auto, 1200); }
    private boolean valid(int token) { if (!live() && token == generation) cancel(); return live() && token == generation; }
    private int begin(Callback cb) { cancel(); if (!live()) { if (cb != null) cb.complete(null, "ACCOUNT_OR_LOCK_CHANGED"); return -1; } busy = true; return generation; }
    public void cancel() { generation++; busy = false; main.removeCallbacks(auto); synchronized (requests) { for (int id : requests) org.telegram.tgnet.ConnectionsManager.getInstance(account).cancelRequest(id, true); requests.clear(); } }
    private void finish(int token, Callback callback, String result, String error) { if (token != generation) return; busy = false; if (callback != null && live()) callback.complete(result, error); }
    public void upload(boolean includeKeys, Callback callback) {
        final int token = begin(callback); if (token < 0) return;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                Map<String, Map<String, ?>> stores = new LinkedHashMap<>(); stores.put("global", snapshot(global, includeKeys)); stores.put("account", snapshot(local, includeKeys)); stores.put("xf", snapshot(xf, includeKeys));
                String json = NiagramXfCloudProtocol.archive(owner, stores);
                NiagramXfCloudProtocol.Snapshot data = NiagramXfCloudProtocol.encode(owner, System.currentTimeMillis(), UUID.randomUUID().toString().replace("-", ""), json);
                main.post(() -> { if (valid(token)) getItems(token, java.util.Collections.singletonList(NiagramXfCloudProtocol.markerKey(owner)), (raw, error) -> {
                    if (error != null) { finish(token, callback, null, error); return; }
                    NiagramXfCloudProtocol.Snapshot previous; try { previous = NiagramXfCloudProtocol.parseMarker(owner, value(raw, NiagramXfCloudProtocol.markerKey(owner))); } catch (Exception e) { previous = null; }
                    writeChunk(token, data, previous, 0, callback);
                }); });
            } catch (Exception e) { main.post(() -> finish(token, callback, null, "BACKUP_VALIDATION_FAILED")); }
        });
    }
    public String exportLocal(boolean includeKeys) throws IOException {
        if (!live()) throw new IOException("Account changed");
        Map<String, Map<String, ?>> stores = new LinkedHashMap<>(); stores.put("global", snapshot(global, includeKeys)); stores.put("account", snapshot(local, includeKeys)); stores.put("xf", snapshot(xf, includeKeys));
        String json = NiagramXfCloudProtocol.archive(owner, stores); if (!live()) throw new IOException("Account changed"); return json;
    }
    public void restoreLocal(Map<String, Map<String, Object>> stores) throws IOException { apply(stores); }
    private void writeChunk(int token, NiagramXfCloudProtocol.Snapshot data, NiagramXfCloudProtocol.Snapshot previous, int index, Callback cb) {
        if (!valid(token)) return;
        if (index == data.chunks.size()) {
            put(token, NiagramXfCloudProtocol.markerKey(owner), data.marker(), (value, error) -> {
                if (error == null) xf.edit().putLong("xf_cloud_uploaded_" + owner, data.timestamp).apply();
                if (error != null || previous == null || previous.generation.equals(data.generation)) finish(token, cb, error == null ? Long.toString(data.timestamp) : null, error);
                else cleanupPrevious(token, previous, 0, () -> finish(token, cb, Long.toString(data.timestamp), null));
            }); return;
        }
        put(token, data.key(index), data.chunks.get(index), (value, error) -> { if (error != null) finish(token, cb, null, error); else writeChunk(token, data, previous, index + 1, cb); });
    }
    private void cleanupPrevious(int token, NiagramXfCloudProtocol.Snapshot previous, int index, Runnable done) {
        if (!valid(token)) return; if (index == previous.chunks.size()) { done.run(); return; }
        ArrayList<String> keys = new ArrayList<>(); int end = Math.min(index + 50, previous.chunks.size()); for (int i = index; i < end; i++) keys.add(previous.key(i));
        remove(token, keys, (v, error) -> { if (error != null) done.run(); else cleanupPrevious(token, previous, end, done); });
    }
    public void check(Callback cb) {
        int token = begin(cb); if (token < 0) return;
        getItems(token, java.util.Collections.singletonList(NiagramXfCloudProtocol.markerKey(owner)), (raw, error) -> {
            if (error != null) { finish(token, cb, null, error); return; }
            try { String marker = value(raw, NiagramXfCloudProtocol.markerKey(owner)); NiagramXfCloudProtocol.Snapshot m = NiagramXfCloudProtocol.parseMarker(owner, marker); finish(token, cb, Long.toString(m.timestamp), null); }
            catch (Exception e) { finish(token, cb, null, "NO_VALID_CLOUD_BACKUP"); }
        });
    }
    public void restore(Callback cb) {
        int token = begin(cb); if (token < 0) return;
        getItems(token, java.util.Collections.singletonList(NiagramXfCloudProtocol.markerKey(owner)), (raw, error) -> {
            if (error != null) { finish(token, cb, null, error); return; }
            try { NiagramXfCloudProtocol.Snapshot m = NiagramXfCloudProtocol.parseMarker(owner, value(raw, NiagramXfCloudProtocol.markerKey(owner))); readChunks(token, m, 0, new ArrayList<>(), cb); }
            catch (Exception e) { finish(token, cb, null, "NO_VALID_CLOUD_BACKUP"); }
        });
    }
    private void readChunks(int token, NiagramXfCloudProtocol.Snapshot m, int index, List<String> chunks, Callback cb) {
        if (!valid(token)) return;
        if (index == m.chunks.size()) {
            Utilities.globalQueue.postRunnable(() -> {
                try { Map<String, Map<String, Object>> stores = NiagramXfCloudProtocol.readArchive(owner, NiagramXfCloudProtocol.decode(m, chunks)); main.post(() -> { if (!valid(token)) return; try { apply(stores); finish(token, cb, "RESTART_REQUIRED", null); } catch (Exception e) { finish(token, cb, null, "RESTORE_COMMIT_FAILED"); } }); }
                catch (Exception e) { main.post(() -> finish(token, cb, null, "INVALID_OR_INCOMPLETE_BACKUP")); }
            }); return;
        }
        ArrayList<String> keys = new ArrayList<>(); final int end = Math.min(index + 50, m.chunks.size()); for (int i = index; i < end; i++) keys.add(m.key(i));
        getItems(token, keys, (raw, error) -> {
            if (error != null) { finish(token, cb, null, error); return; }
            try { for (String key : keys) chunks.add(value(raw, key)); readChunks(token, m, end, chunks, cb); }
            catch (Exception e) { finish(token, cb, null, "MISSING_BACKUP_CHUNK"); }
        });
    }
    public void clear(Callback cb) {
        int token = begin(cb); if (token < 0) return;
        invoke(token, "getStorageKeys", new JsonObject(), (raw, error) -> {
            if (error != null) { finish(token, cb, null, error); return; }
            try { JsonArray array = JsonParser.parseString(raw).getAsJsonArray(); if (array.size() > 4096) throw new IOException("Too many cloud keys"); String prefix = "niagram_xf_v1_" + owner + "_"; ArrayList<String> keys = new ArrayList<>(); for (JsonElement e : array) { if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new IOException("Invalid cloud key"); String key = e.getAsString(); if (key.startsWith(prefix) && key.length() <= 128) keys.add(key); } java.util.Collections.sort(keys); String marker = NiagramXfCloudProtocol.markerKey(owner); if (keys.remove(marker)) keys.add(0, marker); clearKeys(token, keys, 0, cb); }
            catch (Exception e) { finish(token, cb, null, "INVALID_CLOUD_KEY_LIST"); }
        });
    }
    private void clearKeys(int token, List<String> all, int index, Callback cb) {
        if (!valid(token)) return;
        if (index == all.size()) { xf.edit().remove("xf_cloud_uploaded_" + owner).apply(); finish(token, cb, "CLEARED", null); return; }
        ArrayList<String> keys = new ArrayList<>(); int end = Math.min(index + 50, all.size()); for (int i = index; i < end; i++) keys.add(all.get(i));
        remove(token, keys, (v, err) -> { if (err != null) finish(token, cb, null, err); else clearKeys(token, all, end, cb); });
    }
    private void put(int token, String key, String value, Callback cb) { JsonObject p = new JsonObject(); p.addProperty("key", key); p.addProperty("value", value); invoke(token, "saveStorageValue", p, cb); }
    private void getItems(int token, List<String> keys, Callback cb) { invoke(token, "getStorageValues", keys(keys), cb); }
    private void remove(int token, List<String> keys, Callback cb) { invoke(token, "deleteStorageValues", keys(keys), cb); }
    private static JsonObject keys(List<String> keys) { JsonArray a = new JsonArray(); for (String key : keys) a.add(key); JsonObject p = new JsonObject(); p.add("keys", a); return p; }
    private static String value(String raw, String key) throws IOException { try { JsonObject j = JsonParser.parseString(raw).getAsJsonObject(); JsonElement v = j.get(key); if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) throw new IOException("Missing key"); return v.getAsString(); } catch (RuntimeException e) { throw new IOException("Invalid cloud response", e); } }
    private void invoke(int token, String method, JsonObject params, Callback cb) {
        if (!valid(token)) return;
        MessagesController mc = MessagesController.getInstance(account); TLRPC.User bot = mc.getUser(BOT_ID);
        if (bot == null) {
            TLRPC.TL_contacts_resolveUsername resolve = new TLRPC.TL_contacts_resolveUsername(); resolve.username = BOT_NAME;
            int id = org.telegram.tgnet.ConnectionsManager.getInstance(account).sendRequest(resolve, (response, error) -> main.post(() -> {
                if (!valid(token)) return;
                if (error != null || !(response instanceof TLRPC.TL_contacts_resolvedPeer)) { cb.complete(null, "CLOUD_BOT_UNAVAILABLE"); return; }
                TLRPC.TL_contacts_resolvedPeer peer = (TLRPC.TL_contacts_resolvedPeer) response; mc.putUsers(peer.users, false); mc.putChats(peer.chats, false);
                TLRPC.User found = mc.getUser(BOT_ID); if (found == null || !found.bot) { cb.complete(null, "CLOUD_BOT_ID_MISMATCH"); return; } invoke(token, method, params, cb);
            })); synchronized (requests) { requests.add(id); } return;
        }
        if (!bot.bot || bot.id != BOT_ID) { cb.complete(null, "CLOUD_BOT_ID_MISMATCH"); return; }
        TL_bots.invokeWebViewCustomMethod req = new TL_bots.invokeWebViewCustomMethod(); req.bot = mc.getInputUser(bot); req.custom_method = method; req.params = new TLRPC.TL_dataJSON(); req.params.data = params.toString();
        int id = org.telegram.tgnet.ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> main.post(() -> {
            if (!valid(token)) return;
            if (error != null) { cb.complete(null, "CLOUD_RPC_" + error.code); return; }
            if (!(response instanceof TLRPC.TL_dataJSON) || ((TLRPC.TL_dataJSON) response).data == null || ((TLRPC.TL_dataJSON) response).data.length() > NiagramXfCloudProtocol.CHUNK_CHARS * 51 + 16000) { cb.complete(null, "INVALID_CLOUD_REPLY"); return; }
            cb.complete(((TLRPC.TL_dataJSON) response).data, null);
        })); synchronized (requests) { requests.add(id); }
    }
    private static Map<String, Object> snapshot(SharedPreferences prefs, boolean includeKeys) throws IOException {
        Map<String, Object> out = new HashMap<>(); for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) if (!NiagramXfCloudProtocol.protectedKey(e.getKey()) && (includeKeys || !NiagramXfCloudProtocol.apiKey(e.getKey()))) out.put(e.getKey(), e.getValue()); return NiagramSettingsBackupCodec.validate(out);
    }
    private void apply(Map<String, Map<String, Object>> stores) throws IOException {
        synchronized (NiagramRestrictedAccess.class) { applyLocked(stores); }
    }
    private void applyLocked(Map<String, Map<String, Object>> stores) throws IOException {
        if (!live()) throw new IOException("Owner changed");
        SharedPreferences[] prefs = {global, local, xf}; String[] names = {"global", "account", "xf"}; Map<String, ?>[] previous = new Map[3];
        for (int i = 0; i < 3; i++) { NiagramSettingsBackupCodec.validate(stores.get(names[i])); previous[i] = new HashMap<>(prefs[i].getAll()); }
        importing = true;
        try { for (int i = 0; i < 3; i++) { if (!live()) throw new IOException("Owner changed"); SharedPreferences.Editor e = prefs[i].edit(); for (Map.Entry<String, Object> v : stores.get(names[i]).entrySet()) if (!NiagramXfCloudProtocol.protectedKey(v.getKey())) put(e, v.getKey(), v.getValue()); if (!e.commit()) throw new IOException("Preference commit failed"); } }
        catch (IOException failure) { for (int i = 0; i < 3; i++) { SharedPreferences.Editor e = prefs[i].edit().clear(); for (Map.Entry<String, ?> v : previous[i].entrySet()) put(e, v.getKey(), v.getValue()); if (!e.commit()) failure.addSuppressed(new IOException("Rollback failed")); } throw failure; }
        finally { importing = false; }
    }
    private static void put(SharedPreferences.Editor e, String key, Object value) throws IOException { if (value instanceof String) e.putString(key, (String) value); else if (value instanceof Boolean) e.putBoolean(key, (Boolean) value); else if (value instanceof Integer) e.putInt(key, (Integer) value); else if (value instanceof Long) e.putLong(key, (Long) value); else if (value instanceof Float) e.putFloat(key, (Float) value); else if (value instanceof java.util.Set) e.putStringSet(key, new HashSet<>((java.util.Set<String>) value)); else throw new IOException("Unsupported preference"); }
    @Override public void close() { closed = true; cancel(); global.unregisterOnSharedPreferenceChangeListener(listener); local.unregisterOnSharedPreferenceChangeListener(listener); xf.unregisterOnSharedPreferenceChangeListener(listener); }
}

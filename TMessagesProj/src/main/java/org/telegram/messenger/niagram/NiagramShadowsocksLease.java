package org.telegram.messenger.niagram;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Map;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NiagramProxyVpn;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

/** The main process owns the global proxy; a lease remembers the account that enabled Shadowsocks. */
final class NiagramShadowsocksLease {
    private static final String[] KEYS = {"proxy_type", "proxy_ip", "proxy_port", "proxy_user",
            "proxy_pass", "proxy_secret", "proxy_enabled", "niagram_proxy_selection_v1"};
    private final SharedPreferences state = ApplicationLoader.applicationContext
            .getSharedPreferences("niagram_ss_lease", Context.MODE_PRIVATE);
    private final SharedPreferences preferences = ApplicationLoader.applicationContext
            .getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
    private SharedConfig.ProxyInfo liveProxy;
    boolean applying;

    String id() { return state.getString("id", ""); }
    int account() { return state.getInt("account", -1); }
    boolean active() { return !id().isEmpty(); }
    boolean requested() { return state.getBoolean("requested", false); }
    boolean setRequested(boolean requested) { return state.edit().putBoolean("requested", requested).commit(); }
    SharedPreferences preferences() { return preferences; }

    boolean sameAccount(int account) {
        return account() == account && validAccount();
    }

    boolean validAccount() {
        int slot = account();
        if (slot < 0 || slot >= UserConfig.MAX_ACCOUNT_COUNT) return false;
        UserConfig account = UserConfig.getInstance(slot);
        return account.isClientActivated() && account.getClientUserId() == state.getLong("owner", 0)
                && account.loginTime == state.getInt("login", -1);
    }

    private boolean identity(ProxySettings settings) {
        String token = id();
        return !token.isEmpty() && settings.getType() == ProxySettings.Type.SOCKS5
                && "127.0.0.1".equals(settings.getAddress()) && ("niagram-ss-" + token).equals(settings.getUser())
                && token.equals(settings.getPassword());
    }

    private boolean endpointOwned() {
        ProxySettings proxy = ProxySettings.fromSharedPreferences(preferences);
        return NiagramShadowsocksLeasePolicy.owns(identity(proxy), proxy.getPort(), state.getInt("port", 0),
                state.getInt("pending_port", 0));
    }

    boolean owned() { return preferences.getBoolean("proxy_enabled", false) && endpointOwned(); }

    boolean acquire(int account) {
        if (active()) return sameAccount(account) && requested() && owned() && applyPort(9);
        UserConfig owner = UserConfig.getInstance(account);
        if (!owner.isClientActivated()) return false;
        SharedConfig.loadProxyList();
        try {
            JSONObject snapshot = new JSONObject();
            Map<String, ?> current = preferences.getAll();
            for (String key : KEYS) if (current.containsKey(key)) snapshot.put(key, current.get(key));
            if (!state.edit().putString("id", UUID.randomUUID().toString()).putInt("account", account)
                    .putLong("owner", owner.getClientUserId()).putInt("login", owner.loginTime)
                    .putString("snapshot", snapshot.toString()).putBoolean("requested", true)
                    .putBoolean("applied", false).commit()) return false;
            return applyPort(9);
        } catch (JSONException invalid) {
            return false;
        }
    }

    void recover() {
        if (!active()) return;
        if (!validAccount() || !requested() || state.getBoolean("restore_pending", false)) {
            setRequested(false);
            release(true);
        } else if (!state.getBoolean("applied", false)) {
            try {
                if (owned() || matchesSnapshot(snapshot(), false)) applyPort(9);
                else release(false);
            } catch (JSONException invalid) {
                setRequested(false);
            }
        } else if (!owned()) {
            release(false);
        } else {
            SharedConfig.loadProxyList();
            removeStoredEndpoint();
            applyPort(9);
        }
    }

    boolean applyPort(int port) {
        if (NiagramProxyVpn.blocksProxy() || !active() || port < 1 || port > 65535 || state.getBoolean("restore_pending", false)
                || state.getBoolean("applied", false) && !owned()) return false;
        String token = id();
        ProxySettings settings = ProxySettings.builder().setType(ProxySettings.Type.SOCKS5).setAddress("127.0.0.1")
                .setPort(port).setUser("niagram-ss-" + token).setPassword(token).build();
        if (!state.edit().putInt("pending_port", port).commit()) return false;
        applying = true;
        try {
            SharedPreferences.Editor edit = preferences.edit().putBoolean("proxy_enabled", true);
            settings.toSharedPreferences(edit);
            if (!edit.commit()) {
                // Android has already changed the in-memory preferences. Suspend the native
                // route while keeping the pending durable witness for retry or restoration.
                if (port == 9) publish(true, settings);
                return false;
            }
            state.edit().putInt("port", port).remove("pending_port").putBoolean("applied", true).commit();
            if (liveProxy == null) liveProxy = new SharedConfig.ProxyInfo(settings);
            else liveProxy.settings = settings;
            SharedConfig.currentProxy = liveProxy;
            publish(true, settings);
            return true;
        } finally {
            applying = false;
        }
    }

    void release(boolean restore) {
        release(restore, false);
    }

    void releaseForVpn() {
        setRequested(false);
        release(true, true);
    }

    private void release(boolean restore, boolean vpnBlocked) {
        if (!active()) return;
        applying = true;
        try {
            if (vpnBlocked) ConnectionsManager.setProxySettings(false, null);
            boolean keepDisabled = !preferences.getBoolean("proxy_enabled", false) && endpointOwned();
            boolean pending = state.getBoolean("restore_pending", false);
            boolean savedDisabled = pending && state.getBoolean("restore_disabled", false);
            boolean disabled = vpnBlocked || keepDisabled || savedDisabled;
            JSONObject snapshot = snapshot();
            if (restore && owned() || keepDisabled || pending && matchesSnapshot(snapshot, savedDisabled)) {
                if (!state.edit().putBoolean("restore_pending", true).putBoolean("restore_disabled", disabled).commit()) {
                    if (vpnBlocked) preferences.edit().putBoolean("proxy_enabled", false).commit();
                    return;
                }
                SharedPreferences.Editor edit = preferences.edit();
                for (String key : KEYS) {
                    edit.remove(key);
                    if (!snapshot.has(key)) continue;
                    Object value = snapshot.get(key);
                    if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
                    else if (value instanceof Number) edit.putInt(key, ((Number) value).intValue());
                    else edit.putString(key, value.toString());
                }
                if (disabled) edit.putBoolean("proxy_enabled", false);
                if (!edit.commit()) return;
            } else if (vpnBlocked && !preferences.edit().putBoolean("proxy_enabled", false).commit()) {
                return;
            }
            removeStoredEndpoint();
            restoreSelectedProxy();
            clearRuntimeWitness();
        } catch (JSONException | ClassCastException invalid) {
            if (vpnBlocked) preferences.edit().putBoolean("proxy_enabled", false).commit();
            // Keep the lease and private snapshot so restoration can be retried.
        } finally {
            applying = false;
        }
    }

    private JSONObject snapshot() throws JSONException {
        return new JSONObject(state.getString("snapshot", "{}"));
    }

    private boolean matchesSnapshot(JSONObject snapshot, boolean disabled) throws JSONException {
        Map<String, ?> current = preferences.getAll();
        for (String key : KEYS) {
            Object expected = disabled && "proxy_enabled".equals(key) ? Boolean.FALSE : snapshot.opt(key);
            Object value = current.get(key);
            if (expected == null ? value != null : !expected.equals(value)) return false;
        }
        return true;
    }

    private void removeStoredEndpoint() {
        SharedConfig.proxyList.removeIf(candidate -> identity(candidate.settings));
    }

    private void restoreSelectedProxy() {
        SharedConfig.loadProxyList();
        ProxySettings settings = ProxySettings.fromSharedPreferences(preferences);
        SharedConfig.ProxyInfo restored = null;
        if (settings.isValid()) {
            for (SharedConfig.ProxyInfo proxy : SharedConfig.proxyList) {
                if (proxy.settings.equals(settings)) { restored = proxy; break; }
            }
            if (restored == null) restored = new SharedConfig.ProxyInfo(settings);
        }
        SharedConfig.currentProxy = restored;
        liveProxy = null;
        publish(preferences.getBoolean("proxy_enabled", false), settings);
    }

    private void clearRuntimeWitness() {
        Map<String, ?> original = new java.util.HashMap<>(state.getAll());
        if (state.edit().clear().commit()) return;
        SharedPreferences.Editor retry = state.edit().clear();
        for (Map.Entry<String, ?> entry : original.entrySet()) {
            Object value = entry.getValue();
            String key = entry.getKey();
            if (value instanceof String) retry.putString(key, (String) value);
            else if (value instanceof Boolean) retry.putBoolean(key, (Boolean) value);
            else if (value instanceof Integer) retry.putInt(key, (Integer) value);
            else if (value instanceof Long) retry.putLong(key, (Long) value);
        }
        retry.putString("write_stamp", UUID.randomUUID().toString()).commit();
    }

    private static void publish(boolean enabled, ProxySettings settings) {
        ConnectionsManager.setProxySettings(enabled, settings);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }
}

package org.telegram.messenger.niagram.ssr;

import com.google.gson.JsonObject;

/** Work-only native JSON DTO. No socket, shell, process, file or native call occurs here. */
public final class NiagramSsrNativeConfig {
    public static final String LISTEN_ADDRESS = "127.0.0.1";
    public final int listenPort;
    private final int account;
    private final long owner;
    private final String json;

    private NiagramSsrNativeConfig(int account, long owner, int listenPort, String json) {
        this.account = account;
        this.owner = owner;
        this.listenPort = listenPort;
        this.json = json;
    }

    public static NiagramSsrNativeConfig create(NiagramSsrProfile profile, int slot,
            long user, int callerOwnedPort) throws NiagramSsrUriParser.Invalid {
        if (profile == null) throw new NiagramSsrUriParser.Invalid(NiagramSsrUriParser.Reason.INVALID);
        profile.requireOwner(slot, user);
        if (callerOwnedPort < 1024 || callerOwnedPort > 65535) {
            throw new NiagramSsrUriParser.Invalid(NiagramSsrUriParser.Reason.INVALID);
        }
        JsonObject root = new JsonObject();
        root.addProperty("password", profile.password);
        root.addProperty("method", profile.method);
        root.addProperty("protocol", profile.protocol);
        root.addProperty("protocol_param", profile.protocolParam);
        root.addProperty("obfs", profile.obfs);
        root.addProperty("obfs_param", profile.obfsParam);
        root.addProperty("udp", false);
        root.addProperty("idle_timeout", 600);
        root.addProperty("connect_timeout", 20);
        root.addProperty("udp_timeout", 60);
        JsonObject client = new JsonObject();
        client.addProperty("server", profile.host);
        client.addProperty("server_port", profile.remotePort);
        client.addProperty("listen_address", LISTEN_ADDRESS);
        client.addProperty("listen_port", callerOwnedPort);
        root.add("client_settings", client);
        JsonObject tls = new JsonObject();
        tls.addProperty("enable", false);
        root.add("over_tls_settings", tls);
        return new NiagramSsrNativeConfig(slot, user, callerOwnedPort, root.toString());
    }

    /** Sensitive owner-bound JSON for a future owned JNI wrapper; never log it. */
    public String sensitiveJson(int slot, long user) throws NiagramSsrUriParser.Invalid {
        if (slot != account || user != owner || user <= 0) {
            throw new NiagramSsrUriParser.Invalid(NiagramSsrUriParser.Reason.OWNER);
        }
        return json;
    }

    @Override public String toString() {
        return "NiagramSsrNativeConfig{redacted}";
    }
}

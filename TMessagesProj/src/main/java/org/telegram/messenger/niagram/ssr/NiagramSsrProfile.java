package org.telegram.messenger.niagram.ssr;

import java.util.UUID;

/**
 * Work-only, immutable SSR import. This is not an installed backend capability.
 * Name/group are display metadata. Source, parameters and native JSON contain credentials.
 */
public final class NiagramSsrProfile {
    public final String id, name, group;
    public final int account;
    public final long owner;
    final String host, protocol, method, obfs, password, protocolParam, obfsParam;
    final int remotePort;
    private final String source;

    NiagramSsrProfile(String id, String name, String group, int account, long owner,
            String source, String host, int remotePort, String protocol, String method,
            String obfs, String password, String protocolParam, String obfsParam) {
        this.id = id == null ? UUID.randomUUID().toString() : id;
        this.name = name;
        this.group = group;
        this.account = account;
        this.owner = owner;
        this.source = source;
        this.host = host;
        this.remotePort = remotePort;
        this.protocol = protocol;
        this.method = method;
        this.obfs = obfs;
        this.password = password;
        this.protocolParam = protocolParam;
        this.obfsParam = obfsParam;
    }

    public boolean ownedBy(int slot, long user) {
        return slot == account && user == owner && slot >= 0 && slot < 100 && user > 0;
    }

    void requireOwner(int slot, long user) throws NiagramSsrUriParser.Invalid {
        if (!ownedBy(slot, user)) {
            throw new NiagramSsrUriParser.Invalid(NiagramSsrUriParser.Reason.OWNER);
        }
    }

    /** Sensitive: must never be used as a label, log entry or exception message. */
    public String sensitiveSource(int slot, long user) throws NiagramSsrUriParser.Invalid {
        requireOwner(slot, user);
        return source;
    }

    /** Sensitive export; metadata is encoded separately from credential fields. */
    public String sensitiveCanonicalUri(int slot, long user) throws NiagramSsrUriParser.Invalid {
        requireOwner(slot, user);
        return NiagramSsrUriParser.encode(this);
    }

    public NiagramSsrProfile withName(String name, int slot, long user)
            throws NiagramSsrUriParser.Invalid {
        requireOwner(slot, user);
        String label = NiagramSsrUriParser.label(name);
        if (label.isEmpty()) label = "SSR";
        return new NiagramSsrProfile(id, label, group, account, owner, source, host,
                remotePort, protocol, method, obfs, password, protocolParam, obfsParam);
    }

    @Override public String toString() {
        return "NiagramSsrProfile{id=" + id + ",redacted}";
    }
}

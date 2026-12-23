package org.telegram.messenger.niagram;

/** Private same-UID Messenger protocol; constants do not initialize Telegram in the worker. */
public final class NiagramTorProtocol {
    public static final int REGISTER=1, STOP=2, STATUS=3;
    public static final int OFF=0, STARTING=1, ON=2, STOPPING=3, FAILED=4;
    public static final String LEASE="lease", STATE="state", PORT="port", GENERATION="generation";
    public static final String ACTION_START="org.niagram.tor.START", ACTION_STOP="org.niagram.tor.STOP";
    private NiagramTorProtocol() { }
}

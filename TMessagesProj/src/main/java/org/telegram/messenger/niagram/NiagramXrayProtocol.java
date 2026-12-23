package org.telegram.messenger.niagram;

/** Private same-UID Messenger protocol; constants do not initialize Telegram in the worker. */
public final class NiagramXrayProtocol {
    public static final int REGISTER=1, STOP=2, STATUS=3, CONFIG=4, POLICY=5;
    public static final int OFF=0, STARTING=1, ON=2, STOPPING=3, FAILED=4;
    public static final String SOURCE="source";
    public static final String LEASE="lease", STATE="state", PORT="port", GENERATION="generation";
    public static final String ACTION_START="org.niagram.xray.START", ACTION_STOP="org.niagram.xray.STOP";
    public static final String ACTION_TASK_REMOVED="org.niagram.xray.TASK_REMOVED";
    private NiagramXrayProtocol() { }
}

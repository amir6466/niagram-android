package org.telegram.messenger;
/** Display string only. Same UTF16 length keeps native entity/selection/emoji coordinates valid. */
public final class NiagramXfZalgoText {
    private NiagramXfZalgoText() {}
    public static String mask(String source, boolean enabled) {
        if(!enabled||source==null||source.length()<4||source.length()>2048)return source;
        return NiagramRustBridge.maskZalgo(source);
    }
}

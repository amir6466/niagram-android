package org.telegram.messenger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/** Only TL_account.getWebPagePreview input changes. The composer text, entities and sent URL stay native. */
public final class NiagramXfPreviewLinks {
    private static final Pattern X=Pattern.compile("(?i)(?<![a-z0-9._@/:-])((?:https?://)?)(?:www\\.)?x\\.com(?=[/?#\\s]|$)");
    private NiagramXfPreviewLinks() {}
    public static String repair(String text,boolean enabled) {
        if(!enabled||text==null||text.length()>65536)return text;
        Matcher m=X.matcher(text);StringBuffer out=new StringBuffer();
        while(m.find())m.appendReplacement(out,Matcher.quoteReplacement(m.group(1)+"fixupx.com"));
        m.appendTail(out);return out.toString();
    }
}

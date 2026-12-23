package org.telegram.messenger;

import java.net.URI;

/** Value rules shared by profile gestures; no clipboard, network, or account access. */
public final class NiagramProfileCopy {
    private NiagramProfileCopy() {}
    public static String fullBio(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
    public static String username(String value) {
        if (value == null || value.isEmpty()) return null;
        for (int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if (!(c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_')) return null;
        }
        return "@"+value;
    }
    public static boolean telegramLink(String value) {
        if (value == null || value.length()>8192) return false;
        try {
            URI uri=new URI(value);
            String scheme=uri.getScheme();
            return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))
                    && "t.me".equalsIgnoreCase(uri.getHost()) && uri.getRawUserInfo()==null
                    && (uri.getPort()==-1||uri.getPort()==("https".equalsIgnoreCase(scheme)?443:80));
        } catch (Exception invalid) { return false; }
    }
}

package org.telegram.messenger;
/** Local hidden-settings route grammar; a URL never grants account or passcode admission. */
public final class NiagramXfSettingsRoute {
    private NiagramXfSettingsRoute() {}
    public static boolean accepts(String raw,String stored) {
        if(raw==null||stored==null||!stored.matches("[A-Za-z0-9_-]{22}"))return false;
        try {
            java.net.URI uri=new java.net.URI(raw);
            if(!"https".equalsIgnoreCase(uri.getScheme())||!"t.me".equalsIgnoreCase(uri.getHost())||uri.getRawUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||uri.getRawQuery()!=null||uri.getRawFragment()!=null)return false;
            return java.security.MessageDigest.isEqual(("/nasettings/"+stored).getBytes(java.nio.charset.StandardCharsets.US_ASCII),uri.getRawPath().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }catch(Exception invalid){return false;}
    }
    public static int[] pages(boolean hidden,boolean reveal){return hidden&&!reveal?new int[]{0,1,2,3,4,5,6,8}:new int[]{0,1,2,3,4,5,6,7,8};}
}

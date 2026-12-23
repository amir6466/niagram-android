package org.telegram.messenger.niagram;

import android.util.Base64;
import java.net.IDN;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.telegram.messenger.niagram.ssr.NiagramSsrProfile;
import org.telegram.messenger.niagram.ssr.NiagramSsrUriParser;

/** Strict local SS import. Credentials are never labels, log entries or error text. */
public final class NiagramShadowsocksProfile {
    static final int MAX_SOURCE = 16384;
    private static final Set<String> AEAD = new HashSet<>(Arrays.asList(
            "aes-128-gcm", "aes-192-gcm", "aes-256-gcm", "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305"));
    public final String source, name;
    final String host, password, method;
    final int remotePort;
    private NiagramShadowsocksProfile(String source,String name,String host,int port,String method,String password) {
        this.source=source;this.name=name;this.host=host;remotePort=port;this.method=method;this.password=password;
    }
    public static final class Invalid extends Exception {
        public final boolean unsupported;
        private Invalid(boolean unsupported) { super(unsupported?"unsupported Shadowsocks option":"invalid Shadowsocks profile");this.unsupported=unsupported; }
    }
    private static Invalid invalid() { return new Invalid(false); }
    private static String decode64(String text)throws Exception {
        if(text.isEmpty()||text.length()>MAX_SOURCE||!text.matches("[A-Za-z0-9_+/=-]+"))throw invalid();
        byte[] raw=Base64.decode(text.replace('+','-').replace('/','_'),Base64.NO_WRAP|Base64.URL_SAFE);
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
    }
    private static String percent(String text)throws Exception { return URLDecoder.decode(text.replace("+","%2B"),"UTF-8"); }
    public static NiagramShadowsocksProfile parse(String source)throws Invalid {
        try {
            if(source==null||!source.startsWith("ss://")||source.length()>MAX_SOURCE)throw invalid();
            String body=source.substring(5),name="Shadowsocks";
            int hash=body.indexOf('#');if(hash>=0){name=percent(body.substring(hash+1));body=body.substring(0,hash);}
            if(body.indexOf('?')>=0)throw new Invalid(true); // SIP003 plugins require a separate explicit backend.
            if(body.endsWith("/"))body=body.substring(0,body.length()-1);
            if(body.indexOf('@')<0)body=decode64(body);
            int at=body.lastIndexOf('@');if(at<1)throw invalid();
            String identity=body.substring(0,at),endpoint=body.substring(at+1);
            if(identity.indexOf(':')<0)identity=decode64(identity);else identity=percent(identity);
            int colon=identity.indexOf(':');if(colon<1)throw invalid();
            String method=identity.substring(0,colon).toLowerCase(Locale.US),password=identity.substring(colon+1);
            URI uri=new URI("ss://"+endpoint);String host=uri.getHost();int port=uri.getPort();
            if(host==null||host.isEmpty()||port<1||port>65535||uri.getRawUserInfo()!=null
                    ||uri.getRawQuery()!=null||uri.getRawFragment()!=null||uri.getRawPath()!=null&&!uri.getRawPath().isEmpty())throw invalid();
            if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
            if(host.indexOf(':')<0)host=IDN.toASCII(host,IDN.USE_STD3_ASCII_RULES);
            else if(!host.matches("[0-9a-fA-F:.]+"))throw invalid();
            if(host.length()>253||password.isEmpty()||password.getBytes(StandardCharsets.UTF_8).length>2048
                    ||password.indexOf('\0')>=0||name.length()>256||name.codePointCount(0,name.length())>80)throw invalid();
            for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))throw invalid();
            if(!NiagramSsrUriParser.CIPHERS.contains(method)||password.getBytes(StandardCharsets.UTF_8).length>64)throw new Invalid(true);
            NiagramShadowsocksProfile profile=new NiagramShadowsocksProfile(source,name.isEmpty()?"Shadowsocks":name,host,port,method,password);
            profile.legacy(); // Reject imports that the exact native DTO would reject later.
            return profile;
        }catch(Invalid failure){throw failure;}catch(Exception failure){throw invalid();}
    }
    NiagramSsrProfile legacy()throws Exception {
        String encoded=Base64.encodeToString(password.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING);
        String payload=host+":"+remotePort+":origin:"+method+":plain:"+encoded;
        return NiagramSsrUriParser.parse("ssr://"+Base64.encodeToString(payload.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING),0,1);
    }
    @Override public String toString(){return "ShadowsocksProfile{redacted}";}
}

package org.telegram.messenger.niagram;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.common.net.InetAddresses;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.net.IDN;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A bounded share-link profile. No arbitrary Xray configuration or network operation is accepted. */
public final class NiagramXrayProfile {
    public static final int MAX_SOURCE=16384;
    private static final int REALITY_ML_DSA_65_KEY_BYTES = 1952;
    private static final int REALITY_ML_DSA_65_ENCODED_LENGTH = 2603;
    private static final String DEFAULT_XHTTP_PADDING = "100-1000";
    public final String source,name,protocol,host,network,security;
    public final int remotePort;
    private final String credential,vmessSecurity,flow,sni,fingerprint,path,hostHeader,serviceName,authority,publicKey,shortId,spiderX;
    private final String[] alpn;
    private final String transportMode;
    private final String realityVerificationKey;
    public static final class Invalid extends Exception {
        public final boolean unsupported;
        private Invalid(boolean unsupported){super("Invalid Xray share link");this.unsupported=unsupported;}
    }
    private static Invalid invalid(){return new Invalid(false);}
    private static Invalid unsupported(){return new Invalid(true);}
    private NiagramXrayProfile(String source,String scheme,String host,int port,String credential,String name,Map<String,String> values)throws Exception {
        this.source=source;protocol=scheme;this.host=host;remotePort=port;this.credential=credential;
        this.name=name.isEmpty()?scheme.toUpperCase(Locale.ROOT):text(name,128);
        network = normalizeTransport(values.getOrDefault("type", "tcp"));
        if (!one(network, "raw", "ws", "grpc", "xhttp")) throw unsupported();
        String header=values.getOrDefault("headerType","none");if(!header.isEmpty()&&!header.equals("none"))throw unsupported();
        security=values.getOrDefault("security",scheme.equals("trojan")?"tls":"none");
        if(!one(security,"none","tls","reality"))throw unsupported();
        if(scheme.equals("trojan")&&!security.equals("tls"))throw unsupported();
        if(scheme.equals("vless")&&security.equals("none"))throw unsupported();
        vmessSecurity=values.getOrDefault("scy","auto");
        if(!one(vmessSecurity,"auto","aes-128-gcm","chacha20-poly1305"))throw unsupported();
        if(!values.getOrDefault("encryption","none").equals("none"))throw unsupported();
        flow=values.getOrDefault("flow","");
        if(!flow.isEmpty()&&(!scheme.equals("vless")||!network.equals("raw")||!one(flow,"xtls-rprx-vision")))throw unsupported();
        if (security.equals("reality") && (!scheme.equals("vless") || !one(network, "raw", "grpc", "xhttp"))) throw unsupported();
        sni=values.getOrDefault("sni","").isEmpty()?host:host(values.get("sni"));
        fingerprint=values.getOrDefault("fp",security.equals("reality")?"chrome":"");
        if(!fingerprint.isEmpty()&&!one(fingerprint,"chrome","firefox","safari","ios","android","edge","360","qq","random","randomized"))throw unsupported();
        String protocols=values.getOrDefault("alpn","");alpn=protocols.isEmpty()?new String[0]:protocols.split(",",-1);
        if(alpn.length>3)throw invalid();Set<String> seen=new HashSet<>();
        for (String value : alpn) {
            boolean http3 = network.equals("xhttp") && security.equals("tls") && alpn.length == 1 && value.equals("h3");
            if ((!one(value, "h2", "http/1.1") && !http3) || !seen.add(value)) throw unsupported();
        }
        path=text(values.getOrDefault("path","/"),2048);if(!path.startsWith("/"))throw invalid();
        hostHeader=values.getOrDefault("host","").isEmpty()?"":authority(values.get("host"));
        serviceName=text(values.getOrDefault("serviceName",""),256);
        if(!serviceName.isEmpty()&&!serviceName.matches("[A-Za-z0-9._/-]+"))throw invalid();
        authority=values.getOrDefault("authority","").isEmpty()?"":authority(values.get("authority"));
        transportMode = values.getOrDefault("mode", network.equals("xhttp") ? "auto" : "gun");
        if (network.equals("xhttp")) {
            if (!one(transportMode, "auto", "packet-up", "stream-up", "stream-one")) throw unsupported();
        } else if (!one(transportMode, "gun", "multi")) {
            throw unsupported();
        }
        checkXhttpMetadata(values, network, transportMode);
        publicKey=values.getOrDefault("pbk","");shortId=values.getOrDefault("sid","");spiderX=text(values.getOrDefault("spx","/"),2048);
        realityVerificationKey = values.getOrDefault("pqv", "");
        String hybridKeyExchange = values.get("support-x25519mlkem768");
        if (security.equals("reality")) {
            if(values.getOrDefault("sni","").isEmpty()||!publicKey.matches("[A-Za-z0-9_-]{43}")||base64(publicKey).length!=32||!shortId.matches("(?:[A-Fa-f0-9]{2}){0,8}")||!spiderX.startsWith("/"))throw invalid();
            if (hybridKeyExchange != null && !hybridKeyExchange.equals("true")) throw unsupported();
            // This 3x-ui capability marker has no setting in Xray's REALITY outbound.
            if (!realityVerificationKey.isEmpty() &&
                    (!realityVerificationKey.matches("[A-Za-z0-9_-]{" + REALITY_ML_DSA_65_ENCODED_LENGTH + "}") ||
                            base64(realityVerificationKey).length != REALITY_ML_DSA_65_KEY_BYTES)) throw invalid();
        } else if (!publicKey.isEmpty() || !shortId.isEmpty() || values.containsKey("spx")
                || values.containsKey("pqv") || hybridKeyExchange != null) {
            throw unsupported();
        }
        if(security.equals("none")&&(!values.getOrDefault("sni","").isEmpty()||!fingerprint.isEmpty()||alpn.length>0||!flow.isEmpty()))throw unsupported();
        if (!one(network, "ws", "xhttp") && (values.containsKey("host") || values.containsKey("path"))) throw unsupported();
        if (!network.equals("grpc") && (values.containsKey("serviceName") || values.containsKey("authority"))) throw unsupported();
        if (!one(network, "grpc", "xhttp") && values.containsKey("mode")) throw unsupported();
    }

    private static String normalizeTransport(String value) {
        if (value.equals("tcp")) return "raw";
        if (value.equals("splithttp")) return "xhttp";
        return value;
    }

    private static void checkCertificateVerification(Map<String, String> fields, boolean allowEmpty) throws Invalid {
        for (String key : Arrays.asList("allowInsecure", "allow_insecure", "insecure")) {
            String value = fields.get(key);
            if (value != null && !one(value, "false", "0") && !(allowEmpty && value.isEmpty())) throw unsupported();
        }
    }

    private static void checkXhttpMetadata(Map<String, String> fields, String network, String mode) throws Exception {
        String extra = fields.get("extra");
        String padding = fields.get("x_padding_bytes");
        if (extra == null && padding == null) return;
        if (!network.equals("xhttp")) throw unsupported();
        checkDefaultXhttpPadding(padding);
        if (extra == null) return;
        // 3x-ui repeats the mode and the core's default padding in extra.
        Map<String, String> defaults = json(extra);
        allowed(defaults, "mode", "xPaddingBytes");
        if (defaults.isEmpty() || !mode.equals(defaults.getOrDefault("mode", mode))
                || !DEFAULT_XHTTP_PADDING.equals(defaults.getOrDefault("xPaddingBytes", DEFAULT_XHTTP_PADDING))) {
            throw unsupported();
        }
    }

    private static void checkDefaultXhttpPadding(String padding) throws Invalid {
        if (padding != null && !padding.equals(DEFAULT_XHTTP_PADDING)) throw unsupported();
    }

    private static boolean one(String actual,String... values){return Arrays.asList(values).contains(actual);}
    private static String text(String value,int max)throws Invalid {
        if(value==null||value.length()>max)throw invalid();
        for(int i=0;i<value.length();i++)if(Character.isISOControl(value.charAt(i))||Character.isSurrogate(value.charAt(i))&&(!Character.isHighSurrogate(value.charAt(i))||i+1>=value.length()||!Character.isLowSurrogate(value.charAt(++i))))throw invalid();
        return value;
    }
    private static String utf8(byte[] bytes)throws Exception{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
    private static byte[] base64(String input)throws Invalid {
        if(input.isEmpty()||input.length()>MAX_SOURCE||!input.matches("[A-Za-z0-9+/_-]*={0,2}"))throw invalid();
        int end=input.indexOf('=');if(end<0)end=input.length();int padding=input.length()-end;
        if(end%4==1||padding>0&&(input.length()%4!=0||padding!=(4-end%4)%4))throw invalid();
        ByteArrayOutputStream out=new ByteArrayOutputStream();int bits=0,acc=0;
        for(int i=0;i<end;i++){
            char c=input.charAt(i);int value=c>='A'&&c<='Z'?c-'A':c>='a'&&c<='z'?c-'a'+26:c>='0'&&c<='9'?c-'0'+52:c=='+'||c=='-'?62:63;
            acc=(acc<<6)|value;bits+=6;if(bits>=8){bits-=8;out.write((acc>>bits)&255);}
        }
        if(bits>0&&(acc&((1<<bits)-1))!=0)throw invalid();return out.toByteArray();
    }
    private static String decode(String input)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        for(int i=0;i<input.length();){
            char c=input.charAt(i);if(c=='%'){
                if(i+2>=input.length())throw invalid();int a=Character.digit(input.charAt(i+1),16),b=Character.digit(input.charAt(i+2),16);if(a<0||b<0)throw invalid();bytes.write(a*16+b);i+=3;
            }else{int cp=input.codePointAt(i);byte[] encoded=new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);bytes.write(encoded);i+=Character.charCount(cp);}
        }
        return text(utf8(bytes.toByteArray()),MAX_SOURCE);
    }
    private static String host(String value)throws Exception {
        text(value,253);if(value.isEmpty()||value.indexOf('%')>=0||value.indexOf('/')>=0||value.indexOf('\\')>=0)throw invalid();
        if(value.startsWith("[")&&value.endsWith("]"))value=value.substring(1,value.length()-1);
        if(value.indexOf(':')>=0){if(!value.matches("[0-9a-fA-F:.]+")||!InetAddresses.isInetAddress(value))throw invalid();return value.toLowerCase(Locale.ROOT);}
        String ascii=IDN.toASCII(value,IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);if(ascii.length()>253||ascii.endsWith("."))throw invalid();
        if(ascii.matches("[0-9.]+")){
            String[] parts=ascii.split("\\.",-1);if(parts.length!=4)throw invalid();
            for(String part:parts)if(!part.matches("0|[1-9][0-9]{0,2}")||Integer.parseInt(part)>255)throw invalid();
        }else for(String label:ascii.split("\\.",-1))if(label.length()>63||!label.matches("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))throw invalid();
        return ascii;
    }
    private static String uuid(String value)throws Invalid {
        if(!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw invalid();
        return UUID.fromString(value).toString();
    }
    private static String authority(String value)throws Exception {
        text(value,260);if(value.startsWith("[")){
            int end=value.indexOf(']');if(end<0)throw invalid();String result="["+host(value.substring(0,end+1))+"]";
            if(end+1==value.length())return result;if(value.charAt(end+1)!=':')throw invalid();return result+":"+port(value.substring(end+2));
        }
        int colon=value.indexOf(':');if(colon<0)return host(value);if(colon!=value.lastIndexOf(':'))throw invalid();return host(value.substring(0,colon))+":"+port(value.substring(colon+1));
    }
    private static int port(String value)throws Invalid {try{if(!value.matches("[0-9]{1,5}"))throw invalid();int port=Integer.parseInt(value);if(port<1||port>65535)throw invalid();return port;}catch(NumberFormatException bad){throw invalid();}}
    private static void allowed(Map<String,String> values,String... names)throws Invalid {Set<String> allowed=new HashSet<>(Arrays.asList(names));for(String name:values.keySet())if(!allowed.contains(name))throw unsupported();}
    private static Map<String,String> json(String source)throws Exception {
        Map<String,String> result=new HashMap<>();
        try(JsonReader reader=new JsonReader(new StringReader(source))){
            reader.setStrictness(Strictness.STRICT);reader.beginObject();
            while(reader.hasNext()){
                String key=reader.nextName();if(result.size()>=32||result.containsKey(key))throw invalid();
                JsonToken token=reader.peek();String value;
                if(token==JsonToken.STRING||token==JsonToken.NUMBER)value=reader.nextString();
                else if(token==JsonToken.BOOLEAN)value=Boolean.toString(reader.nextBoolean());else throw invalid();
                result.put(text(key,32),text(value,2048));
            }
            reader.endObject();if(reader.peek()!=JsonToken.END_DOCUMENT)throw invalid();
        }return result;
    }
    public static NiagramXrayProfile parse(String source)throws Invalid {
        try{
            text(source,MAX_SOURCE);if(source.isEmpty()||!source.equals(source.trim())||source.indexOf('\\')>=0)throw invalid();
            int separator=source.indexOf("://");if(separator<0)throw invalid();String protocol=source.substring(0,separator).toLowerCase(Locale.ROOT);
            if(!one(protocol,"vmess","vless","trojan"))throw unsupported();
            String body=source.substring(separator+3);
            if(protocol.equals("vmess")&&body.indexOf('@')<0){
                Map<String,String> fields=json(utf8(base64(body)));
                allowed(fields, "v", "ps", "add", "port", "id", "aid", "scy", "net", "type", "host", "path",
                        "tls", "sni", "alpn", "fp", "allowInsecure", "allow_insecure", "insecure", "vcn", "pcs",
                        "mode", "x_padding_bytes", "xPaddingBytes");
                if (!one(fields.getOrDefault("v", "2"), "2") || !one(fields.getOrDefault("aid", "0"), "0")
                        || !fields.getOrDefault("vcn", "").isEmpty() || !fields.getOrDefault("pcs", "").isEmpty()) {
                    throw unsupported();
                }
                checkCertificateVerification(fields, true);
                Map<String, String> values = new HashMap<>();
                String network = normalizeTransport(fields.getOrDefault("net", "tcp"));
                values.put("type", network);
                values.put("security", fields.getOrDefault("tls", "").isEmpty() ? "none" : fields.get("tls"));
                String legacyType = fields.getOrDefault("type", "");
                if (!one(network, "grpc", "xhttp")) values.put("headerType", legacyType);
                for (String name : Arrays.asList("scy", "sni", "alpn", "fp")) {
                    if (!fields.getOrDefault(name, "").isEmpty()) values.put(name, fields.get(name));
                }
                if (one(network, "ws", "xhttp")) {
                    if (!fields.getOrDefault("path", "").isEmpty()) values.put("path", fields.get("path"));
                    if (!fields.getOrDefault("host", "").isEmpty()) values.put("host", fields.get("host"));
                } else if (network.equals("grpc")) {
                    if (!fields.getOrDefault("path", "").isEmpty()) values.put("serviceName", fields.get("path"));
                    if (!fields.getOrDefault("host", "").isEmpty()) values.put("authority", fields.get("host"));
                }
                if (one(network, "grpc", "xhttp") && !legacyType.isEmpty() && !legacyType.equals("none")) {
                    values.put("mode", legacyType);
                }
                String exportedMode = fields.get("mode");
                if (exportedMode != null) {
                    if (!network.equals("xhttp") || !exportedMode.equals(values.getOrDefault("mode", exportedMode))) {
                        throw unsupported();
                    }
                    values.put("mode", exportedMode);
                }
                if (fields.containsKey("x_padding_bytes") || fields.containsKey("xPaddingBytes")) {
                    if (!network.equals("xhttp")) throw unsupported();
                    checkDefaultXhttpPadding(fields.get("x_padding_bytes"));
                    checkDefaultXhttpPadding(fields.get("xPaddingBytes"));
                }
                if (!one(network, "ws", "xhttp", "grpc") && (!fields.getOrDefault("path", "").isEmpty()
                        || !fields.getOrDefault("host", "").isEmpty())) throw unsupported();
                return new NiagramXrayProfile(source,protocol,host(fields.get("add")),port(fields.get("port")),uuid(fields.get("id")),fields.getOrDefault("ps",""),values);
            }
            URI uri=new URI(source);String rawAuthority=uri.getRawAuthority();
            if(uri.isOpaque()||rawAuthority==null||uri.getRawPath()!=null&&!one(uri.getRawPath(),"","/"))throw invalid();
            int at=rawAuthority.indexOf('@');if(at<=0||at!=rawAuthority.lastIndexOf('@'))throw invalid();
            String rawUser=rawAuthority.substring(0,at),endpoint=rawAuthority.substring(at+1);int colon=endpoint.lastIndexOf(':');
            if(colon<=0||endpoint.startsWith("[")&&endpoint.indexOf(']')!=colon-1||!endpoint.startsWith("[")&&endpoint.indexOf(':')!=colon)throw invalid();
            String endpointHost=host(endpoint.substring(0,colon));int endpointPort=port(endpoint.substring(colon+1));
            String user=decode(rawUser);if(!protocol.equals("trojan"))user=uuid(user);else if(text(user,1024).isEmpty())throw invalid();
            Map<String,String> values=new HashMap<>();String query=uri.getRawQuery();
            if(query!=null&&!query.isEmpty())for(String part:query.split("&",-1)){
                int equals=part.indexOf('=');if(equals<=0||values.size()>=24)throw invalid();String key=decode(part.substring(0,equals)),value=decode(part.substring(equals+1));if(values.put(key,value)!=null)throw invalid();
            }
            allowed(values, "type", "security", "encryption", "flow", "sni", "alpn", "fp", "pbk", "sid", "spx",
                    "host", "path", "serviceName", "authority", "mode", "headerType", "scy", "allowInsecure",
                    "allow_insecure", "insecure", "pqv", "support-x25519mlkem768", "x_padding_bytes", "extra");
            checkCertificateVerification(values, false);
            if(!protocol.equals("vmess")&&values.containsKey("scy"))throw unsupported();
            if(protocol.equals("vmess")&&values.containsKey("encryption")){
                if(values.containsKey("scy"))throw unsupported();
                values.put("scy",values.remove("encryption")); // VMessAEAD URI standard #716.
            }
            if(!protocol.equals("vless")&&(values.containsKey("encryption")||values.containsKey("flow")))throw unsupported();
            return new NiagramXrayProfile(source,protocol,endpointHost,endpointPort,user,uri.getRawFragment()==null?"":decode(uri.getRawFragment()),values);
        }catch(Invalid bad){throw bad;}catch(Exception bad){throw invalid();}
    }
    /** Configuration is entirely generated; user input cannot add inbounds, routes, files or a TUN. */
    public String config(int port,String user,String password)throws Invalid {
        if(port<1||port>65535||user==null||password==null||!user.matches("niagram-xray-[A-Za-z0-9-]{36}")||!password.matches("[A-Za-z0-9-]{36}"))throw invalid();
        JsonObject root=new JsonObject(),logs=new JsonObject();logs.addProperty("loglevel","none");root.add("log",logs);
        JsonObject inbound=new JsonObject();inbound.addProperty("listen","127.0.0.1");inbound.addProperty("port",port);inbound.addProperty("protocol","socks");
        JsonObject socks=new JsonObject(),local=new JsonObject();socks.addProperty("auth","password");socks.addProperty("udp",false);local.addProperty("user",user);local.addProperty("pass",password);JsonArray users=new JsonArray();users.add(local);socks.add("accounts",users);inbound.add("settings",socks);JsonArray inbounds=new JsonArray();inbounds.add(inbound);root.add("inbounds",inbounds);
        JsonObject outbound=new JsonObject(),settings=new JsonObject(),stream=new JsonObject();outbound.addProperty("protocol",protocol);settings.addProperty("address",host);settings.addProperty("port",remotePort);
        if(protocol.equals("trojan"))settings.addProperty("password",credential);else{settings.addProperty("id",credential);if(protocol.equals("vmess"))settings.addProperty("security",vmessSecurity);else{settings.addProperty("encryption","none");if(!flow.isEmpty())settings.addProperty("flow",flow);}}
        outbound.add("settings",settings);stream.addProperty("network",network);stream.addProperty("security",security);
        if(security.equals("tls")){JsonObject tls=new JsonObject();tls.addProperty("serverName",sni);tls.addProperty("allowInsecure",false);if(!fingerprint.isEmpty())tls.addProperty("fingerprint",fingerprint);if(alpn.length>0){JsonArray values=new JsonArray();for(String value:alpn)values.add(value);tls.add("alpn",values);}stream.add("tlsSettings",tls);}
        else if (security.equals("reality")) {
            JsonObject reality = new JsonObject();
            reality.addProperty("serverName", sni);
            reality.addProperty("fingerprint", fingerprint);
            reality.addProperty("publicKey", publicKey);
            reality.addProperty("shortId", shortId.toLowerCase(Locale.ROOT));
            reality.addProperty("spiderX", spiderX);
            if (!realityVerificationKey.isEmpty()) {
                reality.addProperty("mldsa65Verify", realityVerificationKey);
            }
            stream.add("realitySettings", reality);
        }
        if(network.equals("ws")){JsonObject ws=new JsonObject();ws.addProperty("path",path);if(!hostHeader.isEmpty())ws.addProperty("host",hostHeader);stream.add("wsSettings",ws);}
        else if (network.equals("grpc")) {
            JsonObject grpc = new JsonObject();
            grpc.addProperty("serviceName", serviceName);
            grpc.addProperty("multiMode", transportMode.equals("multi"));
            if (!authority.isEmpty()) grpc.addProperty("authority", authority);
            stream.add("grpcSettings", grpc);
        } else if (network.equals("xhttp")) {
            JsonObject http = new JsonObject();
            http.addProperty("path", path);
            http.addProperty("mode", transportMode);
            if (!hostHeader.isEmpty()) http.addProperty("host", hostHeader);
            stream.add("xhttpSettings", http);
        }
        outbound.add("streamSettings",stream);JsonArray outbounds=new JsonArray();outbounds.add(outbound);root.add("outbounds",outbounds);return root.toString();
    }
    @Override public String toString(){return "XrayProfile{redacted}";}
}

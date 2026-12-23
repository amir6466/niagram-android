package org.telegram.messenger;

import org.json.*;
import org.telegram.tgnet.SerializedData;
import org.telegram.utils.proxy.ProxySettings;
import java.io.IOException;
import java.util.*;

/** Bounded reader for BGram's JSON-v2 and Telegram's binary v0/v2/v3.
 * Unknown BGram transport objects stay opaque across explicit list edits.
 * This codec never starts a transport or writes preferences.
 */
public final class NiagramProxyListCodec {
    public static final int MAX_BYTES=8*1024*1024, MAX_COUNT=10000;
    public static final class Snapshot {
        public final ArrayList<SharedConfig.ProxyInfo> proxies=new ArrayList<>();
        public final boolean legacy;
        private final HashMap<ProxySettings,String> metadata=new HashMap<>();
        private final IdentityHashMap<SharedConfig.ProxyInfo,String> originalRows=new IdentityHashMap<>();
        private final ArrayList<String> opaque=new ArrayList<>();
        private Snapshot(boolean legacy){this.legacy=legacy;}
        public int unsupportedCount(){return opaque.size();}
        public String remarks(SharedConfig.ProxyInfo proxy){
            try {String value=originalRows.get(proxy);if(value==null)value=metadata.get(proxy.settings);return value==null?"":new JSONObject(value).optString("remarks","");}
            catch(Exception ignored){return "";}
        }
        public SharedConfig.ProxyInfo selected(int legacyHash){
            if(!legacy||legacyHash==0)return null;
            SharedConfig.ProxyInfo found=null;
            for(SharedConfig.ProxyInfo proxy:proxies)if(oldHash(proxy.settings)==legacyHash){if(found!=null&&!found.settings.equals(proxy.settings))return null;found=proxy;}
            return found;
        }
        public SharedConfig.ProxyInfo restored(ProxySettings nativeSelection, int legacyHash, boolean enabled, boolean nativeSelectionWritten) {
            if (!nativeSelectionWritten && legacy && enabled) {
                SharedConfig.ProxyInfo original=selected(legacyHash);
                if(original!=null)return original;
            }
            if(nativeSelection!=null&&nativeSelection.isValid())
                for(SharedConfig.ProxyInfo proxy:proxies)if(proxy.settings.equals(nativeSelection))return proxy;
            return null;
        }
        public byte[] encode(List<SharedConfig.ProxyInfo> current) throws IOException {
            if(current==null||current.size()+opaque.size()>MAX_COUNT)throw invalid();
            SerializedData out=new SerializedData();
            try {
                out.writeInt32(-1);out.writeByte(legacy?2:3);
                if(legacy){
                    JSONArray list=new JSONArray();
                    // Retain unsupported configs and all of their fields; never silently delete them.
                    for(String raw:opaque)list.put(new JSONObject(raw));
                    for(int i=current.size()-1;i>=0;i--){
                        SharedConfig.ProxyInfo proxy=current.get(i);validate(proxy.settings);
                        String raw=originalRows.get(proxy);if(raw==null)raw=metadata.get(proxy.settings);JSONObject row=raw==null?new JSONObject():new JSONObject(raw);
                        ProxySettings p=proxy.settings;
                        row.put("type",p.getType()==ProxySettings.Type.SOCKS5?"socks5":p.getType()==ProxySettings.Type.MTPROTO?"mtproto":"niagram-web");
                        row.put("address",p.getAddress());row.put("port",p.getPort());
                        row.put("username",p.getUser());row.put("password",p.getPassword());row.put("secret",p.getSecret());
                        row.put("ping",proxy.ping);row.put("availableCheckTime",proxy.availableCheckTime);list.put(row);
                    }
                    String json=list.toString();if(json.length()>MAX_BYTES/2)throw invalid();out.writeString(json);
                } else {
                    out.writeInt32(current.size());
                    for(int i=current.size()-1;i>=0;i--){
                        SharedConfig.ProxyInfo proxy=current.get(i);validate(proxy.settings);ProxySettings p=proxy.settings;
                        out.writeString(p.getAddress());out.writeInt32(p.getPort());out.writeString(p.getUser());out.writeString(p.getPassword());out.writeString(p.getSecret());
                        out.writeInt64(proxy.ping);out.writeInt64(proxy.availableCheckTime);out.writeInt32(ProxySettings.typeToInt(p.getType()));
                    }
                }
                byte[] bytes=out.toByteArray();if(bytes.length>MAX_BYTES)throw invalid();return bytes;
            } catch(IOException e){throw e;}catch(Exception e){throw invalid();}finally{out.cleanup();}
        }
    }
    public static Snapshot empty(){return new Snapshot(false);}
    public static int oldHash(ProxySettings p){return (p.getAddress()+p.getPort()+p.getUser()+p.getPassword()+p.getSecret()).hashCode();}
    private static IOException invalid(){return new IOException("Unsupported or invalid proxy list");}
    private static void validate(ProxySettings p)throws IOException{
        if(p==null||!p.isValid()||p.getAddress().length()>4096||p.getUser().length()>65536||p.getPassword().length()>65536||p.getSecret().length()>65536)throw invalid();
        if(p.getType()!=ProxySettings.Type.WEB&&(p.getPort()<1||p.getPort()>65535))throw invalid();
    }
    private static String legacyText(byte[] bytes){
        if(bytes.length<9||bytes[0]!=(byte)255||bytes[1]!=(byte)255||bytes[2]!=(byte)255||bytes[3]!=(byte)255||bytes[4]!=2)return null;
        SerializedData in=new SerializedData(bytes),canonical=new SerializedData();
        try {
            in.readInt32(true);in.readByte(true);String json=in.readString(true);
            if(in.remaining()!=0||!json.trim().startsWith("["))return null;
            canonical.writeInt32(-1);canonical.writeByte(2);canonical.writeString(json);
            return Arrays.equals(bytes,canonical.toByteArray())?json:null;
        }catch(Exception ignored){return null;}finally{in.cleanup();canonical.cleanup();}
    }
    private static void checkJsonDepth(String text)throws IOException{
        int depth=0;boolean quoted=false,escape=false;
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(quoted){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quoted=false;}
            else if(c=='"')quoted=true;
            else if(c=='['||c=='{'){if(++depth>32)throw invalid();}
            else if(c==']'||c=='}'){if(--depth<0)throw invalid();}
        }
        if(depth!=0||quoted)throw invalid();
    }
    public static Snapshot decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length<4||bytes.length>MAX_BYTES)throw invalid();
        String json=legacyText(bytes);
        if(json!=null){
            checkJsonDepth(json);
            Snapshot result=new Snapshot(true);
            try {
                JSONArray list=new JSONArray(json);if(list.length()>MAX_COUNT)throw invalid();
                for(int i=0;i<list.length();i++){
                    JSONObject row=list.getJSONObject(i);String type=row.optString("type","");SharedConfig.ProxyInfo proxy=null;
                    try {
                        ProxySettings.Type kind=type.equals("socks5")?ProxySettings.Type.SOCKS5:type.equals("mtproto")?ProxySettings.Type.MTPROTO:type.equals("niagram-web")?ProxySettings.Type.WEB:null;
                        if(kind!=null){
                            ProxySettings settings=ProxySettings.builder().setType(kind).setAddress(row.optString("address","")).setPort(row.optInt("port",1080))
                                .setUser(row.optString("username","")).setPassword(row.optString("password","")).setSecret(row.optString("secret","")).build();
                            validate(settings);proxy=new SharedConfig.ProxyInfo(settings);proxy.ping=row.optLong("ping",0);proxy.availableCheckTime=row.optLong("availableCheckTime",0);proxy.available=proxy.ping>0;
                        }
                    }catch(Exception ignored){/* Preserve malformed/unknown objects, without attempting activation. */}
                    if(proxy==null)result.opaque.add(row.toString());else{result.proxies.add(0,proxy);result.metadata.put(proxy.settings,row.toString());result.originalRows.put(proxy,row.toString());}
                }
                return result;
            }catch(IOException e){throw e;}catch(Exception e){throw invalid();}
        }
        SerializedData in=new SerializedData(bytes);
        try {
            int count=in.readInt32(true),version=0;
            if(count==-1){version=in.readByte(true);if(version!=2&&version!=3)throw invalid();count=in.readInt32(true);}
            // Each binary record needs at least four padded strings + int32 port.
            if(count<0||count>MAX_COUNT||count>in.remaining()/20)throw invalid();
            Snapshot result=new Snapshot(false);
            for(int i=0;i<count;i++){
                ProxySettings.Builder builder=ProxySettings.builder().setAddress(in.readString(true)).setPort(in.readInt32(true)).setUser(in.readString(true)).setPassword(in.readString(true));
                String secret=in.readString(true);builder.setSecret(secret);
                long ping=version>=2?in.readInt64(true):0,time=version>=2?in.readInt64(true):0;
                if(version>=3){int kind=in.readInt32(true);if(kind<0||kind>2)throw invalid();builder.setType(ProxySettings.intToType(kind));}
                else builder.setType(secret.isEmpty()?ProxySettings.Type.SOCKS5:ProxySettings.Type.MTPROTO);
                ProxySettings settings=builder.build();validate(settings);SharedConfig.ProxyInfo proxy=new SharedConfig.ProxyInfo(settings);proxy.ping=ping;proxy.availableCheckTime=time;proxy.available=ping>0;result.proxies.add(0,proxy);
            }
            if(in.remaining()!=0)throw invalid();return result;
        }catch(IOException e){throw e;}catch(Exception e){throw invalid();}finally{in.cleanup();}
    }
}

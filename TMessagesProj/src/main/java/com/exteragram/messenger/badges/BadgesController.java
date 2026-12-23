package com.exteragram.messenger.badges;
import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.utils.network.RemoteUtils;
import java.util.*;
import org.json.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
/** Channel provenance badge only; never an executable-code signature or permission grant. */
public final class BadgesController {
 public static final BadgesController INSTANCE=new BadgesController();private volatile long attempted;private volatile Set<Long> trusted=Collections.singleton(4422962060L);
 private BadgesController(){HashSet<Long> set=new HashSet<>(trusted);for(String value:ExteraConfig.preferences.getStringSet("pluginsTrustedChannelIds",Collections.emptySet()))try{set.add(Long.parseLong(value));}catch(NumberFormatException ignored){}trusted=Collections.unmodifiableSet(set);}
 public void init(){preload();}public boolean isTrusted(long id){preload();return trusted.contains(id);}
 private synchronized void preload(){if(!NiagramPluginScope.live()||System.currentTimeMillis()-attempted<600000)return;attempted=System.currentTimeMillis();RemoteUtils.searchMessages("#trusted_plugins",new TLRPC.TL_inputMessagesFilterEmpty(),(messages,error)->{if(error!=null||messages==null)return;HashSet<Long> ids=new HashSet<>();ids.add(4422962060L);for(TLRPC.Message m:messages.messages){String s=m.message;if(s==null||!s.startsWith("#trusted_plugins"))continue;try{JSONObject j=new JSONObject(s.substring("#trusted_plugins".length()).trim());JSONArray a=j.optJSONArray("trusted_plugins");if(a==null)a=j.optJSONArray("ids");if(a==null||a.length()>4096)continue;for(int i=0;i<a.length();i++){long id=a.optLong(i);if(id!=0)ids.add(id);}}catch(JSONException ignored){}}trusted=Collections.unmodifiableSet(ids);Set<String> values=new HashSet<>();for(long id:ids)values.add(Long.toString(id));ExteraConfig.preferences.edit().putStringSet("pluginsTrustedChannelIds",values).apply();},5000);}
}

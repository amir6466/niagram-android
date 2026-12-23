package org.telegram.messenger;
import com.google.gson.*;
import java.util.*;

/** Bounded filter backup v2 and legacy regex-array migration; all import changes commit together. */
public final class NiagramXfFilterTransfer {
    private NiagramXfFilterTransfer(){}
    public static final class Import {
        public final ArrayList<NiagramXfFilterRules.Rule> rules=new ArrayList<>();
        public final JsonArray exclusions=new JsonArray(),excludedDialogs=new JsonArray(),channels=new JsonArray(),users=new JsonArray();
        public int shadowCount(){return channels.size()+users.size();}
    }
    private static long id(JsonElement e){try{String raw=e.getAsString();if(!raw.matches("-?[0-9]{1,19}"))throw new IllegalArgumentException();long value=Long.parseLong(raw);if(value==0)throw new IllegalArgumentException();return value;}catch(RuntimeException invalid){throw new IllegalArgumentException("Invalid peer ID");}}
    private static JsonArray arr(JsonObject root,String key){JsonElement e=root.get(key);return e==null||e.isJsonNull()?new JsonArray():e.getAsJsonArray();}
    public static Import parse(String json){
        if(json==null||json.length()>1048576)throw new IllegalArgumentException("Filter backup exceeds 1 MiB");
        try{JsonElement parsed=JsonParser.parseString(json);JsonObject root;JsonArray filters;
            if(parsed.isJsonArray()){root=new JsonObject();filters=parsed.getAsJsonArray();}
            else{root=parsed.getAsJsonObject();if(root.has("version")&&root.get("version").getAsInt()>2)throw new IllegalArgumentException("Unsupported filter backup version");filters=arr(root,"filters");}
            Import result=new Import();
            for(JsonElement e:filters){JsonObject r=e.getAsJsonObject();String text=NiagramXfFilters.string(r,"text");if(text.isEmpty())text=NiagramXfFilters.string(r,"regex");String key=NiagramXfFilters.string(r,"id");if(key.isEmpty())key=UUID.randomUUID().toString();boolean enabled=NiagramXfFilters.bool(r,"enabled",true),insensitive=NiagramXfFilters.bool(r,"caseInsensitive",false),reverse=NiagramXfFilters.bool(r,"reversed",false);Long dialog=r.has("dialogId")&&!r.get("dialogId").isJsonNull()?id(r.get("dialogId")):null;
                if(dialog==null&&r.has("enabledGroups")&&!r.get("enabledGroups").isJsonNull()){
                    HashSet<Long> on=new HashSet<>(),off=new HashSet<>();for(JsonElement value:arr(r,"enabledGroups"))on.add(value.getAsLong());for(JsonElement value:arr(r,"disabledGroups"))off.add(value.getAsLong());
                    if(on.contains(0L)){result.rules.add(new NiagramXfFilterRules.Rule(key,text,null,enabled&&!off.contains(0L),insensitive,reverse));for(long peer:off)if(peer!=0){JsonObject x=new JsonObject();x.addProperty("dialogId",peer);x.addProperty("filterId",key);result.exclusions.add(x);}}
                    else for(long peer:on)if(peer!=0&&!off.contains(peer))result.rules.add(new NiagramXfFilterRules.Rule(key,text,peer,enabled,insensitive,reverse));
                }else result.rules.add(new NiagramXfFilterRules.Rule(key,text,dialog,enabled,insensitive,reverse));
                if(result.rules.size()>NiagramXfFilterRules.MAX_RULES)throw new IllegalArgumentException("Too many filters");
            }
            for(JsonElement e:arr(root,"exclusions")){JsonObject x=e.getAsJsonObject();long dialog=id(x.get("dialogId"));String filter=NiagramXfFilters.string(x,"filterId");if(filter.isEmpty()||filter.length()>128)throw new IllegalArgumentException("Invalid filter exclusion");JsonObject safe=new JsonObject();safe.addProperty("dialogId",dialog);safe.addProperty("filterId",filter);result.exclusions.add(safe);}
            for(JsonElement e:arr(root,"excludedDialogs"))result.excludedDialogs.add(id(e));
            for(JsonElement e:arr(root,"blockedChannels")){long peer=id(e);if(peer>=0)throw new IllegalArgumentException("Expected negative chat/channel ID");result.channels.add(peer);}
            for(JsonElement e:arr(root,"customFilteredUsersData")){JsonObject user=e.getAsJsonObject();long peer=id(user.get("id"));if(peer<0)throw new IllegalArgumentException("Expected positive user ID");JsonObject safe=new JsonObject();safe.addProperty("id",peer);String username=NiagramXfFilters.string(user,"username"),name=NiagramXfFilters.string(user,"displayName");if(username.length()<=128)safe.addProperty("username",username);if(name.length()<=256)safe.addProperty("displayName",name);result.users.add(safe);}
            if(result.shadowCount()>1000||result.exclusions.size()>2000||result.excludedDialogs.size()>1000)throw new IllegalArgumentException("Filter backup contains too many peer entries");return result;
        }catch(IllegalArgumentException invalid){throw invalid;}catch(RuntimeException malformed){throw new IllegalArgumentException("Invalid filter backup");}
    }
    private static JsonArray merge(JsonArray old,JsonArray incoming,java.util.function.Function<JsonElement,String> key){LinkedHashMap<String,JsonElement> map=new LinkedHashMap<>();for(JsonElement e:old)map.put(key.apply(e),e);for(JsonElement e:incoming)map.put(key.apply(e),e);JsonArray result=new JsonArray();for(JsonElement e:map.values())result.add(e.deepCopy());return result;}
    public static void apply(NiagramXfMoments.Owner owner,Import incoming,boolean replace){
        if(!owner.live())return;android.content.SharedPreferences p=owner.preferences();LinkedHashMap<String,NiagramXfFilterRules.Rule> rules=new LinkedHashMap<>();if(!replace)for(NiagramXfFilterRules.Rule r:NiagramXfFilters.readRules(p))rules.put(r.dialog+":"+r.id,r);for(NiagramXfFilterRules.Rule r:incoming.rules){if(r.dialog!=null&&(DialogObject.isEncryptedDialog(r.dialog)||DialogObject.isFolderDialogId(r.dialog)))throw new IllegalArgumentException("Secret/folder filter scopes are unsupported");rules.put(r.dialog+":"+r.id,r);}if(rules.size()>NiagramXfFilterRules.MAX_RULES)throw new IllegalArgumentException("Merged filters exceed the limit");
        JsonArray shared=new JsonArray(),chats=new JsonArray();HashMap<Long,JsonArray> grouped=new LinkedHashMap<>();for(NiagramXfFilterRules.Rule r:rules.values())if(r.dialog==null)shared.add(NiagramXfFilters.json(r));else grouped.computeIfAbsent(r.dialog,k->new JsonArray()).add(NiagramXfFilters.json(r));for(Map.Entry<Long,JsonArray> entry:grouped.entrySet()){JsonObject j=new JsonObject();j.addProperty("dialogId",entry.getKey());j.add("filters",entry.getValue());chats.add(j);}
        JsonArray exclusions=merge(replace?new JsonArray():NiagramXfFilters.array(p.getString("RegexFilterGlobalExclusions","[]")),incoming.exclusions,e->NiagramXfFilters.number(e.getAsJsonObject(),"dialogId",0)+":"+NiagramXfFilters.string(e.getAsJsonObject(),"filterId"));
        JsonArray excluded=merge(replace?new JsonArray():NiagramXfFilters.array(p.getString("RegexFiltersExcludedDialogs","[]")),incoming.excludedDialogs,JsonElement::getAsString);
        JsonArray channels=merge(replace?new JsonArray():NiagramXfFilters.array(p.getString("BlockedChannelsData","[]")),incoming.channels,JsonElement::getAsString);
        JsonArray users=merge(replace?new JsonArray():NiagramXfFilters.array(p.getString("CustomFilteredUsersData","[]")),incoming.users,e->Long.toString(NiagramXfFilters.number(e.getAsJsonObject(),"id",0)));for(int i=users.size()-1;i>=0;i--)if(NiagramXfFilters.number(users.get(i).getAsJsonObject(),"id",0)==owner.uid)users.remove(i);
        if(users.size()+channels.size()>1000||exclusions.size()>2000||excluded.size()>1000)throw new IllegalArgumentException("Merged peer entries exceed the limit");
        synchronized(NiagramRestrictedAccess.class){if(!owner.live())return;p.edit().putString("RegexFiltersData",shared.toString()).putString("RegexChatFiltersData",chats.toString()).putString("RegexFilterGlobalExclusions",exclusions.toString()).putString("RegexFiltersExcludedDialogs",excluded.toString()).putString("BlockedChannelsData",channels.toString()).putString("CustomFilteredUsersData",users.toString()).apply();}NiagramXfFilters.invalidate();
    }
}

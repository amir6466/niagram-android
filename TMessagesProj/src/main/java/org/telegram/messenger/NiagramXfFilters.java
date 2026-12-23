package org.telegram.messenger;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;
import com.google.gson.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import java.util.*;

/** Local-only current-owner message filtering. Original Telegram arrays/entities/storage are untouched. */
public final class NiagramXfFilters {
    public static final int NATIVE=0,HIDDEN=9998,MASKED=9999;
    private static final String EXCLUSIONS="RegexFilterGlobalExclusions",DIALOG_EXCLUSIONS="RegexFiltersExcludedDialogs";
    private static final LinkedHashMap<String,Boolean> reveals=new LinkedHashMap<String,Boolean>(32,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Boolean> e){return size()>512;}};
    private static final LinkedHashMap<String,Decision> cache=new LinkedHashMap<String,Decision>(64,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Decision> e){return size()>256;}};
    private static final HashMap<Integer,Snapshot> snapshots=new HashMap<>();
    private static final WeakHashMap<MessageObject,Long> presentation=new WeakHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger REVISION=new java.util.concurrent.atomic.AtomicInteger(1);
    private static final java.util.concurrent.ConcurrentHashMap<String,SharedPreferences.OnSharedPreferenceChangeListener> LISTENERS=new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean hasPresentation;
    private NiagramXfFilters(){}
    private static int revision(SharedPreferences prefs,String scope){
        if(!LISTENERS.containsKey(scope)){
            SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->invalidate();
            if(LISTENERS.putIfAbsent(scope,listener)==null){
                prefs.registerOnSharedPreferenceChangeListener(listener);
            }
        }
        return REVISION.get();
    }
    public static final class Snapshot {
        public final long owner;public final int revision;public final boolean enabled,privateChats,ignoreBlocked,mask,matchedOnly;
        public final List<NiagramXfFilterRules.Rule> rules;public final Map<Long,Set<String>> exclusions;public final Set<Long> excludedDialogs,shadow;
        private Snapshot(int account,long ownerId,int rev){SharedPreferences p=NiagramXfMoments.prefs(account);owner=ownerId;revision=rev;enabled=p.getBoolean("RegexFilters",false);privateChats=p.getBoolean("RegexFiltersEnableInChats",false);ignoreBlocked=p.getBoolean("IgnoreBlocked",false);mask=p.getBoolean("RegexFiltersMaskMessages",false);matchedOnly=p.getBoolean("RegexFiltersHideOnlyMatched",false);rules=readRules(p);exclusions=new HashMap<>();
            for(JsonElement e:array(p.getString(EXCLUSIONS,"[]"))){JsonObject x=e.getAsJsonObject();long dialog=number(x,"dialogId",0);String id=string(x,"filterId");if(dialog!=0&&!id.isEmpty())exclusions.computeIfAbsent(dialog,k->new HashSet<>()).add(id);}
            excludedDialogs=ids(array(p.getString(DIALOG_EXCLUSIONS,"[]")));shadow=ids(array(p.getString("BlockedChannelsData","[]")));for(JsonElement e:array(p.getString("CustomFilteredUsersData","[]")))if(e.isJsonObject()){long id=number(e.getAsJsonObject(),"id",0);if(id>0)shadow.add(id);}
        }
    }
    public static final class Decision {public final int mode;public final List<int[]> ranges;private Decision(int mode,List<int[]> ranges){this.mode=mode;this.ranges=ranges;}}
    public static synchronized void invalidate(){REVISION.incrementAndGet();snapshots.clear();cache.clear();reveals.clear();}
    public static long fingerprint(int account){try{long uid=UserConfig.getInstance(account).getClientUserId();if(uid<=0)return 0;int rev=revision(NiagramXfMoments.prefs(account),account+":"+uid);return (uid<<32)^((long)rev&0xFFFFFFFFL)^(NiagramXfMoments.adsDisabled()?0x746391AL:0)^((long)NiagramXfConfig.globalRevision()<<16);}catch(RuntimeException inactive){return 0;}}
    public static synchronized Snapshot snapshot(int account){long uid=UserConfig.getInstance(account).getClientUserId();SharedPreferences prefs=NiagramXfMoments.prefs(account);int revision=revision(prefs,account+":"+uid);Snapshot s=snapshots.get(account);if(s==null||s.owner!=uid||s.revision!=revision){s=new Snapshot(account,uid,revision);snapshots.put(account,s);cache.clear();reveals.clear();}return s;}
    public static boolean blocked(int account,long peer,Snapshot s){return peer!=0&&(s.shadow.contains(peer)||MessagesController.getInstance(account).blockePeers.indexOfKey(peer)>=0);}
    private static boolean ignored(MessageObject message,Snapshot s){if(!s.ignoreBlocked)return false;int a=message.currentAccount;if(blocked(a,message.getFromChatId(),s)||blocked(a,message.messageOwner.via_bot_id,s))return true;TLRPC.MessageFwdHeader f=message.messageOwner.fwd_from;if(f!=null&&(f.from_id!=null&&blocked(a,DialogObject.getPeerDialogId(f.from_id),s)||f.saved_from_peer!=null&&blocked(a,DialogObject.getPeerDialogId(f.saved_from_peer),s)))return true;return message.replyMessageObject!=null&&blocked(a,message.replyMessageObject.getFromChatId(),s);}
    private static String key(MessageObject message,Snapshot s){return message.currentAccount+":"+s.owner+":"+UserConfig.getInstance(message.currentAccount).loginTime+":"+message.getDialogId()+":"+message.getId()+":"+message.messageOwner.edit_date+":"+s.revision+":"+message.messageOwner.message;}
    public static Decision decide(MessageObject message){
        if(message!=null&&message.isSponsored()&&NiagramXfMoments.adsDisabled())return new Decision(HIDDEN,Collections.emptyList());
        if(NiagramXfLocalHidden.contains(message))return new Decision(HIDDEN,Collections.emptyList());
        if(!NiagramXfMoments.ordinary(message)||message.isOutOwner()||message.isOut())return new Decision(NATIVE,Collections.emptyList());
        Snapshot s;try{s=snapshot(message.currentAccount);}catch(RuntimeException invalid){return new Decision(NATIVE,Collections.emptyList());}if(!s.enabled||s.excludedDialogs.contains(message.getDialogId()))return new Decision(NATIVE,Collections.emptyList());
        boolean blocked=ignored(message,s);String key=key(message,s)+":"+blocked;
        synchronized(NiagramXfFilters.class){if(reveals.containsKey(key))return new Decision(NATIVE,Collections.emptyList());Decision cached=cache.get(key);if(cached!=null)return cached;}
        String text=message.messageOwner.message;NiagramXfFilterRules.Result matched=NiagramXfFilterRules.evaluate(text,message.getDialogId(),s.rules,s.privateChats,s.mask,s.matchedOnly,s.exclusions.get(message.getDialogId()));
        int mode=blocked?(s.mask?MASKED:HIDDEN):!matched.matched?NATIVE:!s.mask?HIDDEN:s.matchedOnly?NATIVE:MASKED;
        Decision result=new Decision(mode,s.mask&&s.matchedOnly&&!blocked?matched.ranges:Collections.emptyList());synchronized(NiagramXfFilters.class){cache.put(key,result);}return result;
    }
    private static int displayMode(MessageObject message){Decision d=decide(message);if(!d.ranges.isEmpty()){CharSequence displayed=message.caption!=null?message.caption:message.messageText;if(message.translated||message.summarized||displayed!=null&&!TextUtils.equals(displayed,message.messageOwner.message))return MASKED;}return d.mode;}
    public static int mode(MessageObject message,MessageObject.GroupedMessages group){int result=displayMode(message);if(group!=null){for(MessageObject part:group.messages)if(NiagramXfLocalHidden.contains(part))return HIDDEN;for(MessageObject part:group.messages)if(!NiagramXfMoments.ordinary(part)||part.isOutOwner()||part.isOut())return NATIVE;for(MessageObject part:group.messages){int candidate=displayMode(part);if(candidate==HIDDEN)return HIDDEN;if(candidate==MASKED)result=MASKED;}}return result;}
    /** Rebuild transient spans after settings changes, using the native translation regeneration pattern. */
    public static void refreshPresentation(MessageObject message){if(!NiagramXfMoments.ordinary(message)||message.isOut()||message.isOutOwner())return;Snapshot s=snapshot(message.currentAccount);if(!s.enabled&&!hasPresentation)return;long revision=fingerprint(message.currentAccount);synchronized(NiagramXfFilters.class){Long previous=presentation.get(message);if(previous==null&&!s.enabled||previous!=null&&previous==revision)return;presentation.put(message,revision);hasPresentation=true;}boolean translated=message.translated||message.summarized;message.translated=false;message.summarized=false;message.updateMessageText();if(message.type==MessageObject.TYPE_TEXT||message.type==MessageObject.TYPE_EMOJIS)message.applyNewText(message.messageText==null?"":message.messageText.toString());message.caption=null;if(translated)message.updateTranslation(false);message.generateCaption();message.resetLayout();message.forceUpdate=true;}
    public static synchronized void reveal(MessageObject message,MessageObject.GroupedMessages group){ArrayList<MessageObject> targets=new ArrayList<>();if(group!=null)targets.addAll(group.messages);else targets.add(message);for(MessageObject m:targets){if(m==null)continue;Snapshot s=snapshot(m.currentAccount);reveals.put(key(m,s)+":"+ignored(m,s),true);}}
    public static boolean suppressNotification(MessageObject message){Decision d=decide(message);return d.mode==HIDDEN;}
    public static boolean maskNotification(MessageObject message){Decision d=decide(message);return d.mode==MASKED||!d.ranges.isEmpty();}
    public static boolean suppressAutoDownload(MessageObject message){Decision d=decide(message);return d.mode!=NATIVE||!d.ranges.isEmpty();}
    public static boolean suppressAutoDownload(int account,TLRPC.Message message){try{if(!NiagramXfMoments.prefs(account).getBoolean("RegexFilters",false))return false;return suppressAutoDownload(new MessageObject(account,message,false,false));}catch(RuntimeException invalid){return false;}}
    public static ArrayList<TLRPC.MessageEntity> entities(MessageObject message,ArrayList<TLRPC.MessageEntity> original,CharSequence displayed){
        Decision d=decide(message);if(d.ranges.isEmpty()||displayed==null||message.messageOwner.message==null||!TextUtils.equals(displayed,message.messageOwner.message))return original;
        ArrayList<TLRPC.MessageEntity> result=original==null?new ArrayList<>():new ArrayList<>(original);for(int[] range:d.ranges){if(range[1]>displayed.length())continue;TLRPC.TL_messageEntitySpoiler entity=new TLRPC.TL_messageEntitySpoiler();entity.offset=range[0];entity.length=range[1]-range[0];result.add(entity);}return result;
    }
    public static String notificationMask(){return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"پیام فیلترشده":"Filtered message";}
    public static void bindPlaceholder(TextView view,MessageObject message,MessageObject.GroupedMessages group,Runnable changed){view.setText(notificationMask()+" · "+("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"لمس برای نمایش":"Tap to reveal"));view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));view.setTextSize(14);view.setGravity(android.view.Gravity.CENTER);view.setPadding(AndroidUtilities.dp(8),AndroidUtilities.dp(8),AndroidUtilities.dp(8),AndroidUtilities.dp(8));view.setMinHeight(AndroidUtilities.dp(48));NiagramXfMoments.Owner owner=new NiagramXfMoments.Owner(message.currentAccount);long fingerprint=fingerprint(message.currentAccount);view.setOnClickListener(v->{if(owner.live()&&fingerprint==fingerprint(message.currentAccount)){reveal(message,group);changed.run();}});}
    public static List<NiagramXfFilterRules.Rule> readRules(SharedPreferences p){ArrayList<NiagramXfFilterRules.Rule> rules=new ArrayList<>();parseRules(array(p.getString("RegexFiltersData","[]")),null,rules);for(JsonElement e:array(p.getString("RegexChatFiltersData","[]"))){JsonObject x=e.getAsJsonObject();long dialog=number(x,"dialogId",0);if(dialog!=0)parseRules(x.has("filters")?x.getAsJsonArray("filters"):new JsonArray(),dialog,rules);}return Collections.unmodifiableList(rules);}
    private static void parseRules(JsonArray entries,Long dialog,List<NiagramXfFilterRules.Rule> result){for(JsonElement e:entries){if(result.size()>=NiagramXfFilterRules.MAX_RULES)throw new IllegalArgumentException("Too many filters");JsonObject x=e.getAsJsonObject();String regex=string(x,"regex");if(regex.isEmpty())regex=string(x,"text");result.add(new NiagramXfFilterRules.Rule(string(x,"id"),regex,dialog,bool(x,"enabled",true),bool(x,"caseInsensitive",false),bool(x,"reversed",false)));}}
    public static JsonObject json(NiagramXfFilterRules.Rule rule){JsonObject j=new JsonObject();j.addProperty("id",rule.id);j.addProperty("regex",rule.regex);j.addProperty("enabled",rule.enabled);j.addProperty("caseInsensitive",rule.caseInsensitive);j.addProperty("reversed",rule.reversed);return j;}
    public static void saveRules(NiagramXfMoments.Owner owner,List<NiagramXfFilterRules.Rule> rules){if(!owner.live()||rules.size()>NiagramXfFilterRules.MAX_RULES)return;JsonArray shared=new JsonArray(),chats=new JsonArray();LinkedHashMap<Long,JsonArray> grouped=new LinkedHashMap<>();for(NiagramXfFilterRules.Rule rule:rules)if(rule.dialog==null)shared.add(json(rule));else grouped.computeIfAbsent(rule.dialog,k->new JsonArray()).add(json(rule));for(Map.Entry<Long,JsonArray> entry:grouped.entrySet()){JsonObject j=new JsonObject();j.addProperty("dialogId",entry.getKey());j.add("filters",entry.getValue());chats.add(j);}if(shared.toString().length()+chats.toString().length()>1048576)throw new IllegalArgumentException("Filter data is too large");owner.preferences().edit().putString("RegexFiltersData",shared.toString()).putString("RegexChatFiltersData",chats.toString()).apply();invalidate();}
    public static JsonArray array(String text){if(text==null||text.length()>1048576)throw new IllegalArgumentException("Filter data is too large");try{return JsonParser.parseString(text).getAsJsonArray();}catch(RuntimeException invalid){return new JsonArray();}}
    private static Set<Long> ids(JsonArray array){HashSet<Long> ids=new HashSet<>();for(JsonElement e:array)try{long value=e.getAsLong();if(value!=0)ids.add(value);}catch(RuntimeException ignored){}return ids;}
    public static String string(JsonObject j,String key){JsonElement e=j.get(key);return e!=null&&e.isJsonPrimitive()?e.getAsString():"";}
    public static long number(JsonObject j,String key,long fallback){try{return j.get(key).getAsLong();}catch(RuntimeException e){return fallback;}}
    public static boolean bool(JsonObject j,String key,boolean fallback){try{return j.get(key).getAsBoolean();}catch(RuntimeException e){return fallback;}}
}

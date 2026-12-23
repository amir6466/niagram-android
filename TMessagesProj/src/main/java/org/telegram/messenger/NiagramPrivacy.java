package org.telegram.messenger;

import android.content.SharedPreferences;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Account-scoped Ghost Mode policy shared by settings and the native send paths. */
public final class NiagramPrivacy {
    public static final int READ=1,STORIES=2,ONLINE=4,TYPING=8,AUTO_OFFLINE=16,ALL=31;
    public static final int INHERIT=0,FORCE_BLOCK=1,FORCE_ALLOW=2;
    private static final String INDEPENDENT_ONLINE="niagram_ghost_independent_online",STORY_READ="niagram_ghost_suppress_story_read",OFFLINE_OWNER="niagram_ghost_auto_offline_owner",SCHEDULE_OWNER="niagram_ghost_schedule_owner",LOCKS="niagram_ghost_locked_controls",STORY_ALERT="niagram_ghost_story_alert",READ_ON_INTERACT="niagram_ghost_read_on_interact",SILENT="niagram_ghost_silent";
    private static final String GLOBAL="niagram_ghost_use_global",SHARED="niagram_ghost_shared_",INITIALIZED="niagram_ghost_shared_initialized",GLOBAL_EPOCH="niagram_ghost_global_read_epoch",EXCEPTIONS="niagram_ghost_exceptions_",BASE_EPOCH="niagram_ghost_base_read_epoch_",RESET_EPOCH="niagram_ghost_reset_read_epoch_",INTERACTION_EPOCH="niagram_ghost_interaction_epoch_",SCHEDULE_EPOCH="niagram_ghost_schedule_epoch_";
    private static final int MAX_RULES=10000,MAX_RULE_CHARS=2*1024*1024;
    private static final ConcurrentHashMap<Integer,ExceptionState> exceptionCache=new ConcurrentHashMap<>();
    private NiagramPrivacy(){}
    public static String storyFeedConfirmationKey(long owner){return "NIAGRAM_CONFIRM_STORY_FEED_"+owner;}
    public static boolean globalOverride(){return NiagramConfig.global().getBoolean(GLOBAL,false);}
    private static SharedPreferences profile(int account,boolean shared){return shared?NiagramConfig.global():NiagramConfig.account(account);}
    private static String key(boolean shared,String name){return shared?SHARED+name:name;}
    private static boolean bool(int account,String name,boolean fallback){boolean shared=globalOverride();return profile(account,shared).getBoolean(key(shared,name),fallback);}
    private static long uid(int account){UserConfig u=UserConfig.getInstance(account);return u.isClientActivated()?u.getClientUserId():0;}
    private static long next(long old){return old==Long.MAX_VALUE?Long.MIN_VALUE:old+1;}
    public static boolean hiddenReading(int account){return bool(account,"PlmSQ",false);}
    public static boolean hideTyping(int account){return bool(account,"oqQlR",false);}
    public static boolean hiddenReading(int account,long dialog){if(DialogObject.isEncryptedDialog(dialog))return false;int type=readException(account,dialog);return type==FORCE_BLOCK||type==INHERIT&&hiddenReading(account);}
    public static boolean hideTyping(int account,long dialog){int type=typingException(account,dialog);return type==FORCE_BLOCK||type==INHERIT&&hideTyping(account);}
    public static boolean offline(int account){boolean shared=globalOverride();SharedPreferences p=profile(account,shared);return p.getBoolean(key(shared,"C2Rsu"),false)&&(p.getBoolean(key(shared,INDEPENDENT_ONLINE),false)||p.getBoolean(key(shared,"PlmSQ"),false));}
    public static boolean suppressStoryRead(int account){return bool(account,STORY_READ,false);}
    private static boolean ownedChoice(int account,String name){boolean shared=globalOverride();long owner=uid(account);return owner>0&&profile(account,shared).getLong(key(shared,name),0)==(shared?-1:owner);}
    public static boolean autoOffline(int account){return ownedChoice(account,OFFLINE_OWNER);}
    public static boolean schedule(int account){return ownedChoice(account,SCHEDULE_OWNER);}
    public static boolean readOnInteract(int account){return bool(account,READ_ON_INTERACT,true);}
    public static boolean storyAlert(int account){return bool(account,STORY_ALERT,true);}
    public static int active(int account){return(hiddenReading(account)?READ:0)|(suppressStoryRead(account)?STORIES:0)|(offline(account)?ONLINE:0)|(hideTyping(account)?TYPING:0)|(autoOffline(account)?AUTO_OFFLINE:0);}
    public static boolean isActive(int account){return active(account)!=0;}
    public static int active(int account,long dialog){int flags=active(account);flags=hiddenReading(account,dialog)?flags|READ:flags&~READ;return hideTyping(account,dialog)?flags|TYPING:flags&~TYPING;}
    public static int locked(int account){boolean shared=globalOverride();return profile(account,shared).getInt(key(shared,LOCKS),0)&ALL;}
    public static boolean shouldSchedule(int account){return schedule(account)&&offline(account)&&hideTyping(account);}
    public static boolean shouldSchedule(int account,long dialog){return schedule(account)&&offline(account)&&hideTyping(account,dialog);}
    public static String scheduleStamp(int account,long dialog){long owner=uid(account);SharedPreferences p=NiagramConfig.account(account),g=NiagramConfig.global();return (globalOverride()?"1":"0")+":"+g.getLong(GLOBAL_EPOCH,0)+":"+p.getLong(SCHEDULE_EPOCH+owner,0)+":"+g.getLong(SHARED+"schedule_epoch",0)+":"+p.getLong(RESET_EPOCH+owner,0)+":"+typingException(account,dialog);}
    private static void advanceScheduleEpoch(int account,boolean shared,SharedPreferences.Editor editor){SharedPreferences p=profile(account,shared);String name=shared?SHARED+"schedule_epoch":SCHEDULE_EPOCH+uid(account);editor.putLong(name,next(p.getLong(name,0)));}
    public static int silent(int account){boolean shared=globalOverride();return profile(account,shared).getInt(key(shared,SILENT),0);}
    /** Donor enum1 means when-active, enum2 always. Existing Niagram enum1 always, enum2 when-active is retained. */
    public static int silentFromDonor(int donor){return donor==1?2:donor==2?1:0;}
    public static int silentChoiceIndex(int stored){return stored==1?2:stored==2?1:0;}
    public static final int MANUAL_SOUND_AUTO=0,MANUAL_SOUND_SILENT=1,MANUAL_SOUND_LOUD=2;
    public static boolean shouldSendSilently(int account){return NiagramRustBridge.shouldSendSilently(silent(account),active(account));}
    public static boolean resolveSendNotify(int account,int manualChoice,boolean isSelfChat,boolean isChannelSilentPref){return NiagramRustBridge.resolveSendNotify(silent(account),active(account),manualChoice,isSelfChat,isChannelSilentPref);}
    public static boolean resolveSendNotify(int account,long dialogId,boolean isChannel,int manualChoice){
        boolean self=dialogId==UserConfig.getInstance(account).getClientUserId();
        boolean chanSilent=isChannel&&MessagesController.getNotificationsSettings(account).getBoolean("silent_"+dialogId,false);
        return resolveSendNotify(account,manualChoice,self,chanSilent);
    }
    public static boolean resolveSendNotify(int account,long dialogId,TLRPC.Chat chat,int manualChoice){
        boolean isChannel=chat!=null&&ChatObject.isChannel(chat)&&!chat.megagroup;
        return resolveSendNotify(account,dialogId,isChannel,manualChoice);
    }
    public static void syncNonChannelSilentPref(int account,long dialogId,TLRPC.Chat chat,boolean resolvedNotify){
        if(dialogId==0)return;
        boolean isBroadcastChannel=chat!=null&&ChatObject.isChannel(chat)&&!chat.megagroup;
        if(!isBroadcastChannel){
            MessagesController.getNotificationsSettings(account).edit().putBoolean("silent_"+dialogId,!resolvedNotify).apply();
        }
    }
    public static boolean indicator(int account){return(isActive(account)||hasBlockingExceptions(account)||!exceptionsValid(account))&&NiagramConfig.account(account).getBoolean("bV4yo",true);}
    public static synchronized void setHiddenReading(int account,boolean value,boolean toggleFromHeader){if(toggleFromHeader)toggleAll(account);else setAllUnlocked(account,false);}
    public static boolean shouldEnableFromHeader(int account){int changeable=ALL&~locked(account);return(active(account)&changeable)!=changeable;}
    public static synchronized void toggleAll(int account){setAllUnlocked(account,shouldEnableFromHeader(account));}
    private static void setAllUnlocked(int account,boolean enabled){int fixed=locked(account);boolean shared=globalOverride();writeMask(account,(active(account)&fixed)|(enabled?ALL&~fixed:0),profile(account,shared).edit(),shared);}
    public static synchronized void toggleControl(int account,int control){if((control&ALL)==0||Integer.bitCount(control)!=1)return;boolean shared=globalOverride();writeMask(account,active(account)^control,profile(account,shared).edit(),shared);}
    public static synchronized void toggleLock(int account,int control){if((control&ALL)==0||Integer.bitCount(control)!=1)return;boolean shared=globalOverride();profile(account,shared).edit().putInt(key(shared,LOCKS),locked(account)^control).apply();}
    public static synchronized void setSchedule(int account,boolean value){boolean shared=globalOverride();long owner=uid(account);if(value&&owner<=0)return;SharedPreferences.Editor editor=profile(account,shared).edit();if(schedule(account)!=value)advanceScheduleEpoch(account,shared,editor);editor.putLong(key(shared,SCHEDULE_OWNER),value?(shared?-1:owner):0).apply();}
    public static synchronized void setReadOnInteract(int account,boolean value){
        boolean shared=globalOverride();SharedPreferences p=profile(account,shared);SharedPreferences.Editor editor=p.edit();
        if(readOnInteract(account)!=value){String epoch=shared?SHARED+"interaction_epoch":INTERACTION_EPOCH+uid(account);editor.putLong(epoch,next(p.getLong(epoch,0)));}
        editor.putBoolean(key(shared,READ_ON_INTERACT),value).apply();
    }
    public static synchronized void setStoryAlert(int account,boolean value){boolean shared=globalOverride();profile(account,shared).edit().putBoolean(key(shared,STORY_ALERT),value).apply();}
    public static synchronized void setSilent(int account,int value){if(value<0||value>2)return;boolean shared=globalOverride();profile(account,shared).edit().putInt(key(shared,SILENT),value).apply();}
    public static synchronized void reset(int account){boolean shared=globalOverride();clearExceptions(account);writeMask(account,0,profile(account,shared).edit().remove(key(shared,LOCKS)).remove(key(shared,SCHEDULE_OWNER)).remove(key(shared,READ_ON_INTERACT)).remove(key(shared,STORY_ALERT)).remove(key(shared,SILENT)),shared);}
    private static void writeMask(int account,int mask,SharedPreferences.Editor editor,boolean shared){
        boolean wasOffline=offline(account),readChanged=hiddenReading(account)!=((mask&READ)!=0);long owner=uid(account);
        if(readChanged){SharedPreferences p=profile(account,shared);String epoch=shared?GLOBAL_EPOCH:BASE_EPOCH+owner;editor.putLong(epoch,next(p.getLong(epoch,0)));}
        if(wasOffline!=((mask&ONLINE)!=0)||hideTyping(account)!=((mask&TYPING)!=0))advanceScheduleEpoch(account,shared,editor);
        editor.putBoolean(key(shared,"PlmSQ"),(mask&READ)!=0).putBoolean(key(shared,STORY_READ),(mask&STORIES)!=0).putBoolean(key(shared,"C2Rsu"),(mask&ONLINE)!=0).putBoolean(key(shared,INDEPENDENT_ONLINE),true).putBoolean(key(shared,"oqQlR"),(mask&TYPING)!=0).putLong(key(shared,OFFLINE_OWNER),(mask&AUTO_OFFLINE)!=0?(shared?-1:owner):0).apply();
        if(shared){for(int a=0;a<UserConfig.MAX_ACCOUNT_COUNT;a++)if(uid(a)>0){if(wasOffline!=offline(a))refreshStatus(a);else notifyChanged(a);}}
        else if(wasOffline!=offline(account))refreshStatus(account);else notifyChanged(account);
    }
    private static void notifyChanged(int account){NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);}
    public static void refreshStatus(int account){UserConfig user=UserConfig.getInstance(account);if(user.isClientActivated()&&!NiagramConfig.accountOff(account)){TL_account.updateStatus request=new TL_account.updateStatus();request.offline=offline(account);org.telegram.tgnet.ConnectionsManager.getInstance(account).sendRequest(request,(response,error)->{});}notifyChanged(account);}
    public static synchronized boolean setGlobalOverride(int account,boolean enabled){
        if(uid(account)<=0||UserConfig.selectedAccount!=account||NiagramConfig.accountOff(account)||!NiagramRestrictedAccess.fullUi()||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter)return false;
        if(globalOverride()==enabled)return true;boolean[] before=new boolean[UserConfig.MAX_ACCOUNT_COUNT];for(int a=0;a<before.length;a++)if(uid(a)>0)before[a]=offline(a);
        SharedPreferences global=NiagramConfig.global();SharedPreferences.Editor edit=global.edit();
        if(enabled&&!global.getBoolean(INITIALIZED,false)){
            int flags=active(account);edit.putBoolean(SHARED+"PlmSQ",(flags&READ)!=0).putBoolean(SHARED+STORY_READ,(flags&STORIES)!=0).putBoolean(SHARED+"C2Rsu",(flags&ONLINE)!=0).putBoolean(SHARED+INDEPENDENT_ONLINE,true).putBoolean(SHARED+"oqQlR",(flags&TYPING)!=0).putLong(SHARED+OFFLINE_OWNER,(flags&AUTO_OFFLINE)!=0?-1:0).putLong(SHARED+SCHEDULE_OWNER,schedule(account)?-1:0).putInt(SHARED+LOCKS,locked(account)).putBoolean(SHARED+READ_ON_INTERACT,readOnInteract(account)).putBoolean(SHARED+STORY_ALERT,storyAlert(account)).putInt(SHARED+SILENT,silent(account)).putBoolean(INITIALIZED,true);
        }
        edit.putBoolean(GLOBAL,enabled).putLong(GLOBAL_EPOCH,next(global.getLong(GLOBAL_EPOCH,0))).apply();
        for(int a=0;a<before.length;a++)if(uid(a)>0){if(before[a]!=offline(a))refreshStatus(a);else notifyChanged(a);}return true;
    }
    private static final class Rule {final int read,typing;final long revision;Rule(int read,int typing,long revision){this.read=read;this.typing=typing;this.revision=revision;}}
    private static final Rule DEFAULT_RULE=new Rule(0,0,0);
    private static final class ExceptionState {
        final long owner;final String raw;final Map<Long,Rule> rules;final boolean valid;final int count,blocking;
        ExceptionState(long owner,String raw,Map<Long,Rule> rules,boolean valid){this.owner=owner;this.raw=raw;this.rules=Collections.unmodifiableMap(rules);this.valid=valid;int count=0,blocking=0;for(Rule r:rules.values()){if(r.read!=0||r.typing!=0)count++;if(r.read==1||r.typing==1)blocking++;}this.count=count;this.blocking=blocking;}
        Rule get(long dialog){Rule rule=rules.get(dialog);return rule==null?DEFAULT_RULE:rule;}
    }
    private static ExceptionState exceptions(int account){
        long owner=uid(account);if(owner<=0)return new ExceptionState(0,"",Collections.emptyMap(),true);String raw=NiagramConfig.account(account).getString(EXCEPTIONS+owner,"");ExceptionState cached=exceptionCache.get(account);if(cached!=null&&cached.owner==owner&&cached.raw.equals(raw))return cached;
        TreeMap<Long,Rule> rules=new TreeMap<>();boolean valid=true;
        try{if(raw.length()>MAX_RULE_CHARS)throw new IllegalArgumentException();if(!raw.isEmpty()){String[] rows=raw.split("\\n",-1);if(rows.length>MAX_RULES+2||!rows[0].equals("v1"))throw new IllegalArgumentException();for(int i=1;i<rows.length;i++){if(rows[i].isEmpty())continue;String[] fields=rows[i].split("\\t",-1);if(fields.length!=4)throw new IllegalArgumentException();long dialog=Long.parseLong(fields[0]),revision=Long.parseLong(fields[3]);int read=Integer.parseInt(fields[1]),typing=Integer.parseInt(fields[2]);if(dialog==0||DialogObject.isEncryptedDialog(dialog)||read<0||read>2||typing<0||typing>2||rules.put(dialog,new Rule(read,typing,revision))!=null)throw new IllegalArgumentException();}}}catch(RuntimeException malformed){rules.clear();valid=false;}
        ExceptionState state=new ExceptionState(owner,raw,rules,valid);exceptionCache.put(account,state);return state;
    }
    private static String encode(Map<Long,Rule> rules){StringBuilder text=new StringBuilder("v1\n");for(Map.Entry<Long,Rule> entry:new TreeMap<>(rules).entrySet()){Rule r=entry.getValue();text.append(entry.getKey()).append('\t').append(r.read).append('\t').append(r.typing).append('\t').append(r.revision).append('\n');}if(text.length()>MAX_RULE_CHARS)throw new IllegalArgumentException("Too many Ghost exceptions");return text.toString();}
    public static boolean exceptionsValid(int account){return exceptions(account).valid;}
    public static int exceptionCount(int account){return exceptions(account).count;}
    public static boolean hasBlockingExceptions(int account){return exceptions(account).blocking>0;}
    public static ArrayList<Long> exceptionDialogs(int account){ArrayList<Long> result=new ArrayList<>();for(Map.Entry<Long,Rule> entry:exceptions(account).rules.entrySet())if(entry.getValue().read!=0||entry.getValue().typing!=0)result.add(entry.getKey());Collections.sort(result);return result;}
    public static int readException(int account,long dialog){return dialog==0||DialogObject.isEncryptedDialog(dialog)?0:exceptions(account).get(dialog).read;}
    public static int typingException(int account,long dialog){return dialog==0||DialogObject.isEncryptedDialog(dialog)?0:exceptions(account).get(dialog).typing;}
    public static synchronized boolean setException(int account,long dialog,boolean read,int value){
        if(dialog==0||DialogObject.isEncryptedDialog(dialog)||value<0||value>2||uid(account)<=0)return false;ExceptionState state=exceptions(account);if(!state.valid)return false;Rule old=state.get(dialog);if((read?old.read:old.typing)==value)return true;
        TreeMap<Long,Rule> changed=new TreeMap<>(state.rules);Rule rule=new Rule(read?value:old.read,read?old.typing:value,read?next(old.revision):old.revision);if(rule.read==0&&rule.typing==0&&rule.revision==0)changed.remove(dialog);else changed.put(dialog,rule);if(changed.size()>MAX_RULES)return false;
        String encoded;try{encoded=encode(changed);}catch(IllegalArgumentException full){return false;}if(uid(account)!=state.owner)return false;SharedPreferences.Editor editor=NiagramConfig.account(account).edit().putString(EXCEPTIONS+state.owner,encoded);if(!read)advanceScheduleEpoch(account,false,editor);editor.apply();exceptionCache.remove(account);notifyChanged(account);return true;
    }
    public static synchronized void clearExceptions(int account){long owner=uid(account);if(owner<=0)return;SharedPreferences p=NiagramConfig.account(account);p.edit().remove(EXCEPTIONS+owner).putLong(RESET_EPOCH+owner,next(p.getLong(RESET_EPOCH+owner,0))).apply();exceptionCache.remove(account);notifyChanged(account);}
    /** Captured policy for automatic ordinary reads and successful ordinary interactions; native secret/timed lifecycles stay outside it. */
    public static final class ReceiptPolicy {
        private final int account,login,type;private final long owner,dialog,ruleRevision,resetEpoch,baseEpoch,globalEpoch,interactionEpoch;private final boolean shared,interaction;
        private ReceiptPolicy(int account,long dialog,boolean interaction){this.interaction=interaction;this.account=account;this.dialog=dialog;owner=uid(account);login=UserConfig.getInstance(account).loginTime;Rule rule=exceptions(account).get(dialog);type=rule.read;ruleRevision=rule.revision;SharedPreferences p=NiagramConfig.account(account);resetEpoch=p.getLong(RESET_EPOCH+owner,0);baseEpoch=p.getLong(BASE_EPOCH+owner,0);globalEpoch=NiagramConfig.global().getLong(GLOBAL_EPOCH,0);shared=globalOverride();interactionEpoch=profile(account,shared).getLong(shared?SHARED+"interaction_epoch":INTERACTION_EPOCH+owner,0);}
        public boolean current(){if(owner<=0||uid(account)!=owner||UserConfig.getInstance(account).loginTime!=login||DialogObject.isEncryptedDialog(dialog)||NiagramConfig.accountOff(account))return false;Rule rule=exceptions(account).get(dialog);if(rule.read!=type||rule.revision!=ruleRevision||NiagramConfig.account(account).getLong(RESET_EPOCH+owner,0)!=resetEpoch||(interaction?!hiddenReading(account,dialog)||!readOnInteract(account)||profile(account,shared).getLong(shared?SHARED+"interaction_epoch":INTERACTION_EPOCH+owner,0)!=interactionEpoch:hiddenReading(account,dialog)))return false;if(type==FORCE_ALLOW)return true;return globalOverride()==shared&&NiagramConfig.global().getLong(GLOBAL_EPOCH,0)==globalEpoch&&(shared||NiagramConfig.account(account).getLong(BASE_EPOCH+owner,0)==baseEpoch);}
    }
    public static ReceiptPolicy captureReceiptPolicy(int account,long dialog){return new ReceiptPolicy(account,dialog,false);}
    public static ReceiptPolicy captureInteractionPolicy(int account,long dialog){return new ReceiptPolicy(account,dialog,true);}
}

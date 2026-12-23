package org.telegram.messenger;
import android.content.SharedPreferences;
import org.telegram.tgnet.TLRPC;
import java.util.*;

/** Owner-scoped ordinary saving rules. Merely opening settings never changes legacy106 saving. */
public final class NiagramXfSavePolicy {
    public static final int BOT_USER=1,BOT_SENDER=2,USER=4,PUBLIC_CHANNEL=8,PRIVATE_CHANNEL=16,PUBLIC_GROUP=32,PRIVATE_GROUP=64;
    public static final String ALWAYS="ayuSaveExclusionsAlways",NEVER="ayuSaveExclusionsNever",ALWAYS_FLAGS="ayuSaveExclusionsAlwaysFlags",NEVER_FLAGS="ayuSaveExclusionsNeverFlags",WHITELIST="ayuSaveExclusionsWhitelist";
    private NiagramXfSavePolicy(){}
    public static int flag(int account,long dialog){if(DialogObject.isEncryptedDialog(dialog)||dialog==0)return 0;MessagesController c=MessagesController.getInstance(account);if(dialog>0){TLRPC.User u=c.getUser(dialog);return u!=null&&u.bot?BOT_USER:USER;}TLRPC.Chat chat=c.getChat(-dialog);if(chat==null)return 0;return ChatObject.isChannelAndNotMegaGroup(chat)?ChatObject.isPublic(chat)?PUBLIC_CHANNEL:PRIVATE_CHANNEL:ChatObject.isPublic(chat)?PUBLIC_GROUP:PRIVATE_GROUP;}
    public static boolean decide(boolean whitelist,boolean neverId,boolean alwaysId,int neverFlags,int alwaysFlags,int kind,boolean botSender){if(neverId)return false;if(alwaysId)return true;if(botSender&&((neverFlags|alwaysFlags)&BOT_SENDER)!=0)return (neverFlags&BOT_SENDER)==0;if((neverFlags&kind)!=0)return false;if((alwaysFlags&kind)!=0)return true;return !whitelist;}
    private static Set<String> ids(SharedPreferences p,String key){Object v=p.getAll().get(key);if(v instanceof Set)return new HashSet<>((Set<String>)v);HashSet<String> result=new HashSet<>();if(v instanceof String)for(com.google.gson.JsonElement e:NiagramXfFilters.array((String)v))try{result.add(e.getAsString());}catch(RuntimeException ignored){}return result;}
    public static boolean allowed(int account,TLRPC.Message message,long dialog,boolean legacyDeleted){
        SharedPreferences p;try{p=NiagramXfMoments.prefs(account);}catch(RuntimeException retired){return false;}
        if(legacyDeleted&&!p.getBoolean("xf_save_rules_configured",false))return true;
        TLRPC.User sender=message!=null&&message.from_id!=null&&message.from_id.user_id>0?MessagesController.getInstance(account).getUser(message.from_id.user_id):null;TLRPC.User peer=dialog>0?MessagesController.getInstance(account).getUser(dialog):null;
        if(sender!=null&&sender.bot&&!p.getBoolean("SaveDeletedMessageForBotUser",false)||peer!=null&&peer.bot&&!p.getBoolean("SaveDeletedMessageForBot",false))return false;
        return decide(p.getBoolean(WHITELIST,false),ids(p,NEVER).contains(Long.toString(dialog)),ids(p,ALWAYS).contains(Long.toString(dialog)),p.getInt(NEVER_FLAGS,0),p.getInt(ALWAYS_FLAGS,0),flag(account,dialog),dialog<0&&sender!=null&&sender.bot);
    }
    public static boolean allowedDialog(int account,long dialog){return allowed(account,null,dialog,true);}
    public static void setRule(NiagramXfMoments.Owner owner,long dialog,int type){if(!owner.live()||dialog==0||DialogObject.isEncryptedDialog(dialog)||DialogObject.isFolderDialogId(dialog))throw new IllegalArgumentException("Ordinary chat ID required");SharedPreferences p=owner.preferences();Set<String> yes=ids(p,ALWAYS),no=ids(p,NEVER);String id=Long.toString(dialog);yes.remove(id);no.remove(id);if(type==1)no.add(id);else if(type==2)yes.add(id);if(yes.size()+no.size()>1000)throw new IllegalArgumentException("Saving rules exceed 1000 chats");p.edit().putStringSet(ALWAYS,yes).putStringSet(NEVER,no).putBoolean("xf_save_rules_configured",true).apply();NiagramXfHistory.settingsChanged(owner);}
    public static Set<String> getIds(NiagramXfMoments.Owner owner,boolean always){return ids(owner.preferences(),always?ALWAYS:NEVER);}
}

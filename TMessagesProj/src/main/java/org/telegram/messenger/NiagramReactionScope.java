package org.telegram.messenger;

import java.util.function.BooleanSupplier;
import org.telegram.tgnet.TLRPC;

/** Original foreground account/peer lease. A stopped job is never rebound to a later unlock. */
public final class NiagramReactionScope {
    public final int account,topic,login;public final long dialog,owner;
    public final NiagramRestrictedAccess.Token token;
    private final BooleanSupplier scene;
    public static boolean available(int account,long dialog,long topic){
        if(account!=UserConfig.selectedAccount||topic<0||topic>Integer.MAX_VALUE||dialog==0||DialogObject.isEncryptedDialog(dialog)
                ||!UserConfig.getInstance(account).isClientActivated()||NiagramConfig.accountOff(account)
                ||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||NiagramRestrictedAccess.mode(account)!=NiagramRestrictedAccess.Mode.FULL
                ||!NiagramRestrictedAccess.canViewDialog(account,dialog)||NiagramDialogFlags.isHidden(account,dialog))return false;
        if(dialog<0){TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-dialog);if(chat==null||ChatObject.isMonoForum(chat)||ChatObject.isNotInChat(chat))return false;}
        return true;
    }
    public NiagramReactionScope(int account,long dialog,int topic,BooleanSupplier scene){
        if(!available(account,dialog,topic))throw new IllegalStateException("Reaction scope unavailable");
        this.account=account;this.dialog=dialog;this.topic=topic;this.scene=scene;
        UserConfig user=UserConfig.getInstance(account);owner=user.getClientUserId();login=user.loginTime;token=NiagramRestrictedAccess.capture(account);
    }
    public boolean current(){
        UserConfig user=UserConfig.getInstance(account);
        try{return token!=null&&user.getClientUserId()==owner&&user.loginTime==login&&available(account,dialog,topic)&&NiagramRestrictedAccess.current(token)&&scene.getAsBoolean();}
        catch(RuntimeException stale){return false;}
    }
    public TLRPC.ChatFull chatInfo(){return dialog<0?MessagesController.getInstance(account).getChatFull(-dialog):null;}
    public boolean personal(){
        if(dialog>0)return true;
        TLRPC.ChatFull full=chatInfo();if(full==null)return false;
        TLRPC.Peer as=MessagesController.getInstance(account).getSendAsSelectedPeer(dialog);
        return as!=null&&as.user_id==owner&&as.chat_id==0&&as.channel_id==0;
    }
    public boolean canSend(TLRPC.Reaction reaction){
        if(!current()||!personal()||MessagesController.getInstance(account).isFrozen())return false;
        String key=NiagramReactionPolicy.key(reaction);if(key==null)return false;
        boolean premium=UserConfig.getInstance(account).isPremium();
        if(key.startsWith("c:")&&!premium)return false;
        if(key.startsWith("e:")){
            TLRPC.TL_availableReaction available=MediaDataController.getInstance(account).getReactionsMap().get(key.substring(2));
            if(available==null||available.inactive||available.premium&&!premium)return false;
        }
        if(dialog==owner)return premium; // Saved tags use native Premium admission.
        if(dialog>0)return true;
        TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-dialog);TLRPC.ChatFull full=chatInfo();
        if(chat==null||full==null||!(ChatObject.isChannel(chat)&&!chat.megagroup)&&!ChatObject.canUserDoAction(chat,ChatObject.ACTION_SEND_REACTIONS))return false;
        if(full.available_reactions instanceof TLRPC.TL_chatReactionsAll)return !key.startsWith("c:")||((TLRPC.TL_chatReactionsAll)full.available_reactions).allow_custom;
        if(full.available_reactions instanceof TLRPC.TL_chatReactionsSome){for(TLRPC.Reaction r:((TLRPC.TL_chatReactionsSome)full.available_reactions).reactions)if(key.equals(NiagramReactionPolicy.key(r)))return true;}
        return false;
    }
}

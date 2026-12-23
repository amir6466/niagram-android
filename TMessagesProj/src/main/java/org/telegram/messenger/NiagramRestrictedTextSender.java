package org.telegram.messenger;

import android.os.SystemClock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.BooleanSupplier;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_update;

/** One explicit free plain-text send from a live restricted surface. Never queues a retry or paid RPC. */
public final class NiagramRestrictedTextSender {
    public enum Result { ACCEPTED, UNAVAILABLE, WAIT, FAILED, UNKNOWN }
    public interface Callback { void done(Result result, int acceptedId); }
    private static final HashMap<String,Long> waits=new HashMap<>();
    private final NiagramRestrictedAccess.Token token;
    private final NiagramRestrictedPolicy policy;
    private final int account;
    private final long dialog;
    private final BooleanSupplier foreground;
    private final Callback callback;
    private final String text;
    private final String rateKey;
    private int request;
    private volatile long checkedAt;
    private volatile boolean retired,submitted,complete;
    private TLRPC.User user;
    private TLRPC.UserFull userFull;
    private TLRPC.Chat chat;
    private TLRPC.ChatFull chatFull;
    private final Runnable timeout=this::timedOut;
    private void timedOut(){
        if(request!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(request,true);request=0;
        finish(submitted?Result.UNKNOWN:Result.FAILED,0);
    }

    public NiagramRestrictedTextSender(int account,long dialog,String text,BooleanSupplier foreground,Callback callback){
        if(text==null||foreground==null||callback==null)throw new IllegalArgumentException();
        this.account=account;this.dialog=dialog;this.text=text;this.foreground=foreground;this.callback=callback;
        token=NiagramRestrictedAccess.capture(account);policy=NiagramRestrictedAccess.currentPolicy(account);
        rateKey=token==null?"invalid":account+":"+token.owner+":"+token.login+":"+dialog;
    }
    private boolean foregroundAlive(){
        boolean shown;try{shown=foreground.getAsBoolean();}catch(RuntimeException failure){shown=false;}
        return shown;
    }
    private boolean live(){
        return !retired&&!complete&&foregroundAlive()&&token!=null&&policy!=null&&NiagramRestrictedAccess.current(token)
                &&NiagramRestrictedAccess.currentPolicy(account)==policy
                &&NiagramRestrictedAccess.canWriteDialog(account,dialog)
                &&NiagramRestrictedAccess.ordinaryDialog(account,dialog);
    }
    private boolean identity(){
        UserConfig config=UserConfig.getInstance(account);
        return token!=null&&config.isClientActivated()&&config.getClientUserId()==token.owner&&config.loginTime==token.login;
    }
    private static synchronized long waitUntil(String key){Long wait=waits.get(key);return wait==null?0:wait;}
    private static synchronized void defer(String key,long millis){
        long until=SystemClock.elapsedRealtime()+Math.max(1000,Math.min(86400000L,millis));
        waits.put(key,Math.max(waitUntil(key),until));
    }
    /** This instance is one attempt. Timeout/unknown outcomes are never resubmitted automatically. */
    public void start(){
        if(request!=0||submitted||complete||retired)return;
        if(!live()||text.trim().isEmpty()||text.length()>MessagesController.getInstance(account).getMaxMessageLength()
                ||text.indexOf('\0')>=0){finish(Result.UNAVAILABLE,0);return;}
        if(waitUntil(rateKey)>SystemClock.elapsedRealtime()){finish(Result.WAIT,0);return;}
        AndroidUtilities.runOnUIThread(timeout,30000);
        MessagesController controller=MessagesController.getInstance(account);
        if(controller.diceEmojies.contains(text.trim().replace("\ufe0f",""))){finish(Result.UNAVAILABLE,0);return;}
        if(dialog==token.owner){checkedAt=SystemClock.elapsedRealtime();dispatch();return;}
        final TLObject preflight;
        if(dialog>0){
            user=controller.getUser(dialog);
            if(user==null||user.deleted){finish(Result.UNAVAILABLE,0);return;}
            TLRPC.TL_users_getFullUser req=new TLRPC.TL_users_getFullUser();req.id=controller.getInputUser(user);preflight=req;
        }else{
            chat=controller.getChat(-dialog);
            if(chat==null){finish(Result.UNAVAILABLE,0);return;}
            if(ChatObject.isChannel(chat)){
                TLRPC.TL_channels_getFullChannel req=new TLRPC.TL_channels_getFullChannel();req.channel=controller.getInputChannel(chat);preflight=req;
            }else{TLRPC.TL_messages_getFullChat req=new TLRPC.TL_messages_getFullChat();req.chat_id=-dialog;preflight=req;}
        }
        synchronized(NiagramRestrictedAccess.class){
            if(!live())return;
            request=AccountInstance.getInstance(account).getConnectionsManager().sendRequest(preflight,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;if(!live())return;
                if(error!=null){serverFailure(error.text);return;}
                if(dialog>0&&response instanceof TLRPC.TL_users_userFull){
                    TLRPC.TL_users_userFull data=(TLRPC.TL_users_userFull)response;
                    userFull=data.full_user;
                    for(TLRPC.User candidate:data.users)if(candidate.id==dialog)user=candidate;
                    if(userFull==null||userFull.id!=dialog){finish(Result.UNAVAILABLE,0);return;}
                }else if(dialog<0&&response instanceof TLRPC.TL_messages_chatFull){
                    TLRPC.TL_messages_chatFull data=(TLRPC.TL_messages_chatFull)response;chatFull=data.full_chat;
                    for(TLRPC.Chat candidate:data.chats)if(candidate.id==-dialog)chat=candidate;
                    if(chatFull==null||chatFull.id!=-dialog){finish(Result.UNAVAILABLE,0);return;}
                }else{finish(Result.UNAVAILABLE,0);return;}
                checkedAt=SystemClock.elapsedRealtime();dispatch();
            }),ConnectionsManager.RequestFlagFailOnServerErrors|ConnectionsManager.RequestFlagDoNotWaitFloodWait);
        }
    }
    private boolean permissions(){return live()&&transportPermissions();}
    private boolean transportPermissions(){
        if(retired||complete||!foregroundAlive()||token==null||policy==null||!NiagramRestrictedAccess.current(token)
                ||NiagramRestrictedAccess.currentPolicy(account)!=policy||!NiagramRestrictedAccess.canWriteDialog(account,dialog)
                ||!NiagramRestrictedAccess.ordinaryDialog(account,dialog)||SystemClock.elapsedRealtime()-checkedAt>30000
                ||AccountInstance.getInstance(account).getConnectionsManager().getConnectionState()!=ConnectionsManager.ConnectionStateConnected)return false;
        MessagesController c=MessagesController.getInstance(account);
        if(c.getSendPaidMessagesStars(dialog)>0||DialogObject.getMessagesStarsPrice(c.isUserContactBlocked(dialog))>0
                ||DialogObject.isPremiumBlocked(c.isUserContactBlocked(dialog)))return false;
        if(dialog==token.owner)return true;
        if(dialog>0){
            TLRPC.User current=c.getUser(dialog);TLRPC.UserFull known=c.getUserFull(dialog);
            return user!=null&&user.id==dialog&&!user.deleted&&current!=null&&!current.deleted
                    &&userFull!=null&&!userFull.blocked&&userFull.send_paid_messages_stars<=0
                    &&(!userFull.contact_require_premium||UserConfig.getInstance(account).isPremium())
                    &&(known==null||!known.blocked&&known.send_paid_messages_stars<=0);
        }
        TLRPC.Chat current=c.getChat(-dialog);TLRPC.ChatFull known=c.getChatFull(-dialog);
        return plainChat(chat)&&plainChat(current)&&chatFull!=null
                &&(ChatObject.hasAdminRights(chat)||chatFull.send_paid_messages_stars<=0)
                &&(ChatObject.hasAdminRights(current)||known==null||known.send_paid_messages_stars<=0)
                &&slowMode(chat,chatFull)&&slowMode(current,known);
    }
    private boolean plainChat(TLRPC.Chat value){return value!=null&&!ChatObject.isNotInChat(value)
            &&!ChatObject.isMonoForum(value)&&ChatObject.canSendMessages(value)&&ChatObject.canSendPlain(value)
            &&(!ChatObject.isChannel(value)||value.megagroup||ChatObject.canPost(value));}
    private boolean slowMode(TLRPC.Chat value,TLRPC.ChatFull full){return full==null||ChatObject.hasAdminRights(value)
            ||full.slowmode_next_send_date<=AccountInstance.getInstance(account).getConnectionsManager().getCurrentTime();}
    private void dispatch(){
        synchronized(NiagramRestrictedAccess.class){
            // The same monitor serializes revoke/install and this final native transport enqueue.
            if(!permissions()){finish(Result.UNAVAILABLE,0);return;}
            if(waitUntil(rateKey)>SystemClock.elapsedRealtime()){finish(Result.WAIT,0);return;}
            TLRPC.InputPeer peer=MessagesController.getInstance(account).getInputPeer(dialog);
            if(peer==null||peer instanceof TLRPC.TL_inputPeerEmpty
                    ||!(peer instanceof TLRPC.TL_inputPeerSelf)&&DialogObject.getPeerDialogId(peer)!=dialog
                    ||peer instanceof TLRPC.TL_inputPeerSelf&&dialog!=token.owner){finish(Result.UNAVAILABLE,0);return;}
            TLRPC.TL_messages_sendMessage req=new TLRPC.TL_messages_sendMessage();
            req.peer=peer;req.message=text;req.random_id=SendMessagesHelper.getInstance(account).getNextRandomId();
            // Free plain text only. No source message, web preview, draft clear, send-as, effect, stars or schedule.
            req.no_webpage=true;req.clear_draft=false;req.allow_paid_stars=0;req.allow_paid_floodskip=false;
            NiagramRestrictedTransport.issue(req,account,token,this::transportPermissions);
            submitted=true;defer(rateKey,1000);
            request=AccountInstance.getInstance(account).getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;
                // Native state updates belong to the original login; presentation requires the original live lease.
                if(!identity())return;
                int accepted=acceptedId(response,req.random_id);
                if(response instanceof TLRPC.TL_updateShortSentMessage){
                    TLRPC.TL_updateShortSentMessage sent=(TLRPC.TL_updateShortSentMessage)response;
                    MessagesController.getInstance(account).processNewDifferenceParams(-1,sent.pts,sent.date,sent.pts_count);
                }else if(response instanceof TLRPC.Updates)MessagesController.getInstance(account).processUpdates((TLRPC.Updates)response,false);
                if(!live())return;
                if(error!=null){serverFailure(error.text);return;}
                if(accepted<=0){finish(Result.UNKNOWN,0);return;}
                if(chatFull!=null&&chatFull.slowmode_seconds>0&&!ChatObject.hasAdminRights(chat))defer(rateKey,1000L*chatFull.slowmode_seconds);
                finish(Result.ACCEPTED,accepted);
            }),ConnectionsManager.RequestFlagFailOnServerErrors|ConnectionsManager.RequestFlagDoNotWaitFloodWait);
        }
    }
    private int acceptedId(TLObject response,long random){
        if(response instanceof TLRPC.TL_updateShortSentMessage)return ((TLRPC.TL_updateShortSentMessage)response).id;
        if(response instanceof TLRPC.Updates)for(TLRPC.Update update:((TLRPC.Updates)response).updates)
            if(update instanceof TL_update.TL_updateMessageID&&((TL_update.TL_updateMessageID)update).random_id==random)return ((TL_update.TL_updateMessageID)update).id;
        return 0;
    }
    private void serverFailure(String error){
        String value=error==null?"":error;
        if(value.startsWith("FLOOD_WAIT_")||value.startsWith("SLOWMODE_WAIT_")||value.startsWith("FLOOD_PREMIUM_WAIT_")){
            int split=value.lastIndexOf('_');long seconds=86400;
            try{seconds=Long.parseLong(value.substring(split+1));}catch(NumberFormatException ignored){}
            defer(rateKey,Math.max(1,Math.min(86400,seconds))*1000L);finish(Result.WAIT,0);
        }else finish(submitted&&value.startsWith("TIMEOUT")?Result.UNKNOWN:Result.FAILED,0);
    }
    private void finish(Result result,int id){if(complete||retired)return;boolean show=live();complete=true;AndroidUtilities.cancelRunOnUIThread(timeout);if(show)callback.done(result,id);}
    public void cancel(){retired=true;AndroidUtilities.cancelRunOnUIThread(timeout);if(request!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(request,true);request=0;}
}

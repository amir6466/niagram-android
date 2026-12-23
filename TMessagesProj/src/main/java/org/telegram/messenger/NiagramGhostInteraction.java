package org.telegram.messenger;

import android.os.SystemClock;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_update;

/** A successful ordinary interaction may acknowledge only its pre-dispatch observed cursor. */
public final class NiagramGhostInteraction {
    private final int account, cursor, loginTime;
    private final long peer, created = SystemClock.elapsedRealtime();
    private final UserConfig config;
    private final long owner;
    private final NiagramRestrictedAccess.Token lease;
    private final NiagramPrivacy.ReceiptPolicy policy;

    private NiagramGhostInteraction(int account, long peer, int cursor) {
        this.account=account;this.peer=peer;this.cursor=cursor;
        config=UserConfig.getInstance(account);owner=config.getClientUserId();loginTime=config.loginTime;
        lease=NiagramRestrictedAccess.capture(account);policy=NiagramPrivacy.captureInteractionPolicy(account,peer);
    }
    private static boolean enabled(int account,long peer) {
        return NiagramPrivacy.exceptionsValid(account)&&NiagramPrivacy.hiddenReading(account,peer)&&NiagramPrivacy.readOnInteract(account);
    }
    private boolean live() {
        long age=SystemClock.elapsedRealtime()-created;
        return age>=0&&age<=30_000&&UserConfig.selectedAccount==account&&owner>0
                &&config.getClientUserId()==owner&&config.loginTime==loginTime&&config.isClientActivated()
                &&NiagramRestrictedAccess.fullUi()&&NiagramRestrictedAccess.current(lease)&&enabled(account,peer)&&policy.current();
    }
    private static long peer(TLRPC.InputPeer input) {
        if(input instanceof TLRPC.TL_inputPeerUser)return input.user_id>0?input.user_id:0;
        if(input instanceof TLRPC.TL_inputPeerChat)return input.chat_id>0?-input.chat_id:0;
        if(input instanceof TLRPC.TL_inputPeerChannel)return input.channel_id>0?-input.channel_id:0;
        return 0;
    }
    private static boolean ordinary(TLRPC.Message message) {
        return message instanceof TLRPC.TL_message&&!MessageObject.isEphemeral(message)&&!message.isThreadMessage
                &&message.ttl==0&&message.ttl_period==0&&message.destroyTime==0&&message.destroyTimeMillis==0
                &&!message.niagramMarkedOncePhoto&&!message.niagramMarkedEncryptedCache
                &&message.quick_reply_shortcut_id==0&&message.quick_reply_shortcut==null
                &&(message.media==null||message.media.ttl_seconds==0&&!(message.media instanceof TLRPC.TL_messageMediaStory)&&!(message.media instanceof TLRPC.TL_messageMediaPaidMedia));
    }
    private static boolean ordinary(TLRPC.InputMedia media) {
        return media!=null&&media.ttl_seconds==0&&(media instanceof TLRPC.TL_inputMediaPhoto
                ||media instanceof TLRPC.TL_inputMediaUploadedPhoto||media instanceof TLRPC.TL_inputMediaPhotoExternal
                ||media instanceof TLRPC.TL_inputMediaDocument||media instanceof TLRPC.TL_inputMediaUploadedDocument
                ||media instanceof TLRPC.TL_inputMediaDocumentExternal||media instanceof TLRPC.TL_inputMediaContact
                ||media instanceof TLRPC.TL_inputMediaGeoPoint||media instanceof TLRPC.TL_inputMediaVenue
                ||media instanceof TLRPC.TL_inputMediaPoll||media instanceof TLRPC.TL_inputMediaDice);
    }
    private static boolean ordinary(TLRPC.InputReplyTo reply) {
        return reply==null||reply instanceof TLRPC.TL_inputReplyToMessage&&reply.top_msg_id==0&&reply.monoforum_peer_id==null;
    }
    /** Request identity is captured before admission; no outgoing local ID or QuickAck is success. */
    private static final class Send {
        final TLRPC.InputPeer input;final long peer;final long[] random;final String text;
        Send(TLRPC.InputPeer input,long[] random,String text){this.input=input;this.peer=peer(input);this.random=random;this.text=text;}
        static Send capture(TLObject object) {
            if(object instanceof TLRPC.TL_messages_sendMessage){
                TLRPC.TL_messages_sendMessage r=(TLRPC.TL_messages_sendMessage)object;
                if(r.schedule_date!=0||r.schedule_repeat_period!=0||r.quick_reply_shortcut!=null||r.suggested_post!=null||r.ephemeralReceiverBotId!=0||!ordinary(r.reply_to)||r.message==null||r.message.isEmpty())return null;
                return new Send(r.peer,new long[]{r.random_id},r.message);
            }
            if(object instanceof TLRPC.TL_messages_sendMedia){
                TLRPC.TL_messages_sendMedia r=(TLRPC.TL_messages_sendMedia)object;
                if(r.schedule_date!=0||r.schedule_repeat_period!=0||r.quick_reply_shortcut!=null||r.suggested_post!=null||r.ephemeralReceiverBotId!=0||!ordinary(r.reply_to)||!ordinary(r.media))return null;
                return new Send(r.peer,new long[]{r.random_id},r.message);
            }
            if(object instanceof TLRPC.TL_messages_sendMultiMedia){
                TLRPC.TL_messages_sendMultiMedia r=(TLRPC.TL_messages_sendMultiMedia)object;
                if(r.schedule_date!=0||r.quick_reply_shortcut!=null||!ordinary(r.reply_to)||r.multi_media.isEmpty()||r.multi_media.size()>100)return null;
                long[] ids=new long[r.multi_media.size()];for(int i=0;i<ids.length;i++){TLRPC.TL_inputSingleMedia item=r.multi_media.get(i);if(item==null||!ordinary(item.media))return null;ids[i]=item.random_id;}return new Send(r.peer,ids,null);
            }
            if(object instanceof TLRPC.TL_messages_forwardMessages){
                TLRPC.TL_messages_forwardMessages r=(TLRPC.TL_messages_forwardMessages)object;
                if(r.schedule_date!=0||r.schedule_repeat_period!=0||r.quick_reply_shortcut!=null||r.suggested_post!=null||r.from_ephemeral||r.top_msg_id!=0||!ordinary(r.reply_to)||r.random_id.isEmpty()||r.random_id.size()>100||r.id.size()!=r.random_id.size())return null;
                long[] ids=new long[r.random_id.size()];for(int i=0;i<ids.length;i++){if(r.random_id.get(i)==null||r.id.get(i)==null||r.id.get(i)<=0)return null;ids[i]=r.random_id.get(i);}return new Send(r.to_peer,ids,null);
            }
            return null;
        }
        boolean matches(TLObject object){Send now=capture(object);return now!=null&&now.input==input&&now.peer==peer&&Arrays.equals(now.random,random)&&Objects.equals(now.text,text);}
    }
    private static boolean peerAvailable(int account,long peer) {
        if(peer==0||DialogObject.isEncryptedDialog(peer)||peer==UserConfig.getInstance(account).getClientUserId())return false;
        if(peer<0){TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-peer);if(chat==null||chat.forum||ChatObject.isMonoForum(chat))return false;}
        return true;
    }
    public static RequestDelegate wrapSend(int account,TLObject object,List<MessageObject> messages,boolean scheduled,RequestDelegate delegate) {
        if(scheduled||delegate==null||messages==null)return delegate;Send send=Send.capture(object);
        if(send==null||!peerAvailable(account,send.peer)||!enabled(account,send.peer)||messages.size()!=send.random.length)return delegate;
        HashSet<Long> random=new HashSet<>();
        for(int i=0;i<messages.size();i++){
            MessageObject message=messages.get(i);
            if(send.random[i]==0||!random.add(send.random[i])||message==null||message.currentAccount!=account||message.scheduled
                    ||message.getDialogId()!=send.peer||message.getId()>=0||!ordinary(message.messageOwner)
                    ||!message.messageOwner.out||message.messageOwner.random_id!=send.random[i])return delegate;
            if(object instanceof TLRPC.TL_messages_sendMessage&&!send.text.equals(message.messageOwner.message))return delegate;
        }
        Integer observed=MessagesController.getInstance(account).dialogs_read_inbox_max.get(send.peer);
        if(observed==null)return delegate;
        return wrap(account,send.peer,observed,delegate,response->send.matches(object)&&matchesSendResponse(response,send.peer,send.random,send.text,object instanceof TLRPC.TL_messages_sendMessage||object instanceof TLRPC.TL_messages_sendMedia));
    }
    /** Inspect before native completion consumes/removes updateMessageID and new-message updates. */
    static boolean matchesSendResponse(TLObject response,long peer,long[] random) {
        return matchesSendResponse(response,peer,random,null,true);
    }
    private static boolean matchesSendResponse(TLObject response,long peer,long[] random,String text,boolean single) {
        if(random==null||random.length==0||random.length>100)return false;
        HashSet<Long> expected=new HashSet<>();for(long id:random)if(id==0||!expected.add(id))return false;
        if(response instanceof TLRPC.TL_updateShortSentMessage){
            TLRPC.TL_updateShortSentMessage sent=(TLRPC.TL_updateShortSentMessage)response;
            return single&&random.length==1&&sent.id>0&&sent.id<Integer.MAX_VALUE&&!MessageObject.isEphemeralMessageId(sent.id)&&sent.out&&sent.ttl_period==0&&(sent.media==null||sent.media.ttl_seconds==0&&!(sent.media instanceof TLRPC.TL_messageMediaStory)&&!(sent.media instanceof TLRPC.TL_messageMediaPaidMedia));
        }
        if(!(response instanceof TLRPC.Updates))return false;
        HashMap<Long,Integer> mapped=new HashMap<>();HashSet<Integer> ids=new HashSet<>();boolean hasMapping=false;
        for(TLRPC.Update update:((TLRPC.Updates)response).updates)if(update instanceof TL_update.TL_updateMessageID){
            hasMapping=true;
            TL_update.TL_updateMessageID id=(TL_update.TL_updateMessageID)update;
            if(expected.contains(id.random_id)){if(id.id<=0||id.id==Integer.MAX_VALUE||mapped.put(id.random_id,id.id)!=null||!ids.add(id.id))return false;}
        }
        if(mapped.size()!=expected.size()){
            if(hasMapping||!single||random.length!=1)return false;
            // Native single-RPC replies may omit mapping; accept only a lone ordinary outgoing peer/content match.
            TLRPC.Message only=null;
            for(TLRPC.Update update:((TLRPC.Updates)response).updates){
                TLRPC.Message message=update instanceof TL_update.TL_updateNewMessage?((TL_update.TL_updateNewMessage)update).message:update instanceof TL_update.TL_updateNewChannelMessage?((TL_update.TL_updateNewChannelMessage)update).message:null;
                if(message!=null){if(only!=null)return false;only=message;}
                else if(update instanceof TL_update.TL_updateNewScheduledMessage||update instanceof TL_update.TL_updateNewEphemeralMessage||update instanceof TL_update.TL_updateQuickReplyMessage)return false;
            }
            return only!=null&&only.id>0&&only.id<Integer.MAX_VALUE&&only.out&&MessageObject.getPeerId(only.peer_id)==peer&&ordinary(only)
                    &&(only.random_id==0||only.random_id==random[0])&&(text==null||text.equals(only.message));
        }
        HashSet<Integer> accepted=new HashSet<>();
        for(TLRPC.Update update:((TLRPC.Updates)response).updates){
            TLRPC.Message message=update instanceof TL_update.TL_updateNewMessage?((TL_update.TL_updateNewMessage)update).message:update instanceof TL_update.TL_updateNewChannelMessage?((TL_update.TL_updateNewChannelMessage)update).message:null;
            if(message!=null&&ids.contains(message.id)){
                if(!message.out||MessageObject.getPeerId(message.peer_id)!=peer||!ordinary(message)||!accepted.add(message.id))return false;
            }
        }
        return accepted.size()==expected.size();
    }
    public static RequestDelegate wrapReaction(int account,TLRPC.TL_messages_sendReaction request,MessageObject message,RequestDelegate delegate) {
        if(request==null||message==null||message.currentAccount!=account||!ordinary(message.messageOwner)||message.scheduled||request.reaction.isEmpty())return delegate;
        TLRPC.InputPeer input=request.peer;long peer=peer(input);int id=request.msg_id;
        if(!peerAvailable(account,peer)||!enabled(account,peer)||message.getDialogId()!=peer||message.getId()!=id)return delegate;
        Integer observed=MessagesController.getInstance(account).dialogs_read_inbox_max.get(peer);
        if(observed==null||observed<id||observed==Integer.MAX_VALUE)return delegate;
        return wrap(account,peer,id,delegate,response->response instanceof TLRPC.Updates&&!(response instanceof TLRPC.TL_updateShortSentMessage)
                &&request.peer==input&&peer(input)==peer&&request.msg_id==id&&!request.reaction.isEmpty());
    }
    private static RequestDelegate wrap(int account,long peer,int cursor,RequestDelegate delegate,java.util.function.Predicate<TLObject> success) {
        if(cursor<=0||cursor==Integer.MAX_VALUE||delegate==null)return delegate;
        NiagramGhostInteraction pending=new NiagramGhostInteraction(account,peer,cursor);if(!pending.live())return delegate;
        AtomicBoolean completed=new AtomicBoolean();
        return(response,error)->{
            boolean read=completed.compareAndSet(false,true)&&error==null&&pending.live()&&success.test(response);
            delegate.run(response,error);
            if(read)Utilities.stageQueue.postRunnable(()->{if(pending.live())MessagesController.getInstance(account).sendGhostInteractionReceipt(peer,cursor);});
        };
    }
}

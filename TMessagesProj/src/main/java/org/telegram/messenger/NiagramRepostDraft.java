package org.telegram.messenger;

import android.text.TextUtils;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;
import java.util.HashMap;

/** BGram edit/repost works on separate local messages, never edit RPCs against the originals. */
public final class NiagramRepostDraft {
    public final int account,login;
    public final long owner;
    private final ArrayList<MessageObject> originals=new ArrayList<>();
    private final ArrayList<MessageObject> copies=new ArrayList<>();
    private boolean retired;
    public static boolean eligible(int account,MessageObject m){
        return NiagramAccounts.isValidSlot(account)&&m!=null&&m.currentAccount==account&&m.messageOwner instanceof TLRPC.TL_message&&!m.messageOwner.legacy&&m.getId()>0
            &&m.isSent()&&!m.deleted&&!m.niagramMarkedSnapshot&&!m.isEphemeral()&&!m.isSponsored()
            &&m.canForwardMessage()&&!m.messageOwner.noforwards
            &&!MessagesController.getInstance(account).isPeerNoForwards(m.getDialogId())
            &&m.messageOwner.rich_message==null&&!m.isTodo()&&!m.isPoll()
            &&(m.messageOwner.media==null||m.messageOwner.media.ttl_seconds==0)
            &&(m.isMediaEmpty()||m.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage
                ||m.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto&&m.messageOwner.media.photo instanceof TLRPC.TL_photo
                ||m.messageOwner.media instanceof TLRPC.TL_messageMediaDocument&&m.messageOwner.media.document instanceof TLRPC.TL_document
                ||m.messageOwner.media instanceof TLRPC.TL_messageMediaGeo||m.messageOwner.media instanceof TLRPC.TL_messageMediaVenue
                ||m.messageOwner.media instanceof TLRPC.TL_messageMediaContact);
    }
    public NiagramRepostDraft(int account,ArrayList<MessageObject> messages){
        this.account=NiagramAccounts.requireSlot(account);UserConfig user=UserConfig.getInstance(account);owner=user.getClientUserId();login=user.loginTime;
        if(messages==null||messages.isEmpty()||messages.size()>1000||!user.isClientActivated()||owner<=0)throw new IllegalArgumentException("Invalid repost owner");
        for(MessageObject original:messages){if(!eligible(account,original))throw new IllegalArgumentException("Ineligible repost");
            SerializedData out=new SerializedData();SerializedData in=null;
            try{original.messageOwner.serializeToStream(out);byte[] bytes=out.toByteArray();if(bytes.length>4*1024*1024)throw new IllegalArgumentException("Message too large");
                in=new SerializedData(bytes);TLRPC.Message copy=TLRPC.Message.TLdeserialize(in,in.readInt32(true),true);
                // TL_message.serializeToStream appends one local attach-path string even for received text.
                // Its network reader intentionally leaves that footer unread; it is not a second message.
                if(in.remaining()>0)in.readString(true);
                if(copy==null||in.remaining()!=0)throw new IllegalArgumentException("Incomplete message copy");
                copy.attachPath=original.messageOwner.attachPath;copy.dialog_id=original.getDialogId();
                copy.params=original.messageOwner.params==null?null:new HashMap<>(original.messageOwner.params);
                MessageObject object=new MessageObject(account,copy,true,false);originals.add(original);copies.add(object);
            }finally{out.cleanup();if(in!=null)in.cleanup();}
        }
    }
    public boolean owns(){
        UserConfig user=UserConfig.getInstance(account);if(retired||!user.isClientActivated()||owner!=user.getClientUserId()||login!=user.loginTime
            ||SharedConfig.appLocked||NiagramConfig.accountOff(account))return false;
        for(MessageObject original:originals)if(!eligible(account,original))return false;return true;
    }
    public int size(){return copies.size();}
    public MessageObject get(int index){return copies.get(index);}
    public ArrayList<MessageObject> messages(){return new ArrayList<>(copies);}
    public boolean editable(int index){MessageObject m=get(index);return m.isMediaEmpty()||m.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage
        ||m.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto||m.messageOwner.media instanceof TLRPC.TL_messageMediaDocument;}
    public boolean replace(int index,String text,ArrayList<TLRPC.MessageEntity> entities){
        if(!owns()||!editable(index)||text==null||text.length()>32768)return false;
        MessageObject m=get(index);if(m.isMediaEmpty()&&TextUtils.isEmpty(text))return false;
        m.messageOwner.message=text;m.messageOwner.entities=entities==null?new ArrayList<>():new ArrayList<>(entities);
        m.applyNewText();m.generateCaption();m.forceUpdate=true;return true;
    }
    public boolean remove(int index){if(!owns()||copies.size()<=1||index<0||index>=copies.size())return false;copies.remove(index);originals.remove(index);return true;}
    public static ArrayList<SendMessagesHelper.SendMessageParams> plan(int account,long peer,ArrayList<MessageObject> messages,boolean captions,boolean album,boolean notify,MessageObject top,long price,long monoForum){
        if(!NiagramAccounts.isValidSlot(account)||peer==0||messages==null||messages.isEmpty()||messages.size()>1000||!UserConfig.getInstance(account).isClientActivated()
            ||SharedConfig.appLocked||NiagramConfig.accountOff(account))return null;
        MessagesController controller=MessagesController.getInstance(account);
        TLRPC.Chat chat=DialogObject.isChatDialog(peer)?controller.getChat(-peer):null;
        if(DialogObject.isChatDialog(peer)&&chat==null)return null;
        if(chat!=null&&!ChatObject.canWriteToChat(chat))return null;
        if(DialogObject.isUserDialog(peer)&&controller.getUser(peer)==null)return null;
        if(DialogObject.isEncryptedDialog(peer)&&!(controller.getEncryptedChat(DialogObject.getEncryptedChatId(peer)) instanceof TLRPC.TL_encryptedChat))return null;
        ArrayList<SendMessagesHelper.SendMessageParams> result=new ArrayList<>();
        long group=0;int groupStart=0,groupEnd=0;
        for(int i=0;i<messages.size();i++){
            MessageObject m=messages.get(i);if(!eligible(account,m))return null;
            boolean photo=m.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto;
            boolean document=m.messageOwner.media instanceof TLRPC.TL_messageMediaDocument;
            if(chat!=null){
                if(m.isAnyKindOfSticker()? !ChatObject.canSendStickers(chat):m.isVoice()? !ChatObject.canSendVoice(chat):m.isRoundVideo()? !ChatObject.canSendRoundVideo(chat):m.isVideo()? !ChatObject.canSendVideo(chat):m.isMusic()? !ChatObject.canSendMusic(chat):photo? !ChatObject.canSendPhoto(chat):document? !ChatObject.canSendDocument(chat):!ChatObject.canSendPlain(chat))return null;
            }else if(DialogObject.isUserDialog(peer)&&(m.isVoice()||m.isRoundVideo())){
                TLRPC.UserFull full=controller.getUserFull(peer);if(full!=null&&full.voice_messages_forbidden)return null;
            }
            HashMap<String,String> params=null;
            if(DialogObject.isEncryptedDialog(peer)&&(photo||document)){
                params=new HashMap<>();params.put("parentObject","sent_"+(m.messageOwner.peer_id==null?0:m.messageOwner.peer_id.channel_id)+"_"+m.getId()+"_"+m.getDialogId()+"_"+m.type+"_"+m.getSize());
            }
            if(album&&!DialogObject.isEncryptedDialog(peer)&&groupable(m)){
                if(i>=groupEnd){groupStart=i;groupEnd=i+1;while(groupEnd<messages.size()&&groupEnd-i<10&&groupable(messages.get(groupEnd))&&kind(messages.get(groupEnd))==kind(m))groupEnd++;
                    do{group=Utilities.random.nextLong();}while(group==0);}
                if(groupEnd-groupStart>1){
                    if(params==null)params=new HashMap<>();params.put("groupId",Long.toString(group));if(i+1==groupEnd)params.put("final","1");
                }
            }else groupEnd=i+1;
            String body=m.messageOwner.message==null?"":m.messageOwner.message;
            ArrayList<TLRPC.MessageEntity> entities=m.messageOwner.entities==null?new ArrayList<>():new ArrayList<>(m.messageOwner.entities);
            if(!captions&&(photo||document)){body="";entities.clear();}
            SendMessagesHelper.SendMessageParams p;
            if(photo)p=SendMessagesHelper.SendMessageParams.of((TLRPC.TL_photo)m.messageOwner.media.photo,null,peer,null,top,body,entities,null,params,notify,0,0,0,m,false);
            else if(document)p=SendMessagesHelper.SendMessageParams.of((TLRPC.TL_document)m.messageOwner.media.document,null,m.messageOwner.attachPath,peer,null,top,body,entities,null,params,notify,0,0,0,m,null,false);
            else if(m.messageOwner.media instanceof TLRPC.TL_messageMediaGeo||m.messageOwner.media instanceof TLRPC.TL_messageMediaVenue)p=SendMessagesHelper.SendMessageParams.of(m.messageOwner.media,peer,null,top,null,null,notify,0,0);
            else if(m.messageOwner.media instanceof TLRPC.TL_messageMediaContact){
                TLRPC.User user=new TLRPC.TL_userContact_old2();user.id=m.messageOwner.media.user_id;user.phone=m.messageOwner.media.phone_number;user.first_name=m.messageOwner.media.first_name;user.last_name=m.messageOwner.media.last_name;
                p=SendMessagesHelper.SendMessageParams.of(user,peer,null,top,null,null,notify,0,0);
            }else{TLRPC.WebPage page=m.messageOwner.media==null?null:m.messageOwner.media.webpage;p=SendMessagesHelper.SendMessageParams.of(body,peer,null,top,page,true,entities,null,null,notify,0,0,null,false);}
            if(m.messageOwner.media!=null)p.hasMediaSpoilers=m.messageOwner.media.spoiler;
            p.invert_media=m.messageOwner.invert_media;p.payStars=price;p.monoForumPeer=monoForum;result.add(p);
        }
        return result;
    }
    private static boolean groupable(MessageObject m){return m!=null&&m.messageOwner!=null&&m.messageOwner.media!=null
        &&(m.messageOwner.media.photo instanceof TLRPC.TL_photo||m.messageOwner.media.document instanceof TLRPC.TL_document)
        &&!m.isVoice()&&!m.isRoundVideo()&&!m.isAnyKindOfSticker()&&!m.isGif();}
    private static int kind(MessageObject m){return m.messageOwner.media.photo instanceof TLRPC.TL_photo||m.isVideo()?0:m.isMusic()?1:2;}
    public void retire(){retired=true;}
}

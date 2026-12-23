package org.telegram.messenger;

import java.util.HashSet;
import org.telegram.tgnet.*;

/** A job RPC has immutable wire bytes: a caller cannot change its payload after admission. */
public final class NiagramReactionRpc extends TLObject {
    public enum Kind { HISTORY, REPLIES, READ, SEND }
    public final Kind kind;
    public final long dialog;
    public final int topic, messageId;
    public final boolean selfPeer;
    private final byte[] wire;
    private NiagramReactionRpc(Kind kind,long dialog,int topic,int messageId,boolean selfPeer,byte[] wire){
        this.kind=kind;this.dialog=dialog;this.topic=topic;this.messageId=messageId;this.selfPeer=selfPeer;this.wire=wire;
    }
    private static boolean peer(TLRPC.InputPeer p,long dialog){
        if(p instanceof TLRPC.TL_inputPeerSelf)return dialog>0;
        return p!=null&&!(p instanceof TLRPC.TL_inputPeerEmpty)
                &&(dialog>0?p.user_id==dialog&&p.chat_id==0&&p.channel_id==0
                :p.user_id==0&&(p.chat_id==-dialog&&p.channel_id==0||p.channel_id==-dialog&&p.chat_id==0));
    }
    /** Only these four ordinary, non-paid request schemas can enter a reaction job. */
    public static NiagramReactionRpc freeze(TLObject request,long dialog,int topic){
        if(dialog==0||topic<0)throw new IllegalArgumentException("Reaction scope");
        Kind kind;TLRPC.InputPeer p;int mid=0;
        if(request instanceof TLRPC.TL_messages_getHistory){
            TLRPC.TL_messages_getHistory q=(TLRPC.TL_messages_getHistory)request;
            if(topic!=0||q.limit<1||q.limit>100||q.offset_id<0||q.offset_date!=0||q.add_offset!=0||q.max_id<0||q.min_id!=0||q.hash!=0)throw new IllegalArgumentException("History bounds");
            p=q.peer;kind=Kind.HISTORY;
        }else if(request instanceof TLRPC.TL_messages_getReplies){
            TLRPC.TL_messages_getReplies q=(TLRPC.TL_messages_getReplies)request;
            if(topic<=0||q.msg_id!=topic||q.limit<1||q.limit>100||q.offset_id<0||q.offset_date!=0||q.add_offset!=0||q.max_id<0||q.min_id!=0||q.hash!=0)throw new IllegalArgumentException("Replies bounds");
            p=q.peer;kind=Kind.REPLIES;
        }else if(request instanceof TLRPC.TL_messages_getMessagesReactions){
            TLRPC.TL_messages_getMessagesReactions q=(TLRPC.TL_messages_getMessagesReactions)request;
            if(q.id.size()!=1||q.id.get(0)==null||q.id.get(0)<=0)throw new IllegalArgumentException("Reaction read");
            mid=q.id.get(0);p=q.peer;kind=Kind.READ;
        }else if(request instanceof TLRPC.TL_messages_sendReaction){
            TLRPC.TL_messages_sendReaction q=(TLRPC.TL_messages_sendReaction)request;
            if(q.msg_id<=0||q.flags!=1||q.big||q.add_to_recent||q.reaction.isEmpty()||q.reaction.size()>100)throw new IllegalArgumentException("Reaction send");
            HashSet<String> seen=new HashSet<>();
            for(TLRPC.Reaction r:q.reaction){String key=NiagramReactionPolicy.key(r);if(key==null||!seen.add(key))throw new IllegalArgumentException("Non-paid unique reaction");}
            mid=q.msg_id;p=q.peer;kind=Kind.SEND;
        }else throw new IllegalArgumentException("Reaction RPC schema");
        if(!peer(p,dialog))throw new IllegalArgumentException("Reaction peer");
        SerializedData data=new SerializedData();
        try{request.serializeToStream(data);byte[] raw=data.toByteArray();if(raw.length>32768)throw new IllegalArgumentException("Reaction payload bound");return new NiagramReactionRpc(kind,dialog,topic,mid,p instanceof TLRPC.TL_inputPeerSelf,raw);}
        finally{data.cleanup();}
    }
    @Override public int getObjectSize(){return wire.length;}
    @Override public void serializeToStream(OutputSerializedData stream){stream.writeBytes(wire);}
    @Override public TLObject deserializeResponse(InputSerializedData stream,int constructor,boolean exception){
        return kind==Kind.HISTORY||kind==Kind.REPLIES?TLRPC.messages_Messages.TLdeserialize(stream,constructor,exception):TLRPC.Updates.TLdeserialize(stream,constructor,exception);
    }
}

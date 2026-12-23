package org.telegram.messenger;

import java.util.ArrayList;
import java.util.HashSet;
import org.telegram.tgnet.TLRPC;

/** Bounded read-only history for one ordinary allowlisted dialog. No shared search or media index. */
public final class NiagramRestrictedHistoryPager {
    public interface Callback { void done(Page page); }
    public static final class Cursor {
        private final NiagramRestrictedAccess.Token token;
        private final int before;
        private Cursor(NiagramRestrictedAccess.Token token,int before){this.token=token;this.before=before;}
    }
    public static final class Page {
        public final ArrayList<MessageObject> messages;
        public final Cursor next;
        private Page(ArrayList<MessageObject> messages,Cursor next){this.messages=new ArrayList<>(messages);this.next=next;}
    }
    private final int account;
    private final long dialog;
    private final NiagramRestrictedAccess.Token token;
    private final NiagramRestrictedPolicy policy;
    private int request;
    private boolean retired,loading;
    public NiagramRestrictedHistoryPager(int account,long dialog){
        this.account=account;this.dialog=dialog;
        token=NiagramRestrictedAccess.capture(account);policy=NiagramRestrictedAccess.currentPolicy(account);
        if(token==null||policy==null||dialog==policy.owner||!NiagramRestrictedAccess.ordinaryDialog(account,dialog))
            throw new IllegalStateException("Ordinary restricted dialog required");
    }
    public boolean valid(){return !retired&&NiagramRestrictedAccess.current(token)
            &&NiagramRestrictedAccess.currentPolicy(account)==policy&&NiagramRestrictedAccess.ordinaryDialog(account,dialog);}
    public void load(Cursor cursor,Callback callback){
        if(callback==null)throw new IllegalArgumentException();
        if(!valid()||loading||cursor!=null&&cursor.token!=token){callback.done(null);return;}
        int before=cursor==null?0:cursor.before;
        TLRPC.TL_messages_getHistory req=new TLRPC.TL_messages_getHistory();
        req.peer=MessagesController.getInstance(account).getInputPeer(dialog);
        if(req.peer==null){callback.done(null);return;}
        req.limit=50;req.offset_id=before;
        loading=true;
        request=AccountInstance.getInstance(account).getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
            request=0;loading=false;if(!valid())return;
            if(error!=null||!(response instanceof TLRPC.messages_Messages)){callback.done(null);return;}
            TLRPC.messages_Messages data=(TLRPC.messages_Messages)response;
            ArrayList<MessageObject> visible=new ArrayList<>();HashSet<Integer> seen=new HashSet<>();
            int oldest=before==0?Integer.MAX_VALUE:before;
            for(TLRPC.Message message:data.messages){
                if(message==null||message.id<=0||MessageObject.getDialogId(message)!=dialog
                        ||before!=0&&message.id>=before||!seen.add(message.id))continue;
                oldest=Math.min(oldest,message.id);
                // Raw policy precedes MessageObject construction; no normalized TTL snapshot is accepted.
                if(NiagramRestrictedAccess.canPresentOrdinarySaved(account,message))
                    visible.add(new MessageObject(account,message,false,true));
            }
            visible.sort((a,b)->Integer.compare(b.getId(),a.getId()));
            if(!valid())return;
            boolean advances=oldest>0&&oldest!=Integer.MAX_VALUE&&(before==0||oldest<before);
            Cursor next=data.messages.size()>=req.limit&&advances?new Cursor(token,oldest):null;
            // Hidden/expiring-only pages retain their raw cursor; visible emptiness is not end-of-history.
            callback.done(new Page(visible,next));
        }));
    }
    public void cancel(){retired=true;loading=false;if(request!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(request,true);request=0;}
}

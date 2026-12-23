package org.telegram.messenger;

import java.util.ArrayList;
import java.util.HashSet;
import org.telegram.tgnet.TLRPC;

/** Pages a frozen allowlist of canonical positive self-message IDs, never unfiltered Saved history. */
public final class NiagramRestrictedSavedPager {
    public interface Callback { void done(Page page); }
    public static final class Cursor {
        private final NiagramRestrictedAccess.Token token;private final int before;
        private Cursor(NiagramRestrictedAccess.Token token,int before){this.token=token;this.before=before;}
    }
    public static final class Page {
        public final ArrayList<MessageObject> messages;public final Cursor next;
        private Page(ArrayList<MessageObject> messages,Cursor next){this.messages=new ArrayList<>(messages);this.next=next;}
    }
    private final int account;
    private final NiagramRestrictedAccess.Token token;
    private final NiagramRestrictedPolicy policy;
    private final ArrayList<Integer> ids;
    private int request;
    private boolean retired,loading;
    public NiagramRestrictedSavedPager(int account){
        this.account=account;token=NiagramRestrictedAccess.capture(account);policy=NiagramRestrictedAccess.currentPolicy(account);
        if(token==null||policy==null)throw new IllegalStateException("Restricted Saved session required");
        ids=new ArrayList<>(policy.savedIds().descendingSet());
    }
    public boolean valid(){return !retired&&NiagramRestrictedAccess.current(token)
            &&NiagramRestrictedAccess.currentPolicy(account)==policy;}
    public void load(Cursor cursor,Callback callback){
        if(callback==null)throw new IllegalArgumentException();
        if(!valid()||loading||cursor!=null&&cursor.token!=token){callback.done(null);return;}
        int start=cursor==null?0:cursor.before,end=Math.min(ids.size(),start+50);
        if(start<0||start>ids.size()){callback.done(null);return;}
        if(start==end){callback.done(new Page(new ArrayList<>(),null));return;}
        ArrayList<Integer> wanted=new ArrayList<>(ids.subList(start,end));
        TLRPC.TL_messages_getMessages req=new TLRPC.TL_messages_getMessages();req.id.addAll(wanted);
        loading=true;
        request=AccountInstance.getInstance(account).getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
            request=0;loading=false;if(!valid())return;
            if(error!=null||!(response instanceof TLRPC.messages_Messages)){callback.done(null);return;}
            TLRPC.messages_Messages data=(TLRPC.messages_Messages)response;
            ArrayList<MessageObject> messages=new ArrayList<>();HashSet<Integer> seen=new HashSet<>();
            for(TLRPC.Message message:data.messages){
                if(message==null||!wanted.contains(message.id)||!seen.add(message.id)
                        ||MessageObject.getDialogId(message)!=policy.owner||!NiagramRestrictedAccess.canPresentOrdinarySaved(account,message))continue;
                messages.add(new MessageObject(account,message,false,true));
            }
            messages.sort((a,b)->Integer.compare(b.getId(),a.getId()));
            if(!valid())return;
            callback.done(new Page(messages,end<ids.size()?new Cursor(token,end):null));
        }));
    }
    public void cancel(){retired=true;loading=false;if(request!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(request,true);request=0;}
}

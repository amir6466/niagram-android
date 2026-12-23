package org.telegram.messenger;

import java.util.*;
import java.util.function.BooleanSupplier;
import org.telegram.tgnet.*;
import org.telegram.tgnet.tl.TL_update;

/** One foreground, sequential scan. No retries, services, account switching or automatic restart. */
public final class NiagramReactionJob {
    public static final int PAGE=100;
    public static final long PACE_MS=1500,TIMEOUT_MS=45000;
    public interface Reply {void done(TLObject response,TLRPC.TL_error error);}
    public interface Host {
        boolean current(); boolean canSend(); String quick(); TLRPC.InputPeer peer();
        int account();long dialog();int topic();int userLimit();int uniqueLimit();
        boolean eligible(TLRPC.Message m);TLRPC.Message primary(ArrayList<TLRPC.Message> group);
        int send(NiagramReactionRpc request,BooleanSupplier live,Reply reply);
        void retire(NiagramReactionRpc request);void cancel(int id);void later(Runnable task,long delay);void post(Runnable task);
        void accept(TLRPC.Updates updates);
    }
    public static final class Row {
        public final int id,date;public final long verifiedAt;public final List<String> reactions;
        Row(TLRPC.Message m,ArrayList<String> reactions){id=m.id;date=m.date;verifiedAt=System.currentTimeMillis()/1000;this.reactions=Collections.unmodifiableList(new ArrayList<>(reactions));}
    }
    public static final class Progress {
        public final String state,reason;public final long scanned,added,already,skipped,unknown;
        public final int newest,oldest;public final List<Row> rows;public final boolean older;
        Progress(NiagramReactionJob job){state=job.state;reason=job.reason;scanned=job.scanned;added=job.added;already=job.already;skipped=job.skipped;unknown=job.unknown;newest=job.anchor;oldest=job.oldest;rows=Collections.unmodifiableList(new ArrayList<>(job.rows));older="PAGE".equals(state);}
    }
    public interface Listener {void changed(Progress progress);}
    private final Host host;private final Listener listener;private final boolean readOnly;private final int lower,upper;private final String quick;
    private final ArrayDeque<TLRPC.Message> page=new ArrayDeque<>();private final ArrayList<TLRPC.Message> group=new ArrayList<>();private final ArrayList<Row> rows=new ArrayList<>();
    private volatile boolean active;private volatile NiagramReactionRpc pending;private int request,serial,cursor,anchor,oldest;private boolean end,lowerBoundary,first=true,groupUncertain;
    private String state="READY",reason="";private long scanned,added,already,skipped,unknown;private boolean sendPending;
    public NiagramReactionJob(Host host,boolean readOnly,int lower,int upper,Listener listener){
        if(lower<1||upper<lower)throw new IllegalArgumentException("Positive message range");
        this.host=host;this.readOnly=readOnly;this.lower=lower;this.upper=upper;this.listener=listener;quick=readOnly?null:host.quick();
        if(!readOnly&&NiagramReactionPolicy.fromQuick(quick)==null)throw new IllegalArgumentException("Configure a quick reaction");
    }
    public void start(){if(!"READY".equals(state))return;active=true;state="RUNNING";emit();page();}
    public void older(){if(!"PAGE".equals(state)||!host.current())return;rows.clear();active=true;state="RUNNING";emit();next();}
    public void cancel(){
        int id; synchronized(NiagramRestrictedAccess.class){
            if(!active&&!"PAGE".equals(state))return;active=false;serial++;state="STOPPED";reason="cancelled";
            if(sendPending)unknown++;sendPending=false;
            if(pending!=null)host.retire(pending);pending=null;id=request;request=0;page.clear();group.clear();
        }
        if(id!=0)host.cancel(id);emit();
    }
    public boolean running(){return active;}
    private boolean live(){return active&&host.current()&&(readOnly||Objects.equals(quick,host.quick())&&host.canSend());}
    private boolean check(){if(live())return true;halt("scope_or_quick_changed");return false;}
    private void emit(){listener.changed(new Progress(this));}
    private void halt(String why){
        int id;synchronized(NiagramRestrictedAccess.class){if(!active)return;active=false;serial++;state="STOPPED";reason=why;
            if(sendPending)unknown++;sendPending=false;if(pending!=null)host.retire(pending);pending=null;id=request;request=0;page.clear();group.clear();}
        if(id!=0)host.cancel(id);emit();
    }
    private void query(TLObject nativeRequest,Reply callback){
        if(!check())return;
        final NiagramReactionRpc rpc;try{rpc=NiagramReactionRpc.freeze(nativeRequest,host.dialog(),host.topic());}catch(RuntimeException invalid){halt("invalid_payload");return;}
        final int generation=++serial;pending=rpc;if(rpc.kind==NiagramReactionRpc.Kind.SEND)sendPending=true;
        try{int id=host.send(rpc,()->live()&&pending==rpc&&serial==generation,(response,error)->{
            host.retire(rpc);host.post(()->{
                if(!active||pending!=rpc||serial!=generation)return;
                pending=null;request=0;if(!check())return;
                if(error!=null){halt(error.text!=null&&error.text.startsWith("FLOOD")?"flood_wait":error.text!=null&&error.text.startsWith("PREMIUM")?"premium_required":"server_error");return;}
                callback.done(response,null);
            });
        });if(pending==rpc)request=id;
        host.later(()->{if(active&&pending==rpc&&serial==generation)halt("timeout");},TIMEOUT_MS);
        }catch(RuntimeException failure){host.retire(rpc);halt("request_failed");}
    }
    private void page(){
        if(!check())return;
        TLObject query;int max=upper==Integer.MAX_VALUE?0:upper+1;
        if(host.topic()>0){TLRPC.TL_messages_getReplies q=new TLRPC.TL_messages_getReplies();q.peer=host.peer();q.msg_id=host.topic();q.limit=PAGE;q.offset_id=cursor;q.max_id=max;query=q;}
        else{TLRPC.TL_messages_getHistory q=new TLRPC.TL_messages_getHistory();q.peer=host.peer();q.limit=PAGE;q.offset_id=cursor;q.max_id=max;query=q;}
        final int before=cursor;
        query(query,(response,error)->{
            if(!(response instanceof TLRPC.messages_Messages)){halt("invalid_history");return;}
            TLRPC.messages_Messages history=(TLRPC.messages_Messages)response;
            if(history.messages.size()>PAGE){halt("invalid_history");return;}
            ArrayList<TLRPC.Message> incoming=new ArrayList<>(history.messages);for(TLRPC.Message m:incoming)if(m==null){halt("invalid_history");return;}incoming.sort((a,b)->Integer.compare(b.id,a.id));
            int minimum=before==0?Integer.MAX_VALUE:before;HashSet<Integer> ids=new HashSet<>();
            for(TLRPC.Message m:incoming){
                if(m==null||m.id<=0||!ids.add(m.id)||m.id>upper||before>0&&m.id>=before){halt("history_cursor");return;}
                if(MessageObject.getDialogId(m)!=host.dialog()){halt("foreign_history");return;}
                minimum=Math.min(minimum,m.id);
                if(m.id<lower){end=true;lowerBoundary=true;continue;}
                if(anchor==0)anchor=m.id;
                if(first&&m.grouped_id!=0&&upper!=Integer.MAX_VALUE)groupUncertain=true;
                first=false;page.addLast(m);
            }
            if(incoming.isEmpty()){end=true;}else if(minimum>= (before==0?Integer.MAX_VALUE:before)){halt("history_cursor");return;}else cursor=minimum;
            next();
        });
    }
    private void next(){
        if(!check())return;
        if(readOnly&&rows.size()>=PAGE){active=false;state="PAGE";emit();return;}
        while(!page.isEmpty()){
            TLRPC.Message m=page.peekFirst();
            if(!group.isEmpty()&&m.grouped_id!=group.get(0).grouped_id){processGroup(false);return;}
            page.removeFirst();scanned++;oldest=m.id;
            if(m.grouped_id!=0){group.add(m);if(group.size()>10){halt("album_bound");return;}continue;}
            process(m);return;
        }
        if(end){if(!group.isEmpty()){processGroup(true);return;}active=false;state="DONE";emit();return;}
        later(this::page);
    }
    private void processGroup(boolean boundary){
        ArrayList<TLRPC.Message> whole=new ArrayList<>(group);group.clear();
        boolean uncertain=groupUncertain||boundary&&lowerBoundary;groupUncertain=false;
        TLRPC.Message primary=uncertain?null:host.primary(whole);
        if(primary==null){skipped+=whole.size();later(this::next);return;}
        skipped+=whole.size()-1;process(primary);
    }
    private void later(Runnable task){emit();host.later(()->{if(check())task.run();},PACE_MS);}
    private void process(TLRPC.Message message){
        if(!host.eligible(message)){skipped++;later(this::next);return;}
        read(message,(full)->{
            if(readOnly){ArrayList<String> chosen=NiagramReactionPolicy.chosen(full);if(!chosen.isEmpty())rows.add(new Row(message,chosen));later(this::next);return;}
            NiagramReactionPolicy.Merge merge=NiagramReactionPolicy.merge(full,NiagramReactionPolicy.fromQuick(quick),host.userLimit(),host.uniqueLimit(),host.canSend());
            if(merge.decision==NiagramReactionPolicy.Decision.INCOMPLETE){halt("incomplete_reactions");return;}
            if(merge.decision!=NiagramReactionPolicy.Decision.ADD){if(merge.decision==NiagramReactionPolicy.Decision.ALREADY)already++;else skipped++;later(this::next);return;}
            TLRPC.TL_messages_sendReaction q=new TLRPC.TL_messages_sendReaction();q.peer=host.peer();q.msg_id=message.id;q.flags=1;q.reaction.addAll(merge.reactions);
            later(()->query(q,(response,error)->{
                if(!(response instanceof TLRPC.Updates)){halt("unconfirmed_send");return;}
                host.accept((TLRPC.Updates)response);
                later(()->read(message,after->{
                    ArrayList<String> expected=new ArrayList<>();for(TLRPC.Reaction r:merge.reactions)expected.add(NiagramReactionPolicy.key(r));
                    if(!expected.equals(NiagramReactionPolicy.chosen(after))){halt("concurrent_or_unconfirmed");return;}
                    sendPending=false;added++;later(this::next);
                }));
            }));
        });
    }
    private interface Full {void accept(TLRPC.TL_messageReactions reactions);}
    private void read(TLRPC.Message message,Full callback){
        TLRPC.TL_messages_getMessagesReactions q=new TLRPC.TL_messages_getMessagesReactions();q.peer=host.peer();q.id.add(message.id);
        query(q,(response,error)->{
            TLRPC.TL_messageReactions full=full(response,host.dialog(),host.topic(),message.id);
            if(full==null||full.min){halt("incomplete_reactions");return;}
            host.accept((TLRPC.Updates)response);callback.accept(full);
        });
    }
    public static TLRPC.TL_messageReactions full(TLObject response,long dialog,int topic,int mid){
        if(!(response instanceof TLRPC.Updates))return null;TLRPC.Updates updates=(TLRPC.Updates)response;
        ArrayList<TLRPC.Update> values=new ArrayList<>(updates.updates);if(updates.update!=null)values.add(updates.update);
        TLRPC.TL_messageReactions found=null;
        for(TLRPC.Update u:values)if(u instanceof TL_update.TL_updateMessageReactions){
            TL_update.TL_updateMessageReactions r=(TL_update.TL_updateMessageReactions)u;
            if(DialogObject.getPeerDialogId(r.peer)==dialog&&r.msg_id==mid){
                if(found!=null||r.saved_peer_id!=null||topic>0&&r.top_msg_id!=0&&r.top_msg_id!=topic)return null;found=r.reactions;
            }
        }
        return found;
    }
    public static final class NativeHost implements Host {
        private final NiagramReactionScope scope;
        public NativeHost(NiagramReactionScope scope){this.scope=scope;}
        public boolean current(){return scope.current();}public int account(){return scope.account;}public long dialog(){return scope.dialog;}public int topic(){return scope.topic;}
        public String quick(){return MediaDataController.getInstance(scope.account).getDoubleTapReaction();}
        public boolean canSend(){return scope.canSend(NiagramReactionPolicy.fromQuick(quick()));}
        public TLRPC.InputPeer peer(){return MessagesController.getInstance(scope.account).getInputPeer(scope.dialog);}
        public int userLimit(){return MessagesController.getInstance(scope.account).getMaxUserReactionsCount();}
        public int uniqueLimit(){return MessagesController.getInstance(scope.account).getChatMaxUniqReactions(scope.dialog);}
        public boolean eligible(TLRPC.Message m){
            if(m==null||m.id<=0||MessageObject.getDialogId(m)!=scope.dialog||!(m instanceof TLRPC.TL_message)
                    ||m.niagramMarkedOncePhoto||m.niagramMarkedEncryptedCache||m.ttl!=0||m.ttl_period!=0||m.destroyTime!=0||m.media!=null&&m.media.ttl_seconds!=0
                    ||m.fwd_from!=null&&m.fwd_from.saved_from_peer!=null&&DialogObject.getPeerDialogId(m.fwd_from.saved_from_peer)!=scope.dialog)return false;
            if(scope.topic>0&&MessageObject.getTopicId(scope.account,m,true)!=scope.topic)return false;
            MessageObject nativeMessage=new MessageObject(scope.account,m,false,false);
            return nativeMessage.canSetReaction()&&!nativeMessage.isExpiredStory();
        }
        public TLRPC.Message primary(ArrayList<TLRPC.Message> group){
            MessageObject.GroupedMessages nativeGroup=new MessageObject.GroupedMessages();
            for(TLRPC.Message m:group){if(!eligible(m))return null;nativeGroup.messages.add(new MessageObject(scope.account,m,false,false));}
            MessageObject primary=nativeGroup.findPrimaryMessageObject();return primary==null?null:primary.messageOwner;
        }
        public int send(NiagramReactionRpc request,BooleanSupplier live,Reply callback){
            synchronized(NiagramRestrictedAccess.class){
                if(!current()||request.dialog!=scope.dialog||request.topic!=scope.topic||!NiagramRestrictedTransport.issueReaction(request,scope.account,scope.token,()->current()&&live.getAsBoolean()&&(request.kind!=NiagramReactionRpc.Kind.SEND||canSend())))throw new IllegalStateException("Reaction lease");
                return ConnectionsManager.getInstance(scope.account).sendRequest(request,(response,error)->{retire(request);callback.done(response,error);},ConnectionsManager.RequestFlagFailOnServerErrors);
            }
        }
        public void retire(NiagramReactionRpc request){NiagramRestrictedTransport.retireReaction(request);}
        public void cancel(int id){ConnectionsManager.getInstance(scope.account).cancelRequest(id,true);}
        public void post(Runnable task){AndroidUtilities.runOnUIThread(task);}public void later(Runnable task,long delay){AndroidUtilities.runOnUIThread(task,delay);}
        public void accept(TLRPC.Updates updates){synchronized(NiagramRestrictedAccess.class){if(current())MessagesController.getInstance(scope.account).processUpdates(updates,false);}}
    }
}

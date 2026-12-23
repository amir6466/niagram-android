package org.telegram.messenger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.function.BooleanSupplier;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

/** Explicit native own-message deletion, one search and one acknowledged native batch at a time. */
public final class NiagramXfDeleteOwn {
    private NiagramXfDeleteOwn(){}
    public interface Progress{void update(int deleted,int scanned,boolean done,String error);}
    public static boolean identity(TLRPC.Message message,long owner,long dialog,int cutoff,int offset){
        return message!=null&&message.id>0&&(offset==0||message.id<offset)&&MessageObject.getDialogId(message)==dialog
                &&message.from_id!=null&&message.from_id.user_id==owner&&message.out&&!message.post&&message.date>0&&message.date<cutoff;
    }
    public static final class Session{
        private final int account,login,cutoff;private final long owner,dialog;private final TLRPC.Chat chat;private final BooleanSupplier host;private final Progress progress;private final NiagramRestrictedAccess.Token token;
        private boolean started,canceled,finished;private int searchRequest,offset,deleted,scanned;
        public Session(int account,long dialog,TLRPC.Chat chat,int cutoff,BooleanSupplier host,Progress progress){
            this.account=account;this.dialog=dialog;this.chat=chat;this.cutoff=cutoff;this.host=host;this.progress=progress;UserConfig user=UserConfig.getInstance(account);owner=user.getClientUserId();login=user.loginTime;token=NiagramRestrictedAccess.capture(account);
        }
        public boolean active(){return started&&!canceled&&!finished;}
        private boolean live(){UserConfig user=UserConfig.getInstance(account);return !canceled&&!finished&&owner>0&&user.isClientActivated()&&user.getClientUserId()==owner&&user.loginTime==login&&UserConfig.selectedAccount==account&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&host!=null&&host.getAsBoolean()&&supported();}
        private boolean supported(){return cutoff>0&&dialog<0&&chat!=null&&chat.id==-dialog&&!ChatObject.isNotInChat(chat)&&(chat.megagroup||!ChatObject.isChannel(chat));}
        public void start(){if(started)return;started=true;if(!live()){stop("Unavailable account or chat");return;}search();}
        public void cancel(){canceled=true;if(searchRequest!=0){ConnectionsManager.getInstance(account).cancelRequest(searchRequest,true);searchRequest=0;}}
        private void stop(String error){if(finished||canceled)return;finished=true;progress.update(deleted,scanned,true,error);}
        private void search(){
            if(!live()){cancel();return;}
            TLRPC.TL_messages_search request=new TLRPC.TL_messages_search();request.peer=MessagesController.getInstance(account).getInputPeer(dialog);request.from_id=MessagesController.getInstance(account).getInputPeer(owner);request.flags|=1;request.limit=100;request.q="";request.filter=new TLRPC.TL_inputMessagesFilterEmpty();request.max_date=cutoff;request.offset_id=offset;request.hash=0;
            final int requestedOffset=offset;
            searchRequest=ConnectionsManager.getInstance(account).sendRequest(request,(response,error)->AndroidUtilities.runOnUIThread(()->{
                searchRequest=0;if(!live()){cancel();return;}if(error!=null){stop(error.text);return;}
                if(!(response instanceof TLRPC.messages_Messages)||response instanceof TLRPC.TL_messages_messagesNotModified){stop("Unexpected search response");return;}
                TLRPC.messages_Messages result=(TLRPC.messages_Messages)response;
                if(result.messages.isEmpty()){stop(null);return;}
                if(result.messages.size()>100){stop("Invalid search page");return;}
                ArrayList<Integer> batch=new ArrayList<>();HashSet<Integer> pageIds=new HashSet<>();int next=requestedOffset==0?Integer.MAX_VALUE:requestedOffset;
                for(TLRPC.Message message:result.messages){
                    if(message==null||message.id<=0||MessageObject.getDialogId(message)!=dialog||!pageIds.add(message.id)||requestedOffset!=0&&message.id>=requestedOffset){stop("Invalid search cursor or peer");return;}
                    next=Math.min(next,message.id);scanned++;
                    if(!identity(message,owner,dialog,cutoff,requestedOffset)||!MessageObject.canDeleteMessage(account,false,message,chat))continue;
                    MessageObject object=new MessageObject(account,message,false,false);
                    if(!NiagramXfTranslator.ordinary(account,object))continue;
                    batch.add(message.id);
                }
                if(next<=0||next==Integer.MAX_VALUE||requestedOffset!=0&&next>=requestedOffset){stop("Search made no progress");return;}
                offset=next;final boolean last=result.messages.size()<100;
                if(batch.isEmpty()){progress.update(deleted,scanned,false,null);if(last)stop(null);else AndroidUtilities.runOnUIThread(this::search,750);return;}
                if(!live()){cancel();return;}
                MessagesController.getInstance(account).deleteNiagramOwnBatch(batch,dialog,(deletedResponse,deleteError)->AndroidUtilities.runOnUIThread(()->{
                    if(!live()){cancel();return;}if(deleteError!=null){stop(deleteError.text);return;}
                    if(!(deletedResponse instanceof TLRPC.TL_messages_affectedMessages)){stop("Unexpected deletion response");return;}
                    deleted+=batch.size();progress.update(deleted,scanned,false,null);if(last)stop(null);else AndroidUtilities.runOnUIThread(this::search,750);
                }));
            }),ConnectionsManager.RequestFlagFailOnServerErrors);
        }
    }
}

package com.exteragram.messenger.utils.network;
import java.util.concurrent.atomic.AtomicBoolean;
import org.telegram.messenger.*;
import org.telegram.tgnet.*;
/** Public donor metadata, pinned by channel ID and by the initiating Niagram identity. */
public final class RemoteUtils {
 public static final long CHANNEL_ID=3499386246L;public static final String CHANNEL="nagram_fork_remote_metadata";
 public static void searchMessages(String q,TLRPC.MessagesFilter filter,Utilities.Callback2<TLRPC.messages_Messages,TLRPC.TL_error> cb,int timeout){searchMessages(50,q,filter,cb,timeout);}
 public static void searchMessages(int limit,String query,TLRPC.MessagesFilter filter,Utilities.Callback2<TLRPC.messages_Messages,TLRPC.TL_error> cb,int timeout){
  final int account=UserConfig.selectedAccount,login=UserConfig.getInstance(account).loginTime;final long uid=UserConfig.getInstance(account).getClientUserId();final AtomicBoolean finished=new AtomicBoolean();final int[] request={0};final Runnable[] alarm={null};
  java.util.function.BooleanSupplier live=()->NiagramPluginScope.live()&&account==UserConfig.selectedAccount&&UserConfig.getInstance(account).getClientUserId()==uid&&UserConfig.getInstance(account).loginTime==login;
  Utilities.Callback2<TLRPC.messages_Messages,TLRPC.TL_error> complete=(result,error)->AndroidUtilities.runOnUIThread(()->{if(!finished.compareAndSet(false,true))return;if(alarm[0]!=null)AndroidUtilities.cancelRunOnUIThread(alarm[0]);if(live.getAsBoolean())cb.run(result,error);});
  if(!live.getAsBoolean())return;ConnectionsManager cm=ConnectionsManager.getInstance(account);MessagesController mc=MessagesController.getInstance(account);
  Runnable send=()->{if(!live.getAsBoolean()||finished.get())return;TLRPC.TL_messages_search r=new TLRPC.TL_messages_search();r.peer=mc.getInputPeer(-CHANNEL_ID);r.q=query;r.limit=Math.min(50,Math.max(1,limit));r.filter=filter;if(r.peer==null||r.peer.access_hash==0){TLRPC.TL_error e=new TLRPC.TL_error();e.code=400;e.text="CHANNEL_ID_MISMATCH";complete.run(null,e);return;}request[0]=cm.sendRequest(r,(response,error)->{if(response instanceof TLRPC.messages_Messages)complete.run((TLRPC.messages_Messages)response,error);else complete.run(null,error);});};
  alarm[0]=()->{cm.cancelRequest(request[0],true);TLRPC.TL_error e=new TLRPC.TL_error();e.code=408;e.text="REQUEST_TIMEOUT";complete.run(null,e);};AndroidUtilities.runOnUIThread(alarm[0],Math.max(1000,Math.min(15000,timeout)));
  TLRPC.InputPeer peer=mc.getInputPeer(-CHANNEL_ID);if(peer!=null&&peer.access_hash!=0){send.run();return;}
  TLRPC.TL_contacts_resolveUsername resolve=new TLRPC.TL_contacts_resolveUsername();resolve.username=CHANNEL;request[0]=cm.sendRequest(resolve,(response,error)->AndroidUtilities.runOnUIThread(()->{if(!live.getAsBoolean()||finished.get())return;if(error!=null||!(response instanceof TLRPC.TL_contacts_resolvedPeer)){complete.run(null,error);return;}TLRPC.TL_contacts_resolvedPeer r=(TLRPC.TL_contacts_resolvedPeer)response;boolean match=false;for(TLRPC.Chat c:r.chats)if(c.id==CHANNEL_ID)match=true;if(!match){TLRPC.TL_error e=new TLRPC.TL_error();e.code=400;e.text="CHANNEL_ID_MISMATCH";complete.run(null,e);return;}mc.putUsers(r.users,false);mc.putChats(r.chats,false);send.run();}));
 }
 private RemoteUtils(){}
}

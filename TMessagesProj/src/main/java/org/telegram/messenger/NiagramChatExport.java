package org.telegram.messenger;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.telegram.tgnet.*;
import org.telegram.ui.ActionBar.BaseFragment;

/** One foreground chat export. Network reads use the ordinary authenticated MTProto path. */
public final class NiagramChatExport implements NiagramChatExportArchive.Guard {
    public static final int SAVE_REQUEST=38181;
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"NiagramChatExport");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private final BaseFragment fragment;
    private final int account;
    private final long dialog,topic,merged;
    private final String title;
    private final BooleanSupplier scope;
    private final NiagramRestrictedAccess.Token token;
    private final NiagramChatExportArchive.Config config;
    private final ArrayList<ArrayList<File>> sources=new ArrayList<>();
    private final ArrayList<File> owned=new ArrayList<>();
    private volatile boolean cancelled,picker,finished;
    private volatile int request;
    private File directory,archive;
    private int sourceIndex;
    private NiagramChatExportCursor cursor;
    private org.telegram.ui.ActionBar.AlertDialog progress;
    private NiagramChatExportArchive.Stats stats;
    private final Runnable heartbeat=new Runnable(){public void run(){if(finished)return;try{check();}catch(Exception e){cancel();return;}AndroidUtilities.runOnUIThread(this,250);}};

    public static boolean available(int account,long dialog,long topic){return topic>=0&&topic<=Integer.MAX_VALUE&&NiagramRestrictedAccess.canExport(account,dialog);}
    public NiagramChatExport(BaseFragment fragment,long dialog,long topic,long merged,String title,NiagramChatExportArchive.Config config,BooleanSupplier scope){
        this.fragment=fragment;account=fragment.getCurrentAccount();this.dialog=dialog;this.topic=topic;
        this.merged=topic==0&&config.includeMigrated?merged:0;this.title=title==null?"":title;this.config=config;this.scope=scope;
        token=NiagramRestrictedAccess.capture(account);check();
        if(this.merged!=0&&!NiagramRestrictedAccess.canExport(account,this.merged))throw new IllegalStateException("History unavailable");
    }
    public void start(){
        check();progress=new org.telegram.ui.ActionBar.AlertDialog(fragment.getParentActivity(),3);
        progress.setCanCancel(true);progress.setOnCancelListener(d->cancel());fragment.showDialog(progress);
        AndroidUtilities.runOnUIThread(heartbeat,250);
        WORKER.execute(()->{try{
            check();File parent=ApplicationLoader.applicationContext.getCacheDir();
            directory=new File(parent,"niagram-chat-export-"+UUID.randomUUID());
            if(!directory.mkdir())throw new IOException("Temporary directory unavailable");
            archive=own("chat-export.zip");sources.add(new ArrayList<>());if(merged!=0)sources.add(new ArrayList<>());
            AndroidUtilities.runOnUIThread(()->{if(!cancelled)beginSource();else cleanupAsync();});
        }catch(Exception e){fail(e);}});
    }
    public void onPause(){if(!picker)cancel();}
    public void cancel(){
        if(finished)return;cancelled=true;finished=true;
        int pending=request;request=0;if(pending!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(pending,true);
        dismiss();cleanupAsync();
    }
    private void dismiss(){AndroidUtilities.runOnUIThread(()->{if(finished||cancelled)AndroidUtilities.cancelRunOnUIThread(heartbeat);if(progress!=null){progress.dismiss();progress=null;}});}
    @Override public void check(){
        if(cancelled||finished||Thread.currentThread().isInterrupted()||!scope.getAsBoolean()
                ||!NiagramRestrictedAccess.current(token)||!NiagramRestrictedAccess.canExport(account,dialog)
                ||merged!=0&&!NiagramRestrictedAccess.canExport(account,merged))throw new IllegalStateException("Export session changed");
    }
    @Override public void check(NiagramChatExportArchive.Message message){
        check();if(!message.ordinary||message.id<=0||(message.dialog!=dialog&&message.dialog!=merged))throw new IllegalStateException("Message unavailable");
        for(long peer:message.peerProof)if(!NiagramRestrictedAccess.canExport(account,peer))throw new IllegalStateException("Protected source");
    }
    private synchronized File own(String name)throws IOException {
        if(directory==null||!directory.isDirectory()||!name.matches("[a-zA-Z0-9._-]+"))throw new IOException("Temporary file unavailable");
        File file=new File(directory,name);if(!file.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile()))throw new IOException("Temporary path");
        if(file.exists())throw new IOException("Temporary file already exists");owned.add(file);return file;
    }
    private void beginSource(){
        try{check();long peer=sourceIndex==0?dialog:merged;cursor=new NiagramChatExportCursor(peer,sourceIndex==0?topic:0,config.fromDate,config.toDate);page();}catch(Exception e){fail(e);}
    }
    private void page(){
        try{
            check();TLRPC.InputPeer peer=MessagesController.getInstance(account).getInputPeer(cursor.dialog);
            if(peer==null||peer instanceof TLRPC.TL_inputPeerEmpty)throw new IOException("History peer unavailable");
            TLObject query;
            if(cursor.topic!=0){TLRPC.TL_messages_getReplies q=new TLRPC.TL_messages_getReplies();q.peer=peer;q.msg_id=(int)cursor.topic;q.limit=100;q.offset_id=cursor.before();q.offset_date=cursor.before()==0&&config.toDate<Integer.MAX_VALUE?config.toDate+1:0;query=q;}
            else{TLRPC.TL_messages_getHistory q=new TLRPC.TL_messages_getHistory();q.peer=peer;q.limit=100;q.offset_id=cursor.before();q.offset_date=cursor.before()==0&&config.toDate<Integer.MAX_VALUE?config.toDate+1:0;query=q;}
            request=AccountInstance.getInstance(account).getConnectionsManager().sendRequest(query,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;try{check();
                    if(error!=null)throw new IOException(error.text!=null&&error.text.startsWith("FLOOD_WAIT")?"Telegram requested a wait. Export stopped.":"Telegram history request failed.");
                    if(!(response instanceof TLRPC.messages_Messages))throw new IOException("Unexpected Telegram history response");
                    TLRPC.messages_Messages history=(TLRPC.messages_Messages)response;
                    MessagesController.getInstance(account).putUsers(history.users,false);MessagesController.getInstance(account).putChats(history.chats,false);
                    ArrayList<NiagramChatExportCursor.Row> rows=new ArrayList<>();ArrayList<NiagramChatExportArchive.Message> messages=new ArrayList<>();
                    for(TLRPC.Message nativeMessage:history.messages){
                        if(nativeMessage==null||nativeMessage.id<=0)throw new IOException("Unexpected message ID");
                        long did=MessageObject.getDialogId(nativeMessage);long messageTopic=MessageObject.getTopicId(account,nativeMessage,true);
                        NiagramChatExportCursor.Row row=new NiagramChatExportCursor.Row(nativeMessage.id,nativeMessage.date,did,messageTopic);rows.add(row);
                        if(cursor.selected(row)&&ordinary(nativeMessage)){NiagramChatExportArchive.Message value=convert(nativeMessage);check(value);messages.add(value);}
                    }
                    cursor.accept(rows);
                    WORKER.execute(()->{try{check();if(!messages.isEmpty()){File page=own("source-"+sourceIndex+"-page-"+sources.get(sourceIndex).size()+".bin");NiagramChatExportArchive.writePage(page,messages,this);sources.get(sourceIndex).add(page);}AndroidUtilities.runOnUIThread(()->{try{check();if(cursor.done()){sourceIndex++;if(sourceIndex<sources.size())beginSource();else makeArchive();}else page();}catch(Exception e){fail(e);}});}catch(Exception e){fail(e);}});
                }catch(Exception e){fail(e);}
            }));
        }catch(Exception e){fail(e);}
    }
    private boolean ordinary(TLRPC.Message m){
        if(!(m instanceof TLRPC.TL_message||m instanceof TLRPC.TL_messageService)||m.id<=0||m.peer_id==null||m.noforwards||m.ttl!=0||m.ttl_period!=0||m.destroyTime!=0||m.destroyTimeMillis!=0||m.niagramMarkedEncryptedCache||m.niagramMarkedOncePhoto)return false;
        if(m.media!=null&&(m.media.ttl_seconds!=0||m.media instanceof TLRPC.TL_messageMediaPaidMedia||m.media instanceof TLRPC.TL_messageMediaUnsupported))return false;
        for(long peer:proof(m))if(!NiagramRestrictedAccess.canExport(account,peer))return false;
        return true;
    }
    private long[] proof(TLRPC.Message m){
        LinkedHashSet<Long> peers=new LinkedHashSet<>();peers.add(MessageObject.getDialogId(m));
        if(m.fwd_from!=null){if(m.fwd_from.from_id!=null)peers.add(DialogObject.getPeerDialogId(m.fwd_from.from_id));if(m.fwd_from.saved_from_peer!=null)peers.add(DialogObject.getPeerDialogId(m.fwd_from.saved_from_peer));}
        if(m.saved_peer_id!=null)peers.add(DialogObject.getPeerDialogId(m.saved_peer_id));
        if(m.reply_to!=null&&m.reply_to.reply_to_peer_id!=null)peers.add(DialogObject.getPeerDialogId(m.reply_to.reply_to_peer_id));
        long[] result=new long[peers.size()];int i=0;for(long peer:peers)result[i++]=peer;return result;
    }
    private NiagramChatExportArchive.Message convert(TLRPC.Message m){
        NiagramChatExportArchive.Message value=new NiagramChatExportArchive.Message();value.dialog=MessageObject.getDialogId(m);value.id=m.id;value.date=m.date;
        value.author=m.from_id==null?0:DialogObject.getPeerDialogId(m.from_id);value.authorName=name(value.author);
        value.text=m.message==null?"":m.message;value.kind=m instanceof TLRPC.TL_messageService?"service":"message";value.reply=m.reply_to==null?0:m.reply_to.reply_to_msg_id;
        value.ordinary=true;value.peerProof=proof(m);
        if(m.entities!=null)for(TLRPC.MessageEntity nativeEntity:m.entities){NiagramChatExportArchive.Entity e=new NiagramChatExportArchive.Entity();e.type=NiagramChatExportTypes.entity(nativeEntity);e.offset=nativeEntity.offset;e.length=nativeEntity.length;e.value=nativeEntity.url==null?"":nativeEntity.url;value.entities.add(e);}
        MessageObject object=new MessageObject(account,m,false,false);
        if(m instanceof TLRPC.TL_messageService&&object.messageText!=null)value.text=object.messageText.toString();
        TLRPC.Document document=object.getDocument();TLRPC.PhotoSize photo=photo(m);
        if(document!=null){value.category=object.isVideo()||object.isRoundVideo()||object.isGif()?NiagramChatExportArchive.VIDEO:object.isVoice()||object.isMusic()?NiagramChatExportArchive.AUDIO:NiagramChatExportArchive.FILE;value.fileBytes=document.size;value.fileName=FileLoader.getDocumentFileName(document);value.extension=FileLoader.getFileExtension(new File(value.fileName));value.mediaKind=value.category==2?"video":value.category==4?"audio":"file";}
        else if(photo!=null){value.category=NiagramChatExportArchive.PHOTO;value.fileBytes=photo.size;value.extension="jpg";value.mediaKind="photo";}
        else if(m.media!=null&&!(m.media instanceof TLRPC.TL_messageMediaEmpty))value.mediaKind=NiagramChatExportTypes.media(m.media);
        SerializedData data=new SerializedData(m.getObjectSize());try{m.serializeToStream(data);value.nativeMessage=data.toByteArray();}finally{data.cleanup();}return value;
    }
    private String name(long peer){if(peer>0){TLRPC.User user=MessagesController.getInstance(account).getUser(peer);return user==null?Long.toString(peer):UserObject.getUserName(user);}if(peer<0){TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-peer);return chat==null?Long.toString(peer):chat.title;}return "";}
    private static TLRPC.PhotoSize photo(TLRPC.Message m){return m.media!=null&&m.media instanceof TLRPC.TL_messageMediaPhoto&&m.media.photo!=null?FileLoader.getClosestPhotoSizeWithSize(m.media.photo.sizes,AndroidUtilities.getPhotoSize(true),false,null,true):null;}
    private TLRPC.Message nativeMessage(NiagramChatExportArchive.Message value)throws IOException {
        SerializedData data=new SerializedData(value.nativeMessage);try{TLRPC.Message result=TLRPC.Message.TLdeserialize(data,data.readInt32(true),true);if(result==null||!ordinary(result)||result.id!=value.id||MessageObject.getDialogId(result)!=value.dialog)throw new IOException("Media source changed");return result;}finally{data.cleanup();}
    }
    private File asset(NiagramChatExportArchive.Message value)throws Exception {
        check(value);TLRPC.Message m=nativeMessage(value);FileLoader loader=FileLoader.getInstance(account);File local=loader.getPathToMessage(m);
        if(local!=null&&local.isFile())return local;
        if(!config.downloadMissing)return null;
        TLRPC.Document document=MessageObject.getDocument(m);TLRPC.PhotoSize photo=photo(m);
        CountDownLatch started=new CountDownLatch(1);java.util.concurrent.atomic.AtomicReference<Exception> startError=new java.util.concurrent.atomic.AtomicReference<>();
        AndroidUtilities.runOnUIThread(()->{try{check(value);if(document!=null)loader.loadFile(document,new MessageObject(account,m,false,false),FileLoader.PRIORITY_LOW,0);else if(photo!=null)loader.loadFile(ImageLocation.getForPhoto(photo,m.media.photo),new MessageObject(account,m,false,false),null,FileLoader.PRIORITY_LOW,0);}catch(Exception e){startError.set(e);}finally{started.countDown();}});
        long until=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        while(System.nanoTime()<until){check(value);if(started.await(100,TimeUnit.MILLISECONDS)){if(startError.get()!=null)throw startError.get();local=loader.getPathToMessage(m);if(local!=null&&local.isFile())return local;Thread.sleep(100);}}
        throw new IOException("Media download timed out. Export stopped.");
    }
    private void makeArchive(){
        WORKER.execute(()->{try{check();stats=NiagramChatExportArchive.writeArchive(archive,title,config,sources,this,this::asset,count->check());check();AndroidUtilities.runOnUIThread(this::offerSave);}catch(Exception e){fail(e);}});
    }
    private void offerSave(){
        try{check();dismiss();Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("application/zip");intent.putExtra(Intent.EXTRA_TITLE,"Niagram-chat-export.zip");picker=true;fragment.startActivityForResult(intent,SAVE_REQUEST);}catch(Exception e){picker=false;fail(e);}
    }
    public boolean onActivityResult(int requestCode,int resultCode,Intent data){
        if(requestCode!=SAVE_REQUEST||!picker)return false;
        picker=false;if(resultCode!=Activity.RESULT_OK||data==null||data.getData()==null){cancel();return true;}
        Uri destination=data.getData();if(!"content".equals(destination.getScheme())){fail(new IOException("Save location unavailable"));return true;}
        try{check();}catch(Exception e){cancel();return true;}
        WORKER.execute(()->{boolean opened=false;try{
            check();try(InputStream input=new BufferedInputStream(new FileInputStream(archive))){
                OutputStream output=ApplicationLoader.applicationContext.getContentResolver().openOutputStream(destination,"w");
                if(output==null)throw new IOException("Save location unavailable");opened=true;
                try{NiagramChatExportTransfer.copy(input,output,archive.length(),this::check,NiagramRestrictedAccess.class);}
                finally{synchronized(NiagramRestrictedAccess.class){try{output.close();}finally{check();}}}
            }
            synchronized(NiagramRestrictedAccess.class){check();finished=true;}
            dismiss();cleanupOwned();AndroidUtilities.runOnUIThread(()->{if(scope.getAsBoolean()&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.canExport(account,dialog))Toast.makeText(fragment.getParentActivity(),String.format(Locale.getDefault(),NiagramChatExportOptions.text("saved"),stats.messages,stats.assets,stats.missing+stats.excludedAssets),Toast.LENGTH_LONG).show();});
        }catch(Exception e){boolean partial=false;if(opened)try{partial=!DocumentsContract.deleteDocument(ApplicationLoader.applicationContext.getContentResolver(),destination);}catch(Exception ignored){partial=true;}fail(e,partial);}});return true;
    }
    private void fail(Exception error){fail(error,false);}
    private void fail(Exception error,boolean partial){
        if(cancelled||finished){cleanupAsync();if(partial)AndroidUtilities.runOnUIThread(()->{if(fragment.getParentActivity()!=null)Toast.makeText(fragment.getParentActivity(),NiagramChatExportOptions.text("partial"),Toast.LENGTH_LONG).show();});return;}cancelled=true;finished=true;int pending=request;request=0;if(pending!=0)AccountInstance.getInstance(account).getConnectionsManager().cancelRequest(pending,true);dismiss();cleanupAsync();
        AndroidUtilities.runOnUIThread(()->{if(fragment.getParentActivity()!=null)Toast.makeText(fragment.getParentActivity(),NiagramChatExportOptions.text(partial?"partial":error.getMessage()!=null&&error.getMessage().startsWith("Telegram requested a wait")?"flood":"failed"),Toast.LENGTH_LONG).show();});
    }
    private void cleanupAsync(){WORKER.execute(this::cleanupOwned);}
    private synchronized void cleanupOwned(){
        // Only the exact files allocated by this job; never recurse through Telegram media caches.
        for(File file:owned)try{if(directory!=null&&file.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile()))file.delete();}catch(IOException ignored){}
        if(directory!=null){String[] remaining=directory.list();if(remaining!=null&&remaining.length==0)directory.delete();}
    }
}

package org.telegram.messenger;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.ArrayList;
import org.telegram.tgnet.TLRPC;

/** Ordinary removed-dialog metadata in the canonical Moments DB; never restores a native dialog. */
public final class NiagramXfDeletedDialogs {
    public static final String DDL="CREATE TABLE IF NOT EXISTS deleted_dialogs (sequence INTEGER PRIMARY KEY AUTOINCREMENT,dialog INTEGER NOT NULL UNIQUE,peer INTEGER NOT NULL,folder INTEGER NOT NULL,top_mid INTEGER NOT NULL,last_date INTEGER NOT NULL,flags INTEGER NOT NULL,observed_at INTEGER NOT NULL,origin INTEGER NOT NULL DEFAULT 0)";
    private static final class Worker {static final DispatchQueue QUEUE=new DispatchQueue("Niagram-XF-dialog-metadata");}
    private NiagramXfDeletedDialogs(){}

    public static void observed(int account,TLRPC.Dialog dialog,int first,int onlyHistory){
        if(first!=1||onlyHistory!=3||dialog==null||!(dialog instanceof TLRPC.TL_dialog)||dialog.isFolder||dialog.ttl_period!=0)return;
        NiagramXfMoments.Owner owner=new NiagramXfMoments.Owner(account);
        if(!owner.live()||!NiagramDeletedMessages.isEnabled(account))return;
        long id=dialog.id;
        if(id==777000||id==UserObject.VERIFY||!NiagramXfHistoryTransfer.metadataDialog(id)||dialog.peer==null||DialogObject.getPeerDialogId(dialog.peer)!=id)return;
        MessagesController controller=MessagesController.getInstance(account);
        if(controller.isPeerNoForwards(id)||id>0&&controller.getUser(id)==null||id<0&&controller.getChat(-id)==null||!NiagramXfSavePolicy.allowedDialog(account,id))return;
        ArrayList<MessageObject> cached=controller.dialogMessage.get(id);if(cached!=null)for(MessageObject message:cached)if(!NiagramXfMoments.ordinary(message))return;
        NiagramXfHistoryTransfer.Dialog item=new NiagramXfHistoryTransfer.Dialog();item.dialog=id;item.peer=Math.abs(id);item.folder=dialog.folder_id;item.top=dialog.top_message;item.lastDate=dialog.last_message_date;item.flags=dialog.flags;item.observed=System.currentTimeMillis()/1000;
        try{NiagramXfHistoryTransfer.validateDialog(item,item.observed);}catch(IllegalArgumentException invalid){return;}
        long generation=NiagramXfHistory.epoch(owner);NiagramDeletedMessages.Revision archive=NiagramDeletedMessages.revision(account,owner.uid,owner.login);if(archive==null)return;
        NiagramXfHistory.submit(owner,null,generation,db->{
            if(!owner.live()||generation!=NiagramXfHistory.epoch(owner)||!archive.current()||!NiagramDeletedMessages.isEnabled(account)||!NiagramXfSavePolicy.allowedDialog(account,id)||controller.isPeerNoForwards(id))return;
            db.beginTransaction();try{write(db,item,false);db.execSQL("DELETE FROM deleted_dialogs WHERE sequence IN (SELECT sequence FROM deleted_dialogs ORDER BY sequence DESC LIMIT -1 OFFSET "+NiagramXfHistory.MAX_EVENTS+")");db.setTransactionSuccessful();}finally{db.endTransaction();}
        });
    }
    private static void write(SQLiteDatabase db,NiagramXfHistoryTransfer.Dialog item,boolean imported){
        ContentValues v=new ContentValues();v.put("dialog",item.dialog);v.put("peer",item.peer);v.put("folder",item.folder);v.put("top_mid",item.top);v.put("last_date",item.lastDate);v.put("flags",item.flags);v.put("observed_at",item.observed);v.put("origin",imported?1:0);
        if(imported)db.insertOrThrow("deleted_dialogs",null,v);else if(db.insertWithOnConflict("deleted_dialogs",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)throw new IllegalStateException("Metadata write unavailable");
    }
    private static NiagramXfHistoryTransfer.Dialog item(Cursor c,int offset){
        NiagramXfHistoryTransfer.Dialog d=new NiagramXfHistoryTransfer.Dialog();d.dialog=c.getLong(offset);d.peer=c.getLong(offset+1);d.folder=c.getInt(offset+2);d.top=c.getInt(offset+3);d.lastDate=c.getLong(offset+4);d.flags=c.getInt(offset+5);d.observed=c.getLong(offset+6);return d;
    }
    static void snapshot(SQLiteDatabase db,NiagramXfHistoryTransfer.Data data){
        try(Cursor c=db.rawQuery("SELECT dialog,peer,folder,top_mid,last_date,flags,observed_at FROM deleted_dialogs ORDER BY sequence LIMIT "+(NiagramXfHistory.MAX_EVENTS+1),null)){while(c.moveToNext()){if(data.dialogs.size()==NiagramXfHistory.MAX_EVENTS)throw new IllegalStateException("Dialog backup count bound");data.dialogs.add(item(c,0));}}
    }
    static void restore(SQLiteDatabase db,NiagramXfHistoryTransfer.Data data){
        long now=System.currentTimeMillis()/1000;
        for(NiagramXfHistoryTransfer.Dialog d:data.dialogs){NiagramXfHistoryTransfer.validateDialog(d,now);boolean existing;try(Cursor c=db.rawQuery("SELECT 1 FROM deleted_dialogs WHERE dialog=?",new String[]{Long.toString(d.dialog)})){existing=c.moveToFirst();}if(!existing)write(db,d,true);}
        try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM deleted_dialogs",null)){c.moveToFirst();if(c.getLong(0)>NiagramXfHistory.MAX_EVENTS)throw new IllegalArgumentException("Merged deleted-dialog metadata exceeds bound");}
    }
    public static final class Row {public long sequence;public NiagramXfHistoryTransfer.Dialog metadata;public boolean imported;}
    public static final class Page {public final ArrayList<Row> rows=new ArrayList<>();public long next;}
    public static void load(NiagramXfMoments.Owner owner,long before,Utilities.Callback<Page> callback){
        long generation=NiagramXfHistory.epoch(owner);
        Worker.QUEUE.postRunnable(()->{Page result=new Page();SQLiteDatabase db=null;try{synchronized(NiagramXfHistory.LOCK){if(!owner.live()||generation!=NiagramXfHistory.epoch(owner))return;
            if(NiagramXfHistory.file(owner).isFile()){db=NiagramXfHistory.open(owner);try(Cursor c=db.rawQuery("SELECT sequence,dialog,peer,folder,top_mid,last_date,flags,observed_at,origin FROM deleted_dialogs WHERE sequence<? ORDER BY sequence DESC LIMIT 51",new String[]{Long.toString(before<=0?Long.MAX_VALUE:before)})){while(c.moveToNext()){if(result.rows.size()==50){result.next=result.rows.get(49).sequence;break;}Row row=new Row();row.sequence=c.getLong(0);row.metadata=item(c,1);row.imported=c.getInt(8)!=0;result.rows.add(row);}}}
        }}catch(Exception unavailable){result=null;}finally{if(db!=null)db.close();}Page page=result;AndroidUtilities.runOnUIThread(()->{if(owner.live()&&generation==NiagramXfHistory.epoch(owner))callback.run(page);});});
    }
    public static void count(NiagramXfMoments.Owner owner,Utilities.Callback<Long> callback){
        long generation=NiagramXfHistory.epoch(owner);
        Worker.QUEUE.postRunnable(()->{long total=0;SQLiteDatabase db=null;try{synchronized(NiagramXfHistory.LOCK){if(!owner.live()||generation!=NiagramXfHistory.epoch(owner))return;if(NiagramXfHistory.file(owner).isFile()){db=NiagramXfHistory.open(owner);try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM deleted_dialogs",null)){c.moveToFirst();total=c.getLong(0);}}}}catch(Exception unavailable){total=-1;}finally{if(db!=null)db.close();}long result=total;AndroidUtilities.runOnUIThread(()->{if(owner.live()&&generation==NiagramXfHistory.epoch(owner))callback.run(result);});});
    }
}

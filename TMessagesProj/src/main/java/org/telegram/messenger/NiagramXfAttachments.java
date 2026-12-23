package org.telegram.messenger;

import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.telegram.tgnet.TLRPC;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Explicit opt-in copies of already downloaded ordinary incoming attachments; never fetches media. */
public final class NiagramXfAttachments {
    public static final long MIB=1024L*1024,MAX_FILE=256*MIB;
    public static final long[] FOLDER_LIMITS={300*MIB,1024*MIB,2048*MIB,5120*MIB,16384*MIB};
    private static final Set<String> pending=new HashSet<>();
    private static final LinkedHashMap<String,Boolean> done=new LinkedHashMap<String,Boolean>(32,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Boolean> e){return size()>512;}};
    private static final Set<String> failures=new HashSet<>();
    private static final java.util.concurrent.atomic.AtomicLongArray copyGenerations=new java.util.concurrent.atomic.AtomicLongArray(NiagramAccounts.CAPACITY);
    public static BooleanSupplier copyScope(NiagramXfMoments.Owner owner){long generation=copyGenerations.get(owner.account);return ()->owner.live()&&generation==copyGenerations.get(owner.account);}
    private static final class Worker{static final DispatchQueue QUEUE=new DispatchQueue("Niagram-XF-attachments");}
    private NiagramXfAttachments(){}
    public static long folderLimit(int preset){return FOLDER_LIMITS[Math.max(0,Math.min(FOLDER_LIMITS.length-1,preset))];}
    public static long fileLimit(long configured){return Math.max(0,Math.min(MAX_FILE,configured));}
    public static File directory(NiagramXfMoments.Owner owner){return new File(NiagramXfHistory.file(owner).getParentFile(),"niagram_xf_attachments_"+owner.uid);}
    private static File owned(NiagramXfMoments.Owner owner,String path){try{File input=new File(path);if(!NiagramXfAttachmentFiles.ownedName(input.getName())||!input.getParentFile().getCanonicalFile().equals(directory(owner).getCanonicalFile()))return null;return NiagramXfAttachmentFiles.directFile(directory(owner),input);}catch(Exception invalid){return null;}}
    private static boolean chatAllowed(int account,long dialog,SharedPreferences p){int flag=NiagramXfSavePolicy.flag(account,dialog);String key=flag==NiagramXfSavePolicy.USER||flag==NiagramXfSavePolicy.BOT_USER?"SaveMediaInPrivateChats":flag==NiagramXfSavePolicy.PUBLIC_CHANNEL?"SaveMediaInPublicChannels":flag==NiagramXfSavePolicy.PRIVATE_CHANNEL?"SaveMediaInPrivateChannels":flag==NiagramXfSavePolicy.PUBLIC_GROUP?"SaveMediaInPublicGroups":flag==NiagramXfSavePolicy.PRIVATE_GROUP?"SaveMediaInPrivateGroups":null;return key!=null&&p.getBoolean(key,true);}
    private static File present(File f){return f!=null&&f.isFile()&&f.length()>0&&!f.getName().endsWith(".enc")?f:null;}
    public static void observe(MessageObject message){
        if(!NiagramXfMoments.ordinary(message)||message.isOut()||message.isOutOwner()||message.isNiagramDeleted()||message.messageOwner.media instanceof TLRPC.TL_messageMediaWebPage)return;
        NiagramXfMoments.Owner owner=new NiagramXfMoments.Owner(message.currentAccount);if(!owner.live())return;final long copyGeneration=copyGenerations.get(owner.account);SharedPreferences p=owner.preferences();long dialog=message.getDialogId();
        if(!p.getBoolean("MessageSavingSaveMedia",false)||!chatAllowed(owner.account,dialog,p)||!NiagramXfSavePolicy.allowed(owner.account,message.messageOwner,dialog,false))return;
        if(MessageObject.getDocument(message.messageOwner)==null&&MessageObject.getPhoto(message.messageOwner)==null)return;
        FileLoader loader=FileLoader.getInstance(owner.account);File source=present(loader.getPathToMessage(message.messageOwner,false,false));if(source==null&&message.attachPathExists&&message.messageOwner.attachPath!=null)source=present(new File(message.messageOwner.attachPath));if(source==null)source=present(loader.getPathToMessage(message.messageOwner,true,false));if(source==null)return;
        long limit=fileLimit(p.getLong(ApplicationLoader.isConnectedToWiFi()?"SaveMediaOnWiFiLimit":"SaveMediaOnCellularDataLimit",ApplicationLoader.isConnectedToWiFi()?64*MIB:16*MIB));if(source.length()>limit||source.length()==0)return;
        final int revision=p.getAll().hashCode(),mid=message.getId();final File received=source;final long size=source.length(),modified=source.lastModified();final String token=owner.account+":"+owner.uid+":"+dialog+":"+mid+":"+source.getAbsolutePath()+":"+size+":"+modified+":"+revision;
        synchronized(pending){if(pending.size()>=128||pending.contains(token)||done.containsKey(token))return;pending.add(token);}
        Worker.QUEUE.postRunnable(()->capture(owner,p,dialog,mid,received,size,modified,revision,limit,token,copyGeneration,"MessageSavingSaveMedia",()->true,null));
    }
    /** S04 copies only bytes present at this observed version; native downloading is never started. */
    public static void captureEditVersion(NiagramXfMoments.Owner owner,TLRPC.Message message,String eventKey,BooleanSupplier permitted,Utilities.Callback<Item> callback){
        if(!owner.live()||!permitted.getAsBoolean()||!owner.preferences().getBoolean("EnableSaveEditsHistory",false)){callback.run(null);return;}
        final long copyGeneration=copyGenerations.get(owner.account);long dialog=MessageObject.getDialogId(message);
        if(message.send_state!=MessageObject.MESSAGE_SEND_STATE_SENT||!NiagramXfMoments.ordinary(owner.account,message,dialog)||!NiagramXfSavePolicy.allowed(owner.account,message,dialog,false)||NiagramXfEditMedia.describe(message)==null){callback.run(null);return;}
        SharedPreferences p=owner.preferences();if(!chatAllowed(owner.account,dialog,p)){callback.run(null);return;}
        FileLoader loader=FileLoader.getInstance(owner.account);File source=present(loader.getPathToMessage(message,false,false));
        if(source==null&&message.attachPath!=null&&!message.attachPath.isEmpty())source=present(new File(message.attachPath));
        if(source==null)source=present(loader.getPathToMessage(message,true,false));
        long limit=fileLimit(p.getLong(ApplicationLoader.isConnectedToWiFi()?"SaveMediaOnWiFiLimit":"SaveMediaOnCellularDataLimit",ApplicationLoader.isConnectedToWiFi()?64*MIB:16*MIB));
        if(source==null||source.length()>limit){callback.run(null);return;}
        final File received=source;final long size=source.length(),modified=source.lastModified();final int revision=p.getAll().hashCode(),mid=message.id;
        final String token="edit:"+owner.account+":"+owner.uid+":"+eventKey+":"+received.getAbsolutePath()+":"+size+":"+modified+":"+revision;
        synchronized(pending){if(pending.size()>=128||pending.contains(token)){callback.run(null);return;}pending.add(token);}
        Worker.QUEUE.postRunnable(()->capture(owner,p,dialog,mid,received,size,modified,revision,limit,token,copyGeneration,"EnableSaveEditsHistory",permitted,callback));
    }
    /** Resolve one existing canonical copy, never a remote media reference or an unindexed path. */
    public static void findVersion(NiagramXfMoments.Owner owner,String id,boolean external,Utilities.Callback<Item> callback){
        if(id==null||!id.matches("[a-f0-9]{64}")){AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(null);});return;}
        Worker.QUEUE.postRunnable(()->{
            Item item=null;SQLiteDatabase db=null;
            try{if(!owner.live())return;db=index(owner);item=find(db,id,external);if(item!=null){NiagramXfAttachmentStorage.Ref ref=new NiagramXfAttachmentStorage.Session(owner).lookup(db,item.path,item.bytes,item.mime);item.file=ref==null?null:ref.file;item.name=ref==null?"attachment.bin":ref.name;item.available=ref!=null&&ref.available;}}
            catch(Exception unavailable){item=null;}finally{if(db!=null)db.close();}
            Item result=item;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});
        });
    }
    public static final class LocalPreview implements AutoCloseable {
        public final File file;
        private final File folder;
        private final BooleanSupplier permitted;
        private boolean retained;
        LocalPreview(File folder,File file,BooleanSupplier permitted){this.folder=folder;this.file=file;this.permitted=permitted;}
        public boolean live(){try{return permitted.getAsBoolean()&&NiagramXfAttachmentFiles.directFile(folder,file)!=null;}catch(IOException|RuntimeException invalid){return false;}}
        /** External viewers need the file after this activity pauses; next preview/cache eviction removes it. */
        public void retain(){retained=true;}
        public void discard(){try{if(NiagramXfAttachmentFiles.ownedName(file.getName())){File checked=NiagramXfAttachmentFiles.directFile(folder,file);if(checked!=null)checked.delete();}}catch(IOException ignored){}}
        @Override public void close(){if(!retained)discard();}
    }
    /** A bounded, verified local-only handoff. No original server/media locator reaches a viewer. */
    public static void preparePreview(NiagramXfMoments.Owner owner,Item item,BooleanSupplier permitted,Utilities.Callback<LocalPreview> callback){
        BooleanSupplier copyCurrent=copyScope(owner);Utilities.globalQueue.postRunnable(()->{
            LocalPreview result=null;File target=null;
            BooleanSupplier live=()->copyCurrent.getAsBoolean()&&permitted.getAsBoolean();
            try{
                if(!live.getAsBoolean()||item==null||item.bytes<=0||item.bytes>MAX_FILE||item.hash==null||!item.hash.matches("[a-f0-9]{64}"))throw new IOException("Preview unavailable");
                File folder=new File(ApplicationLoader.applicationContext.getCacheDir(),"niagram_xf_edit_preview_"+owner.account+"_"+owner.uid);
                if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Preview cache unavailable");
                // This transient cache holds at most one <=256MiB file. Never clean the canonical attachment folder.
                if(folder.getCanonicalFile().equals(directory(owner).getCanonicalFile()))throw new IOException("Invalid preview cache");
                NiagramXfAttachmentFiles.recover(folder,Collections.emptySet(),live);
                String ext="bin";if(item.name!=null){int dot=item.name.lastIndexOf('.');if(dot>=0&&item.name.substring(dot+1).matches("[A-Za-z0-9]{1,8}"))ext=item.name.substring(dot+1);}
                String previewId=NiagramXfHistory.digest(item.hash+":"+UUID.randomUUID());
                target=new File(folder,"a_"+previewId+"."+ext);if(target.exists()||!target.getCanonicalFile().equals(new File(folder.getCanonicalFile(),target.getName())))throw new IOException("Preview target exists or redirects");
                try(InputStream input=open(owner,item,live);FileOutputStream output=new FileOutputStream(target)){
                    byte[] buffer=new byte[65536];long copied=0;int n;
                    while((n=input.read(buffer))!=-1){if(!live.getAsBoolean()||copied+n>item.bytes)throw new IOException("Preview cancelled");output.write(buffer,0,n);copied+=n;}
                    if(copied!=item.bytes||!live.getAsBoolean())throw new IOException("Preview changed");output.getFD().sync();
                }
                result=new LocalPreview(folder,target,live);target=null;
            }catch(Exception unavailable){result=null;}finally{if(target!=null)target.delete();}
            LocalPreview preview=result;AndroidUtilities.runOnUIThread(()->{if(!live.getAsBoolean()){if(preview!=null)preview.discard();return;}callback.run(preview);});
        });
    }

    private static SQLiteDatabase index(NiagramXfMoments.Owner owner){synchronized(NiagramXfHistory.LOCK){return NiagramXfHistory.open(owner);}}
    private static void capture(NiagramXfMoments.Owner owner,SharedPreferences p,long dialog,int mid,File received,long size,long modified,int revision,long limit,String token,long copyGeneration,String captureSetting,BooleanSupplier permitted,Utilities.Callback<Item> callback){
        Item result=null;boolean saved=false,created=false;File temporary=null,target=null;SQLiteDatabase db=null;NiagramXfAttachmentStorage.Session storage=null;NiagramXfAttachmentStorage.Prepared prepared=null;
        BooleanSupplier valid=()->owner.live()&&copyGeneration==copyGenerations.get(owner.account)&&owner.preferences().getBoolean(captureSetting,false)&&owner.preferences().getAll().hashCode()==revision&&permitted.getAsBoolean();
        try{
            if(!valid.getAsBoolean())return;File folder=directory(owner);if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Attachment folder unavailable");db=index(owner);storage=new NiagramXfAttachmentStorage.Session(owner);recover(owner,db,storage);
            temporary=new File(folder,"copy_"+UUID.randomUUID()+".part");String hash=copy(received,temporary,size,limit,valid);String ext="bin",name=received.getName();int dot=name.lastIndexOf('.');if(dot>=0&&name.substring(dot+1).matches("[A-Za-z0-9]{1,8}"))ext=name.substring(dot+1);
            String id=NiagramXfHistory.digest(dialog+":"+mid+":"+hash),fileName="a_"+id+"."+ext,mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.ROOT));if(mime==null)mime="application/octet-stream";
            if(!valid.getAsBoolean()||received.length()!=size||received.lastModified()!=modified)return;
            boolean external=NiagramXfAttachmentStorage.selected(owner);Item previous=find(db,id,external),other=find(db,id,!external);for(Item entry:new Item[]{previous,other})if(entry!=null){NiagramXfAttachmentStorage.Ref existing=storage.lookup(db,entry.path,entry.bytes,entry.mime);if(existing!=null&&existing.available){result=entry;saved=true;return;}}if(previous!=null)throw new IOException("An indexed attachment requires its previous folder permission");
            long cap=folderLimit(p.getInt("AttachmentFolderSizeLimitPreset",3));trim(owner,db,storage,Math.max(0,cap-size),9999);
            String path;
            if(external){prepared=storage.create(db,temporary,size,hash,fileName,mime,valid);path=prepared.ref.locator;}
            else{target=new File(folder,fileName);if(target.exists()){if(target.length()!=size)throw new IOException("Existing copy mismatch");}else{if(!temporary.renameTo(target))throw new IOException("Attachment commit failed");created=true;}path=target.getAbsolutePath();}
            synchronized(NiagramXfHistory.LOCK){if(!valid.getAsBoolean()||received.length()!=size||received.lastModified()!=modified)throw new IOException("Attachment copy cancelled");db.beginTransaction();try{ContentValues values=new ContentValues();values.put("id",id);values.put("dialog",dialog);values.put("mid",mid);values.put("path",path);values.put("bytes",size);values.put("created_at",System.currentTimeMillis()/1000);values.put("hash",hash);values.put("mime",mime);if(db.insertWithOnConflict(table(external),null,values,SQLiteDatabase.CONFLICT_IGNORE)<0)throw new IOException("Attachment already indexed");if(prepared!=null)storage.indexed(db,prepared);db.setTransactionSuccessful();}finally{db.endTransaction();}saved=true;result=find(db,id,external);}
        }catch(Exception unavailable){synchronized(pending){failures.add(owner.account+":"+owner.uid);}}
        finally{
            if(!saved&&db!=null&&storage!=null&&owner.live())try{storage.recover(db);}catch(Exception deferred){/* Exact returned URI stays journaled for later owned cleanup. */}
            if(db!=null)db.close();if(temporary!=null)temporary.delete();if(created&&!saved&&target!=null)target.delete();synchronized(pending){pending.remove(token);if(saved)done.put(token,true);}
            if(callback!=null)try{callback.run(saved&&valid.getAsBoolean()?result:null);}catch(RuntimeException failure){synchronized(pending){failures.add(owner.account+":"+owner.uid);}}
        }
    }
    /** Pure bounded streaming operation, shared with host tests; removes incomplete copies on failure. */
    public static String copy(File source,File target,long expected,long limit,BooleanSupplier permitted) throws Exception {
        if(source.getCanonicalFile().equals(target.getCanonicalFile())||target.exists()||expected<=0||expected>fileLimit(limit)||source.length()!=expected)throw new IOException("Attachment size outside bound");boolean complete=false;MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0,modified=source.lastModified();
        try{try(InputStream in=new FileInputStream(source);FileOutputStream out=new FileOutputStream(target)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(!permitted.getAsBoolean()||total+n>expected)throw new IOException("Attachment copy cancelled");out.write(b,0,n);digest.update(b,0,n);total+=n;}if(!permitted.getAsBoolean()||total!=expected||source.length()!=expected||source.lastModified()!=modified)throw new IOException("Attachment changed during copy");out.getFD().sync();}StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));complete=true;return hash.toString();}finally{if(!complete)target.delete();}
    }
    private static String table(boolean external){return external?"attachment_uri_items":"attachments";}
    private static final String COLUMNS=NiagramXfAttachmentCursor.COLUMNS;
    private static String union(){return NiagramXfAttachmentCursor.union();}
    private static void trim(NiagramXfMoments.Owner owner,SQLiteDatabase db,NiagramXfAttachmentStorage.Session storage,long cap,int countCap)throws IOException{
        long bytes;int count;ArrayList<Item> candidates=new ArrayList<>();
        synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(bytes),0),COUNT(*) FROM (SELECT bytes FROM attachments UNION ALL SELECT bytes FROM attachment_uri_items)",null)){c.moveToFirst();bytes=c.getLong(0)+NiagramXfAttachmentStorage.pendingBytes(db);count=c.getInt(1);}if(bytes<=cap&&count<=countCap)return;try(Cursor c=db.rawQuery(union()+" ORDER BY created_at,id,external",null)){while(c.moveToNext())candidates.add(item(c));}}
        // Provider calls and streaming never run under the shared account/history lock.
        for(Item item:candidates){if(bytes<=cap&&count<=countCap)break;if(!owner.live())throw new IOException("Attachment cleanup cancelled");boolean removed=false;try{NiagramXfAttachmentStorage.Ref ref=storage.lookup(db,item.path,item.bytes,item.mime);removed=ref!=null&&storage.remove(db,ref);}catch(IOException unavailable){removed=false;}if(removed){synchronized(NiagramXfHistory.LOCK){if(!owner.live())throw new IOException("Attachment cleanup cancelled");db.beginTransaction();try{int n=db.delete(table(item.external),"id=? AND path=?",new String[]{item.id,item.path});if(n==1){if(item.external)db.delete("attachment_documents","uri=?",new String[]{item.path});bytes-=item.bytes;count--;}db.setTransactionSuccessful();}finally{db.endTransaction();}}}}
        if(bytes>cap||count>countCap)throw new IOException("Attachment cleanup incomplete; restore folder permission");
    }
    public static final class Stats{public long bytes,pendingBytes;public int count;public boolean unavailable;public NiagramXfAttachmentStorage.Status storage;}
    private static boolean recover(NiagramXfMoments.Owner owner,SQLiteDatabase db,NiagramXfAttachmentStorage.Session storage)throws IOException{
        HashSet<String> indexed=new HashSet<>();ArrayList<Item> rows=new ArrayList<>();boolean complete=true;
        if(db!=null){synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery(union(),null)){while(c.moveToNext())rows.add(item(c));}}
            for(Item row:rows){if(!owner.live())throw new IOException("Recovery cancelled");if(row.external){NiagramXfAttachmentStorage.Ref ref=storage.lookup(db,row.path,row.bytes,row.mime);if(ref==null||!ref.available)complete=false;continue;}File f=owned(owner,row.path);boolean stale=f==null;if(f!=null&&f.length()!=row.bytes){if(!f.delete()&&f.exists())throw new IOException("Corrupt copy cannot be removed");stale=true;}if(stale){synchronized(NiagramXfHistory.LOCK){db.delete("attachments","id=? AND path=?",new String[]{row.id,row.path});}}else indexed.add(f.getCanonicalPath());}
            if(!storage.recover(db))complete=false;
        }
        NiagramXfAttachmentFiles.recover(directory(owner),indexed,owner::live);return complete;
    }
    public static final class Item{public long row,dialog,bytes,created;public int mid;public File file;public String id,path,hash,mime,name;public boolean available,external;}
    public static final class Page{public final ArrayList<Item> items=new ArrayList<>();public long next;}
    private static Item item(Cursor c){Item item=new Item();item.external=c.getInt(9)!=0;item.row=NiagramXfAttachmentCursor.encode(c.getLong(0),item.external);item.id=c.getString(1);item.dialog=c.getLong(2);item.mid=c.getInt(3);item.path=c.getString(4);item.bytes=c.getLong(5);item.created=c.getLong(6);item.hash=c.getString(7);item.mime=c.getString(8);return item;}
    private static Item find(SQLiteDatabase db,String id,boolean external){synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT "+COLUMNS+(external?1:0)+" AS external FROM "+table(external)+" WHERE id=?",new String[]{id})){return c.moveToFirst()?item(c):null;}}}
    private static Item current(SQLiteDatabase db,Item expected){Item actual=find(db,expected.id,expected.external);return actual!=null&&actual.row==expected.row&&actual.path.equals(expected.path)&&actual.hash.equals(expected.hash)&&actual.bytes==expected.bytes?actual:null;}
    public static void load(NiagramXfMoments.Owner owner,long before,Utilities.Callback<Page> callback){Worker.QUEUE.postRunnable(()->{Page page=new Page();SQLiteDatabase db=null;try{if(!owner.live())return;if(NiagramXfHistory.file(owner).isFile()){db=index(owner);NiagramXfAttachmentStorage.Session storage=new NiagramXfAttachmentStorage.Session(owner);String sql=NiagramXfAttachmentCursor.pageSql();String[] args=NiagramXfAttachmentCursor.pageArgs(before);
            synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery(sql,args)){while(c.moveToNext()){if(page.items.size()==50){page.next=page.items.get(49).row;break;}page.items.add(item(c));}}}for(Item item:page.items){if(!owner.live())return;NiagramXfAttachmentStorage.Ref ref=storage.lookup(db,item.path,item.bytes,item.mime);item.file=ref==null?null:ref.file;item.name=ref==null?"attachment.bin":ref.name;item.available=ref!=null&&ref.available;}}}catch(Exception unavailable){page=null;}finally{if(db!=null)db.close();}Page result=page;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});});}
    public static void stats(NiagramXfMoments.Owner owner,Utilities.Callback<Stats> callback){Worker.QUEUE.postRunnable(()->{Stats result=new Stats();SQLiteDatabase db=null;try{if(!owner.live())return;NiagramXfAttachmentStorage.Session storage=new NiagramXfAttachmentStorage.Session(owner);if(NiagramXfHistory.file(owner).isFile()){db=index(owner);result.unavailable=!recover(owner,db,storage);synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(bytes),0),COUNT(*) FROM (SELECT bytes FROM attachments UNION ALL SELECT bytes FROM attachment_uri_items)",null)){if(c.moveToFirst()){result.bytes=c.getLong(0);result.count=c.getInt(1);}}result.pendingBytes=NiagramXfAttachmentStorage.pendingBytes(db);}}else recover(owner,null,storage);result.storage=NiagramXfAttachmentStorage.status(owner);result.unavailable|=result.storage.external&&!result.storage.available;synchronized(pending){result.unavailable|=failures.contains(owner.account+":"+owner.uid);}}catch(Exception unavailable){result.unavailable=true;}finally{if(db!=null)db.close();}AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});});}
    public static void cleanup(NiagramXfMoments.Owner owner,boolean all,Utilities.Callback<Boolean> callback){if(!owner.live())return;final long cleanupGeneration=copyGenerations.incrementAndGet(owner.account);Worker.QUEUE.postRunnable(()->{boolean success=false;SQLiteDatabase db=null;try{if(!owner.live()||cleanupGeneration!=copyGenerations.get(owner.account))return;NiagramXfAttachmentStorage.Session storage=new NiagramXfAttachmentStorage.Session(owner);boolean recovered;if(NiagramXfHistory.file(owner).isFile()){db=index(owner);recovered=recover(owner,db,storage);trim(owner,db,storage,all?0:folderLimit(owner.preferences().getInt("AttachmentFolderSizeLimitPreset",3)),all?0:10000);}else recovered=recover(owner,null,storage);File previewFolder=new File(ApplicationLoader.applicationContext.getCacheDir(),"niagram_xf_edit_preview_"+owner.account+"_"+owner.uid);if(previewFolder.isDirectory())NiagramXfAttachmentFiles.recover(previewFolder,Collections.emptySet(),()->owner.live()&&cleanupGeneration==copyGenerations.get(owner.account));success=recovered;if(success)synchronized(pending){done.clear();failures.remove(owner.account+":"+owner.uid);}}catch(Exception unavailable){success=false;}finally{if(db!=null)db.close();}boolean result=success;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});});}
    public static InputStream open(NiagramXfMoments.Owner owner,Item item,BooleanSupplier permitted)throws IOException{
        BooleanSupplier copyCurrent=copyScope(owner);BooleanSupplier readCurrent=()->copyCurrent.getAsBoolean()&&permitted.getAsBoolean();if(item==null||!readCurrent.getAsBoolean())throw new IOException("Attachment read cancelled");SQLiteDatabase db=null;try{db=index(owner);Item actual=current(db,item);if(actual==null)throw new IOException("Attachment selection changed");NiagramXfAttachmentStorage.Session storage=new NiagramXfAttachmentStorage.Session(owner);NiagramXfAttachmentStorage.Ref ref=storage.lookup(db,actual.path,actual.bytes,actual.mime);return storage.open(db,ref,actual.bytes,actual.hash,readCurrent);}finally{if(db!=null)db.close();}
    }
    public static void remove(NiagramXfMoments.Owner owner,Item item,Utilities.Callback<Boolean> callback){Worker.QUEUE.postRunnable(()->{boolean success=false;SQLiteDatabase db=null;try{if(!owner.live())return;db=index(owner);Item actual=current(db,item);if(actual==null)throw new IOException("Attachment selection changed");NiagramXfAttachmentStorage.Session storage=new NiagramXfAttachmentStorage.Session(owner);NiagramXfAttachmentStorage.Ref ref=storage.lookup(db,actual.path,actual.bytes,actual.mime);if(ref!=null&&storage.remove(db,ref))synchronized(NiagramXfHistory.LOCK){if(!owner.live())throw new IOException("Attachment deletion cancelled");db.beginTransaction();boolean deleted=false;try{deleted=db.delete(table(actual.external),"id=? AND path=?",new String[]{actual.id,actual.path})==1;if(deleted&&actual.external)db.delete("attachment_documents","uri=?",new String[]{actual.path});db.setTransactionSuccessful();}finally{db.endTransaction();}success=deleted;}}catch(Exception unavailable){success=false;}finally{if(db!=null)db.close();}boolean result=success;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});});}
    public static void selectFolder(NiagramXfMoments.Owner owner,android.net.Uri uri,int flags,Utilities.Callback<Boolean> callback){Worker.QUEUE.postRunnable(()->{boolean success=false;SQLiteDatabase db=null;try{if(!owner.live())return;db=index(owner);NiagramXfAttachmentStorage.selectFromPicker(owner,db,uri,flags);success=true;synchronized(pending){done.clear();}}catch(Exception unavailable){success=false;}finally{if(db!=null)db.close();}boolean result=success;AndroidUtilities.runOnUIThread(()->{if(owner.live())callback.run(result);});});}
    public static void resetFolder(NiagramXfMoments.Owner owner){if(owner.live()){NiagramXfAttachmentStorage.reset(owner);synchronized(pending){done.clear();}}}
}

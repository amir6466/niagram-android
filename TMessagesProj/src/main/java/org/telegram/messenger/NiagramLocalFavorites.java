package org.telegram.messenger;

import android.content.SharedPreferences;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLitePreparedStatement;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

/** Local favorites use native web_recent_v3 type5. The server favorite limit is unchanged. */
public final class NiagramLocalFavorites {
    public static final String KEY="UnlimitedFavoredStickers";
    // Native ArrayList/physical memory and storage limits apply; no artificial favorite count cap.
    private static final String REMOVED="niagram-local-unfave:";
    private static final AtomicLong epoch=new AtomicLong();
    private static final AtomicLong[] revisions=new AtomicLong[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Map<TLObject,Lease> requests=new WeakHashMap<>();
    private static final SharedPreferences preferences=NiagramXfConfig.global();
    private static volatile boolean lastMode=readMode();
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener=(prefs,key)->{
        if(key!=null&&!KEY.equals(key))return;
        boolean mode=readMode();if(mode==lastMode)return;lastMode=mode;epoch.incrementAndGet();
        AndroidUtilities.runOnUIThread(()->{for(int account=0;account<UserConfig.MAX_ACCOUNT_COUNT;account++)if(UserConfig.getInstance(account).isClientActivated())MediaDataController.getInstance(account).xfFavoritesModeChanged();});
    };
    static {for(int i=0;i<revisions.length;i++)revisions[i]=new AtomicLong();preferences.registerOnSharedPreferenceChangeListener(listener);}
    private NiagramLocalFavorites() {}
    private static boolean readMode(){try{return preferences.getBoolean(KEY,false);}catch(RuntimeException invalid){return false;}}
    public static boolean enabled(){return readMode();}
    public static final class Lease {
        final int account,login;final long uid,version,revision;final boolean local;
        Lease(int account){this.account=account;UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;version=epoch.get();revision=revisions[account].get();local=enabled();}
        public boolean current(){UserConfig user=UserConfig.getInstance(account);return uid>0&&user.isClientActivated()&&uid==user.getClientUserId()&&login==user.loginTime&&version==epoch.get()&&local==enabled();}
        boolean unchanged(){return current()&&revision==revisions[account].get();}
    }
    public static Lease capture(int account){return new Lease(account);}
    public static boolean current(Lease lease){return lease==null||lease.current();}
    public static void remember(int account,TLObject request){synchronized(requests){requests.put(request,capture(account));}}
    public static boolean allowNative(int account,TLObject original,TLObject transformed){
        if(!(original instanceof TLRPC.TL_messages_faveSticker)&&!(transformed instanceof TLRPC.TL_messages_faveSticker))return true;
        if(enabled())return false;
        synchronized(requests){Lease lease=requests.get(original);return lease==null||lease.account==account&&lease.current();}
    }
    static ArrayList<TLRPC.Document> merge(ArrayList<TLRPC.Document> local,ArrayList<TLRPC.Document> server,Set<Long> removed){
        Map<Long,TLRPC.Document> fresh=new HashMap<>();if(server!=null)for(TLRPC.Document d:server)if(d!=null&&d.id!=0)fresh.put(d.id,d);
        LinkedHashMap<Long,TLRPC.Document> result=new LinkedHashMap<>();
        if(local!=null)for(TLRPC.Document d:local)if(d!=null&&d.id!=0&&!removed.contains(d.id))result.putIfAbsent(d.id,fresh.getOrDefault(d.id,d));
        if(server!=null)for(TLRPC.Document d:server)if(d!=null&&d.id!=0&&!removed.contains(d.id))result.putIfAbsent(d.id,fresh.get(d.id));
        return new ArrayList<>(result.values());
    }
    private static final class Cache {final ArrayList<TLRPC.Document> documents=new ArrayList<>();final LinkedHashSet<Long> removed=new LinkedHashSet<>();}
    private static Cache read(SQLiteDatabase database,long uid)throws Exception {
        Cache cache=new Cache();SQLiteCursor cursor=database.queryFinalized("SELECT id, document FROM web_recent_v3 WHERE type = 5 ORDER BY date DESC");
        try {while(cursor.next()) {
            if(cursor.isNull(1)) {
                String key=cursor.stringValue(0),prefix=REMOVED+uid+":";
                if(key!=null&&key.startsWith(prefix)){try{cache.removed.add(Long.parseLong(key.substring(prefix.length())));}catch(NumberFormatException invalid){}}
            } else {
                NativeByteBuffer data=cursor.byteBufferValue(1);
                if(data!=null)try{TLRPC.Document document=TLRPC.Document.TLdeserialize(data,data.readInt32(false),false);if(document!=null)cache.documents.add(document);}finally{data.reuse();}
            }
        }}finally{cursor.dispose();}
        return cache;
    }
    private static void write(SQLiteDatabase database,Cache cache,Lease lease)throws Exception {
        database.executeFast("SAVEPOINT niagram_local_favorites").stepThis().dispose();boolean released=false;
        try {
            database.executeFast("DELETE FROM web_recent_v3 WHERE type = 5").stepThis().dispose();
            SQLitePreparedStatement statement=database.executeFast("REPLACE INTO web_recent_v3 VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
            try {
                int rank=cache.documents.size(),written=0;
                for(TLRPC.Document document:cache.documents){if((written++&63)==0&&!lease.current())throw new IllegalStateException("Stale local favorite batch");statement.requery();statement.bindString(1,""+document.id);statement.bindInteger(2,5);statement.bindString(3,"");statement.bindString(4,"");statement.bindString(5,"");statement.bindInteger(6,0);statement.bindInteger(7,0);statement.bindInteger(8,0);statement.bindInteger(9,rank--);NativeByteBuffer data=new NativeByteBuffer(document.getObjectSize());try{document.serializeToStream(data);statement.bindByteBuffer(10,data);statement.step();}finally{data.reuse();}}
            }finally{statement.dispose();}
            // Null document metadata rows are skipped by the unchanged native cache reader.
            SQLitePreparedStatement tombstone=database.executeFast("REPLACE INTO web_recent_v3 (id, type, date, document) VALUES(?, 5, 0, NULL)");
            try{for(Long id:cache.removed){tombstone.requery();tombstone.bindString(1,REMOVED+lease.uid+":"+id);tombstone.step();}}finally{tombstone.dispose();}
            if(!lease.current())throw new IllegalStateException("Stale local favorite write");
            database.executeFast("RELEASE niagram_local_favorites").stepThis().dispose();released=true;
        }finally{if(!released){database.executeFast("ROLLBACK TO niagram_local_favorites").stepThis().dispose();database.executeFast("RELEASE niagram_local_favorites").stepThis().dispose();}}
    }
    private static void deliver(Lease lease,Consumer<ArrayList<TLRPC.Document>> done,ArrayList<TLRPC.Document> documents){AndroidUtilities.runOnUIThread(()->{if(lease.current())done.accept(lease.unchanged()?documents:null);});}
    public static void change(MediaDataController controller,TLRPC.Document document,boolean remove,Consumer<ArrayList<TLRPC.Document>> done){
        int account=controller.currentAccount;Lease owner=capture(account);NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);
        if(!owner.local||!owner.current()||account!=UserConfig.selectedAccount||!NiagramRestrictedAccess.fullUi()||!NiagramRestrictedAccess.current(token)||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||NiagramConfig.accountOff(account))return;
        revisions[account].incrementAndGet();Lease lease=capture(account);
        MessagesStorage storage=MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(()->{
            if(!lease.current())return;
            try {
                SQLiteDatabase database=storage.getDatabase();Cache cache=read(database,lease.uid);cache.documents.removeIf(d->d.id==document.id);
                if(remove){cache.removed.add(document.id);}
                else {cache.removed.remove(document.id);cache.documents.add(0,document);}
                ArrayList<TLRPC.Document> bounded=merge(cache.documents,null,cache.removed);cache.documents.clear();cache.documents.addAll(bounded);write(database,cache,lease);deliver(lease,done,bounded);
            }catch(Exception error){FileLog.e(error);deliver(lease,done,null);}
        });
    }
    public static void load(MediaDataController controller,boolean force,BiConsumer<ArrayList<TLRPC.Document>,Boolean> done){
        int account=controller.currentAccount;Lease lease=capture(account);if(!lease.local||!lease.current())return;MessagesStorage storage=MessagesStorage.getInstance(account);
        SharedPreferences settings=MessagesController.getEmojiSettings(account);
        boolean refresh=force||Math.abs(System.currentTimeMillis()-settings.getLong("lastStickersLoadTimeFavs",0))>=60*60*1000;
        storage.getStorageQueue().postRunnable(()->{
            if(!lease.current())return;
            try {
                Cache cache=read(storage.getDatabase(),lease.uid);deliver(lease,documents->done.accept(documents,!refresh),merge(cache.documents,null,cache.removed));
            }catch(Exception error){FileLog.e(error);deliver(lease,documents->done.accept(null,!refresh),null);}
        });
        if(!refresh)return;
        TLRPC.TL_messages_getFavedStickers request=new TLRPC.TL_messages_getFavedStickers();request.hash=0;
        controller.getConnectionsManager().sendRequest(request,(response,error)->{
            if(!lease.current())return;
            if(!(response instanceof TLRPC.TL_messages_favedStickers)){deliver(lease,documents->done.accept(null,true),null);return;}
            ArrayList<TLRPC.Document> server=new ArrayList<>(((TLRPC.TL_messages_favedStickers)response).stickers);
            storage.getStorageQueue().postRunnable(()->{
                if(!lease.unchanged()){deliver(lease,documents->done.accept(null,true),null);return;}
                try {
                    SQLiteDatabase database=storage.getDatabase();Cache cache=read(database,lease.uid);HashSet<Long> remoteIds=new HashSet<>();for(TLRPC.Document d:server)if(d!=null)remoteIds.add(d.id);cache.removed.retainAll(remoteIds);
                    ArrayList<TLRPC.Document> combined=merge(cache.documents,server,cache.removed);cache.documents.clear();cache.documents.addAll(combined);write(database,cache,lease);deliver(lease,documents->{settings.edit().putLong("lastStickersLoadTimeFavs",System.currentTimeMillis()).apply();done.accept(documents,true);},combined);
                }catch(Exception failure){FileLog.e(failure);deliver(lease,documents->done.accept(null,true),null);}
            });
        });
    }
}

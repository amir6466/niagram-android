package org.telegram.messenger;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;
import org.telegram.tgnet.*;

/** The pinned donor's emojiv2 metadata, using native Telegram lookup and file transfer. */
public final class NiagramXfEmojiCatalog {
    private NiagramXfEmojiCatalog() {}
    public static final long CHANNEL=3499386246L;
    public static final String USERNAME="nagram_fork_remote_metadata";
    public static final class Entry {
        public final String id,name;
        public final int version,fileId,previewId;
        TLRPC.Document document;
        public TLRPC.Document previewDocument;
        public TLRPC.Message previewParent;
        TLRPC.Message parent;
        Entry(String id,String name,int version,int file,int preview) {
            this.id=id;this.name=name;this.version=version;fileId=file;previewId=preview;
        }
    }
    public interface Result { void ready(ArrayList<Entry> entries,String error); }
    public interface DownloadResult { void ready(NiagramXfEmojiFonts.Pack pack,String error,int percent); }
    private static int integer(JSONObject item,String key) throws JSONException {
        Object n=item.get(key);
        if(!(n instanceof Number)||((Number)n).doubleValue()!=((Number)n).intValue())throw new JSONException("Invalid catalog number");
        return ((Number)n).intValue();
    }
    public static ArrayList<Entry> parse(String json) throws JSONException {
        if(json==null||json.length()>512*1024)throw new JSONException("Emoji catalog too large");
        JSONArray items=new JSONObject(json).getJSONArray("emojis");
        if(items.length()>500)throw new JSONException("Too many emoji packs");
        ArrayList<Entry> out=new ArrayList<>();HashSet<String> ids=new HashSet<>();
        for(int i=0;i<items.length();i++) {
            JSONObject item=items.getJSONObject(i);
            String id=item.getString("id"),name=item.getString("name");
            int version=integer(item,"version"),file=integer(item,"file"),preview=integer(item,"preview");
            if(id.trim().isEmpty()||id.length()>128||name.trim().isEmpty()||name.length()>128
                ||!id.equals(id.replaceAll("[\\p{Cntrl}]",""))||!name.equals(name.replaceAll("[\\p{Cntrl}]",""))
                ||version<0||file<=0||preview<=0||!ids.add(id))throw new JSONException("Invalid emoji catalog entry");
            out.add(new Entry(id,name,version,file,preview));
        }
        return out;
    }
    public static ArrayList<Entry> cached() {
        try{return parse(NiagramXfConfig.global().getString("EmojiCatalogV1","{\"emojis\":[]}"));}
        catch(JSONException invalid){return new ArrayList<>();}
    }
    private static String encode(ArrayList<Entry> entries) throws JSONException {
        JSONArray array=new JSONArray();
        for(Entry e:entries)array.put(new JSONObject().put("id",e.id).put("name",e.name).put("version",e.version).put("file",e.fileId).put("preview",e.previewId));
        return new JSONObject().put("emojis",array).toString();
    }
    private static String installedKey(Entry e){return "EmojiCatalogInstalled_"+e.id;}
    public static boolean installed(Entry e) {
        try {
            JSONObject meta=new JSONObject(NiagramXfConfig.global().getString(installedKey(e),"{}"));
            if(meta.optInt("version",-1)!=e.version)return false;
            String id=meta.optString("font","");
            for(NiagramXfEmojiFonts.Pack p:NiagramXfEmojiFonts.packs())if(p.id.equals(id))return true;
        }catch(JSONException invalid){}
        return false;
    }
    public static Session load(int account,BooleanSupplier host,Result result) {
        Session s=new Session(account,host,result);s.resolve();return s;
    }
    public static final class Session implements NotificationCenter.NotificationCenterDelegate {
        private final NiagramXfEmojiFonts.Owner owner;
        private final BooleanSupplier host;
        private final Result callback;
        private int request,refOffset,downloadEpoch;
        private boolean canceled,observing,importing;
        private final ArrayList<Entry> entries=new ArrayList<>(),readyEntries=new ArrayList<>();
        private final HashMap<Integer,TLRPC.Message> documents=new HashMap<>();
        private final ArrayList<Integer> refs=new ArrayList<>();
        private Entry downloading;private DownloadResult downloaded;private String loadingName;
        private NiagramXfEmojiFonts.Owner downloadOwner;
        Session(int account,BooleanSupplier host,Result callback){owner=new NiagramXfEmojiFonts.Owner(account);this.host=host;this.callback=callback;}
        private boolean live(){return !canceled&&owner.live()&&host!=null&&host.getAsBoolean();}
        private ConnectionsManager connection(){return ConnectionsManager.getInstance(owner.account);}
        private void error(String text){if(live())callback.ready(null,text==null?"Emoji catalog unavailable":text);}
        public void cancel(){canceled=true;owner.canceled=true;if(request!=0){connection().cancelRequest(request,true);request=0;}cancelDownload();}
        public void cancelDownload() {
            downloadEpoch++;if(downloadOwner!=null)downloadOwner.canceled=true;downloadOwner=null;
            detach();downloading=null;downloaded=null;loadingName=null;importing=false;
            // FileLoader is shared: retiring this picker must not cancel another consumer's transfer.
        }
        private void detach() {
            if(!observing)return;NotificationCenter n=NotificationCenter.getInstance(owner.account);
            n.removeObserver(this,NotificationCenter.fileLoaded);n.removeObserver(this,NotificationCenter.fileLoadFailed);n.removeObserver(this,NotificationCenter.fileLoadProgressChanged);observing=false;
        }
        private void resolve() {
            if(!live())return;TLRPC.TL_contacts_resolveUsername q=new TLRPC.TL_contacts_resolveUsername();q.username=USERNAME;
            request=connection().sendRequest(q,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;if(!live())return;if(error!=null){error(error.text);return;}
                if(!(response instanceof TLRPC.TL_contacts_resolvedPeer)){error("Unexpected catalog identity response");return;}
                TLRPC.TL_contacts_resolvedPeer r=(TLRPC.TL_contacts_resolvedPeer)response;
                if(r.peer==null||r.peer.channel_id!=CHANNEL||r.chats==null){error("Emoji catalog identity changed");return;}
                TLRPC.Chat expected=null;for(TLRPC.Chat c:r.chats)if(c!=null&&c.id==CHANNEL)expected=c;
                if(expected==null||expected.access_hash==0){error("Emoji catalog unavailable");return;}
                MessagesController.getInstance(owner.account).putUsers(r.users,false);MessagesController.getInstance(owner.account).putChats(r.chats,false);
                MessagesStorage.getInstance(owner.account).putUsersAndChats(r.users,r.chats,false,true);search();
            }),ConnectionsManager.RequestFlagFailOnServerErrors);
        }
        private void search() {
            if(!live())return;TLRPC.TL_messages_search q=new TLRPC.TL_messages_search();
            q.peer=MessagesController.getInstance(owner.account).getInputPeer(-CHANNEL);q.limit=10;q.offset_id=0;q.filter=new TLRPC.TL_inputMessagesFilterEmpty();q.q="#emojiv2";q.hash=0;
            request=connection().sendRequest(q,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;if(!live())return;if(error!=null){error(error.text);return;}
                if(!(response instanceof TLRPC.messages_Messages)){error("Unexpected catalog search response");return;}
                TLRPC.Message latest=null;
                for(TLRPC.Message m:((TLRPC.messages_Messages)response).messages)
                    if(m!=null&&m.id>0&&MessageObject.getDialogId(m)==-CHANNEL&&m.message!=null&&m.message.startsWith("#emojiv2")&&(latest==null||m.id>latest.id))latest=m;
                if(latest==null){error("Emoji catalog metadata missing");return;}
                try {
                    entries.addAll(parse(latest.message.substring("#emojiv2".length()).trim()));
                    LinkedHashSet<Integer> unique=new LinkedHashSet<>();for(Entry e:entries){unique.add(e.fileId);unique.add(e.previewId);}refs.addAll(unique);readDocuments();
                }catch(JSONException invalid){error(invalid.getMessage());}
            }),ConnectionsManager.RequestFlagFailOnServerErrors);
        }
        private void readDocuments() {
            if(!live())return;
            if(refOffset>=refs.size()) {
                for(Entry e:entries) {
                    TLRPC.Message f=documents.get(e.fileId),p=documents.get(e.previewId);
                    if(f==null||p==null||f.media.document.size<=0||f.media.document.size>64L*1024*1024
                        ||p.media.document.size<=0||p.media.document.size>8L*1024*1024)continue;
                    e.document=f.media.document;e.parent=f;e.previewDocument=p.media.document;e.previewParent=p;readyEntries.add(e);
                }
                try{NiagramXfConfig.global().edit().putString("EmojiCatalogV1",encode(readyEntries)).apply();}
                catch(JSONException invalid){error(invalid.getMessage());return;}
                callback.ready(new ArrayList<>(readyEntries),null);return;
            }
            TLRPC.TL_channels_getMessages q=new TLRPC.TL_channels_getMessages();q.channel=MessagesController.getInstance(owner.account).getInputChannel(CHANNEL);
            int end=Math.min(refs.size(),refOffset+100);for(int i=refOffset;i<end;i++)q.id.add(refs.get(i));refOffset=end;
            request=connection().sendRequest(q,(response,error)->AndroidUtilities.runOnUIThread(()->{
                request=0;if(!live())return;if(error!=null){error(error.text);return;}
                if(!(response instanceof TLRPC.messages_Messages)){error("Unexpected emoji document response");return;}
                for(TLRPC.Message m:((TLRPC.messages_Messages)response).messages)
                    if(m!=null&&m.id>0&&MessageObject.getDialogId(m)==-CHANNEL&&refs.contains(m.id)&&m.media!=null&&m.media.document instanceof TLRPC.TL_document)documents.put(m.id,m);
                readDocuments();
            }),ConnectionsManager.RequestFlagFailOnServerErrors);
        }
        public void download(Entry entry,DownloadResult result) {
            if(!live())return;
            if(entry==null||!readyEntries.contains(entry)||entry.document==null||entry.parent==null){result.ready(null,"Refresh catalog before downloading",0);return;}
            cancelDownload();downloading=entry;downloaded=result;downloadOwner=new NiagramXfEmojiFonts.Owner(owner.account);
            loadingName=FileLoader.getAttachFileName(entry.document);File cached=FileLoader.getInstance(owner.account).getPathToAttach(entry.document);
            if(cached.isFile()){importFont(cached);return;}
            NotificationCenter n=NotificationCenter.getInstance(owner.account);
            n.addObserver(this,NotificationCenter.fileLoaded);n.addObserver(this,NotificationCenter.fileLoadFailed);n.addObserver(this,NotificationCenter.fileLoadProgressChanged);observing=true;
            FileLoader.getInstance(owner.account).loadFile(entry.document,entry.parent,FileLoader.PRIORITY_NORMAL,0);result.ready(null,null,0);
        }
        private void importFont(File file) {
            if(!live()||importing||downloading==null)return;importing=true;detach();
            final Entry entry=downloading;final int epoch=downloadEpoch;final NiagramXfEmojiFonts.Owner importingOwner=downloadOwner;final DownloadResult result=downloaded;
            Utilities.globalQueue.postRunnable(()->{
                NiagramXfEmojiFonts.Pack font=null;String error=null;
                try(InputStream input=new FileInputStream(file)) {
                    if(file.length()!=entry.document.size)throw new IOException("Downloaded font size changed");
                    font=NiagramXfEmojiFonts.install(input,entry.name+" v"+entry.version,importingOwner);
                }catch(Exception failed){error=failed.getMessage();}
                final NiagramXfEmojiFonts.Pack ready=font;final String failure=error;
                AndroidUtilities.runOnUIThread(()->{
                    if(!live()||epoch!=downloadEpoch||!importingOwner.live())return;
                    importing=false;
                    if(ready!=null)try{NiagramXfConfig.global().edit().putString(installedKey(entry),new JSONObject().put("version",entry.version).put("font",ready.id).toString()).apply();}
                    catch(JSONException invalid){result.ready(null,invalid.getMessage(),100);return;}
                    result.ready(ready,failure,100);
                });
            });
        }
        @Override public void didReceivedNotification(int id,int account,Object...args) {
            if(account!=owner.account)return;if(!live()){detach();return;}
            if(downloading==null||args.length==0||!loadingName.equals(args[0]))return;
            if(id==NotificationCenter.fileLoaded)importFont(FileLoader.getInstance(owner.account).getPathToAttach(downloading.document));
            else if(id==NotificationCenter.fileLoadFailed){detach();downloaded.ready(null,"Emoji font download failed",0);}
            else if(id==NotificationCenter.fileLoadProgressChanged&&args.length>=3&&args[1] instanceof Long&&args[2] instanceof Long) {
                long total=(Long)args[2],loaded=(Long)args[1];downloaded.ready(null,null,total<=0?0:(int)Math.max(0,Math.min(99,loaded*100d/total)));
            }
        }
    }
}

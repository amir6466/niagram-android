package org.telegram.messenger;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Real File/SAF archive addresses. A tree URI is never converted into a filesystem path. */
public final class NiagramXfAttachmentStorage {
    public static final String DOCUMENTS_DDL = "CREATE TABLE IF NOT EXISTS attachment_documents (txn TEXT PRIMARY KEY NOT NULL,uri TEXT UNIQUE,root TEXT NOT NULL,name TEXT NOT NULL,stage_name TEXT NOT NULL,bytes INTEGER NOT NULL,state INTEGER NOT NULL,created_at INTEGER NOT NULL)";
    public static final String URI_ITEMS_DDL = "CREATE TABLE IF NOT EXISTS attachment_uri_items (id TEXT PRIMARY KEY NOT NULL,dialog INTEGER NOT NULL,mid INTEGER NOT NULL,path TEXT NOT NULL UNIQUE CHECK(substr(path,1,8)='content:'),bytes INTEGER NOT NULL,created_at INTEGER NOT NULL,hash TEXT NOT NULL,mime TEXT NOT NULL,UNIQUE(dialog,mid,hash))";
    // Device-specific provider addresses must never enter the existing Cloud/local settings transfer.
    private static final String ROOTS="__niagram_attachment_saf_roots_v1",SELECTED="__niagram_attachment_saf_selected_v1";
    private static final int MAX_ROOTS=16,MAX_LISTED=20000,MAX_PENDING=128;
    private static final ContentResolver resolver(){return ApplicationLoader.applicationContext.getContentResolver();}
    private NiagramXfAttachmentStorage(){}

    private static final class Root {
        final Uri tree,folder;final String name;
        Root(Uri tree,Uri folder,String name){this.tree=tree;this.folder=folder;this.name=name;}
        JSONObject json()throws Exception{return new JSONObject().put("tree",tree.toString()).put("folder",folder.toString()).put("name",name);}
    }
    private static LinkedHashMap<String,Root> roots(NiagramXfMoments.Owner owner)throws IOException{
        LinkedHashMap<String,Root> out=new LinkedHashMap<>();
        try{JSONArray rows=new JSONArray(owner.preferences().getString(ROOTS,"[]"));if(rows.length()>MAX_ROOTS)throw new IOException("Too many archive folders");String prefix="NiagramAttachments_"+owner.uid+"_a"+owner.account+"_";
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);Uri tree=Uri.parse(row.getString("tree")),folder=Uri.parse(row.getString("folder"));String name=row.getString("name");
                if(!name.startsWith(prefix)||!name.substring(prefix.length()).matches("[a-f0-9]{32}")||!treeAddress(tree)||!treeAddress(folder)||!Objects.equals(tree.getAuthority(),folder.getAuthority())||!DocumentsContract.getTreeDocumentId(tree).equals(DocumentsContract.getTreeDocumentId(folder)))throw new IOException("Invalid archive folder record");
                if(out.put(folder.toString(),new Root(tree,folder,name))!=null)throw new IOException("Duplicate archive folder");
            }return out;
        }catch(IOException e){throw e;}catch(Exception invalid){throw new IOException("Archive folder record unavailable",invalid);}
    }
    private static boolean treeAddress(Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&uri.getAuthority()!=null&&uri.getQuery()==null&&uri.getFragment()==null&&DocumentsContract.isTreeUri(uri);}
    private static boolean granted(Uri tree){return granted(tree,true);}
    private static boolean granted(Uri tree,boolean write){try{for(UriPermission permission:resolver().getPersistedUriPermissions())if(permission.getUri().equals(tree)&&permission.isReadPermission()&&(!write||permission.isWritePermission()))return true;}catch(RuntimeException ignored){}return false;}
    public static boolean selected(NiagramXfMoments.Owner owner){return !owner.preferences().getString(SELECTED,"").isEmpty();}
    public static String selectedKey(NiagramXfMoments.Owner owner){return owner.preferences().getString(SELECTED,"");}
    public static void reset(NiagramXfMoments.Owner owner){if(owner.live())owner.preferences().edit().remove(SELECTED).apply();}
    public static final class Status {public String name="";public boolean external,granted,available;public String error="";}
    public static Status status(NiagramXfMoments.Owner owner){Status state=new Status();if(!owner.live()){state.error="owner";return state;}String key=selectedKey(owner);state.external=!key.isEmpty();if(!state.external){state.available=true;state.granted=true;return state;}
        try{Root root=roots(owner).get(key);if(root==null)throw new IOException("Archive folder not registered");state.granted=granted(root.tree);if(!state.granted){state.error="permission";return state;}Document parent=query(DocumentsContract.buildDocumentUriUsingTree(root.tree,DocumentsContract.getTreeDocumentId(root.tree)));state.name=parent==null?"":parent.name;Document doc=query(root.folder);state.available=doc!=null&&doc.directory;if(!state.available)state.error="provider";}catch(Exception unavailable){state.error="provider";}return state;
    }

    /** Called only by the owned ACTION_OPEN_DOCUMENT_TREE result, on the archive worker. */
    public static void selectFromPicker(NiagramXfMoments.Owner owner,SQLiteDatabase db,Uri tree,int resultFlags)throws IOException{
        if(!owner.live()||!treeAddress(tree))throw new IOException("Invalid selected folder");int rw=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if((resultFlags&rw)!=rw)throw new IOException("Read and write permission required");
        try{resolver().takePersistableUriPermission(tree,rw);}catch(RuntimeException denied){throw new IOException("Persistent folder permission unavailable",denied);}
        if(!owner.live()||!granted(tree))throw new IOException("Persistent folder permission unavailable");
        LinkedHashMap<String,Root> known=roots(owner);Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));Document top=query(parent);if(top==null||!top.directory||(top.flags&DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)==0)throw new IOException("Selected provider cannot create archive files");
        Root chosen=null;
        for(Root root:known.values())if(root.tree.equals(tree)){try{Document doc=query(root.folder);if(doc!=null&&doc.directory&&(doc.flags&DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)!=0){chosen=root;break;}}catch(IOException unavailable){/* A removed old namespace does not authorize deleting or replacing it. */}}
        if(chosen==null){if(known.size()>=MAX_ROOTS){HashSet<String> referenced=new HashSet<>();synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT DISTINCT root FROM attachment_documents",null)){while(c.moveToNext())referenced.add(c.getString(0));}}known.entrySet().removeIf(e->!referenced.contains(e.getKey()));}if(known.size()>=MAX_ROOTS)throw new IOException("Archive folder history limit reached");String name="NiagramAttachments_"+owner.uid+"_a"+owner.account+"_"+UUID.randomUUID().toString().replace("-","");if(!owner.live())throw new IOException("Folder selection cancelled");Session check=new Session(owner,known);Root parentRoot=new Root(tree,parent,"");Map<String,Document> prior=check.children(parentRoot);Uri created;
            try{created=DocumentsContract.createDocument(resolver(),parent,DocumentsContract.Document.MIME_TYPE_DIR,name);}catch(Exception unavailable){throw new IOException("Cannot create archive namespace",unavailable);}if(created==null)throw new IOException("Cannot create archive namespace");
            Uri folder=canonical(tree,created);String folderId=DocumentsContract.getDocumentId(folder);if(prior.containsKey(folderId)||folderId.equals(DocumentsContract.getTreeDocumentId(tree)))throw new IOException("Provider returned an existing archive folder");Root candidate=new Root(tree,folder,name);check.listings.remove(parent.toString());Map<String,Document> children=check.children(parentRoot);Document child=children.get(folderId);if(child==null||!child.directory)throw new IOException("Provider returned a foreign archive folder");chosen=candidate;known.put(folder.toString(),candidate);
        }
        if(!owner.live())throw new IOException("Folder selection cancelled");try{JSONArray values=new JSONArray();for(Root root:known.values())values.put(root.json());if(!owner.preferences().edit().putString(ROOTS,values.toString()).putString(SELECTED,chosen.folder.toString()).commit())throw new IOException("Cannot save archive folder");}catch(IOException e){throw e;}catch(Exception invalid){throw new IOException("Cannot save archive folder",invalid);}
    }
    private static Uri canonical(Uri tree,Uri result)throws IOException{try{if(result==null||!"content".equals(result.getScheme())||!Objects.equals(tree.getAuthority(),result.getAuthority()))throw new IOException("Foreign provider result");return DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getDocumentId(result));}catch(RuntimeException invalid){throw new IOException("Invalid document address",invalid);}}
    private static final class Document {String id,name,mime;long bytes,flags;boolean sizeKnown,directory;}
    private static final String[] PROJECTION={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_FLAGS};
    private static Document document(Cursor c){Document d=new Document();d.id=c.getString(0);d.name=c.getString(1);d.mime=c.getString(2);d.sizeKnown=!c.isNull(3);d.bytes=d.sizeKnown?c.getLong(3):0;d.flags=c.getLong(4);d.directory=DocumentsContract.Document.MIME_TYPE_DIR.equals(d.mime);return d;}
    private static Document query(Uri uri)throws IOException{try(Cursor c=resolver().query(uri,PROJECTION,null,null,null)){return c!=null&&c.moveToFirst()?document(c):null;}catch(RuntimeException unavailable){throw new IOException("Document provider unavailable",unavailable);}}
    private static String hex(byte[] digest){StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    private static boolean uriPath(String path){return path!=null&&path.startsWith("content:");}

    public static final class Ref {
        public final String locator,name,mime,txn;public final long bytes;public final File file;public final Uri uri;public final boolean available;private final Root root;
        private Ref(String locator,String name,String mime,String txn,long bytes,File file,Uri uri,Root root,boolean available){this.locator=locator;this.name=name;this.mime=mime;this.txn=txn;this.bytes=bytes;this.file=file;this.uri=uri;this.root=root;this.available=available;}
    }
    public static final class Prepared {public final Ref ref;private Prepared(Ref ref){this.ref=ref;}}
    public static final class Session {
        private final NiagramXfMoments.Owner owner;private final LinkedHashMap<String,Root> known;private final Map<String,Map<String,Document>> listings=new HashMap<>();private int listed;
        public Session(NiagramXfMoments.Owner owner)throws IOException{this(owner,roots(owner));}
        private Session(NiagramXfMoments.Owner owner,LinkedHashMap<String,Root> known){this.owner=owner;this.known=known;}
        private void live()throws IOException{if(!owner.live())throw new IOException("Archive operation cancelled");}
        private Map<String,Document> children(Root root)throws IOException{
            live();if(!granted(root.tree,false))throw new IOException("Archive read permission lost");String key=root.folder.toString();Map<String,Document> cached=listings.get(key);if(cached!=null)return cached;
            Document folder=query(root.folder);if(folder==null||!folder.directory)throw new IOException("Archive folder unavailable");Map<String,Document> result=new HashMap<>();Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(root.tree,DocumentsContract.getDocumentId(root.folder));
            try(Cursor c=resolver().query(children,PROJECTION,null,null,null)){if(c==null)throw new IOException("Cannot inspect archive folder");if(c.getExtras()!=null&&c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))throw new IOException("Archive provider is still loading");while(c.moveToNext()){live();if(++listed>MAX_LISTED)throw new IOException("Archive folder inspection limit");Document d=document(c);if(d.id==null||result.put(d.id,d)!=null)throw new IOException("Invalid provider document listing");}if(c.getExtras()!=null&&c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))throw new IOException("Archive provider is still loading");}
            catch(IOException e){throw e;}catch(RuntimeException unavailable){throw new IOException("Cannot inspect archive folder",unavailable);}listings.put(key,result);return result;
        }
        private Document member(Root root,Uri uri)throws IOException{
            if(!treeAddress(uri)||!Objects.equals(root.tree.getAuthority(),uri.getAuthority())||!DocumentsContract.getTreeDocumentId(root.tree).equals(DocumentsContract.getTreeDocumentId(uri)))throw new IOException("Foreign archive address");String id=DocumentsContract.getDocumentId(uri);if(id.equals(DocumentsContract.getDocumentId(root.folder))||id.equals(DocumentsContract.getTreeDocumentId(root.tree)))throw new IOException("Archive root is not an attachment");return children(root).get(id);
        }
        public Ref lookup(SQLiteDatabase db,String path,long expected,String mime)throws IOException{
            live();if(!uriPath(path)){File file=local(owner,path);if(file==null)return null;return new Ref(path,file.getName(),mime,null,expected,file,null,null,file.isFile()&&file.length()==expected);}
            String txn,rootKey,name;long bytes;int state;
            synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT txn,root,name,bytes,state FROM attachment_documents WHERE uri=?",new String[]{path})){if(!c.moveToFirst())return null;txn=c.getString(0);rootKey=c.getString(1);name=c.getString(2);bytes=c.getLong(3);state=c.getInt(4);}}
            Root root=known.get(rootKey);if(root==null||!NiagramXfAttachmentFiles.ownedName(name)||bytes!=expected||state!=2)return new Ref(path,name,mime,txn,expected,null,Uri.parse(path),root,false);
            boolean available=false;Uri uri=Uri.parse(path);try{Document item=member(root,uri);available=item!=null&&!item.directory&&(!item.sizeKnown||item.bytes==expected);}catch(IOException unavailable){available=false;}
            return new Ref(path,name,mime,txn,expected,null,uri,root,available);
        }
        public Prepared create(SQLiteDatabase db,File source,long size,String hash,String finalName,String mime,BooleanSupplier valid)throws Exception{
            live();if(size<=0||size>NiagramXfAttachments.MAX_FILE||source.length()!=size||hash==null||!hash.matches("[a-f0-9]{64}")||!NiagramXfAttachmentFiles.ownedName(finalName))throw new IOException("Invalid attachment copy");Root root=known.get(selectedKey(owner));if(root==null)throw new IOException("Selected archive folder not registered");if(!granted(root.tree))throw new IOException("Archive write permission lost");Map<String,Document> prior=children(root);if(!valid.getAsBoolean())throw new IOException("Archive copy cancelled");
            String txn=UUID.randomUUID().toString(),stageName="copy_"+txn+".part";
            synchronized(NiagramXfHistory.LOCK){live();try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM attachment_documents WHERE state<>2",null)){c.moveToFirst();if(c.getInt(0)>=MAX_PENDING)throw new IOException("Unfinished provider copies require cleanup");}ContentValues values=new ContentValues();values.put("txn",txn);values.put("root",root.folder.toString());values.put("name",finalName);values.put("stage_name",stageName);values.put("bytes",size);values.put("state",0);values.put("created_at",System.currentTimeMillis()/1000);if(db.insertOrThrow("attachment_documents",null,values)<0)throw new IOException("Cannot record provider copy intent");}
            Uri result=DocumentsContract.createDocument(resolver(),root.folder,mime,stageName);if(result==null)throw new IOException("Provider did not create an attachment");Uri uri=canonical(root.tree,result);String id=DocumentsContract.getDocumentId(uri);if(prior.containsKey(id)||id.equals(DocumentsContract.getDocumentId(root.folder))||id.equals(DocumentsContract.getTreeDocumentId(root.tree)))throw new IOException("Provider returned an existing document");
            // Persist the exact returned document identity before opening or writing it. Unknown create outcomes are never guessed away.
            synchronized(NiagramXfHistory.LOCK){ContentValues values=new ContentValues();values.put("uri",uri.toString());values.put("state",1);if(db.update("attachment_documents",values,"txn=? AND state=0",new String[]{txn})!=1)throw new IOException("Cannot record provider document");}
            listings.remove(root.folder.toString());Document created=member(root,uri);if(created==null||created.directory||(created.flags&DocumentsContract.Document.FLAG_SUPPORTS_WRITE)==0||(created.flags&DocumentsContract.Document.FLAG_SUPPORTS_DELETE)==0)throw new IOException("Provider cannot safely store attachment copies");
            long total=0;try(InputStream in=new FileInputStream(source);OutputStream out=resolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Cannot open provider output");byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){if(!valid.getAsBoolean()||total+n>size)throw new IOException("Archive copy cancelled");out.write(buffer,0,n);total+=n;}if(total!=size||!valid.getAsBoolean())throw new IOException("Archive copy changed");out.flush();}
            MessageDigest digest=MessageDigest.getInstance("SHA-256");total=0;try(InputStream in=resolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot verify provider copy");byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){if(!valid.getAsBoolean()||total+n>size)throw new IOException("Provider copy verification cancelled");digest.update(buffer,0,n);total+=n;}}
            if(total!=size||!hash.equals(hex(digest.digest()))||!valid.getAsBoolean())throw new IOException("Provider copy verification failed");listings.remove(root.folder.toString());return new Prepared(new Ref(uri.toString(),finalName,mime,txn,size,null,uri,root,true));
        }
        public void indexed(SQLiteDatabase db,Prepared prepared)throws IOException{ContentValues values=new ContentValues();values.put("state",2);if(db.update("attachment_documents",values,"txn=? AND uri=? AND state=1",new String[]{prepared.ref.txn,prepared.ref.locator})!=1)throw new IOException("Provider index commit failed");}
        public boolean remove(SQLiteDatabase db,Ref ref)throws IOException{
            live();if(ref==null)return false;if(ref.file!=null){File path=local(owner,ref.locator);return path!=null&&(!path.exists()||path.isFile()&&path.delete());}
            if(ref.root==null||ref.txn==null)return false;if(!granted(ref.root.tree))throw new IOException("Archive write permission lost");String actualRoot;try(Cursor c=db.rawQuery("SELECT root FROM attachment_documents WHERE txn=? AND uri=?",new String[]{ref.txn,ref.locator})){if(!c.moveToFirst())return false;actualRoot=c.getString(0);}if(!actualRoot.equals(ref.root.folder.toString()))return false;
            listings.remove(actualRoot);Document document=member(ref.root,ref.uri);if(document==null)return true;if(document.directory)throw new IOException("Cannot delete an archive directory");boolean deleted=DocumentsContract.deleteDocument(resolver(),ref.uri);listings.remove(actualRoot);return deleted;
        }
        /** Remove only journaled, returned document identities with no committed canonical attachment row. */
        public boolean recover(SQLiteDatabase db)throws IOException{
            ArrayList<Ref> orphans=new ArrayList<>();boolean complete=true;
            synchronized(NiagramXfHistory.LOCK){try(Cursor c=db.rawQuery("SELECT txn,uri,root,name,bytes FROM attachment_documents d WHERE NOT EXISTS (SELECT 1 FROM attachment_uri_items a WHERE a.path=d.uri)",null)){while(c.moveToNext()){if(c.isNull(1)){complete=false;continue;}Root root=known.get(c.getString(2));orphans.add(new Ref(c.getString(1),c.getString(3),"application/octet-stream",c.getString(0),c.getLong(4),null,Uri.parse(c.getString(1)),root,false));}}}
            for(Ref orphan:orphans){live();try{if(remove(db,orphan)){synchronized(NiagramXfHistory.LOCK){db.delete("attachment_documents","txn=? AND uri=?",new String[]{orphan.txn,orphan.locator});}}else complete=false;}catch(IOException|RuntimeException unavailable){complete=false;}}
            return complete;
        }
        public InputStream open(SQLiteDatabase db,Ref ref,long expected,String hash,BooleanSupplier permitted)throws IOException{
            live();if(ref==null||!ref.available||expected<=0||expected>NiagramXfAttachments.MAX_FILE)throw new IOException("Attachment copy unavailable");InputStream input;
            if(ref.file!=null){File checked=local(owner,ref.locator);if(checked==null||!checked.isFile()||checked.length()!=expected)throw new IOException("Attachment copy changed");input=new FileInputStream(checked);}else{Document doc=member(ref.root,ref.uri);if(doc==null||doc.directory)throw new IOException("Attachment copy unavailable");input=resolver().openInputStream(ref.uri);if(input==null)throw new IOException("Cannot open attachment copy");}
            return new VerifiedInput(input,expected,hash,()->owner.live()&&permitted.getAsBoolean());
        }
    }
    private static File local(NiagramXfMoments.Owner owner,String path){try{if(path==null||uriPath(path))return null;File source=new File(path),raw=NiagramXfAttachments.directory(owner).getAbsoluteFile(),folder=raw.getCanonicalFile();if(raw.getParentFile()==null||!folder.equals(new File(raw.getParentFile().getCanonicalFile(),raw.getName()))||!NiagramXfAttachmentFiles.ownedName(source.getName()))return null;File canonical=source.getCanonicalFile();if(!canonical.equals(new File(folder,source.getName()))||!canonical.getParentFile().equals(folder))return null;return !canonical.exists()||NiagramXfAttachmentFiles.directFile(raw,canonical)!=null?canonical:null;}catch(IOException|RuntimeException invalid){return null;}}
    public static long pendingBytes(SQLiteDatabase db){try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(bytes),0) FROM attachment_documents d WHERE NOT EXISTS (SELECT 1 FROM attachment_uri_items a WHERE a.path=d.uri)",null)){return c.moveToFirst()?Math.max(0,c.getLong(0)):0;}}
    private static final class VerifiedInput extends FilterInputStream {
        private final long expected;private final String hash;private final BooleanSupplier permitted;private final MessageDigest digest;private long read;private boolean finished;
        VerifiedInput(InputStream input,long expected,String hash,BooleanSupplier permitted)throws IOException{super(input);this.expected=expected;this.hash=hash;this.permitted=permitted;try{digest=MessageDigest.getInstance("SHA-256");}catch(Exception unavailable){input.close();throw new IOException(unavailable);}}
        @Override public int read()throws IOException{byte[] one=new byte[1];int n=read(one,0,1);return n<0?-1:one[0]&255;}
        @Override public int read(byte[] b,int off,int len)throws IOException{if(!permitted.getAsBoolean())throw new IOException("Attachment read cancelled");int n=super.read(b,off,len);if(n>0){if(read+n>expected)throw new IOException("Attachment copy grew");digest.update(b,off,n);read+=n;}else if(n<0&&!finished){finished=true;if(read!=expected||!hash.equals(hex(digest.digest())))throw new IOException("Attachment copy changed");}return n;}
        @Override public long skip(long bytes)throws IOException{long done=0;byte[] buffer=new byte[(int)Math.min(65536,Math.max(1,bytes))];while(done<bytes){int n=read(buffer,0,(int)Math.min(buffer.length,bytes-done));if(n<0)break;done+=n;}return done;}
        @Override public boolean markSupported(){return false;}
        @Override public synchronized void mark(int ignored){}
        @Override public synchronized void reset()throws IOException{throw new IOException("Verified attachment streams cannot rewind");}
    }
}

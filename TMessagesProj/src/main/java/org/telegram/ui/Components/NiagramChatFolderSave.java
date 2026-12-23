package org.telegram.ui.Components;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.widget.Toast;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.*;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Original per-chat media save/download; scoped Android storage replaces obsolete broad storage access. */
public final class NiagramChatFolderSave implements NotificationCenter.NotificationCenterDelegate {
    private static final int REQUEST_TREE=19513;
    private final BaseFragment host;
    private final int account,login;
    private final long owner;
    private final BooleanSupplier scope;
    private final LinkedHashMap<String,MessageObject> messages=new LinkedHashMap<>();
    private final HashSet<String> waiting=new HashSet<>();
    private final String folder;
    private AlertDialog progress;
    private volatile boolean closed;
    private Uri tree;
    public NiagramChatFolderSave(BaseFragment host,ArrayList<MessageObject> items,String title,BooleanSupplier scope){
        this.host=host;this.account=host.getCurrentAccount();this.scope=scope;UserConfig user=UserConfig.getInstance(account);
        owner=user.getClientUserId();login=user.loginTime;folder=safeName(title,"chat",80);
        if(items==null||items.isEmpty()||items.size()>1000)throw new IllegalArgumentException("Media selection");
        for(MessageObject m:items){if(!eligible(account,m))throw new IllegalArgumentException("Ineligible media save");messages.put(m.getFileName(),m);}
    }
    public static boolean eligible(int account,MessageObject message){
        return message!=null&&message.currentAccount==account&&message.messageOwner!=null&&!message.deleted&&!message.isEphemeral()
                &&!message.niagramMarkedSnapshot&&!message.messageOwner.noforwards&&!message.isSponsored()&&!message.isSecretMedia()&&message.canForwardMessage()
                &&(message.messageOwner.media==null||message.messageOwner.media.ttl_seconds==0)
                &&!MessagesController.getInstance(account).isPeerNoForwards(message.getDialogId())
                &&(message.getDocument()!=null||message.messageOwner.media!=null&&message.messageOwner.media.photo instanceof TLRPC.TL_photo)
                &&message.getFileName()!=null&&!message.getFileName().isEmpty();
    }
    private boolean owns(){UserConfig user=UserConfig.getInstance(account);if(closed||host.isFinished||host.getParentActivity()==null
            ||host.getCurrentAccount()!=account||!scope.getAsBoolean()||SharedConfig.appLocked||NiagramConfig.accountOff(account)
            ||!user.isClientActivated()||user.getClientUserId()!=owner||user.loginTime!=login)return false;
        for(MessageObject m:messages.values())if(!eligible(account,m))return false;return true;}
    public static String safeName(String value,String fallback,int max){
        if(value==null)value="";StringBuilder result=new StringBuilder();int count=0;
        for(int i=0;i<value.length()&&count<max;){int cp=value.codePointAt(i);i+=Character.charCount(cp);
            if(Character.isISOControl(cp)||cp>=0xd800&&cp<=0xdfff||cp=='/'||cp=='\\'||cp==':'||cp==0)continue;
            result.appendCodePoint(cp);count++;}
        String name=result.toString().trim();return name.isEmpty()||name.equals(".")||name.equals("..")?fallback:name;
    }
    public void start(){
        if(!owns())return;
        if(Build.VERSION.SDK_INT<29){Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            try{host.startActivityForResult(intent,REQUEST_TREE);}catch(Exception e){FileLog.e(e);fail();}return;}
        begin();
    }
    public boolean result(int request,int code,Intent data){
        if(request!=REQUEST_TREE)return false;
        if(!owns()||code!=Activity.RESULT_OK||data==null||data.getData()==null){close();return true;}
        tree=data.getData();begin();return true;
    }
    private void begin(){
        if(!owns())return;NotificationCenter center=NotificationCenter.getInstance(account);center.addObserver(this,NotificationCenter.fileLoaded);center.addObserver(this,NotificationCenter.fileLoadFailed);
        progress=new AlertDialog(host.getParentActivity(),AlertDialog.ALERT_TYPE_SPINNER,host.getResourceProvider());
        progress.setMessage(LocaleController.getString(R.string.Loading));progress.setOnCancelListener(d->close());host.showDialog(progress);
        FileLoader loader=FileLoader.getInstance(account);
        for(Map.Entry<String,MessageObject> entry:messages.entrySet()){
            MessageObject m=entry.getValue();File file=source(m);if(file!=null&&file.isFile()&&file.length()>0)continue;
            waiting.add(entry.getKey());if(loader.isLoadingFile(entry.getKey()))continue;
            if(m.getDocument()!=null)loader.loadFile(m.getDocument(),m,FileLoader.PRIORITY_HIGH,0);
            else{
                TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(m.photoThumbs,AndroidUtilities.getPhotoSize());
                if(size==null){fail();return;}loader.loadFile(ImageLocation.getForPhoto(size,m.messageOwner.media.photo),m,"jpg",FileLoader.PRIORITY_HIGH,0);
            }
        }
        if(waiting.isEmpty())copy();
    }
    private File source(MessageObject m){
        if(m.messageOwner.attachPath!=null&&!m.messageOwner.attachPath.isEmpty()){File file=new File(m.messageOwner.attachPath);if(file.isFile())return file;}
        return FileLoader.getInstance(account).getPathToMessage(m.messageOwner);
    }
    @Override public void didReceivedNotification(int id,int eventAccount,Object...args){
        if(eventAccount!=account||args.length==0||!(args[0] instanceof String)||!waiting.contains(args[0]))return;
        if(!owns()){close();return;}
        if(id==NotificationCenter.fileLoadFailed){fail();return;}
        if(id==NotificationCenter.fileLoaded){waiting.remove(args[0]);if(waiting.isEmpty())copy();}
    }
    private void unobserve(){NotificationCenter center=NotificationCenter.getInstance(account);center.removeObserver(this,NotificationCenter.fileLoaded);center.removeObserver(this,NotificationCenter.fileLoadFailed);}
    private void copy(){
        unobserve();if(!owns()){close();return;}
        final Context context=host.getParentActivity().getApplicationContext();final Uri selectedTree=tree;
        Utilities.globalQueue.postRunnable(()->{
            ContentResolver resolver=context.getContentResolver();ArrayList<Uri> created=new ArrayList<>();
            try{
                Uri directory=null;
                if(Build.VERSION.SDK_INT<29){
                    Uri parent=DocumentsContract.buildDocumentUriUsingTree(selectedTree,DocumentsContract.getTreeDocumentId(selectedTree));
                    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(selectedTree,DocumentsContract.getDocumentId(parent));
                    try(android.database.Cursor cursor=resolver.query(children,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
                        if(cursor!=null)while(cursor.moveToNext())if(folder.equals(cursor.getString(1))&&DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2))){directory=DocumentsContract.buildDocumentUriUsingTree(selectedTree,cursor.getString(0));break;}}
                    if(directory==null)directory=DocumentsContract.createDocument(resolver,parent,DocumentsContract.Document.MIME_TYPE_DIR,folder);
                    if(directory==null)throw new IOException("Folder unavailable");
                }
                for(MessageObject message:messages.values()){
                    if(!owns())throw new IOException("Retired media save");File input=source(message);if(input==null||!input.isFile()||input.length()<=0)throw new IOException("Downloaded file unavailable");
                    String name=message.getDocument()==null?message.getFileName():FileLoader.getDocumentFileName(message.getDocument());
                    name=safeName(name,"media_"+message.getId(),180);String mime=message.getMimeType();if(mime==null||mime.isEmpty())mime="application/octet-stream";
                    Uri output;
                    if(Build.VERSION.SDK_INT>=29){ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
                        values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Niagram/"+folder);values.put(MediaStore.MediaColumns.IS_PENDING,1);
                        output=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
                    }else output=DocumentsContract.createDocument(resolver,directory,mime,name);
                    if(output==null)throw new IOException("Output unavailable");created.add(output);
                    try(InputStream in=new FileInputStream(input);OutputStream out=resolver.openOutputStream(output,"w")){
                        if(out==null)throw new IOException("Output stream unavailable");copyBounded(in,out,input.length(),this::owns);
                    }
                }
                if(!owns())throw new IOException("Retired media save");
                if(Build.VERSION.SDK_INT>=29)for(Uri output:created){if(!owns())throw new IOException("Retired media save");ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);if(resolver.update(output,ready,null,null)<=0)throw new IOException("Unable to publish saved media");}
                AndroidUtilities.runOnUIThread(()->{if(owns())Toast.makeText(context,LocaleController.getString(R.string.BiftorSaveToChatFolder)+": "+folder,Toast.LENGTH_LONG).show();close();});
            }catch(Exception e){FileLog.e(e);for(Uri uri:created)try{if(Build.VERSION.SDK_INT>=29)resolver.delete(uri,null,null);else DocumentsContract.deleteDocument(resolver,uri);}catch(Exception ignored){}
                AndroidUtilities.runOnUIThread(()->{if(owns())fail();else close();});}
        });
    }
    public static void copyBounded(InputStream in,OutputStream out,long expected,BooleanSupplier valid)throws IOException{
        if(expected<=0)throw new IOException("Empty media");byte[] buffer=new byte[32768];long copied=0;int n;
        while((n=in.read(buffer))!=-1){if(!valid.getAsBoolean()||n>expected-copied)throw new IOException("Media changed or retired");out.write(buffer,0,n);copied+=n;}
        if(copied!=expected||!valid.getAsBoolean())throw new IOException("Incomplete media");
    }
    private void fail(){if(owns())Toast.makeText(host.getParentActivity(),LocaleController.getString(R.string.ErrorOccurred),Toast.LENGTH_LONG).show();close();}
    public void close(){closed=true;unobserve();waiting.clear();if(progress!=null){progress.dismiss();progress=null;}}
}

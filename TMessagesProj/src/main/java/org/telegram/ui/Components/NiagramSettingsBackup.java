package org.telegram.ui.Components;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.*;
import java.io.*;
import java.util.*;

/** BGram backup actions with the user's scoped file chooser and native Saved Messages upload. */
public final class NiagramSettingsBackup {
    private static final int SAVE=19352,LOAD=19353,MAX_FONT=32*1024*1024;
    private static final String KIND="__niagram_backup_kind_v1",OWNER="__niagram_backup_owner_v1";
    private final BaseFragment host;private final Runnable changed;
    private int account,login,kind=-1;private long owner,generation;
    private byte[] pending;private boolean closed;
    private static final String[] NAMES={"NiagramGlobalConfig","NiagramConfig","NiagramFavouriteChats","NiagramHiddenChats","NiagramFonts","NiagramDialogFolders","NiagramMarkedMessages"};
    private static final int[] LABELS={R.string.BiftorBackUpGlobal,R.string.BiftorBackUpMain,R.string.BiftorBackUpFav,R.string.BiftorBackUpHidden,
            R.string.BiftorBackUpFonts,R.string.BiftorBackUpFolders,R.string.BiftorBackUpMarkedMessages,R.string.BiftorBackUpAllAndSaveToCloud};
    private static final String[] FONT_KEYS={"BIFTOR_LIGHT_FONT","BIFTOR_BOLD_FONT","BIFTOR_ITALIC_FONT","BIFTOR_MONO_FONT"};

    public NiagramSettingsBackup(BaseFragment host,Runnable changed){this.host=host;this.changed=changed;}
    private boolean stillOwner(){UserConfig u=UserConfig.getInstance(account);return u.isClientActivated()&&u.getClientUserId()==owner&&u.loginTime==login;}
    private boolean owns(long token){return !closed&&token==generation&&!host.isFinished&&host.getParentActivity()!=null
            &&host.getCurrentAccount()==account&&!SharedConfig.appLocked&&stillOwner();}
    private boolean capture(){
        if(host.getParentActivity()==null||host.isFinished||SharedConfig.appLocked)return false;
        account=host.getCurrentAccount();UserConfig user=UserConfig.getInstance(account);
        owner=user.getClientUserId();login=user.loginTime;generation++;pending=null;kind=-1;closed=false;
        return user.isClientActivated()&&owner>0;
    }
    private ArrayList<File> fonts(){
        ArrayList<File> files=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        for(String key:FONT_KEYS){File file=NiagramFonts.file(NiagramConfig.global().getString(key,""));
            if(file!=null&&file.isFile()&&file.length()>0&&file.length()<=MAX_FONT&&seen.add(file.getName()))files.add(file);}
        return files;
    }
    private void scopes(int title,boolean reset,Utilities.Callback<Integer> action){
        if(!capture())return;final long token=generation;ArrayList<Integer> indices=new ArrayList<>();ArrayList<CharSequence> labels=new ArrayList<>();
        for(int i=0;i<LABELS.length;i++){
            if(reset&&i>3&&i!=6)continue;
            if(!reset&&i==4&&fonts().isEmpty())continue;
            if(!reset&&i==5&&MessagesController.getInstance(account).getDialogFilters().isEmpty())continue;
            indices.add(i);labels.add(LocaleController.getString(reset&&i==6?R.string.BiftorRestoreMarkedMessagesToDef:LABELS[i]));
        }
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(title))
                .setItems(labels.toArray(new CharSequence[0]),(dialog,which)->{if(owns(token))action.run(indices.get(which));}).create());
    }
    public void backup(){scopes(R.string.BiftorBackUp,false,this::save);}
    private HashMap<String,Object> settings(int which){
        HashMap<String,Object> values=new HashMap<>();
        if(which<2){SharedPreferences prefs=which==0?NiagramConfig.global():NiagramConfig.account(account);
            for(Map.Entry<String,?> row:prefs.getAll().entrySet())if(!protectedKey(row.getKey()))values.put(row.getKey(),row.getValue());}
        else values.put(which==2?"FAVOURITE_CHATS":"HIDDEN_CHATS",NiagramDialogFlags.snapshot(account,which==3));
        return values;
    }
    private byte[] encode(int which,HashMap<String,Object> values)throws IOException{
        values.put(KIND,which);values.put(OWNER,owner);return NiagramSettingsBackupCodec.encode(values);
    }
    private static HashMap<String,Object> value(String key,String value){HashMap<String,Object> map=new HashMap<>();map.put(key,value);return map;}
    private void save(int which){
        final long token=generation;kind=which;
        try{
            if(which==4){saveFont(token);return;}
            if(which==7){allToCloud(token);return;}
            if(which==6){NiagramMarkedStore.getInstance(account).exportBackup((json,error)->{
                if(!owns(token))return;try{if(error!=null||json==null)throw new IOException("Bookmark export failed",error);
                    readySave(which,encode(which,value("backup_marked_messages",NiagramFolderBackup.pack(json))),null,token);
                }catch(Exception e){FileLog.e(e);message(R.string.BiftorBackUpUnSuccessful);}});return;}
            HashMap<String,Object> values=which==5?value("backup_folder",NiagramFolderBackup.snapshot(account)):settings(which);
            readySave(which,encode(which,values),null,token);
        }catch(Exception error){pending=null;FileLog.e(error);message(R.string.BiftorBackUpUnSuccessful);}
    }
    private void readySave(int which,byte[] bytes,String name,long token){
        if(!owns(token))return;kind=which;pending=bytes;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE,name!=null?name:NAMES[which]+"_"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".BGram");
        host.startActivityForResult(intent,SAVE);
    }
    private void saveFont(long token){
        ArrayList<File> files=fonts();if(files.isEmpty()){message(R.string.BiftorBackUpUnSuccessful);return;}
        CharSequence[] labels=new CharSequence[files.size()];for(int i=0;i<labels.length;i++)labels[i]=files.get(i).getName();
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorBackUpFonts)).setItems(labels,(dialog,which)->{
            if(!owns(token))return;File file=files.get(which);
            Utilities.globalQueue.postRunnable(()->{try{byte[] bytes=readFont(file);
                AndroidUtilities.runOnUIThread(()->{if(owns(token))readySave(4,bytes,file.getName(),token);});
            }catch(Exception error){FileLog.e(error);AndroidUtilities.runOnUIThread(()->{if(owns(token))message(R.string.BiftorBackUpUnSuccessful);});}});
        }).create());
    }
    private static byte[] readFont(File file)throws IOException{
        if(file==null||file.length()<=0||file.length()>MAX_FONT)throw new IOException("Invalid font size");
        ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=new FileInputStream(file)){byte[] buffer=new byte[16384];int count;
            while((count=in.read(buffer))!=-1){if(count>MAX_FONT-out.size())throw new IOException("Font too large");out.write(buffer,0,count);}}
        return out.toByteArray();
    }
    private void allToCloud(long token)throws Exception{
        LinkedHashMap<String,byte[]> data=new LinkedHashMap<>();for(int i=0;i<4;i++)data.put(NAMES[i]+".BGram",encode(i,settings(i)));
        data.put(NAMES[5]+".BGram",encode(5,value("backup_folder",NiagramFolderBackup.snapshot(account))));
        ArrayList<File> fontFiles=fonts();
        NiagramMarkedStore.getInstance(account).exportBackup((json,error)->{
            if(!owns(token))return;
            try{if(error!=null||json==null)throw new IOException("Bookmark export failed",error);
                data.put(NAMES[6]+".BGram",encode(6,value("backup_marked_messages",NiagramFolderBackup.pack(json))));
                StringBuilder description=new StringBuilder(LocaleController.getString(R.string.SavedMessages)).append("\nID: ").append(owner);
                for(String name:data.keySet())description.append("\n").append(name);for(File file:fontFiles)description.append("\n").append(file.getName());
                host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorBackUpAllAndSaveToCloud)).setMessage(description.toString())
                        .setPositiveButton(LocaleController.getString(R.string.Send),(d,w)->{if(owns(token))sendCloud(data,fontFiles,token);})
                        .setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
            }catch(Exception e){FileLog.e(e);message(R.string.BiftorBackUpUnSuccessful);}
        });
    }
    private void sendCloud(LinkedHashMap<String,byte[]> data,ArrayList<File> fonts,long token){
        final Context context=host.getParentActivity().getApplicationContext();
        Utilities.globalQueue.postRunnable(()->{
            ArrayList<String> paths=new ArrayList<>();
            try{
                if(!stillOwner())return;
                File folder=new File(context.getCacheDir(),"niagram-backup-"+UUID.randomUUID());if(!folder.mkdirs())throw new IOException("Backup staging unavailable");
                for(Map.Entry<String,byte[]> entry:data.entrySet()){File file=new File(folder,entry.getKey());try(OutputStream out=new FileOutputStream(file)){out.write(entry.getValue());}paths.add(file.getPath());}
                for(File font:fonts){File file=new File(folder,font.getName());try(OutputStream out=new FileOutputStream(file)){out.write(readFont(font));}paths.add(file.getPath());}
                AndroidUtilities.runOnUIThread(()->{
                    if(!owns(token))return;
                    SendMessagesHelper.prepareSendingDocuments(AccountInstance.getInstance(account),paths,new ArrayList<>(paths),null,(String)null,null,
                            owner,null,null,null,null,null,true,0,null,null,0,false,0);
                });
            }catch(Exception error){FileLog.e(error);AndroidUtilities.runOnUIThread(()->{if(owns(token))message(R.string.BiftorBackUpUnSuccessful);});}
        });
    }
    public void restore(File source){
        if(source==null||!source.isFile()||source.length()<=0||source.length()>NiagramSettingsBackupCodec.MAX_BYTES||!capture())return;
        final long token=generation;Utilities.globalQueue.postRunnable(()->{
            try(InputStream input=new FileInputStream(source);ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[16384];int n;while((n=input.read(buffer))!=-1){if(n>NiagramSettingsBackupCodec.MAX_BYTES-bytes.size())throw new IOException("Backup too large");bytes.write(buffer,0,n);}
                HashMap<String,Object> values=NiagramSettingsBackupCodec.decode(bytes.toByteArray());
                AndroidUtilities.runOnUIThread(()->{if(owns(token))selectRestore(values,token);});
            }catch(Exception error){FileLog.e(error);AndroidUtilities.runOnUIThread(()->{if(owns(token))message(R.string.NiagramBackupInvalid);});}
        });
    }
    public void restore(){
        if(!capture())return;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{host.startActivityForResult(intent,LOAD);}catch(Exception error){FileLog.e(error);message(R.string.BiftorBackUpUnSuccessful);}
    }
    public boolean result(int request,int result,Intent data){
        if(request!=SAVE&&request!=LOAD)return false;final long token=generation;final byte[] bytes=pending;pending=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||!owns(token))return true;
        Uri uri=data.getData();Context context=host.getParentActivity().getApplicationContext();
        Utilities.globalQueue.postRunnable(()->{try{
            if(!stillOwner())return;
            if(request==SAVE){if(bytes==null)throw new IOException("No backup selected");
                try(OutputStream out=context.getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Output unavailable");out.write(bytes);out.flush();}
                AndroidUtilities.runOnUIThread(()->{if(owns(token))message(R.string.NiagramBackupSaved);});
            }else{
                ByteArrayOutputStream output=new ByteArrayOutputStream();try(InputStream in=context.getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Input unavailable");byte[] buffer=new byte[16384];int count;
                    while((count=in.read(buffer))!=-1){if(count>NiagramSettingsBackupCodec.MAX_BYTES-output.size())throw new IOException("Backup too large");output.write(buffer,0,count);}}
                HashMap<String,Object> values=NiagramSettingsBackupCodec.decode(output.toByteArray());
                AndroidUtilities.runOnUIThread(()->{if(owns(token))selectRestore(values,token);});
            }
        }catch(Exception error){FileLog.e(error);AndroidUtilities.runOnUIThread(()->{if(owns(token))message(R.string.NiagramBackupInvalid);});}});return true;
    }
    private void selectRestore(HashMap<String,Object> values,long token){
        Object savedOwner=values.get(OWNER),savedKind=values.get(KIND);
        if(savedKind instanceof Integer){int which=(Integer)savedKind;
            if(which<0||which>6||which==4){message(R.string.NiagramBackupInvalid);return;}
            if(which>0&&(!(savedOwner instanceof Long)||((Long)savedOwner)!=owner)){message(R.string.NiagramBackupWrongAccount);return;}
            confirm(which,values,token,false);
        }else if(values.containsKey("backup_folder"))confirm(5,values,token,false);
        else if(values.containsKey("backup_marked_messages"))confirm(6,values,token,false);
        else{
            CharSequence[] labels=new CharSequence[4];for(int i=0;i<4;i++)labels[i]=LocaleController.getString(LABELS[i]);
            host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(R.string.BiftorRestore))
                    .setItems(labels,(dialog,which)->{if(owns(token))confirm(which,values,token,false);}).create());
        }
    }
    public void reset(){scopes(R.string.BiftorRestoreToDef,true,which->confirm(which,new HashMap<>(),generation,true));}
    private void finishRestore(boolean success,long token){if(owns(token)){if(success){NiagramFonts.invalidate();changed.run();}message(success?R.string.BiftorRestoreSuccessful:R.string.NiagramBackupInvalid);}}
    private void confirm(int which,HashMap<String,Object> values,long token,boolean reset){
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(LocaleController.getString(reset?R.string.BiftorRestoreToDef:R.string.BiftorRestore))
                .setMessage(LocaleController.getString(LABELS[which])+"\n"+LocaleController.getString(R.string.NiagramBackupConfirm)+"\nID: "+owner)
                .setPositiveButton(LocaleController.getString(R.string.OK),(dialog,button)->{
                    if(!owns(token))return;
                    try{
                        if(which==6){
                            NiagramMarkedStore.Callback<Boolean> completed=(done,error)->finishRestore(error==null&&Boolean.TRUE.equals(done),token);
                            if(reset)NiagramMarkedStore.getInstance(account).removeAll(completed);
                            else NiagramMarkedStore.getInstance(account).restoreBackup(NiagramFolderBackup.unpack((String)values.get("backup_marked_messages")),owner,login,completed);
                            return;
                        }
                        if(which==5){NiagramFolderBackup.restore(host,(String)values.get("backup_folder"),()->owns(token),success->finishRestore(success,token));return;}
                        if(which<2)restorePreferences(which==0?NiagramConfig.global():NiagramConfig.account(account),values);
                        else{
                            String key=which==2?"FAVOURITE_CHATS":"HIDDEN_CHATS";
                            if(!reset&&(values.size()-(values.containsKey(KIND)?1:0)-(values.containsKey(OWNER)?1:0)!=1||!(values.get(key) instanceof Set)))throw new IOException("Wrong backup category");
                            HashSet<String> items=reset?new HashSet<>():new HashSet<>((Set<String>)values.get(key));
                            if(!NiagramDialogFlags.restoreSnapshot(account,owner,login,which==3,items))throw new IOException("Flag backup commit failed");
                        }
                        finishRestore(true,token);
                    }catch(Exception error){FileLog.e(error);message(R.string.NiagramBackupInvalid);}
                }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
    }
    private static boolean protectedKey(String key){return key.startsWith("NIAGRAM_")||key.startsWith("__niagram_")||key.startsWith("BIFTOR_PASSCODE")
            ||key.startsWith("BIFTOR_BAD_PASSCODE")||key.equals("BIFTOR_SET_ACCOUNT_OFF");}
    private static void put(SharedPreferences.Editor editor,String key,Object value)throws IOException{
        if(value instanceof String)editor.putString(key,(String)value);else if(value instanceof Integer)editor.putInt(key,(Integer)value);
        else if(value instanceof Long)editor.putLong(key,(Long)value);else if(value instanceof Float)editor.putFloat(key,(Float)value);
        else if(value instanceof Boolean)editor.putBoolean(key,(Boolean)value);else if(value instanceof Set)editor.putStringSet(key,new HashSet<>((Set<String>)value));
        else throw new IOException("Unsupported preference value");
    }
    private static void restorePreferences(SharedPreferences preferences,HashMap<String,Object> values)throws IOException{
        HashMap<String,Object> validated=NiagramSettingsBackupCodec.validate(values);Map<String,?> previous=preferences.getAll();SharedPreferences.Editor editor=preferences.edit().clear();
        for(Map.Entry<String,?> entry:previous.entrySet())if(protectedKey(entry.getKey()))put(editor,entry.getKey(),entry.getValue());
        for(Map.Entry<String,Object> entry:validated.entrySet())if(!protectedKey(entry.getKey()))put(editor,entry.getKey(),entry.getValue());
        if(!editor.commit()){SharedPreferences.Editor rollback=preferences.edit().clear();for(Map.Entry<String,?> entry:previous.entrySet())put(rollback,entry.getKey(),entry.getValue());
            if(!rollback.commit())FileLog.e(new IOException("Settings restore rollback failed"));throw new IOException("Settings restore commit failed");}
    }
    private void message(int label){if(host.getParentActivity()!=null)Toast.makeText(host.getParentActivity(),LocaleController.getString(label),Toast.LENGTH_LONG).show();}
    public void close(){closed=true;generation++;pending=null;}
}

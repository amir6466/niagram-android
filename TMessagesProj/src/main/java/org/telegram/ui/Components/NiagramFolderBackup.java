package org.telegram.ui.Components;

import android.util.Base64;
import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.FilterCreateActivity;

/** Original BGram folder JSON inside its serialized-string .BGram setting. */
public final class NiagramFolderBackup {
    private static final int MAX_FILTERS=100,MAX_PEERS=4096;
    private NiagramFolderBackup(){}

    static String pack(String json)throws IOException {
        if(json.length()>NiagramSettingsBackupCodec.MAX_STRING_BYTES/2)throw new IOException("Backup too large");
        SerializedData data=new SerializedData();
        try{data.writeString(json);return Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);}finally{data.cleanup();}
    }
    static String unpack(String encoded)throws IOException {
        if(encoded==null||encoded.length()>NiagramSettingsBackupCodec.MAX_STRING_BYTES)throw new IOException("Invalid backup size");
        byte[] bytes=Base64.decode(encoded,Base64.DEFAULT);SerializedData data=new SerializedData(bytes);
        try{String json=data.readString(true);if(data.remaining()!=0)throw new IOException("Trailing backup bytes");return json;}finally{data.cleanup();}
    }
    public static String snapshot(int account)throws Exception {
        JSONArray result=new JSONArray();
        for(MessagesController.DialogFilter filter:new ArrayList<>(MessagesController.getInstance(account).getDialogFilters())){
            if(result.length()>=MAX_FILTERS)throw new IOException("Too many folders");
            JSONObject row=new JSONObject();row.put("id",filter.id);row.put("name",filter.name);
            row.put("flags",filter.flags);row.put("order",filter.order);row.put("color",filter.color);row.put("title_noanimate",filter.title_noanimate);
            row.put("alwaysShow",new JSONArray(filter.alwaysShow));row.put("neverShow",new JSONArray(filter.neverShow));
            JSONArray pins=new JSONArray();for(int i=0;i<filter.pinnedDialogs.size();i++){
                JSONObject pin=new JSONObject();pin.put("dialog_id",filter.pinnedDialogs.keyAt(i));pin.put("pin",filter.pinnedDialogs.valueAt(i));pins.put(pin);
            }
            row.put("pinnedDialogs",pins);
            JSONArray entities=new JSONArray();for(TLRPC.MessageEntity entity:filter.entities){
                SerializedData data=new SerializedData();try{entity.serializeToStream(data);entities.put(Utilities.bytesToHex(data.toByteArray()));}finally{data.cleanup();}
            }
            row.put("entities",entities);result.put(row);
        }
        return pack(result.toString());
    }
    private static ArrayList<Long> peers(JSONArray data)throws Exception {
        if(data==null||data.length()>MAX_PEERS)throw new IOException("Invalid folder peers");
        ArrayList<Long> result=new ArrayList<>();HashSet<Long> seen=new HashSet<>();
        for(int i=0;i<data.length();i++){long id=NiagramBackupIdentity.longValue(data.get(i));if(id==0||!seen.add(id))throw new IOException("Invalid peer identity");result.add(id);}return result;
    }
    static ArrayList<MessagesController.DialogFilter> parse(String encoded)throws Exception {
        JSONArray rows=new JSONArray(unpack(encoded));if(rows.length()>MAX_FILTERS)throw new IOException("Too many folders");
        ArrayList<MessagesController.DialogFilter> result=new ArrayList<>();HashSet<Integer> seen=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);MessagesController.DialogFilter f=new MessagesController.DialogFilter();
            f.id=NiagramBackupIdentity.intValue(row.get("id"));if(f.id<0||!seen.add(f.id))throw new IOException("Duplicate or invalid folder ID");
            f.name=row.getString("name");if(f.name.length()>256)throw new IOException("Invalid folder title");
            f.flags=NiagramBackupIdentity.intValue(row.get("flags"));f.order=NiagramBackupIdentity.intValue(row.get("order"));f.color=row.has("color")?NiagramBackupIdentity.intValue(row.get("color")):-1;f.title_noanimate=row.optBoolean("title_noanimate",false);
            f.alwaysShow=peers(row.getJSONArray("alwaysShow"));f.neverShow=peers(row.getJSONArray("neverShow"));
            JSONArray pins=row.getJSONArray("pinnedDialogs");if(pins.length()>MAX_PEERS)throw new IOException("Too many pins");
            HashSet<Long> pinned=new HashSet<>();HashSet<Integer> positions=new HashSet<>();
            for(int j=0;j<pins.length();j++){JSONObject pin=pins.getJSONObject(j);long id=NiagramBackupIdentity.longValue(pin.get("dialog_id"));int position=NiagramBackupIdentity.intValue(pin.get("pin"));
                if(id==0||position<0||!pinned.add(id)||!positions.add(position))throw new IOException("Invalid pin");f.pinnedDialogs.put(id,position);}
            JSONArray entities=row.optJSONArray("entities");if(entities!=null){if(entities.length()>256)throw new IOException("Too many title entities");
                for(int j=0;j<entities.length();j++){String hex=entities.getString(j);if(hex.length()>65536||hex.length()%2!=0||!hex.matches("[0-9a-fA-F]+"))throw new IOException("Invalid entity");
                    SerializedData data=new SerializedData(Utilities.hexToBytes(hex));try{TLRPC.MessageEntity entity=TLRPC.MessageEntity.TLdeserialize(data,data.readInt32(true),true);
                        if(entity==null||data.remaining()!=0||entity.offset<0||entity.length<0||entity.offset>f.name.length()-entity.length)throw new IOException("Invalid entity range");f.entities.add(entity);}finally{data.cleanup();}}
            }
            result.add(f);
        }
        result.sort(Comparator.comparingInt(f->f.order));return result;
    }
    private static TLRPC.InputPeer peer(MessagesController controller,long id)throws IOException {
        TLRPC.InputPeer peer=controller.getInputPeer(id);
        if(peer==null||peer instanceof TLRPC.TL_inputPeerEmpty)throw new IOException("Folder peer is unavailable in this account");
        return peer;
    }
    private static TLRPC.TL_messages_updateDialogFilter request(MessagesController controller,MessagesController.DialogFilter filter)throws IOException {
        TLRPC.TL_messages_updateDialogFilter req=new TLRPC.TL_messages_updateDialogFilter();req.id=filter.id;req.flags|=1;
        // Native FilterCreateActivity updates an existing shared folder with this same request type.
        TLRPC.TL_dialogFilter f=new TLRPC.TL_dialogFilter();
        f.id=filter.id;f.title.text=filter.name;f.title.entities=new ArrayList<>(filter.entities);f.title_noanimate=filter.title_noanimate;
        f.contacts=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_CONTACTS)!=0;
        f.non_contacts=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS)!=0;
        f.groups=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_GROUPS)!=0;
        f.broadcasts=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_CHANNELS)!=0;
        f.bots=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_BOTS)!=0;
        f.exclude_muted=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_MUTED)!=0;
        f.exclude_read=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ)!=0;
        f.exclude_archived=(filter.flags&MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_ARCHIVED)!=0;
        f.has_my_invites=filter.isMyChatlist();if(filter.color>=0){f.flags|=TLObject.FLAG_27;f.color=filter.color;}
        ArrayList<Long> pins=new ArrayList<>();for(int i=0;i<filter.pinnedDialogs.size();i++)pins.add(filter.pinnedDialogs.keyAt(i));
        pins.sort(Comparator.comparingInt(id->filter.pinnedDialogs.get(id)));
        for(long id:pins)if(!DialogObject.isEncryptedDialog(id))f.pinned_peers.add(peer(controller,id));
        for(long id:filter.alwaysShow)if(!DialogObject.isEncryptedDialog(id)&&filter.pinnedDialogs.indexOfKey(id)<0)f.include_peers.add(peer(controller,id));
        for(long id:filter.neverShow)if(!DialogObject.isEncryptedDialog(id))f.exclude_peers.add(peer(controller,id));
        req.filter=f;return req;
    }
    public static void restore(BaseFragment host,String encoded,BooleanSupplier owns,Utilities.Callback<Boolean> completed)throws Exception {
        ArrayList<MessagesController.DialogFilter> parsed=parse(encoded);MessagesController controller=host.getMessagesController();
        ArrayList<MessagesController.DialogFilter> selected=new ArrayList<>();ArrayList<TLRPC.TL_messages_updateDialogFilter> requests=new ArrayList<>();
        HashMap<Integer,MessagesController.DialogFilter> current=new HashMap<>();for(MessagesController.DialogFilter f:controller.getDialogFilters())current.put(f.id,f);
        int total=current.size()-(current.containsKey(0)?1:0);for(MessagesController.DialogFilter f:parsed){if(f.id==0)continue;
            MessagesController.DialogFilter old=current.get(f.id);
            if(old!=null&&old.locked)throw new IOException("Folder is locked for this account");
            if(f.isChatlist()&&(old==null||!old.isChatlist()))throw new IOException("Shared folder is not joined in this account");
            if(f.isChatlist())f.flags=(f.flags&~MessagesController.DIALOG_FILTER_FLAG_CHATLIST_ADMIN)
                    |(old.flags&MessagesController.DIALOG_FILTER_FLAG_CHATLIST_ADMIN);
            if(old==null)total++;selected.add(f);requests.add(request(controller,f));
        }
        int maximum=UserConfig.getInstance(host.getCurrentAccount()).isPremium()?controller.dialogFiltersLimitPremium:controller.dialogFiltersLimitDefault;
        if(total>maximum)throw new IOException("Folder account limit");
        final int account=host.getCurrentAccount();final boolean premium=UserConfig.getInstance(account).isPremium();
        final String[] baseline={snapshot(account)};
        BooleanSupplier stable=()->{
            if(!owns.getAsBoolean()||NiagramConfig.accountOff(account)||UserConfig.getInstance(account).isPremium()!=premium)return false;
            try{return baseline[0].equals(snapshot(account));}catch(Exception error){FileLog.e(error);return false;}
        };
        class Restore {
            void next(int index){
                if(!owns.getAsBoolean())return;
                if(!stable.getAsBoolean()){completed.run(false);return;}
                if(index==selected.size()){order();return;}
                MessagesController.DialogFilter value=selected.get(index);TLRPC.TL_messages_updateDialogFilter req=requests.get(index);
                int id=host.getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
                    if(!owns.getAsBoolean())return;
                    if(!stable.getAsBoolean()){completed.run(false);return;}
                    if(error!=null||!(response instanceof TLRPC.TL_boolTrue)){if(error!=null)AlertsCreator.processError(host.getCurrentAccount(),error,host,req);completed.run(false);return;}
                    MessagesController.DialogFilter target=null;
                    for(MessagesController.DialogFilter live:controller.dialogFilters)if(live.id==value.id){target=live;break;}
                    boolean created=target==null;if(target!=null&&target.locked){completed.run(false);return;}
                    if(created)target=new MessagesController.DialogFilter();target.id=value.id;
                    FilterCreateActivity.niagramCommitRestoredFilter(target,value,created,host);
                    try{baseline[0]=snapshot(account);}catch(Exception e){FileLog.e(e);completed.run(false);return;}
                    next(index+1);
                }));host.getConnectionsManager().bindRequestToGuid(id,host.getClassGuid());
            }
            void order(){
                if(!owns.getAsBoolean())return;
                if(!stable.getAsBoolean()){completed.run(false);return;}
                LinkedHashMap<Integer,MessagesController.DialogFilter> all=new LinkedHashMap<>();
                for(MessagesController.DialogFilter f:controller.dialogFilters)all.put(f.id,f);
                ArrayList<MessagesController.DialogFilter> ordered=new ArrayList<>();
                if(!UserConfig.getInstance(host.getCurrentAccount()).isPremium()&&all.containsKey(0))ordered.add(all.remove(0));
                for(MessagesController.DialogFilter f:parsed){MessagesController.DialogFilter live=all.remove(f.id);if(live!=null)ordered.add(live);}
                ordered.addAll(all.values());TLRPC.TL_messages_updateDialogFiltersOrder req=new TLRPC.TL_messages_updateDialogFiltersOrder();
                for(MessagesController.DialogFilter f:ordered)req.order.add(f.id);
                int id=host.getConnectionsManager().sendRequest(req,(response,error)->AndroidUtilities.runOnUIThread(()->{
                    if(!owns.getAsBoolean())return;
                    if(!stable.getAsBoolean()){completed.run(false);return;}
                    if(error!=null||!(response instanceof TLRPC.TL_boolTrue)){
                        if(error!=null)AlertsCreator.processError(host.getCurrentAccount(),error,host,req);completed.run(false);return;
                    }
                    controller.dialogFilters.clear();controller.dialogFilters.addAll(ordered);
                    for(int i=0;i<ordered.size();i++)ordered.get(i).order=i;
                    host.getMessagesStorage().saveDialogFiltersOrder();controller.lockFiltersInternal();
                    host.getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);completed.run(true);
                }));host.getConnectionsManager().bindRequestToGuid(id,host.getClassGuid());
            }
        }
        new Restore().next(0);
    }
}

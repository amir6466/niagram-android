package org.telegram.ui.Components;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.Base64;
import org.telegram.messenger.*;
import org.telegram.tgnet.SerializedData;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

/** BGram's title-keyed, TL-string/base64 folder icons. Never rewrites a server folder. */
public final class NiagramFolderIcons {
    private NiagramFolderIcons() {}
    public static final String EXTRA="BIFTOR_CUSTOM_TABS_EXTRA_ICON";
    public static final String[] BUILTINS={"tab_all","tab_user","tab_group","tab_supergroup","tab_channel","tab_bot","tab_favs","tab_all_groups","tab_unread","tab_secret","tab_admin","tab_channel_admin","tab_group_admin","tab_supergroup_admin","tab_own_channel","tab_own_group","tab_own_supergroup","tab_unread_unmute","tab_contact","tab_activity","tab_add_circle","tab_add_squre","tab_airplay","tab_album","tab_alarm","tab_alert","tab_angle","tab_app","tab_artboard","tab_attachment","tab_attachment_s","tab_bag","tab_bar_chart","tab_basketball","tab_bookmark_add","tab_calender","tab_clipboard","tab_emergency","tab_factory","tab_favorite","tab_favorite_off","tab_film","tab_food","tab_game","tab_gift","tab_headphone","tab_landscape","tab_link","tab_message_text","tab_microphone","tab_music","tab_newspaper","tab_photo","tab_play","tab_play_circle","tab_text","tab_user_love","tab_users_talk","tab_video","tab_video_cam","tab_camera","tab_null"};
    private static final int[] RESOURCES={R.drawable.niagram_folder_icon_tab_all,R.drawable.niagram_folder_icon_tab_user,R.drawable.niagram_folder_icon_tab_group,R.drawable.niagram_folder_icon_tab_supergroup,R.drawable.niagram_folder_icon_tab_channel,R.drawable.niagram_folder_icon_tab_bot,R.drawable.niagram_folder_icon_tab_favs,R.drawable.niagram_folder_icon_tab_all_groups,R.drawable.niagram_folder_icon_tab_unread,R.drawable.niagram_folder_icon_tab_secret,R.drawable.niagram_folder_icon_tab_admin,R.drawable.niagram_folder_icon_tab_channel_admin,R.drawable.niagram_folder_icon_tab_group_admin,R.drawable.niagram_folder_icon_tab_supergroup_admin,R.drawable.niagram_folder_icon_tab_own_channel,R.drawable.niagram_folder_icon_tab_own_group,R.drawable.niagram_folder_icon_tab_own_supergroup,R.drawable.niagram_folder_icon_tab_unread_unmute,R.drawable.niagram_folder_icon_tab_contact,R.drawable.niagram_folder_icon_tab_activity,R.drawable.niagram_folder_icon_tab_add_circle,R.drawable.niagram_folder_icon_tab_add_squre,R.drawable.niagram_folder_icon_tab_airplay,R.drawable.niagram_folder_icon_tab_album,R.drawable.niagram_folder_icon_tab_alarm,R.drawable.niagram_folder_icon_tab_alert,R.drawable.niagram_folder_icon_tab_angle,R.drawable.niagram_folder_icon_tab_app,R.drawable.niagram_folder_icon_tab_artboard,R.drawable.niagram_folder_icon_tab_attachment,R.drawable.niagram_folder_icon_tab_attachment_s,R.drawable.niagram_folder_icon_tab_bag,R.drawable.niagram_folder_icon_tab_bar_chart,R.drawable.niagram_folder_icon_tab_basketball,R.drawable.niagram_folder_icon_tab_bookmark_add,R.drawable.niagram_folder_icon_tab_calender,R.drawable.niagram_folder_icon_tab_clipboard,R.drawable.niagram_folder_icon_tab_emergency,R.drawable.niagram_folder_icon_tab_factory,R.drawable.niagram_folder_icon_tab_favorite,R.drawable.niagram_folder_icon_tab_favorite_off,R.drawable.niagram_folder_icon_tab_film,R.drawable.niagram_folder_icon_tab_food,R.drawable.niagram_folder_icon_tab_game,R.drawable.niagram_folder_icon_tab_gift,R.drawable.niagram_folder_icon_tab_headphone,R.drawable.niagram_folder_icon_tab_landscape,R.drawable.niagram_folder_icon_tab_link,R.drawable.niagram_folder_icon_tab_message_text,R.drawable.niagram_folder_icon_tab_microphone,R.drawable.niagram_folder_icon_tab_music,R.drawable.niagram_folder_icon_tab_newspaper,R.drawable.niagram_folder_icon_tab_photo,R.drawable.niagram_folder_icon_tab_play,R.drawable.niagram_folder_icon_tab_play_circle,R.drawable.niagram_folder_icon_tab_text,R.drawable.niagram_folder_icon_tab_user_love,R.drawable.niagram_folder_icon_tab_users_talk,R.drawable.niagram_folder_icon_tab_video,R.drawable.niagram_folder_icon_tab_video_cam,R.drawable.niagram_folder_icon_tab_camera,R.drawable.niagram_folder_icon_tab_null};
    public static String encode(String value){
        if(value==null||value.length()>1024)return "";
        SerializedData data=new SerializedData();try{data.writeString(value);
            return Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP);
        }finally{data.cleanup();}
    }
    public static String decode(String value){
        if(value==null||value.isEmpty()||value.length()>8192)return "";
        SerializedData data=null;
        try{byte[] bytes=Base64.decode(value,Base64.DEFAULT);data=new SerializedData(bytes);
            String result=data.readString(true);
            // SerializedData's historical len cursor does not count string payload bytes.
            // Check actual remaining bytes and canonical TL padding instead.
            return result!=null&&result.length()<=1024&&data.remaining()==0
                &&java.util.Arrays.equals(bytes,Base64.decode(encode(result),Base64.DEFAULT))?result:"";
        }catch(Exception e){return "";}finally{if(data!=null)data.cleanup();}
    }
    public static String key(int account,boolean all,String title){
        return all?NiagramConfig.account(account).getString("BIFTOR_TAB_ALL_ICON",""):
            decode(NiagramConfig.account(account).getString(encode(title),""));
    }
    public static boolean set(int account,boolean all,String title,String icon){
        if(icon==null)icon="";if(!icon.isEmpty()&&resource(icon)==0&&!safeName(icon))return false;
        android.content.SharedPreferences.Editor editor=NiagramConfig.account(account).edit();
        if(all)editor.putString("BIFTOR_TAB_ALL_ICON",icon);
        else if(icon.isEmpty())editor.remove(encode(title));else editor.putString(encode(title),encode(icon));
        return editor.commit();
    }
    public static boolean rename(int account,String previous,String next){
        if(TextUtils.equals(previous,next))return true;
        String value=NiagramConfig.account(account).getString(encode(previous),"");
        if(value.isEmpty())return true;
        return NiagramConfig.account(account).edit().putString(encode(next),value).remove(encode(previous)).commit();
    }
    public static int resource(String name){for(int i=0;i<BUILTINS.length;i++)if(BUILTINS[i].equals(name))return RESOURCES[i];return 0;}
    public static boolean safeName(String name){
        if(name==null||name.isEmpty()||name.length()>160||name.equals(".")||name.equals("..")||name.charAt(0)=='.')return false;
        for(int i=0;i<name.length();i++){char c=name.charAt(i);if(c<32||c==127||"/\\:<>\"|?*".indexOf(c)>=0)return false;}
        return true;
    }
    public static File file(File directory,String name)throws IOException{
        if(!safeName(name))throw new IOException("Invalid icon name");
        File root=directory.getCanonicalFile(),target=new File(root,name).getCanonicalFile();
        if(!root.equals(target.getParentFile()))throw new IOException("Icon outside library");return target;
    }
    public static File directory(){return new File(ApplicationLoader.getFilesDirFixed(),"Icons");}
    public static ArrayList<String> extras(){
        ArrayList<String> names=NiagramMessageMenu.decode(NiagramConfig.global().getString(EXTRA,""));
        ArrayList<String> valid=new ArrayList<>();if(names!=null)for(String name:names)if(safeName(name)&&resource(name)==0&&!valid.contains(name))valid.add(name);return valid;
    }
    public static void saveExtras(ArrayList<String> names){NiagramConfig.global().edit().putString(EXTRA,NiagramMessageMenu.encode(names)).apply();}
    public static Drawable load(android.content.Context context,String name){
        int resource=resource(name);if(resource!=0)return context.getResources().getDrawable(resource).mutate();
        if(!safeName(name))return null;
        try{File icon=file(directory(),name);if(!icon.isFile()||icon.length()>8L*1024*1024)return null;
            BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeFile(icon.toString(),options);
            if(options.outWidth<=0||options.outHeight<=0||options.outWidth>16384||options.outHeight>16384)return null;
            options.inSampleSize=1;while(options.outWidth/options.inSampleSize>192||options.outHeight/options.inSampleSize>192)options.inSampleSize*=2;
            options.inJustDecodeBounds=false;Bitmap bitmap=BitmapFactory.decodeFile(icon.toString(),options);
            return bitmap==null?null:new BitmapDrawable(context.getResources(),bitmap);
        }catch(Exception e){FileLog.e(e);return null;}
    }
    public static int width(Drawable drawable){return Math.max(1,Math.min(AndroidUtilities.dp(40),drawable.getIntrinsicWidth()>0?drawable.getIntrinsicWidth():AndroidUtilities.dp(24)));}
    public static void editAllName(org.telegram.ui.ActionBar.BaseFragment host){
        if(host.getParentActivity()==null)return;final int account=host.getCurrentAccount();
        final long owner=host.getUserConfig().getClientUserId();final int login=host.getUserConfig().loginTime;
        EditTextBoldCursor text=new EditTextBoldCursor(host.getParentActivity());text.setTextSize(16);text.setSingleLine(true);
        text.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlack));
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        text.setText(NiagramConfig.account(account).getString("BIFTOR_TAB_ALL_NAME",""));text.setSelectAllOnFocus(true);
        host.showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(host.getParentActivity())
            .setTitle(LocaleController.getString(R.string.BiftorTabIconTextIcon)).setView(text)
            .setPositiveButton(LocaleController.getString(R.string.Save),(d,w)->{
                UserConfig user=UserConfig.getInstance(account);
                if(host.isFinished||host.getCurrentAccount()!=account||SharedConfig.appLocked||NiagramConfig.accountOff(account)
                    ||!user.isClientActivated()||owner<=0||user.getClientUserId()!=owner||user.loginTime!=login)return;
                NiagramConfig.account(account).edit().putString("BIFTOR_TAB_ALL_NAME",text.getText().toString().trim()).apply();
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
            }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
    }
}

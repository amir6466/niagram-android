package org.telegram.messenger;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import androidx.core.content.FileProvider;
import java.io.File;

/** Fixed vendor entry points, reached only by an explicit foreground selection/photo action. */
public final class NiagramSystemAi {
    public static final String KEY = "UseSystemAiService";
    public static final int ACTION = 0x4e584149;
    private static final String NOTES = "com.miui.notes";
    private static final String NOTES_SERVICE = "com.miui.notes.ai.AiTextWidgetService";
    private static final String WRITER = "com.oplus.aiwriter";
    private static final String PHOTO = "com.heytap.speechassist";
    private NiagramSystemAi() {}

    public static boolean enabled() {
        try { return NiagramXfConfig.global().getBoolean(KEY, false); }
        catch (RuntimeException invalid) { return false; }
    }
    public static String label() {
        int id=ApplicationLoader.applicationContext.getResources().getIdentifier("niagram_xf_system_ai_action","string",ApplicationLoader.applicationContext.getPackageName());
        return id==0?"System AI":LocaleController.getString("niagram_xf_system_ai_action",id);
    }
    private static boolean colorOs() {
        return (Build.VERSION.SDK_INT==35||Build.VERSION.SDK_INT==36)&&!android.text.TextUtils.isEmpty(AndroidUtilities.getSystemProperty("ro.build.version.oplusrom"));
    }
    private static boolean callable(Context context,ComponentInfo info,String permission) {
        return info!=null&&info.enabled&&info.exported&&info.applicationInfo!=null&&info.applicationInfo.enabled
                &&(info.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0
                &&(permission==null||context.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED);
    }
    private static ComponentName hyper(Context context) {
        if(Build.VERSION.SDK_INT<26||android.text.TextUtils.isEmpty(AndroidUtilities.getSystemProperty("ro.mi.os.version.name")))return null;
        try {
            PackageManager pm=context.getPackageManager();PackageInfo pkg=pm.getPackageInfo(NOTES,0);
            long version=Build.VERSION.SDK_INT>=28?pkg.getLongVersionCode():pkg.versionCode;
            if(version<1100)return null;
            ComponentName name=new ComponentName(NOTES,NOTES_SERVICE);ServiceInfo info=pm.getServiceInfo(name,0);
            return callable(context,info,info.permission)?name:null;
        } catch(RuntimeException|PackageManager.NameNotFoundException unavailable){return null;}
    }
    private static Intent resolve(Context context,Intent request,String expectedPackage) {
        try {
            ResolveInfo result=context.getPackageManager().resolveActivity(request,PackageManager.MATCH_DEFAULT_ONLY);
            if(result==null||result.activityInfo==null||!expectedPackage.equals(result.activityInfo.packageName)
                    ||!callable(context,result.activityInfo,result.activityInfo.permission))return null;
            return request.setComponent(new ComponentName(result.activityInfo.packageName,result.activityInfo.name));
        } catch(RuntimeException unavailable){return null;}
    }
    private static Intent writer(Context context) {
        return colorOs()?resolve(context,new Intent(Intent.ACTION_PROCESS_TEXT).setPackage(WRITER).setType("text/plain"),WRITER):null;
    }
    private static Intent photo(Context context) {
        return colorOs()?resolve(context,new Intent(Intent.ACTION_SEND).setPackage(PHOTO).setType("image/*"),PHOTO):null;
    }
    private static boolean access(int account,long uid,int login,NiagramRestrictedAccess.Token token) {
        if(!enabled()||!UserConfig.isValidAccount(account)||account!=UserConfig.selectedAccount)return false;
        UserConfig user=UserConfig.getInstance(account);
        return uid>0&&user.isClientActivated()&&uid==user.getClientUserId()&&login==user.loginTime
                &&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&!NiagramConfig.accountOff(account)
                &&NiagramRestrictedAccess.fullUi()&&NiagramRestrictedAccess.current(token);
    }
    private static Activity activity(Context context) {
        for(int i=0;i<8;i++) {
            if(context instanceof Activity)return (Activity)context;
            if(!(context instanceof ContextWrapper))break;
            Context next=((ContextWrapper)context).getBaseContext();if(next==context)break;context=next;
        }
        return null;
    }
    private static boolean foreground(View view) {
        Activity activity=view==null?null:activity(view.getContext());
        return view!=null&&view.isAttachedToWindow()&&view.isShown()&&!ApplicationLoader.mainInterfacePaused&&activity!=null&&!activity.isFinishing()&&!activity.isDestroyed();
    }
    public static String selected(EditText edit) {
        if(edit==null||!edit.isEnabled()||edit.getText()==null)return null;
        int input=edit.getInputType(),variation=input&android.text.InputType.TYPE_MASK_VARIATION;
        if((input&android.text.InputType.TYPE_MASK_CLASS)!=android.text.InputType.TYPE_CLASS_TEXT
                ||variation==android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD||variation==android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                ||variation==android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD||edit.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod)return null;
        int start=Math.min(edit.getSelectionStart(),edit.getSelectionEnd()),end=Math.max(edit.getSelectionStart(),edit.getSelectionEnd());
        return start>=0&&end>start&&end<=edit.length()?edit.getText().subSequence(start,end).toString():null;
    }
    public static final class Selection {
        private final int account=UserConfig.selectedAccount;
        private final long uid=UserConfig.getInstance(account).getClientUserId();
        private final int login=UserConfig.getInstance(account).loginTime;
        private final NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);
        private final View view;
        private final boolean editor;
        public Selection(View view,boolean editor){this.view=view;this.editor=editor;}
        public boolean available(CharSequence text,boolean copyAllowed,MessageObject message) {
            return access(account,uid,login,token)&&foreground(view)&&copyAllowed&&text!=null&&text.length()>0&&text.length()<=16384
                    &&(message==null||NiagramXfTranslator.ordinary(account,message))
                    &&(hyper(view.getContext())!=null||writer(view.getContext())!=null);
        }
        public void prepare(Menu menu,CharSequence text,boolean copyAllowed,MessageObject message) {
            MenuItem item=menu.findItem(ACTION);
            if(item==null)item=menu.add(Menu.NONE,ACTION,6,label());
            item.setVisible(available(text,copyAllowed,message));
        }
        public boolean run(CharSequence text,boolean copyAllowed,MessageObject message) {
            if(!available(text,copyAllowed,message))return false;
            try {
                Context context=view.getContext();ComponentName service=hyper(context);
                if(service!=null) {
                    Intent intent=new Intent().setComponent(service).putExtra("packageName",context.getPackageName()).putExtra("selectedText",text.toString())
                            .putExtra("originalViewLeft",view.getLeft()).putExtra("originalViewTop",view.getTop()).putExtra("originalViewRight",view.getRight())
                            .putExtra("originalViewBottom",view.getBottom()).putExtra("originalViewName",view.getClass().getName()).putExtra("isEditor",editor);
                    Activity activity=activity(context);Rect frame=new Rect();activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(frame);
                    intent.putExtra("left",frame.left).putExtra("top",frame.top).putExtra("right",frame.right).putExtra("bottom",frame.bottom).putExtra("taskId",activity.getTaskId());
                    context.startForegroundService(intent);return true;
                }
                Intent intent=writer(context);if(intent==null)return false;
                intent.putExtra(Intent.EXTRA_PROCESS_TEXT,text.toString()).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY,!editor).putExtra("extra_is_edittext_view",editor);
                context.startActivity(intent);return true;
            } catch(RuntimeException unavailable){return false;}
        }
    }
    public static final class PhotoAction {
        private final int account,login;
        private final long uid;
        private final MessageObject message;
        private final NiagramRestrictedAccess.Token token;
        private PhotoAction(int account,MessageObject message){this.account=account;this.message=message;UserConfig user=UserConfig.getInstance(account);uid=user.getClientUserId();login=user.loginTime;token=NiagramRestrictedAccess.capture(account);}
        public boolean run(Activity activity,MessageObject selected) {
            if(selected!=message||activity==null||activity.isFinishing()||activity.isDestroyed()||ApplicationLoader.mainInterfacePaused
                    ||!access(account,uid,login,token)||!ordinaryPhoto(account,message)||photo(activity)==null)return false;
            File file=FileLoader.getInstance(account).getPathToMessage(message.messageOwner);if(file==null||!file.isFile())return false;
            try {
                Uri uri=FileProvider.getUriForFile(activity,ApplicationLoader.getApplicationId()+".provider",file);
                Intent intent=photo(activity);if(intent==null)return false;
                intent.putExtra(Intent.EXTRA_STREAM,uri).putExtra("open_with_zoomwindow",true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                intent.setClipData(ClipData.newRawUri("image",uri));
                activity.startActivity(intent);return true;
            } catch(RuntimeException unavailable){return false;}
        }
    }
    private static boolean ordinaryPhoto(int account,MessageObject message) {
        return NiagramXfTranslator.ordinary(account,message)&&message.isPhoto()&&!message.hasExtendedMedia();
    }
    public static PhotoAction photoAction(Context context,int account,MessageObject message) {
        if(!enabled()||!ordinaryPhoto(account,message)||photo(context)==null)return null;
        File file=FileLoader.getInstance(account).getPathToMessage(message.messageOwner);
        return file!=null&&file.isFile()?new PhotoAction(account,message):null;
    }
}

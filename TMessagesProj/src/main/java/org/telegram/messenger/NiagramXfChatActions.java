package org.telegram.messenger;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import org.telegram.ui.ActionBar.*;

/** Optional extra review before the existing explicit native repost editor. Never sends a message here. */
public final class NiagramXfChatActions {
    private NiagramXfChatActions(){}
    public static void repost(BaseFragment host,int account,ArrayList<MessageObject> input,BooleanSupplier nativeScope,Runnable open){
        if(host==null||input==null||input.isEmpty()||open==null)return;
        final long uid=UserConfig.getInstance(account).getClientUserId();final int login=UserConfig.getInstance(account).loginTime;
        final NiagramRestrictedAccess.Token token=NiagramRestrictedAccess.capture(account);final ArrayList<MessageObject> copy=new ArrayList<>(input);
        BooleanSupplier live=()->host.getParentActivity()!=null&&!host.getParentActivity().isFinishing()&&!host.isFinished&&!host.isPaused()&&account==UserConfig.selectedAccount&&uid>0&&UserConfig.getInstance(account).getClientUserId()==uid&&UserConfig.getInstance(account).loginTime==login&&NiagramRestrictedAccess.current(token)&&NiagramRestrictedAccess.fullUi()&&nativeScope.getAsBoolean()&&eligible(account,copy);
        if(!live.getAsBoolean())return;
        if(!NiagramXfChatAdvanced.flag("repeatConfirm",false)){open.run();return;}
        boolean fa="fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(fa?"بازنشر پیام":"Repost messages")
            .setMessage(fa?"ویرایشگر بازنشر برای پیام‌های انتخاب‌شده باز شود؟":"Open the repost editor for the selected messages?")
            .setNegativeButton(LocaleController.getString(R.string.Cancel),null).setPositiveButton(LocaleController.getString(R.string.OK),(d,w)->{if(live.getAsBoolean())open.run();}).create());
    }
    private static boolean eligible(int account,ArrayList<MessageObject> messages){for(MessageObject message:messages)if(!NiagramRepostDraft.eligible(account,message))return false;return true;}
}

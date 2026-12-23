package org.telegram.messenger;
import android.view.View;
import org.telegram.tgnet.TLRPC;

/** Presentation/default choices never mutate native message entities or server rights. */
public final class NiagramXfChatBehavior {
    private NiagramXfChatBehavior(){}
    public static boolean bool(String key,boolean fallback){return NiagramXfConfig.global().getBoolean(key,fallback);}
    public static int page(int value){return Math.max(0,Math.min(2,value));}
    public static String seconds(String pattern,boolean enabled){
        if(!enabled||pattern==null)return pattern;
        boolean quoted=false;int minuteEnd=-1;
        for(int i=0;i<pattern.length();i++){
            char ch=pattern.charAt(i);
            if(ch=='\''){if(i+1<pattern.length()&&pattern.charAt(i+1)=='\''){i++;continue;}quoted=!quoted;continue;}
            if(quoted)continue;if(ch=='s')return pattern;
            if(ch=='m'){while(i+1<pattern.length()&&pattern.charAt(i+1)=='m')i++;if(minuteEnd<0)minuteEnd=i+1;}
        }
        return minuteEnd<0?pattern:pattern.substring(0,minuteEnd)+":ss"+pattern.substring(minuteEnd);
    }
    public static String seconds(String pattern){return seconds(pattern,bool("showSeconds",false));}
    public static boolean haptic(View view,int type){return haptic(view,type,0);}
    public static boolean haptic(View view,int type,int flags){return !bool("DisableVibration",false)&&view!=null&&view.performHapticFeedback(type,flags);}
    public static CharSequence groupHint(int account,long dialog,CharSequence nativeHint){if(!bool("TypeMessageHintUseGroupName",false)||dialog>=0||DialogObject.isEncryptedDialog(dialog))return nativeHint;TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-dialog);return chat!=null&&!ChatObject.isChannelAndNotMegaGroup(chat)&&chat.title!=null&&!chat.title.isEmpty()?LocaleController.formatString(R.string.TypeMessageIn,chat.title):nativeHint;}
}

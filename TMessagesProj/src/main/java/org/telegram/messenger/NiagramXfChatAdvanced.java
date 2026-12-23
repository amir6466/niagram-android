package org.telegram.messenger;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import org.telegram.tgnet.TLRPC;

public final class NiagramXfChatAdvanced {
    private NiagramXfChatAdvanced(){}
    public static boolean flag(String key,boolean fallback){return NiagramXfConfig.globalBool(key,fallback);}
    public static boolean deleteDefault(int mask,int bit){return bit>=0&&bit<4&&(mask&(1<<bit))!=0;}
    public static boolean[] deleteDefaults(){int mask=NiagramXfConfig.globalInt("DefaultDeleteMenu",0)&15;return new boolean[]{deleteDefault(mask,0),deleteDefault(mask,1),deleteDefault(mask,2),false};}
    private static String titleKey(int account,long dialog){return "NX_HIDE_TITLE_"+UserConfig.getInstance(account).getClientUserId()+"_"+dialog;}
    public static boolean titleHidden(int account,long dialog){return NiagramConfig.account(account).getBoolean(titleKey(account,dialog),false);}
    public static void toggleTitle(int account,long dialog){NiagramConfig.account(account).edit().putBoolean(titleKey(account,dialog),!titleHidden(account,dialog)).apply();}
    public static CharSequence title(int account,long dialog,CharSequence nativeTitle){return titleHidden(account,dialog)?("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"گفتگو":"Chat"):nativeTitle;}
    public static CharSequence sendAsHint(int account,long dialog,TLRPC.Peer selected,CharSequence nativeHint){
        if(!flag("ShowSendAsUnderMessageHint",false))return nativeHint;
        if(selected==null&&dialog<0&&!DialogObject.isEncryptedDialog(dialog)){TLRPC.ChatFull full=MessagesController.getInstance(account).getChatFull(-dialog);if(full!=null)selected=full.default_send_as;}
        long peer=selected==null?UserConfig.getInstance(account).getClientUserId():DialogObject.getPeerDialogId(selected);
        String name=null;if(peer>0){TLRPC.User user=MessagesController.getInstance(account).getUser(peer);if(user!=null)name=UserObject.getUserName(user);}else if(peer<0){TLRPC.Chat chat=MessagesController.getInstance(account).getChat(-peer);if(chat!=null)name=chat.title;}
        if(name==null||name.isEmpty())return nativeHint;
        SpannableStringBuilder hint=new SpannableStringBuilder(nativeHint==null?"":nativeHint);int begin=hint.length();
        hint.append("\n").append("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"از طرف ":"as ").append(name);
        hint.setSpan(new RelativeSizeSpan(0.65f),begin,hint.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return hint;
    }
}

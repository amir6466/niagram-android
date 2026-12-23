package org.telegram.messenger;

import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.ColoredImageSpan;

/** Niagram's existing Ghost/archive state remains canonical. New local records are owner-scoped. */
public final class NiagramXfMoments {
    public static final int[] DELETED_COLORS={0,0xFFFF0000,0xFFDC2626,0xFFDB2777,0xFFC026D3,0xFF9333EA,0xFF4F46E5,0xFF2563EB};
    private NiagramXfMoments(){}
    public static SharedPreferences global(){return NiagramXfConfig.global();}
    public static SharedPreferences prefs(int account){UserConfig u=UserConfig.getInstance(account);if(!u.isClientActivated()||u.getClientUserId()<=0)throw new IllegalStateException("No current owner");return ownerPrefs(account,u.getClientUserId());}
    static SharedPreferences ownerPrefs(int account,long owner){NiagramAccounts.requireSlot(account);if(owner<=0)throw new IllegalArgumentException();return ApplicationLoader.applicationContext.getSharedPreferences("niagram_xf_moments_"+account+"_"+owner,0);}
    public static boolean premiumAppearance(int account,TLRPC.User user){return user!=null&&!MessagesController.isSupportUser(user)&&(user.premium||user.id==UserConfig.getInstance(account).getClientUserId()&&global().getBoolean("localPremium",false));}
    public static boolean adsDisabled(){return global().getBoolean("DisableAds",false);}
    public static boolean translucentDeleted(){return global().getBoolean("TranslucentDeletedMessages",false);}
    public static long presentationFingerprint(){return (global().getBoolean("TranslucentDeletedMessages",false)?1L:0L)^((long)global().getInt("DeletedIconStyle",1)<<8)^((long)global().getInt("DeletedIconColor",0)<<16)^((long)global().getString("CustomDeletedMark","").hashCode()<<24);}
    public static CharSequence deletedTime(CharSequence time){
        if(!global().contains("DeletedIconStyle")&&!global().contains("DeletedIconColor")&&!global().contains("CustomDeletedMark")){SpannableStringBuilder nativeMark=new SpannableStringBuilder("\uFFFC ");ColoredImageSpan nativeSpan=new ColoredImageSpan(R.drawable.msg_delete,ColoredImageSpan.ALIGN_CENTER);nativeSpan.setSize(AndroidUtilities.dp(12));nativeMark.setSpan(nativeSpan,0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);nativeMark.append(time==null?"":time);return nativeMark;}
        int style=global().getInt("DeletedIconStyle",1),color=global().getInt("DeletedIconColor",0);if(style<0||style>3)style=1;if(color<0||color>=DELETED_COLORS.length)color=0;
        SpannableStringBuilder result=new SpannableStringBuilder();
        if(style==0){String label=global().getString("CustomDeletedMark","").trim();if(label.isEmpty())label=LocaleController.getString(R.string.NiagramDeletedMarker);if(label.length()>32)label=label.substring(0,32);result.append(label);if(color!=0)result.setSpan(new ForegroundColorSpan(DELETED_COLORS[color]),0,result.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);result.append(' ');}
        else{result.append("\uFFFC ");int icon=R.drawable.msg_delete;
            if(global().contains("DeletedIconStyle")){String name=style==1?"niagram_xf_deleted_trash":style==2?"niagram_xf_deleted_cross":"niagram_xf_deleted_eye";int resolved=ApplicationLoader.applicationContext.getResources().getIdentifier(name,"drawable",ApplicationLoader.applicationContext.getPackageName());if(resolved!=0)icon=resolved;}
            Drawable drawable=ApplicationLoader.applicationContext.getDrawable(icon).mutate();ColoredImageSpan span=new ColoredImageSpan(drawable,ColoredImageSpan.ALIGN_CENTER);span.setSize(AndroidUtilities.dp(12));if(color!=0){drawable.setTint(DELETED_COLORS[color]);span.recolorDrawable=false;}result.setSpan(span,0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }result.append(time==null?"":time);return result;
    }
    public static boolean ordinary(int account,TLRPC.Message message,long dialog){return NiagramDeletedMessages.eligible(message,dialog)&&!message.noforwards&&!MessagesController.getInstance(account).isPeerNoForwards(dialog);}
    public static boolean ordinary(MessageObject message){return message!=null&&message.messageOwner!=null&&message.currentAccount==UserConfig.selectedAccount&&NiagramRestrictedAccess.fullUi()&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter&&ordinary(message.currentAccount,message.messageOwner,message.getDialogId())&&!message.isRestrictedMessage&&!message.isSponsored()&&!message.isEphemeral()&&!message.isSecretMedia();}
    public static final class Owner {
        public final int account,login;public final long uid;private final NiagramRestrictedAccess.Token access;
        public Owner(int account){this.account=NiagramAccounts.requireSlot(account);UserConfig u=UserConfig.getInstance(account);uid=u.getClientUserId();login=u.loginTime;access=NiagramRestrictedAccess.capture(account);}
        public boolean live(){UserConfig u=UserConfig.getInstance(account);return uid>0&&u.isClientActivated()&&u.getClientUserId()==uid&&u.loginTime==login&&account==UserConfig.selectedAccount&&!NiagramConfig.accountOff(account)&&NiagramRestrictedAccess.current(access)&&NiagramRestrictedAccess.fullUi()&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter;}
        public SharedPreferences preferences(){if(!live())throw new IllegalStateException("Owner retired");return ownerPrefs(account,uid);}
    }
}

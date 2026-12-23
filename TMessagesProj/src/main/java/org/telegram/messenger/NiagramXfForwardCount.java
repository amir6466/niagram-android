package org.telegram.messenger;

import android.graphics.drawable.Drawable;

/** Displays only the count already supplied in the native message; no analytics RPC or inferred count. */
public final class NiagramXfForwardCount {
    private NiagramXfForwardCount(){}
    private static Drawable drawable;
    public static boolean visible(boolean enabled,int serverCount){return enabled&&serverCount>0;}
    public static String text(MessageObject message){
        if(message==null||message.messageOwner==null||!visible(NiagramXfConfig.globalBool("ShowForwardCount",false),message.messageOwner.forwards))return null;
        int count=message.messageOwner.forwards;
        return NiagramConfig.account(message.currentAccount).getBoolean("BIFTOR_SHOW_THE_REAL_NUMBER_MEMBERS",false)
                ? java.text.NumberFormat.getNumberInstance(LocaleController.getInstance().getCurrentLocale()==null?java.util.Locale.US:LocaleController.getInstance().getCurrentLocale()).format(count)
                : LocaleController.formatShortNumber(message.currentAccount,count,null);
    }
    public static Drawable icon(){
        if(drawable==null&&ApplicationLoader.applicationContext!=null)try{
            int id=ApplicationLoader.applicationContext.getResources().getIdentifier("niagram_xf_forwards","drawable",ApplicationLoader.applicationContext.getPackageName());
            if(id!=0)drawable=ApplicationLoader.applicationContext.getResources().getDrawable(id).mutate();
        }catch(RuntimeException missing){return null;}
        return drawable;
    }
    public static float iconWidth(float size){Drawable icon=icon();return icon==null?0:icon.getIntrinsicWidth()*size/Math.max(1f,icon.getIntrinsicHeight());}
}

package org.telegram.messenger;

/** Existing selection toolbar first-action preference; absence preserves Niagram's native Reply. */
public final class NiagramXfBottomAction {
    private NiagramXfBottomAction(){}
    public static final String KEY="LeftBottomButtonAction";
    public static int valid(int value){return value>=0&&value<=3?value:1;}
    public static int choice(){return valid(NiagramXfConfig.global().getInt(KEY,1));}
    public static void set(int value){if(value==-1)NiagramXfConfig.global().edit().remove(KEY).apply();else if(value>=0&&value<=3)NiagramXfConfig.global().edit().putInt(KEY,value).apply();}
    public static String label(boolean fa,int action){return (fa?new String[]{"فوروارد بدون نقل‌قول","پاسخ","ذخیره در پیام‌های ذخیره‌شده","اشتراک‌گذاری مستقیم"}:new String[]{"Forward without quote","Reply","Save to Saved Messages","Direct share"})[valid(action)];}
}

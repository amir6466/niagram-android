package org.telegram.messenger;
/** Presentation only. Existing native primary/account/secondary gates remain authoritative. */
public final class NiagramXfSettingsVisibility {
    private static final String HIDDEN="hidePasscodeSettings",KEY="passcodeSettingsHash";
    private NiagramXfSettingsVisibility() {}
    public static boolean hidden(){return !SharedConfig.passcodeHash.isEmpty()&&NiagramXfConfig.globalBool(HIDDEN,false);}
    public static int[] pages(boolean reveal){return NiagramXfSettingsRoute.pages(hidden(),reveal);}
    public static void setHidden(boolean hidden){if(NiagramRestrictedAccess.fullUi()&&!SharedConfig.passcodeHash.isEmpty())NiagramXfConfig.global().edit().putBoolean(HIDDEN,hidden).apply();}
    public static synchronized String link(){
        if(!NiagramRestrictedAccess.fullUi()||SharedConfig.appLocked||SharedConfig.isWaitingForPasscodeEnter||SharedConfig.passcodeHash.isEmpty())return null;
        String key=NiagramXfConfig.globalString(KEY,"");
        if(!key.matches("[A-Za-z0-9_-]{22}")){byte[] bytes=new byte[16];Utilities.random.nextBytes(bytes);key=android.util.Base64.encodeToString(bytes,android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);NiagramXfConfig.global().edit().putString(KEY,key).apply();}
        return "https://t.me/nasettings/"+key;
    }
    public static boolean matches(String url){return !SharedConfig.passcodeHash.isEmpty()&&NiagramXfSettingsRoute.accepts(url,NiagramXfConfig.globalString(KEY,""));}
}

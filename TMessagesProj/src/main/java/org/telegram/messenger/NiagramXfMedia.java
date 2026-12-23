package org.telegram.messenger;

import android.content.SharedPreferences;
import java.util.WeakHashMap;

/** Explicit media presentation/camera overrides. Absent preferences preserve accepted106 behavior. */
public final class NiagramXfMedia {
    private static final WeakHashMap<MessageObject,Integer> spoilerPresentation=new WeakHashMap<>();
    private static volatile boolean presentationUsed;
    private NiagramXfMedia() {}
    public static SharedPreferences preferences() { return NiagramXfConfig.global(); }
    public static boolean bool(String key, boolean nativeValue) {
        try { return preferences().getBoolean(key,nativeValue); } catch(ClassCastException ignored) { return nativeValue; }
    }
    public static int integer(String key,int nativeValue) {
        try { return preferences().getInt(key,nativeValue); } catch(ClassCastException ignored) { return nativeValue; }
    }
    public static boolean highQualityDefault(boolean nativeValue) { return bool("alwaysSendInHD",false)||nativeValue; }
    public static boolean hidePhotoCounter() { return bool("hidePhotoCounter",false); }
    public static boolean smallGif() { return bool("ShowSmallGIF",false); }
    public static boolean gifAsVideo() { return bool("TakeGIFasVideo",false); }
    public static boolean autoPauseVideo() { return bool("AutoPauseVideo",false); }
    public static boolean stopNextVoice() { return bool("DontAutoPlayNextVoice",false); }
    public static boolean disableVolumePreview() { return bool("DisablePreviewVideoSoundShortcut",false); }
    public static boolean staticZoom() { return bool("staticZoom",false); }
    public static boolean bottomCamera() { return bool("MoveAttachCameraToBottom",false); }
    public static boolean bottomCameraAllowed(int account) { return bottomCamera()&&SharedConfig.inappCamera&&NiagramConfig.account(account).getBoolean("BIFTOR_SHOW_CAMERA_ATTACHMENU",true); }
    public static boolean proximityDisabled() { return bool("DisableProximityEvents",false); }
    public static boolean hasSeekOverride() { return preferences().contains("doubleTapSeekDuration"); }
    public static long seekMs() { return seekMs(integer("doubleTapSeekDuration",1)); }
    public static long seekMs(int choice) { return choice==0?5000L:choice==2?15000L:choice==3?30000L:10000L; }
    /** -1 means existing guarded per-account106 camera preference. Ask(2) uses that choice until caller asks. */
    public static int roundCameraMode() { int value=integer("videoMessagesCamera",-1);return value>=0&&value<=2?value:-1; }
    public static boolean roundFront(boolean nativeFront) { int mode=roundCameraMode();return mode==0||mode!=1&&nativeFront; }
    public static boolean rememberCamera() { return bool("rememberLastUsedCamera",false); }
    public static boolean galleryFront(boolean fallback) {
        if(!rememberCamera())return fallback;
        try{return MessagesController.getGlobalMainSettings().getBoolean("last_used_camera_face",fallback);}catch(ClassCastException invalid){return fallback;}
    }
    public static void rememberGalleryFront(boolean front) { if(rememberCamera())MessagesController.getGlobalMainSettings().edit().putBoolean("last_used_camera_face",front).apply(); }
    public static Boolean cameraApiOverride() { return SharedConfig.useCamera2Force; }
    public static void setCameraApi(Boolean camera2) {
        SharedPreferences.Editor editor=MessagesController.getGlobalMainSettings().edit();
        if(camera2==null)editor.remove("useCamera2Force_2");else editor.putBoolean("useCamera2Force_2",camera2);
        SharedConfig.useCamera2Force=camera2;editor.apply();
    }
    public static boolean extendedFps() { return bool("extendedFramesPerSecond",true); }
    public static boolean stabilization() { return bool("cameraStabilization",false); }
    /** Highest supported rate <=60; retain an advertised tuple rather than inventing an unsupported range. */
    public static int fpsRangeIndex(int[][] ranges) {
        int best=-1;
        if(ranges==null)return best;
        for(int i=0;i<ranges.length;i++) {
            int[] value=ranges[i];if(value==null||value.length<2||value[0]<1||value[1]<value[0]||value[1]>60)continue;
            if(best<0||value[1]>ranges[best][1]||value[1]==ranges[best][1]&&value[0]<ranges[best][0])best=i;
        }
        return best;
    }
    public static boolean menu(String key,boolean nativeValue) { return bool(key,nativeValue); }
    public static String label(String fa,String en) { return "fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?fa:en; }
    public static void onSettingChanged(String key) {
        if(!"DisableProximityEvents".equals(key))return;
        AndroidUtilities.runOnUIThread(()->{
            MediaController.getInstance().xfProximityPolicyChanged();
            org.telegram.messenger.voip.VoIPService call=org.telegram.messenger.voip.VoIPService.getSharedInstance();
            if(call!=null)call.xfProximityPolicyChanged();
            org.telegram.ui.Components.EarListener.xfProximityPolicyChanged();
        });
    }
    public static boolean ordinary(MessageObject message) {
        if(message==null||message.messageOwner==null||message.isRestrictedMessage||message.isSponsored()||message.isEphemeral()||message.isSecretMedia()||message.isNiagramDeleted())return false;
        int account=message.currentAccount;
        return UserConfig.isValidAccount(account)&&!SharedConfig.appLocked&&!SharedConfig.isWaitingForPasscodeEnter
                &&NiagramRestrictedAccess.mode(account)==NiagramRestrictedAccess.Mode.FULL
                &&NiagramXfMoments.ordinary(account,message.messageOwner,message.getDialogId());
    }
    public static boolean revealSpoilers(MessageObject message) {
        if(!bool("showSpoilersDirectly",false)||!ordinary(message)||message.didSpoilLoginCode())return false;
        long from=message.messageOwner.from_id==null?0:message.messageOwner.from_id.user_id;
        if(from==777000||from==UserObject.VERIFY||message.getDialogId()==777000||message.getDialogId()==UserObject.VERIFY)return false;
        NiagramXfFilters.Decision filtered=NiagramXfFilters.decide(message);
        return filtered.mode==NiagramXfFilters.NATIVE&&filtered.ranges.isEmpty();
    }
    public static void refreshPresentation(MessageObject message) {
        if(message==null)return;
        boolean configured=preferences().contains("showSpoilersDirectly")||preferences().contains("ShowSmallGIF");
        if(configured)presentationUsed=true;
        if(!presentationUsed)return;
        boolean reveal=revealSpoilers(message),small=message.type==MessageObject.TYPE_GIF&&smallGif();
        // Keep independent presentation state without mutating manual spoiler reveal flags or entities.
        int value=(reveal?1:0)|(small?2:0);
        synchronized(spoilerPresentation) {
            Integer previous=spoilerPresentation.get(message);
            if(previous!=null&&previous==value)return;
            if(spoilerPresentation.size()>=1024)spoilerPresentation.clear();
            spoilerPresentation.put(message,value);
        }
        message.resetLayout();message.forceUpdate=true;
    }
    public static boolean roundDualAvailable() { return org.telegram.ui.Stories.recorder.DualCameraView.roundDualAvailableStatic(ApplicationLoader.applicationContext); }
    public static void setRoundDual(boolean enabled) {
        boolean capable=org.telegram.ui.Stories.recorder.DualCameraView.dualAvailableStatic(ApplicationLoader.applicationContext);
        MessagesController.getGlobalMainSettings().edit().putBoolean("rounddual_available",enabled&&capable).apply();
    }
}

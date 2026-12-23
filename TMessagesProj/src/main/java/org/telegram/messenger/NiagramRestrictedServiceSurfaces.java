package org.telegram.messenger;

import android.content.Intent;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.messenger.voip.VoIPPreNotificationService;
import org.telegram.messenger.voip.VoIPGroupNotification;

/** Local presentation retraction only. Never declines, accepts or terminates a call. */
public final class NiagramRestrictedServiceSurfaces {
    public interface Surface { void restrictedModeChanged(); }
    private static final ArrayList<WeakReference<Surface>> surfaces=new ArrayList<>();
    private NiagramRestrictedServiceSurfaces() {}
    public static synchronized void register(Surface surface){
        for(int i=surfaces.size()-1;i>=0;i--)if(surfaces.get(i).get()==null)surfaces.remove(i);
        surfaces.add(new WeakReference<>(surface));
    }
    public static boolean canEnterRestricted(){return VoIPService.getSharedState()==null;}
    public static boolean acceptLaunchIntent(Intent intent){
        if(intent==null)return false;
        if(intent.hasExtra("group_call_invite_msg_id"))return VoIPGroupNotification.niagramAcceptIntent(intent);
        if(intent.hasExtra("nr_pre_call"))return VoIPPreNotificationService.niagramAcceptIntent(intent);
        if(intent.hasExtra("nr_call_generation")){
            VoIPService call=VoIPService.getSharedInstance();return call!=null&&call.niagramAcceptIntent(intent);
        }
        return true;
    }
    public static boolean full(){return NiagramRestrictedBackground.full(UserConfig.selectedAccount);}
    public static void onModeChanged(){
        // Retire origin-bound media metadata before any delayed FULL re-entry can occur.
        ArrayList<Surface> immediate=new ArrayList<>();
        synchronized(NiagramRestrictedServiceSurfaces.class){
            for(int i=surfaces.size()-1;i>=0;i--){Surface surface=surfaces.get(i).get();
                if(surface==null)surfaces.remove(i);else immediate.add(surface);}
        }
        for(Surface surface:immediate)surface.restrictedModeChanged();
        TelegramMediaSession session=TelegramMediaSession.peekInstance();
        if(session!=null)session.niagramRestrictedModeChanged();
        VoIPService call=VoIPService.getSharedInstance();
        if(call!=null)call.niagramRestrictedModeChanged();
        AndroidUtilities.runOnUIThread(()->{
            if(!full()){
                // A call in progress must finish before secondary unlock; native primary remains usable.
                // Locking during a primary-mode call keeps its audio and replaces OS text with a neutral title.
                VoIPPreNotificationService.dismiss(ApplicationLoader.applicationContext,true);
                VoIPGroupNotification.hide(ApplicationLoader.applicationContext);
                MessageObject playing=MediaController.getInstance().getPlayingMessageObject();
                if(playing!=null)MediaController.getInstance().cleanupPlayer(true,true);
                ApplicationLoader.applicationContext.stopService(new Intent(ApplicationLoader.applicationContext,MusicPlayerService.class));
            }
            MessageObject playing=MediaController.getInstance().getPlayingMessageObject();
            if(playing!=null&&!NiagramRestrictedBackground.full(playing.currentAccount)){
                MediaController.getInstance().cleanupPlayer(true,true);
                ApplicationLoader.applicationContext.stopService(new Intent(ApplicationLoader.applicationContext,MusicPlayerService.class));
            }
        });
    }
}

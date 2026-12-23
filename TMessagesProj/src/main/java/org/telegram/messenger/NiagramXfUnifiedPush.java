package org.telegram.messenger;
import android.os.SystemClock;import org.unifiedpush.android.connector.UnifiedPush;
/** Global push transport follows the existing global native token owner. */
public final class NiagramXfUnifiedPush implements PushListenerController.IPushListenerServiceProvider {
 private NiagramXfUnifiedPush(){}public static final NiagramXfUnifiedPush PROVIDER=new NiagramXfUnifiedPush();
 public static boolean enabled(){return NiagramPushModes.mode()==NiagramPushModes.UNIFIED;}
 public static boolean accepts(int type){return NiagramPushModes.accepts(type);}
 public static String instance(){try{return NiagramXfUnifiedPushPolicy.instance(UnifiedPush.getSavedDistributor(ApplicationLoader.applicationContext),NiagramXfConfig.globalString("PushServiceTypeUnifiedGateway",""));}catch(Exception error){return "invalid";}}
 public static boolean current(String instance){return enabled()&&!"invalid".equals(instance)&&instance().equals(instance);}
 public boolean hasServices(){try{String distributor=UnifiedPush.getSavedDistributor(ApplicationLoader.applicationContext);return distributor!=null&&UnifiedPush.getDistributors(ApplicationLoader.applicationContext).contains(distributor);}catch(Throwable error){FileLog.e(error);return false;}}
 public String getLogTitle(){return "UnifiedPush";}
 public int getPushType(){return PushListenerController.PUSH_TYPE_SIMPLE;}
 public void onRequestPushToken(){if(!enabled())return;Utilities.globalQueue.postRunnable(()->{if(!enabled())return;try{SharedConfig.pushStringGetTimeStart=SystemClock.elapsedRealtime();if(!hasServices()){SharedConfig.pushStringStatus="__UNIFIEDPUSH_DISTRIBUTOR_UNAVAILABLE__";PushListenerController.sendRegistrationToServer(getPushType(),null);return;}String instance=instance();if(!current(instance))return;UnifiedPush.register(ApplicationLoader.applicationContext,instance,"Niagram Simple Push",null);}catch(Throwable error){FileLog.e(error);SharedConfig.pushStringStatus="__UNIFIEDPUSH_FAILED__";PushListenerController.sendRegistrationToServer(getPushType(),null);}});}
}

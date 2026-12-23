package org.telegram.messenger;
import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.PluginsConstants;
/** Native lifecycle entry points; default-off configuration never starts Python. */
public final class NiagramPluginHost {
 private static boolean started,retirementPending,resumeRequested;
 public static void resume(){
  if(!ExteraConfig.pluginsEngine||!ExteraConfig.supported()||!NiagramPluginScope.ui())return;
  if(retirementPending){resumeRequested=true;return;}
  if(NiagramPluginScope.live()){if(!started){started=true;PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_START);}PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_RESUME);return;}
  try {PluginsController.getInstance().init(()->{if(!NiagramPluginScope.live())return;if(!started){started=true;PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_START);}PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_RESUME);});}
  catch(Throwable error){ExteraConfig.pluginsEngine=false;ExteraConfig.editor.putBoolean("pluginsEngine",false).commit();FileLog.e("Niagram plugin startup failed; engine disabled",error);}
 }
 public static void pause(){if(NiagramPluginScope.live())PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_PAUSE);}
 public static void stop(){if(NiagramPluginScope.live())PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_STOP);}
 /** Call immediately before the native account switch/lock/logout, then resume after native UI acceptance. */
 public static void retire(){if(!ExteraConfig.pluginsEngine||retirementPending)return;retirementPending=true;NiagramPluginScope.retire();PluginsController.getInstance().shutdown(()->AndroidUtilities.runOnUIThread(()->{retirementPending=false;if(resumeRequested){resumeRequested=false;resume();}}));}
 private NiagramPluginHost(){}
}

package com.exteragram.messenger;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.*;
import org.telegram.messenger.NiagramXfConfig;
/** Plugin-only donor compatibility store, backed by the root Niagram XF preferences. */
public final class ExteraConfig {
 public static final SharedPreferences preferences=NiagramXfConfig.global();
 public static final SharedPreferences.Editor editor=preferences.edit();
 public static volatile boolean pluginsEngine=supported()&&preferences.getBoolean("pluginsEngine",false),pluginsSafeMode=preferences.getBoolean("pluginsSafeMode",false),pluginsDevMode=preferences.getBoolean("pluginsDevMode",false),pluginsCompactView=preferences.getBoolean("pluginsCompactView",false),pluginsDisableArtOpts=preferences.getBoolean("pluginsDisableArtOpts",false),pluginsPySdkAutoUpdate=preferences.getBoolean("pluginsPySdkAutoUpdate",false),pluginsPySdkBetaVersions=preferences.getBoolean("pluginsPySdkBetaVersions",false);
 public static volatile long sdkUpdateScheduleTimestamp=preferences.getLong("sdkUpdateScheduleTimestamp",0);
 public static volatile Set<String> pinnedPlugins=new HashSet<>(preferences.getStringSet("pinnedPlugins",Collections.emptySet()));
 public static boolean supported(){return org.telegram.messenger.NiagramPluginHardware.supported();}
 private ExteraConfig(){}
}

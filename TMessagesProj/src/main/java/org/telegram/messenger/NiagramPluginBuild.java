package org.telegram.messenger;
public final class NiagramPluginBuild {
 public static final String OFFICIAL_VERSION="13.2.2";
 public static int code(){try{return ApplicationLoader.applicationContext.getPackageManager().getPackageInfo(ApplicationLoader.applicationContext.getPackageName(),0).versionCode;}catch(Exception e){throw new IllegalStateException("Installed Niagram version unavailable",e);}}
 private NiagramPluginBuild(){}
}

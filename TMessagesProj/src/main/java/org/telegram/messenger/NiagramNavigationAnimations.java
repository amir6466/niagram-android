package org.telegram.messenger;

import android.os.Build;

/** Process snapshot keeps the Activity back callback and its layouts on the same animation policy. */
public final class NiagramNavigationAnimations {
    public static final String STYLE="BackAnimationStyle", CROSSFADE="SpringAnimationCrossfade";
    public static final int NATIVE=-1, CLASSIC=0, SPRING=1, PREDICTIVE=2;
    private static final int MODE=storedStyle();
    private static final boolean CROSSFADE_ENABLED=readCrossfade();
    private NiagramNavigationAnimations() {}
    public static int normalize(int value){return value>=NATIVE&&value<=PREDICTIVE?value:NATIVE;}
    public static int storedStyle(){try{int value=normalize(NiagramXfConfig.global().getInt(STYLE,NATIVE));return value==PREDICTIVE&&Build.VERSION.SDK_INT<34?NATIVE:value;}catch(RuntimeException invalid){return NATIVE;}}
    private static boolean readCrossfade(){try{return NiagramXfConfig.global().getBoolean(CROSSFADE,true);}catch(RuntimeException invalid){return true;}}
    public static int mode(){return MODE;}
    public static boolean spring(){return MODE==SPRING;}
    public static boolean crossfade(){return spring()&&CROSSFADE_ENABLED;}
    public static boolean predictive(int mode,int api){return api>=34&&(mode==NATIVE||mode==PREDICTIVE);}
    public static boolean predictive(){return predictive(MODE,Build.VERSION.SDK_INT);}
}

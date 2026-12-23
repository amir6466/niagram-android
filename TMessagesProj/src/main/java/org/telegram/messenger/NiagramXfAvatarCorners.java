package org.telegram.messenger;
import android.content.SharedPreferences;
/** Avatar-only opt-in adapter. No global ImageReceiver interception and no media shape changes. */
public final class NiagramXfAvatarCorners {
    private static volatile boolean loaded, configured, unified;
    private static volatile float corners=28f;
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,key)->{
        if("avatarCorners".equals(key)||"singleCornerRadius".equals(key)||key==null) read(p);
    };
    private NiagramXfAvatarCorners() {}
    private static synchronized void read(SharedPreferences p) {
        configured=p.contains("avatarCorners");
        corners=NiagramXfAvatarGeometry.clamp(p.getFloat("avatarCorners",28f));
        unified=p.getBoolean("singleCornerRadius",false);
    }
    private static void ensure() { if(!loaded) synchronized(NiagramXfAvatarCorners.class) { if(!loaded) { SharedPreferences p=NiagramXfConfig.global(); read(p); p.registerOnSharedPreferenceChangeListener(listener); loaded=true; } } }
    public static float value(){ensure();return corners;}
    public static boolean unified(){ensure();return unified;}
    public static boolean customized(){ensure();return configured||unified;}
    public static float squareness(){ensure();return configured||unified?Math.max(0f,Math.min(1f,1f-corners/28f)):0f;}
    public static float dotOffset(float nativeOffset,float outerRadius){return nativeOffset+((float)(outerRadius/Math.sqrt(2.0))-nativeOffset)*squareness();}
    public static int radius(int nativeRadius,float sizePx,boolean forum){return radius(nativeRadius,sizePx,forum,false,false);}
    public static int radius(int nativeRadius,float sizePx,boolean forum,boolean story,boolean community){ensure();return NiagramXfAvatarGeometry.radius(nativeRadius,sizePx,corners,configured,unified,forum,story,community,AndroidUtilities.density);}
    public static int preview(float sizeDp,float value,boolean forum,boolean story,boolean single){return NiagramXfAvatarGeometry.radius(0,AndroidUtilities.dpf2(sizeDp),value,true,single,forum,story,false,AndroidUtilities.density);}
    public static void set(float value){NiagramXfConfig.global().edit().putFloat("avatarCorners",NiagramXfAvatarGeometry.clamp(value)).apply();}
    public static void reset(){NiagramXfConfig.global().edit().remove("avatarCorners").remove("singleCornerRadius").apply();}
}

package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LauncherIconController {
    public static List<LauncherIcon> availableIcons() {
        Context ctx = ApplicationLoader.applicationContext;
        List<LauncherIcon> icons = new ArrayList<>(Arrays.asList(LauncherIcon.values()));
        // New identities are Niagram-only aliases; keep shared Telegram builds usable.
        for (int i = icons.size() - 1; i >= 0; i--) {
            try {
                ctx.getPackageManager().getActivityInfo(icons.get(i).getComponentName(ctx),
                        PackageManager.MATCH_DISABLED_COMPONENTS);
            } catch (PackageManager.NameNotFoundException absent) {
                icons.remove(i);
            }
        }
        return icons;
    }

    /** PackageManager component state is global to this installation and survives restart. */
    public static LauncherIcon currentIcon() {
        for (LauncherIcon icon : availableIcons()) {
            if (isEnabled(icon)) return icon;
        }
        return LauncherIcon.DEFAULT;
    }

    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : availableIcons()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.DEFAULT);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        List<LauncherIcon> available = availableIcons();
        if (!available.contains(icon)) return;
        pm.setComponentEnabledSetting(icon.getComponentName(ctx), PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
        for (LauncherIcon other : available) {
            if (other != icon) {
                pm.setComponentEnabledSetting(other.getComponentName(ctx), PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);
            }
        }
    }

    public enum LauncherIcon {
        DEFAULT("DefaultIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconDefault),
        VINTAGE("VintageIcon", R.drawable.icon_6_background_sa, R.mipmap.icon_6_foreground_sa, R.string.AppIconVintage),
        AQUA("AquaIcon", R.drawable.icon_4_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconAqua),
        PREMIUM("PremiumIcon", R.drawable.icon_3_background_sa, R.mipmap.icon_3_foreground_sa, R.string.AppIconPremium, true),
        TURBO("TurboIcon", R.drawable.icon_5_background_sa, R.mipmap.icon_5_foreground_sa, R.string.AppIconTurbo, true),
        NOX("NoxIcon", R.mipmap.icon_2_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconNox, true),
        NIAGRAM_ORBIT("NiagramOrbitIcon", R.drawable.niagram_orbit_background, R.drawable.niagram_orbit_foreground,
                R.string.NiagramAppIconOrbit),
        WEATHER("NiagramWeatherIcon", R.drawable.niagram_weather_background,
                R.drawable.niagram_weather_foreground, R.string.NiagramLauncherWeather),
        CLOCK("NiagramClockIcon", R.drawable.niagram_clock_background,
                R.drawable.niagram_clock_foreground, R.string.NiagramLauncherClock),
        CALCULATOR("NiagramCalculatorIcon", R.drawable.niagram_calculator_background,
                R.drawable.niagram_calculator_foreground, R.string.NiagramLauncherCalculator);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }
    }
}

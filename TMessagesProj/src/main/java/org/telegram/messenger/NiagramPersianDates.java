package org.telegram.messenger;
import static org.telegram.messenger.LocaleController.*;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Original BGram Persian date presentation; modern non-Persian formatting is retained. */
public final class NiagramPersianDates {
    private NiagramPersianDates() {}
    public static boolean enabled() {
        Locale locale = getInstance().getCurrentLocale();
        return (locale != null && "fa".equalsIgnoreCase(locale.getLanguage()))
                || NiagramConfig.global().getBoolean("BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);
    }
    public static String formatDate(long j3) {
        StringBuilder sb;
        long j4 = 1000 * j3;
        try {
            Calendar calendar = Calendar.getInstance();
            int i3 = calendar.get(6);
            int i4 = calendar.get(1);
            calendar.setTimeInMillis(j4);
            int i5 = calendar.get(6);
            int i6 = calendar.get(1);
            boolean z2 = NiagramConfig.global().getBoolean("BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);
            Locale locale = getInstance().getCurrentLocale();
            if (!locale.getLanguage().equalsIgnoreCase("fa") && !z2) {
                String str = " at " + formatToMilitary(calendar.get(11)) + ":" + formatToMilitary(calendar.get(12));
                if (i5 == i3 && i4 == i6) {
                    return getInstance().getFormatterDay().format(new Date(j4));
                }
                if (i5 + 1 == i3 && i4 == i6) {
                    return getString("Yesterday", R.string.Yesterday) + str;
                }
                if (Math.abs(System.currentTimeMillis() - j4) < 31536000000L) {
                    sb = new StringBuilder();
                    sb.append(getInstance().getFormatterDayMonth().format(new Date(j4)));
                    sb.append(str);
                } else {
                    sb = new StringBuilder();
                    sb.append(getInstance().getFormatterYear().format(new Date(j4)));
                    sb.append(str);
                }
                return sb.toString();
            }
            String str2 = ", " + formatToMilitary(calendar.get(11)) + ":" + formatToMilitary(calendar.get(12));
            org.telegram.messenger.niagram.calendar.PersianCalendar aVar = new org.telegram.messenger.niagram.calendar.PersianCalendar();
            aVar.setTimeInMillis(j4);
            if (i5 == i3 && i4 == i6) {
                return aVar.h();
            }
            if (i5 + 1 == i3 && i4 == i6) {
                return getString("Yesterday", R.string.Yesterday) + str2;
            }
            if (Math.abs(System.currentTimeMillis() - j4) < 31536000000L) {
                return String.format(locale, " %2d ", Integer.valueOf(aVar.c())) + aVar.f() + str2;
            }
            return String.format(locale, " %2d ", Integer.valueOf(aVar.c())) + aVar.f() + String.format(locale, ", %d ", Integer.valueOf(aVar.i())) + str2;
        } catch (Exception e3) {
            FileLog.e(e3);
            return "LOC_ERR: formatDate";
        }
    }
    public static String formatDateChat(long j3, boolean z2) {
        try {
            Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(System.currentTimeMillis());
            int i3 = calendar.get(1);
            long j4 = j3 * 1000;
            calendar.setTimeInMillis(j4);
            boolean z3 = NiagramConfig.global().getBoolean("BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);
            Locale locale = getInstance().getCurrentLocale();
            if (!locale.getLanguage().equalsIgnoreCase("fa") && !z3) {
                return (!(z2 && i3 == calendar.get(1)) && (z2 || Math.abs(System.currentTimeMillis() - j4) >= 31536000000L)) ? getInstance().getChatFullDate().format(j4) : getInstance().getChatDate().format(j4);
            }
            int i4 = calendar.get(5);
            int i5 = calendar.get(1);
            int i6 = calendar.get(2);
            org.telegram.messenger.niagram.calendar.PersianCalendar aVar = new org.telegram.messenger.niagram.calendar.PersianCalendar();
            aVar.set(i5, i6, i4);
            if (Math.abs(System.currentTimeMillis() - j4) < 31536000000L) {
                return String.format(locale, " %2d ", Integer.valueOf(aVar.c())) + aVar.f();
            }
            return String.format(locale, " %2d ", Integer.valueOf(aVar.c())) + aVar.f() + String.format(locale, ", %d ", Integer.valueOf(aVar.i()));
        } catch (Exception e3) {
            FileLog.e(e3);
            return "LOC_ERR: formatDateChat";
        }
    }
    public static String formatDateOnline(long j3, boolean[] zArr) {
        long j4 = 1000 * j3;
        try {
            Calendar calendar = Calendar.getInstance();
            int i3 = calendar.get(6);
            int i4 = calendar.get(1);
            int i5 = calendar.get(11);
            calendar.setTimeInMillis(j4);
            int i6 = calendar.get(6);
            int i7 = calendar.get(1);
            int i8 = calendar.get(11);
            boolean z2 = NiagramConfig.global().getBoolean("BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);
            if (!getInstance().getCurrentLocale().getLanguage().equalsIgnoreCase("fa") && !z2) {
                if (i6 == i3 && i4 == i7) {
                    return formatString("LastSeenFormatted", R.string.LastSeenFormatted, formatString("TodayAtFormatted", R.string.TodayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))));
                }
                if (i6 + 1 != i3 || i4 != i7) {
                    if (Math.abs(System.currentTimeMillis() - j4) < 31536000000L) {
                        return formatString("LastSeenDateFormatted", R.string.LastSeenDateFormatted, formatString("formatDateAtTime", R.string.formatDateAtTime, getInstance().getFormatterDayMonth().format(new Date(j4)), getInstance().getFormatterDay().format(new Date(j4))));
                    }
                    return formatString("LastSeenDateFormatted", R.string.LastSeenDateFormatted, formatString("formatDateAtTime", R.string.formatDateAtTime, getInstance().getFormatterYear().format(new Date(j4)), getInstance().getFormatterDay().format(new Date(j4))));
                }
                if (zArr == null) {
                    return formatString("LastSeenFormatted", R.string.LastSeenFormatted, formatString("YesterdayAtFormatted", R.string.YesterdayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))));
                }
                zArr[0] = true;
                return (i5 > 6 || i8 <= 18 || !is24HourFormat) ? formatString("YesterdayAtFormatted", R.string.YesterdayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))) : formatString("LastSeenFormatted", R.string.LastSeenFormatted, getInstance().getFormatterDay().format(new Date(j4)));
            }
            int i9 = calendar.get(5);
            int i10 = calendar.get(2);
            org.telegram.messenger.niagram.calendar.PersianCalendar aVar = new org.telegram.messenger.niagram.calendar.PersianCalendar();
            aVar.clear();
            aVar.set(i7, i10, i9);
            if (i6 == i3 && i4 == i7) {
                return formatString("LastSeenFormatted", R.string.LastSeenFormatted, formatString("TodayAtFormatted", R.string.TodayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))));
            }
            if (i6 + 1 == i3 && i4 == i7) {
                if (zArr == null) {
                    return formatString("LastSeenFormatted", R.string.LastSeenFormatted, formatString("YesterdayAtFormatted", R.string.YesterdayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))));
                }
                zArr[0] = true;
                return (i5 > 6 || i8 <= 18 || !is24HourFormat) ? formatString("YesterdayAtFormatted", R.string.YesterdayAtFormatted, getInstance().getFormatterDay().format(new Date(j4))) : formatString("LastSeenFormatted", R.string.LastSeenFormatted, getInstance().getFormatterDay().format(new Date(j4)));
            }
            if (Math.abs(System.currentTimeMillis() - j4) >= 31536000000L) {
                return formatString("LastSeenDateFormatted", R.string.LastSeenDateFormatted, formatString("formatDateAtTime", R.string.formatDateAtTime, aVar.d(), getInstance().getFormatterDay().format(new Date(j4))));
            }
            return formatString("LastSeenDateFormatted", R.string.LastSeenDateFormatted, formatString("formatDateAtTime", R.string.formatDateAtTime, aVar.c() + aVar.f(), getInstance().getFormatterDay().format(new Date(j4))));
        } catch (Exception e3) {
            FileLog.e(e3);
            return "LOC_ERR";
        }
    }
    public static String stringForMessageListDate(long j3) {
        long j4 = 1000 * j3;
        try {
            boolean z2 = NiagramConfig.global().getBoolean("BIFTOR_AlWAYS_USE_PERSIAN_CALENDAR", false);
            Locale locale = getInstance().getCurrentLocale();
            if (!locale.getLanguage().equalsIgnoreCase("fa") && !z2) {
                Calendar calendar = Calendar.getInstance();
                int i3 = calendar.get(6);
                calendar.setTimeInMillis(j4);
                int i4 = calendar.get(6);
                if (Math.abs(System.currentTimeMillis() - j4) >= 31536000000L) {
                    return getInstance().getFormatterYear().format(new Date(j4));
                }
                int i5 = i4 - i3;
                if (i5 != 0 && (i5 != -1 || System.currentTimeMillis() - j4 >= 28800000)) {
                    return (i5 <= -7 || i5 > -1) ? getInstance().getFormatterDayMonth().format(new Date(j4)) : getInstance().getFormatterWeek().format(new Date(j4));
                }
                return getInstance().getFormatterDay().format(new Date(j4));
            }
            Calendar calendar2 = Calendar.getInstance();
            int i6 = calendar2.get(6);
            calendar2.setTimeInMillis(j4);
            int i7 = calendar2.get(6);
            int i8 = calendar2.get(5);
            int i9 = calendar2.get(1);
            int i10 = calendar2.get(2);
            org.telegram.messenger.niagram.calendar.PersianCalendar aVar = new org.telegram.messenger.niagram.calendar.PersianCalendar();
            aVar.set(i9, i10, i8);
            if (Math.abs(System.currentTimeMillis() - j4) >= 31536000000L) {
                return String.format(locale, "%2d/%2d/%2d", Integer.valueOf(aVar.i()), Integer.valueOf(aVar.e()), Integer.valueOf(aVar.c()));
            }
            int i11 = i7 - i6;
            if (i11 != 0 && (i11 != -1 || System.currentTimeMillis() - j4 >= 28800000)) {
                if (i11 > -7 && i11 <= -1) {
                    return aVar.h();
                }
                return String.format(locale, "%2d ", Integer.valueOf(aVar.c())) + aVar.f();
            }
            return getInstance().getFormatterDay().format(new Date(j4));
        } catch (Exception e3) {
            FileLog.e(e3);
            return "LOC_ERR";
        }
    }
    private static String formatToMilitary(int i3) {
        if (i3 >= 9) {
            return String.valueOf(i3);
        }
        return "0" + i3;
    }
}

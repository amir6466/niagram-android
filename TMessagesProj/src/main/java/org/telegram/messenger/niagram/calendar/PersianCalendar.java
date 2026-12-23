package org.telegram.messenger.niagram.calendar;

import java.util.GregorianCalendar;
import java.util.TimeZone;

/* JADX INFO: loaded from: classes.dex */
public class PersianCalendar extends GregorianCalendar {
    private static final long serialVersionUID = 5541422440580682494L;
    private String delimiter = "/";
    private int persianDay;
    private int persianMonth;
    private int persianYear;

    public PersianCalendar() {
        setTimeZone(TimeZone.getTimeZone("GMT"));
    }

    private String b(int i3) {
        if (i3 >= 9) {
            return String.valueOf(i3);
        }
        return "0" + i3;
    }

    protected void a() {
        long jB = PersianCalendarMath.b(((long) Math.floor(getTimeInMillis() - (-210866803200000L))) / 86400000);
        long j3 = jB >> 16;
        int i3 = ((int) (65280 & jB)) >> 8;
        int i4 = (int) (jB & 255);
        if (j3 <= 0) {
            j3--;
        }
        this.persianYear = (int) j3;
        this.persianMonth = i3;
        this.persianDay = i4;
    }

    public int c() {
        return this.persianDay;
    }

    public String d() {
        return h() + "  " + this.persianDay + "  " + f() + "  " + this.persianYear;
    }

    public int e() {
        return this.persianMonth;
    }

    @Override // java.util.GregorianCalendar, java.util.Calendar
    public boolean equals(Object obj) {
        return super.equals(obj);
    }

    public String f() {
        return PersianCalendarNames.f23473a[this.persianMonth];
    }

    public String g() {
        return "" + b(this.persianYear) + this.delimiter + b(e() + 1) + this.delimiter + b(this.persianDay);
    }

    public String h() {
        int i3 = get(7);
        if (i3 == 1) {
            return PersianCalendarNames.f23474b[1];
        }
        if (i3 == 2) {
            return PersianCalendarNames.f23474b[2];
        }
        if (i3 == 3) {
            return PersianCalendarNames.f23474b[3];
        }
        if (i3 == 4) {
            return PersianCalendarNames.f23474b[4];
        }
        if (i3 != 5) {
            return i3 != 7 ? PersianCalendarNames.f23474b[6] : PersianCalendarNames.f23474b[0];
        }
        return PersianCalendarNames.f23474b[5];
    }

    @Override // java.util.GregorianCalendar, java.util.Calendar
    public int hashCode() {
        return super.hashCode();
    }

    public int i() {
        return this.persianYear;
    }

    @Override // java.util.Calendar
    public void set(int i3, int i4) {
        super.set(i3, i4);
        a();
    }

    @Override // java.util.Calendar
    public void setTimeInMillis(long j3) {
        super.setTimeInMillis(j3);
        a();
    }

    @Override // java.util.GregorianCalendar, java.util.Calendar
    public void setTimeZone(TimeZone timeZone) {
        super.setTimeZone(timeZone);
        a();
    }

    @Override // java.util.Calendar
    public String toString() {
        String string = super.toString();
        return string.substring(0, string.length() - 1) + ",PersianDate=" + g() + "]";
    }

}

package org.telegram.messenger.niagram.calendar;

/* JADX INFO: loaded from: classes.dex */
public class PersianCalendarMath {
    public static long a(double d3, double d4) {
        return (long) (d3 - (Math.floor(d3 / d4) * d4));
    }

    public static long b(long j3) {
        double d3;
        double d4;
        double dC = j3 - c(475L, 0, 1);
        long jA = a(dC, 1029983.0d);
        long jFloor = (((long) Math.floor(dC / 1029983.0d)) * 2820) + 474 + (jA != 1029982 ? (long) Math.floor(((jA * 2816.0d) + 1031337.0d) / 1028522.0d) : 2820L);
        long jC = (j3 + 1) - c(jFloor, 0, 1);
        if (jC > 186) {
            d3 = jC - 6;
            d4 = 30.0d;
        } else {
            d3 = jC;
            d4 = 31.0d;
        }
        int iCeil = (int) (Math.ceil(d3 / d4) - 1.0d);
        return ((long) ((int) (j3 - (c(jFloor, iCeil, 1) - 1)))) | (jFloor << 16) | ((long) (iCeil << 8));
    }

    public static long c(long j3, int i3, int i4) {
        double d3 = j3 - 474;
        return ((long) (i3 < 7 ? i3 * 31 : (i3 * 30) + 6)) + (((long) Math.floor(d3 / 2820.0d)) * 1029983) + (((a(d3, 2820.0d) + 474) - 1) * 365) + ((long) Math.floor((((a(d3, 2820.0d) + 474) * 682) - 110) / 2816.0d)) + 1948320 + ((long) i4);
    }
}

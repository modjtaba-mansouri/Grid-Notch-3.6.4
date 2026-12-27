package com.gridnotch.core;

/** Shamsi (Solar Hijri) conversion, matching the Windows app for current years. */
public final class Jalali {
    private static final int[] BREAKS = {-61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181, 1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178};

    /** {leap (0 = leap year), March day of 1 Farvardin, Gregorian year} */
    private static int[] cal(int jy) {
        int gy = jy + 621, leapJ = -14, jp = BREAKS[0], jump = 0;
        for (int i = 1; i < BREAKS.length; i++) {
            int jm = BREAKS[i];
            jump = jm - jp;
            if (jy < jm) break;
            leapJ += jump / 33 * 8 + jump % 33 / 4;
            jp = jm;
        }
        int n = jy - jp;
        leapJ += n / 33 * 8 + (n % 33 + 3) / 4;
        if (jump % 33 == 4 && jump - n == 4) leapJ++;
        int leapG = gy / 4 - (gy / 100 + 1) * 3 / 4 - 150;
        int march = 20 + leapJ - leapG;
        if (jump - n < 6) n = n - jump + (jump + 4) / 33 * 33;
        int leap = ((n + 1) % 33 - 1) % 4;
        if (leap == -1) leap = 4;
        return new int[]{leap, march, gy};
    }

    private static int g2d(int gy, int gm, int gd) {
        int d = (gy + (gm - 8) / 6 + 100100) * 1461 / 4 + (153 * ((gm + 9) % 12) + 2) / 5 + gd - 34840408;
        return d - (gy + 100100 + (gm - 8) / 6) / 100 * 3 / 4 + 752;
    }

    private static int[] d2g(int jdn) {
        int j = 4 * jdn + 139361631 + (4 * jdn + 183187720) / 146097 * 3 / 4 * 4 - 3908;
        int i = j % 1461 / 4 * 5 + 308;
        int gd = i % 153 / 5 + 1, gm = i / 153 % 12 + 1;
        return new int[]{j / 1461 - 100100 + (8 - gm) / 6, gm, gd};
    }

    public static int monthLength(int jy, int jm) {
        return jm <= 6 ? 31 : jm <= 11 ? 30 : cal(jy)[0] == 0 ? 30 : 29;
    }

    /** {year, month 1-12, day} */
    public static int[] of(int gy, int gm, int gd) {
        int jdn = g2d(gy, gm, gd), jy = gy - 621;
        int[] r = cal(jy);
        int k = jdn - g2d(gy, 3, r[1]);
        if (k >= 0) {
            if (k <= 185) return new int[]{jy, 1 + k / 31, k % 31 + 1};
            k -= 186;
        } else {
            jy--;
            k += 179;
            if (r[0] == 1) k++;
        }
        return new int[]{jy, 7 + k / 30, k % 30 + 1};
    }

    /** Gregorian {year, month 1-12, day} */
    public static int[] toGregorian(int jy, int jm, int jd) {
        int[] r = cal(jy);
        return d2g(g2d(r[2], 3, r[1]) + (jm - 1) * 31 - jm / 7 * (jm - 7) + jd - 1);
    }
}

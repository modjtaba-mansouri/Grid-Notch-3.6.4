package com.gridnotch.core;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

/** Iranian and international days: the same rules and data as Core/Events.cs. */
public final class Events {
    public static final class Event {
        public final String title;
        public final boolean dayOff;
        Event(String title, boolean dayOff) { this.title = title; this.dayOff = dayOff; }
    }

    private static final String[] LUNAR_YEARS = {"111011010001", "011011101000", "101011101010", "100101011100"};
    public static final String[] LUNAR_MONTHS = {"Muharram", "Safar", "Rabi I", "Rabi II", "Jumada I", "Jumada II", "Rajab",
            "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah"};

    private final List<String[]> rows = new ArrayList<String[]>();
    private final java.util.Map<Long, int[]> days = new java.util.HashMap<Long, int[]>();

    /** data: the lines of assets/events.txt. */
    public Events(String data) {
        for (String line : data.split("\n")) {
            line = line.trim();
            if (line.length() > 0) rows.add(line.split("\\|", -1));
        }
    }

    /** Whole days since 1970 of a calendar date, free of time zones and clock changes. */
    private static long serial(int year, int month, int day) {
        Calendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(year, month - 1, day);
        return c.getTimeInMillis() / 86400000L;
    }

    private static Calendar date(long serial) {
        Calendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(serial * 86400000L);
        return c;
    }

    /** {year, month, day, month length}, or null outside the known years. */
    public static int[] lunar(int year, int month, int day) {
        long left = serial(year, month, day) - serial(2024, 7, 7);
        if (left < 0) return null;
        for (int y = 0; y < LUNAR_YEARS.length; y++)
            for (int m = 0; m < 12; m++) {
                int length = LUNAR_YEARS[y].charAt(m) == '1' ? 30 : 29;
                if (left < length) return new int[]{1446 + y, m + 1, (int) left + 1, length};
                left -= length;
            }
        return null;
    }

    private static int number(String s) { return s.length() == 0 ? 0 : Integer.parseInt(s); }

    public List<Event> on(int year, int month, int day, boolean persian, boolean international) {
        List<Event> off = new ArrayList<Event>(), other = new ArrayList<Event>();
        long serial = serial(year, month, day);
        for (String[] r : rows) {
            if (r[9].equals("W") && !international) continue;
            if (!matches(r, serial - number(r[6]))) continue;
            boolean dayOff = r[8].equals("1");
            (dayOff ? off : other).add(new Event(persian || r[10].length() == 0 ? r[11] : r[10], dayOff));
        }
        off.addAll(other);
        return off;
    }

    /** Gregorian y, m, d, month length, weekday, day of year; Shamsi y, m, d, length; lunar y, m, d, length. */
    private int[] fields(long serial) {
        int[] f = days.get(serial);
        if (f != null) return f;
        Calendar g = date(serial);
        int y = g.get(Calendar.YEAR), m = g.get(Calendar.MONTH) + 1, d = g.get(Calendar.DAY_OF_MONTH);
        int[] s = Jalali.of(y, m, d), l = lunar(y, m, d);
        if (l == null) l = new int[]{0, 0, 0, 0};
        f = new int[]{y, m, d, g.getActualMaximum(Calendar.DAY_OF_MONTH), g.get(Calendar.DAY_OF_WEEK), g.get(Calendar.DAY_OF_YEAR),
                s[0], s[1], s[2], Jalali.monthLength(s[0], s[1]), l[0], l[1], l[2], l[3]};
        if (days.size() > 500) days.clear();
        days.put(serial, f);
        return f;
    }

    private boolean matches(String[] r, long serial) {
        int[] f = fields(serial);
        char calendar = r[0].charAt(0), rule = r[3].charAt(0);
        int at = calendar == 'G' ? 0 : calendar == 'P' ? 6 : 10;
        int year = f[at], month = f[at + 1], day = f[at + 2], length = f[at + 3];
        if (year == 0) return false; // outside the known lunar years
        if (rule == 'D') return f[5] == number(r[5]);
        if (number(r[1]) != month || (r[7].length() > 0 && number(r[7]) != year)) return false;
        boolean weekday = r[4].length() > 0 && f[4] == number(r[4]); // 1 = Sunday
        if (rule == 'E') return day == length;
        if (rule == 'N') return weekday && (day - 1) / 7 + 1 == number(r[5]);
        if (rule == 'L') return weekday && day + 7 > length;
        return number(r[2]) == day;
    }
}

package com.gridnotch.core;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reminder rules. A reminder is kept as the same JSON that is synced (see Wire in Sync.cs). */
public final class Reminders {
    private static SimpleDateFormat format() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
    }

    public static String text(long t) { return t <= 0 ? "" : format().format(new Date(t)); }

    /** Local wall-clock text to milliseconds; 0 when empty or unreadable. */
    public static long time(String s) {
        if (s == null || s.length() == 0) return 0;
        try { return format().parse(s).getTime(); } catch (ParseException e) { return 0; }
    }

    public static JSONObject create(long start, String device) throws JSONException {
        JSONObject r = new JSONObject();
        r.put("title", "").put("details", "").put("color", "#38BDF8").put("priority", 1).put("start", text(start))
         .put("repeat", "Once").put("every", 1).put("weekDays", new JSONArray()).put("shamsi", false)
         .put("endDate", "").put("endCount", 0).put("mode", "Both").put("snooze", 10).put("early", 0).put("nag", 5)
         .put("sound", "Soft chime").put("next", "").put("snoozedUntil", "").put("device", device).put("updated", 0L);
        return r;
    }

    private static Calendar at(long t) {
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(t);
        return c;
    }

    private static long shamsiAdd(Calendar start, int months) {
        int[] j = Jalali.of(start.get(Calendar.YEAR), start.get(Calendar.MONTH) + 1, start.get(Calendar.DAY_OF_MONTH));
        int total = j[0] * 12 + j[1] - 1 + months;
        int y = total / 12, m = total % 12 + 1;
        int[] g = Jalali.toGregorian(y, m, Math.min(j[2], Jalali.monthLength(y, m)));
        Calendar c = (Calendar) start.clone();
        c.set(g[0], g[1] - 1, g[2]);
        return c.getTimeInMillis();
    }

    private interface Visit { boolean take(long t); }

    /** Calls visit for each occurrence in order until it returns false, honouring end date and count. */
    private static void all(JSONObject r, final Visit visit) {
        final long start = time(r.optString("start"));
        if (start == 0) return;
        final int endCount = r.optInt("endCount");
        final long endDate = time(r.optString("endDate"));
        final long endOfDay = endDate == 0 ? Long.MAX_VALUE : endOfDay(endDate);
        final int[] count = {0};
        Visit limited = new Visit() {
            public boolean take(long t) {
                if (endCount > 0 && count[0] >= endCount) return false;
                if (t > endOfDay) return false;
                count[0]++;
                return visit.take(t);
            }
        };

        String repeat = r.optString("repeat", "Once");
        int every = Math.max(1, r.optInt("every", 1));
        if (repeat.equals("Once")) { limited.take(start); return; }

        JSONArray days = r.optJSONArray("weekDays");
        if (repeat.equals("Weekly") && days != null && days.length() > 0) {
            boolean[] on = new boolean[7];
            for (int i = 0; i < days.length(); i++) on[days.optInt(i) % 7] = true;
            Calendar monday = at(start);
            monday.add(Calendar.DAY_OF_MONTH, -((monday.get(Calendar.DAY_OF_WEEK) + 5) % 7));
            for (int week = 0; week < 6000; week += every)
                for (int d = 0; d < 7; d++) {
                    Calendar day = (Calendar) monday.clone();
                    day.add(Calendar.DAY_OF_MONTH, week * 7 + d);
                    long t = day.getTimeInMillis();
                    if (t >= start && on[day.get(Calendar.DAY_OF_WEEK) - 1] && !limited.take(t)) return;
                }
            return;
        }

        boolean shamsi = r.optBoolean("shamsi");
        for (int k = 0; k < 200000; k++) {
            int n = k * every;
            Calendar c = at(start);
            long t;
            if (repeat.equals("Hourly")) t = start + n * 3600000L;
            else if (repeat.equals("Daily")) { c.add(Calendar.DAY_OF_MONTH, n); t = c.getTimeInMillis(); }
            else if (repeat.equals("Weekly")) { c.add(Calendar.DAY_OF_MONTH, 7 * n); t = c.getTimeInMillis(); }
            else if (repeat.equals("Monthly")) {
                if (shamsi) t = shamsiAdd(c, n); else { c.add(Calendar.MONTH, n); t = c.getTimeInMillis(); }
            } else {
                if (shamsi) t = shamsiAdd(c, 12 * n); else { c.add(Calendar.YEAR, n); t = c.getTimeInMillis(); }
            }
            if (c.get(Calendar.YEAR) > 9000 || !limited.take(t)) return;
        }
    }

    private static long endOfDay(long t) {
        Calendar c = at(t);
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.MINUTE, 59);
        c.set(Calendar.SECOND, 59);
        return c.getTimeInMillis();
    }

    /** First occurrence after the given time, or 0. */
    public static long after(JSONObject r, final long after) {
        final long[] found = {0};
        all(r, new Visit() {
            public boolean take(long t) {
                if (t <= after) return true;
                found[0] = t;
                return false;
            }
        });
        return found[0];
    }

    /** Schedules an edited reminder from "now". */
    public static void schedule(JSONObject r, long now) throws JSONException {
        r.put("updated", now).put("snoozedUntil", "");
        long next = r.optString("repeat").equals("Once") ? time(r.optString("start")) : after(r, now - 60000);
        r.put("next", text(next));
    }

    public static void snooze(JSONObject r, long now, int minutes) throws JSONException {
        r.put("snoozedUntil", text(now + Math.max(1, minutes) * 60000L)).put("updated", now);
    }

    /** "Done": on to the next occurrence, skipping any that were missed. */
    public static void complete(JSONObject r, long now) throws JSONException {
        long current = time(r.optString("next"));
        if (current != 0) r.put("next", text(after(r, Math.max(current, now))));
        r.put("snoozedUntil", "").put("updated", now);
    }

    /** When it should ring, or 0 when finished. */
    public static long ringAt(JSONObject r) {
        long next = time(r.optString("next"));
        if (next == 0) return 0;
        long snoozed = time(r.optString("snoozedUntil"));
        return snoozed != 0 ? snoozed : next - r.optInt("early") * 60000L;
    }
}

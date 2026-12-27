package com.gridnotch.app;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.media.AudioManager;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import com.gridnotch.core.Events;
import com.gridnotch.core.Jalali;
import com.gridnotch.core.Reminders;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The pages of the Windows notch, in the same order, built for a phone. */
final class Pages {
    static final String[] IDS = {"clock", "calendar", "reminders", "weather", "media", "focus", "notes", "clipboard",
            "notifications", "messages", "mixer", "about"};
    private static final String[] NAMES = {"Clock", "Calendar", "Reminders", "Weather", "Now playing", "Focus", "Notes",
            "Clipboard", "Notifications", "Messages", "Mixer", "About"};
    private static final String[] ICONS = {"🕐", "📅", "⏰", "⛅", "🎵", "🎯", "📝", "📋", "🔔", "💬", "🎚", "ℹ"};

    static String name(String id) {
        int i = Arrays.asList(IDS).indexOf(id);
        return i < 0 ? "Settings" : NAMES[i];
    }

    static String icon(String id) {
        int i = Arrays.asList(IDS).indexOf(id);
        return i < 0 ? "⚙" : ICONS[i];
    }

    static List<String> order(Context c) {
        List<String> order = new ArrayList<String>();
        for (String id : Data.prefs(c).getString("pageOrder", "").split(","))
            if (Arrays.asList(IDS).contains(id) && !order.contains(id)) order.add(id);
        for (String id : IDS) if (!order.contains(id)) order.add(id);
        return order;
    }

    static boolean isOn(Context c, String id) {
        return !("," + Data.prefs(c).getString("pagesOff", "") + ",").contains("," + id + ",");
    }

    private static void toggle(Context c, String id) {
        StringBuilder off = new StringBuilder();
        for (String other : IDS)
            if (other.equals(id) == isOn(c, other)) off.append(other).append(',');
        Data.prefs(c).edit().putString("pagesOff", off.toString()).apply();
    }

    private static TextView add(NotchActivity a, String s, float size, int colour) {
        TextView t = Ui.text(a, s, size, colour);
        a.body.addView(t);
        return t;
    }

    private static TextView centred(NotchActivity a, String s, float size, int colour) {
        TextView t = add(a, s, size, colour);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private static boolean h24(Context c) {
        return Data.prefs(c).getBoolean("h24", android.text.format.DateFormat.is24HourFormat(c));
    }

    private static String format(String pattern, long t, TimeZone zone) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(zone);
        return f.format(new Date(t));
    }

    // ------------------------------------------------------------ clock

    static void clock(final NotchActivity a) {
        final JSONArray places = Weather.list(a, "places");
        String chosen = Data.prefs(a).getString("clockZone", "");
        String local = TimeZone.getDefault().getID();
        String name = local.substring(local.lastIndexOf('/') + 1).replace('_', ' ');
        TimeZone zone = TimeZone.getDefault();
        for (int i = 0; i < places.length(); i++) {
            JSONObject p = places.optJSONObject(i);
            if (p.optString("tz").equals(chosen)) {
                zone = TimeZone.getTimeZone(chosen);
                name = p.optString("name");
            }
        }
        final TimeZone shown = zone;
        final String shownName = name;
        final TextView date = centred(a, "", 14, Ui.SUB), time = centred(a, "", 56, Ui.FG), where = centred(a, "", 13, Ui.SUB);
        time.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        a.ticker = new Runnable() {
            public void run() {
                long now = System.currentTimeMillis();
                date.setText(format("EEEE, MMMM d", now, shown));
                time.setText(format(h24(a) ? "HH:mm" : "h:mm a", now, shown));
                int offset = shown.getOffset(now) / 60000;
                where.setText(shownName + " · UTC" + (offset < 0 ? "−" : "+") + Math.abs(offset) / 60
                        + (offset % 60 != 0 ? ":" + Math.abs(offset) % 60 : ""));
            }
        };
        a.ticker.run();
        centred(a, Ui.shamsi(System.currentTimeMillis()), 14, Ui.ACCENT);

        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, Ui.dp(a, 12));
        a.body.addView(new View(a), gap);
        clockRow(a, local.substring(local.lastIndexOf('/') + 1).replace('_', ' '), TimeZone.getDefault(), "", shown.getID().equals(local));
        for (int i = 0; i < places.length(); i++) {
            JSONObject p = places.optJSONObject(i);
            final int n = i;
            LinearLayout card = clockRow(a, p.optString("name"), TimeZone.getTimeZone(p.optString("tz")), p.optString("tz"), p.optString("tz").equals(chosen));
            card.addView(Ui.button(a, "✕", false, new View.OnClickListener() {
                public void onClick(View v) {
                    Weather.save(a, "places", Weather.without(places, n));
                    a.show();
                }
            }));
        }
        addClock(a, places);
    }

    private static LinearLayout clockRow(final NotchActivity a, String name, TimeZone zone, final String key, boolean on) {
        String time = format(h24(a) ? "HH:mm" : "h:mm a", System.currentTimeMillis(), zone);
        return a.card(on ? "#" + Integer.toHexString(Ui.ACCENT).substring(2) : "", name, time, new View.OnClickListener() {
            public void onClick(View v) {
                Data.prefs(a).edit().putString("clockZone", key).apply();
                a.show();
            }
        });
    }

    private static void addClock(final NotchActivity a, final JSONArray places) {
        search(a, "Add a city to the clock", new Weather.Found() {
            public void found(JSONArray found) {
                Weather.save(a, "places", places.put(found.opt(0)));
                a.show();
            }
        });
    }

    // ------------------------------------------------------------ calendar

    private static Events events;

    private static Events events(Context c) {
        if (events == null) {
            try {
                InputStream in = c.getAssets().open("events.txt");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                in.close();
                events = new Events(out.toString("UTF-8"));
            } catch (Exception e) { events = new Events(""); }
        }
        return events;
    }

    private static List<Events.Event> on(NotchActivity a, Calendar d) {
        return events(a).on(d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH),
                Data.prefs(a).getBoolean("persianNames", false), Data.prefs(a).getBoolean("international", true));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private static int[] shamsi(Calendar d) {
        return Jalali.of(d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH));
    }

    /** The reminders with an occurrence on this day. */
    private static List<JSONObject> reminders(NotchActivity a, Calendar day) {
        Calendar start = (Calendar) day.clone();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.DAY_OF_MONTH, 1);
        List<JSONObject> found = new ArrayList<JSONObject>();
        for (String id : Data.store(a).ids("reminder")) {
            JSONObject r = Data.store(a).get("reminder", id);
            long at = Reminders.after(r, start.getTimeInMillis() - 1);
            if (at > 0 && at < end.getTimeInMillis()) found.add(r);
        }
        return found;
    }

    static void calendar(final NotchActivity a) {
        final Calendar month = (Calendar) a.month.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        Calendar last = (Calendar) month.clone();
        last.set(Calendar.DAY_OF_MONTH, month.getActualMaximum(Calendar.DAY_OF_MONTH));
        int[] from = shamsi(month), to = shamsi(last);

        LinearLayout head = Ui.row(a);
        head.addView(Ui.button(a, "‹", false, new View.OnClickListener() {
            public void onClick(View v) { a.month.add(Calendar.MONTH, -1); a.show(); }
        }));
        TextView title = Ui.text(a, new SimpleDateFormat("MMMM yyyy", Locale.US).format(month.getTime()) + "\n"
                + Ui.MONTHS[from[1] - 1] + " – " + Ui.MONTHS[to[1] - 1] + " " + to[0], 13, Ui.FG);
        title.setGravity(Gravity.CENTER);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, "•", false, new View.OnClickListener() {
            public void onClick(View v) {
                a.month = new GregorianCalendar();
                a.selected = new GregorianCalendar();
                a.show();
            }
        }));
        head.addView(Ui.button(a, "›", false, new View.OnClickListener() {
            public void onClick(View v) { a.month.add(Calendar.MONTH, 1); a.show(); }
        }));
        a.body.addView(head);

        LinearLayout names = Ui.row(a);
        for (String d : new String[]{"Sa", "Su", "Mo", "Tu", "We", "Th", "Fr"}) {
            TextView t = Ui.text(a, d, 11, Ui.FAINT);
            t.setGravity(Gravity.CENTER);
            names.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        a.body.addView(names);
        Calendar day = (Calendar) month.clone();
        day.add(Calendar.DAY_OF_MONTH, -(day.get(Calendar.DAY_OF_WEEK) % 7)); // weeks start on Saturday
        Calendar today = new GregorianCalendar();
        LinearLayout week = null;
        for (int i = 0; i < 42; i++) {
            if (i % 7 == 0) {
                week = Ui.row(a);
                a.body.addView(week);
            }
            final Calendar d = (Calendar) day.clone();
            boolean off = d.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY;
            for (Events.Event e : on(a, d)) off |= e.dayOff;
            boolean has = !reminders(a, d).isEmpty();
            TextView cell = Ui.text(a, d.get(Calendar.DAY_OF_MONTH) + "\n" + shamsi(d)[2], 13, off ? 0xFFF87171 : Ui.FG);
            cell.setGravity(Gravity.CENTER);
            cell.setLineSpacing(0, 0.9f);
            if (has) cell.setPaintFlags(cell.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            if (d.get(Calendar.MONTH) != month.get(Calendar.MONTH)) cell.setAlpha(0.35f);
            android.graphics.drawable.GradientDrawable bg = Ui.round(a, sameDay(d, a.selected) ? Ui.LINE : 0, 8);
            if (sameDay(d, today)) bg.setStroke(Ui.dp(a, 1), Ui.ACCENT);
            cell.setBackground(bg);
            cell.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { a.selected = d; a.show(); }
            });
            week.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(a, 40), 1));
            day.add(Calendar.DAY_OF_MONTH, 1);
        }

        final Calendar s = a.selected;
        add(a, new SimpleDateFormat("EEEE d MMMM", Locale.US).format(s.getTime()), 15, Ui.FG).setPadding(0, Ui.dp(a, 8), 0, 0);
        add(a, Ui.shamsi(s.getTimeInMillis()), 13, Ui.ACCENT);
        int[] l = Events.lunar(s.get(Calendar.YEAR), s.get(Calendar.MONTH) + 1, s.get(Calendar.DAY_OF_MONTH));
        if (l != null) add(a, l[2] + " " + Events.LUNAR_MONTHS[l[1] - 1] + " " + l[0], 12, Ui.SUB);
        for (Events.Event e : on(a, s)) add(a, e.dayOff ? "★ " + e.title : e.title, 13, e.dayOff ? Ui.FOCUS : Ui.FG);
        for (JSONObject r : reminders(a, s))
            add(a, "⚑ " + Ui.clock(a, Reminders.time(r.optString("start"))) + " " + r.optString("title"), 13, Ui.FG);
        a.body.addView(Ui.button(a, "+ Add here", false, new View.OnClickListener() {
            public void onClick(View v) { a.newReminder((Calendar) a.selected.clone()); }
        }));
    }

    // ------------------------------------------------------------ places (clock and weather)

    /** A search box; tapping a result hands it to the caller. */
    static void search(final NotchActivity a, String hint, final Weather.Found picked) {
        final EditText box = Ui.field(a, hint, "");
        final LinearLayout results = Ui.column(a);
        a.body.addView(box);
        a.body.addView(Ui.button(a, "Search", false, new View.OnClickListener() {
            public void onClick(View v) {
                Weather.search(box.getText().toString().trim(), new Weather.Found() {
                    public void found(JSONArray places) {
                        results.removeAllViews();
                        if (places.length() == 0) results.addView(Ui.text(a, "Nothing found (or no connection).", 13, Ui.SUB));
                        for (int i = 0; i < places.length(); i++) {
                            final JSONObject p = places.optJSONObject(i);
                            results.addView(Ui.button(a, p.optString("name") + ", " + p.optString("region"), false, new View.OnClickListener() {
                                public void onClick(View v) {
                                    box.clearFocus();
                                    picked.found(new JSONArray().put(p));
                                }
                            }));
                        }
                    }
                });
            }
        }));
        a.body.addView(results);
    }

    // ------------------------------------------------------------ weather

    static void weather(final NotchActivity a) {
        final JSONArray cities = Weather.list(a, "weatherPlaces");
        Weather.refreshIfStale(a);
        JSONObject w = Weather.cached(a);
        JSONObject place = Weather.place(a);
        if (place != null && w != null) {
            try {
                JSONObject now = w.getJSONObject("current"), daily = w.getJSONObject("daily"), hourly = w.getJSONObject("hourly");
                int code = now.getInt("weather_code");
                centred(a, place.optString("name"), 16, Ui.FG);
                centred(a, Weather.icon(code, now.getInt("is_day") == 1) + " " + Math.round(now.getDouble("temperature_2m")) + "°" + Weather.unit(a), 44, Ui.FG);
                centred(a, Weather.describe(code) + " · feels " + Math.round(now.getDouble("apparent_temperature")) + "° · wind "
                        + Math.round(now.getDouble("wind_speed_10m")) + (Weather.unit(a).equals("F") ? " mph" : " km/h") + " · humidity "
                        + now.getInt("relative_humidity_2m") + "%", 13, Ui.SUB);

                LinearLayout hours = Ui.row(a);
                String from = now.getString("time").substring(0, 13);
                JSONArray times = hourly.getJSONArray("time");
                for (int i = 0, shown = 0; i < times.length() && shown < 12; i++) {
                    if (times.getString(i).substring(0, 13).compareTo(from) <= 0) continue;
                    shown++;
                    column(a, hours, times.getString(i).substring(11, 16), Weather.icon(hourly.getJSONArray("weather_code").getInt(i),
                            hourly.getJSONArray("is_day").getInt(i) == 1), Math.round(hourly.getJSONArray("temperature_2m").getDouble(i)) + "°",
                            hourly.getJSONArray("precipitation_probability").optInt(i));
                }
                a.body.addView(Ui.strip(a, hours));
                LinearLayout days = Ui.row(a);
                JSONArray dates = daily.getJSONArray("time");
                for (int i = 0; i < dates.length() && i < 7; i++) {
                    Date date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dates.getString(i));
                    column(a, days, i == 0 ? "Today" : new SimpleDateFormat("EEE", Locale.US).format(date),
                            Weather.icon(daily.getJSONArray("weather_code").getInt(i), true),
                            Math.round(daily.getJSONArray("temperature_2m_max").getDouble(i)) + "° / "
                                    + Math.round(daily.getJSONArray("temperature_2m_min").getDouble(i)) + "°",
                            daily.getJSONArray("precipitation_probability_max").optInt(i));
                }
                a.body.addView(Ui.strip(a, days));
            } catch (Exception e) { a.hint("The forecast couldn't be read."); }
        } else if (place != null) a.hint(Weather.error.length() > 0 ? Weather.error : "Loading weather…");
        else a.hint("Search for a city to see its weather.");

        if (cities.length() > 0) add(a, "My cities", 12, Ui.SUB).setPadding(0, Ui.dp(a, 12), 0, 0);
        for (int i = 0; i < cities.length(); i++) {
            final int n = i;
            JSONObject c = cities.optJSONObject(i);
            boolean on = place != null && c.toString().equals(place.toString());
            LinearLayout card = a.card(on ? "#" + Integer.toHexString(Ui.ACCENT).substring(2) : "", c.optString("name"), c.optString("region"), new View.OnClickListener() {
                public void onClick(View v) {
                    Data.prefs(a).edit().putInt("weatherPlace", n).apply();
                    a.show();
                }
            });
            card.addView(Ui.button(a, "✕", false, new View.OnClickListener() {
                public void onClick(View v) {
                    Weather.save(a, "weatherPlaces", Weather.without(cities, n));
                    Data.prefs(a).edit().putInt("weatherPlace", 0).apply();
                    a.show();
                }
            }));
        }
        search(a, "Add a city", new Weather.Found() {
            public void found(JSONArray places) {
                Data.prefs(a).edit().putInt("weatherPlace", cities.length()).apply();
                Weather.save(a, "weatherPlaces", cities.put(places.opt(0)));
                a.show();
            }
        });
        a.body.addView(Ui.button(a, Weather.unit(a).equals("C") ? "Show °F" : "Show °C", false, new View.OnClickListener() {
            public void onClick(View v) {
                Data.prefs(a).edit().putString("tempUnit", Weather.unit(a).equals("C") ? "F" : "C").apply();
                a.show();
            }
        }));
    }

    private static void column(Context c, LinearLayout row, String top, String icon, String bottom, int rain) {
        TextView t = Ui.text(c, top + "\n" + icon + "\n" + bottom + (rain >= 20 ? "\n💧" + rain + "%" : ""), 12, Ui.FG);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), 0);
        row.addView(t);
    }

    // ------------------------------------------------------------ now playing

    static String mediaKey(Media m) { return m == null ? "" : m.title + "|" + m.artist + "|" + m.playing; }

    private static void access(final NotchActivity a, String why) {
        a.hint(why);
        a.body.addView(Ui.button(a, "Allow notification access", true, new View.OnClickListener() {
            public void onClick(View v) { a.open(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
        }));
        a.hint("If Android says the setting is restricted: App info → ⋮ → “Allow restricted settings”, then try again.");
    }

    static void media(final NotchActivity a) {
        final Media m = Media.now(a);
        if (!Listener.allowed(a)) access(a, "To show titles, cover art and controls, Grid Notch needs notification access.");
        if (m == null) a.hint("Nothing is playing.");
        else {
            if (m.art != null) {
                ImageView art = new ImageView(a);
                art.setImageBitmap(m.art);
                art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                a.body.addView(art, new LinearLayout.LayoutParams(-1, Ui.dp(a, 160)));
            }
            centred(a, m.title, 18, Ui.FG);
            centred(a, m.artist.length() > 0 ? m.artist + (m.app.length() > 0 ? " · " + m.app : "") : m.app, 13, Ui.SUB);
            final android.media.session.MediaController mc = m.controller;
            if (mc != null) {
                if (m.duration > 0) {
                    final SeekBar bar = new SeekBar(a);
                    bar.setMax((int) (m.duration / 1000));
                    bar.setProgress((int) (m.position / 1000));
                    bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        public void onProgressChanged(SeekBar s, int v, boolean user) { }
                        public void onStartTrackingTouch(SeekBar s) { a.seeking = true; }
                        public void onStopTrackingTouch(SeekBar s) {
                            a.seeking = false;
                            mc.getTransportControls().seekTo(s.getProgress() * 1000L);
                        }
                    });
                    a.body.addView(bar);
                    final TextView time = centred(a, "", 12, Ui.SUB);
                    a.ticker = new Runnable() {
                        public void run() {
                            Media now = Media.now(a);
                            if (now == null) return;
                            if (!a.seeking) bar.setProgress((int) (now.position / 1000));
                            time.setText(Focus.time(Math.max(0, now.position)) + " / " + Focus.time(now.duration));
                        }
                    };
                    a.ticker.run();
                }
                LinearLayout row = Ui.row(a);
                row.setGravity(Gravity.CENTER);
                row.addView(Ui.button(a, "⏮", false, new View.OnClickListener() {
                    public void onClick(View v) { mc.getTransportControls().skipToPrevious(); }
                }));
                row.addView(Ui.button(a, m.playing ? "⏸" : "▶", true, new View.OnClickListener() {
                    public void onClick(View v) {
                        if (m.playing) mc.getTransportControls().pause(); else mc.getTransportControls().play();
                    }
                }));
                row.addView(Ui.button(a, "⏭", false, new View.OnClickListener() {
                    public void onClick(View v) { mc.getTransportControls().skipToNext(); }
                }));
                a.body.addView(row);
            }
        }
        a.mediaShown = mediaKey(m);
    }

    // ------------------------------------------------------------ focus

    static void focus(final NotchActivity a) {
        final String phase = Focus.phase(a);
        final TextView label = centred(a, phase.length() == 0 ? "Focus for" : phase + (Focus.paused(a) ? " · paused" : ""), 14,
                phase.equals("Break") ? Ui.REST : Ui.FOCUS);
        final TextView time = centred(a, "", 56, Ui.FG);
        a.ticker = new Runnable() {
            public void run() {
                Focus.check(a);
                if (!Focus.phase(a).equals(phase)) {
                    Data.main.post(new Runnable() { public void run() { a.show(); } });
                    return;
                }
                time.setText(phase.length() == 0 ? Data.prefs(a).getInt("focusMinutes", 25) + " min" : Focus.time(Focus.remaining(a)));
            }
        };
        a.ticker.run();

        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER);
        if (phase.length() == 0) row.addView(Ui.button(a, "−", false, new View.OnClickListener() {
            public void onClick(View v) { Focus.adjust(a, -1); a.show(); }
        }));
        row.addView(Ui.button(a, Focus.running(a) ? "⏸ Pause" : Focus.paused(a) ? "▶ Resume" : "▶ Start", true, new View.OnClickListener() {
            public void onClick(View v) { Focus.toggle(a); a.show(); }
        }));
        if (phase.length() == 0) row.addView(Ui.button(a, "+", false, new View.OnClickListener() {
            public void onClick(View v) { Focus.adjust(a, 1); a.show(); }
        }));
        else row.addView(Ui.button(a, "⏹ Stop", false, new View.OnClickListener() {
            public void onClick(View v) { Focus.stop(a); a.show(); }
        }));
        a.body.addView(row);

        a.choices("Mode", new String[]{"Pomodoro", "Zen"}, Data.prefs(a).getString("focusMode", "pomodoro").equals("zen") ? 1 : 0, new NotchActivity.Pick() {
            public void pick(int i) { Data.prefs(a).edit().putString("focusMode", i == 1 ? "zen" : "pomodoro").apply(); }
        });
        a.choices("Background noise while focusing", new String[]{"Off", "White", "Pink", "Brown"},
                Arrays.asList(Focus.NOISES).indexOf(Data.prefs(a).getString("noise", "off")), new NotchActivity.Pick() {
                    public void pick(int i) {
                        Data.prefs(a).edit().putString("noise", Focus.NOISES[i]).apply();
                        Focus.applyNoise(a);
                    }
                });
        a.hint("Pomodoro: focus, then a short break, over and over. Zen: one quiet session.");
    }

    // ------------------------------------------------------------ notifications and messages

    private static boolean isMessage(StatusBarNotification n) {
        String p = n.getPackageName().toLowerCase(Locale.US);
        for (String s : new String[]{"whatsapp", "discord", "telegram", "teams", "slack", "messaging", ".mms", "appmanager", "signal", "messenger"})
            if (p.contains(s)) return true;
        return "msg".equals(n.getNotification().category);
    }

    private static String extra(Notification n, String key) {
        CharSequence s = n.extras == null ? null : n.extras.getCharSequence(key);
        return s == null ? "" : s.toString();
    }

    static void inbox(final NotchActivity a, final boolean messages) {
        if (!Listener.allowed(a) || Listener.running == null) {
            access(a, "To list your " + (messages ? "messages" : "notifications") + " here, Grid Notch needs notification access.");
            return;
        }
        final Listener listener = Listener.running;
        final List<StatusBarNotification> items = new ArrayList<StatusBarNotification>();
        try {
            for (StatusBarNotification n : listener.getActiveNotifications()) {
                if (n.getPackageName().equals(a.getPackageName()) || isMessage(n) != messages) continue;
                if ((n.getNotification().flags & (Notification.FLAG_ONGOING_EVENT | 0x200 /* group summary */)) != 0) continue;
                if (extra(n.getNotification(), Notification.EXTRA_TITLE).length() + extra(n.getNotification(), Notification.EXTRA_TEXT).length() > 0) items.add(n);
            }
        } catch (RuntimeException e) { a.hint("Notifications can't be read right now."); return; }
        if (items.isEmpty()) a.hint(messages ? "No messages right now." : "No notifications right now.");
        else a.body.addView(Ui.button(a, "Clear all", false, new View.OnClickListener() {
            public void onClick(View v) {
                for (StatusBarNotification n : items) listener.cancelNotification(n.getKey());
            }
        }));
        for (int i = items.size() - 1; i >= 0; i--) {
            final StatusBarNotification n = items.get(i);
            final String title = extra(n.getNotification(), Notification.EXTRA_TITLE), text = extra(n.getNotification(), Notification.EXTRA_TEXT);
            LinearLayout card = a.card("", title, text + "\n" + Media.appName(a, n.getPackageName()) + " · " + Ui.clock(a, n.getPostTime()), new View.OnClickListener() {
                public void onClick(View v) {
                    Data.setClipboard(a, (title + "\n" + text).trim());
                    a.toast("Copied");
                }
            });
            card.addView(Ui.button(a, "✕", false, new View.OnClickListener() {
                public void onClick(View v) { listener.cancelNotification(n.getKey()); }
            }));
        }
    }

    // ------------------------------------------------------------ mixer

    static void mixer(final NotchActivity a) {
        final AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        String[] names = {"Media", "Ringtone", "Notifications", "Alarm", "Call"};
        int[] streams = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION,
                AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL};
        for (int i = 0; i < names.length; i++) {
            final int stream = streams[i];
            final String name = names[i];
            final TextView label = Ui.label(a, name + "  " + am.getStreamVolume(stream) + " / " + am.getStreamMaxVolume(stream));
            a.body.addView(label);
            SeekBar bar = new SeekBar(a);
            bar.setMax(am.getStreamMaxVolume(stream));
            bar.setProgress(am.getStreamVolume(stream));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean user) {
                    if (!user) return;
                    try { am.setStreamVolume(stream, v, 0); }
                    catch (SecurityException e) { a.toast("Turn off Do Not Disturb to change this"); }
                    label.setText(name + "  " + am.getStreamVolume(stream) + " / " + am.getStreamMaxVolume(stream));
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { }
            });
            a.body.addView(bar);
        }
        a.hint("Android doesn't let one app change another app's volume, so these are the phone's sound groups.");
    }

    // ------------------------------------------------------------ about

    static void about(final NotchActivity a) {
        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.icon);
        a.body.addView(icon, new LinearLayout.LayoutParams(-1, Ui.dp(a, 72)));
        centred(a, "Grid Notch  3.6.1", 20, Ui.FG);
        centred(a, "Developed by Modjtaba M. Mansouri", 14, Ui.FG);
        centred(a, "December 2026", 13, Ui.SUB);
        a.body.addView(Ui.button(a, "Settings", false, new View.OnClickListener() {
            public void onClick(View v) { a.go("settings"); }
        }));
    }

    // ------------------------------------------------------------ settings shared with the PC

    static void lookAndPages(final NotchActivity a) {
        a.body.addView(Ui.label(a, "Pages (show, hide, reorder)"));
        final List<String> order = order(a);
        for (int i = 0; i < order.size(); i++) {
            final int n = i;
            final String id = order.get(i);
            LinearLayout row = Ui.row(a);
            CheckBox box = new CheckBox(a);
            box.setText(icon(id) + "  " + name(id));
            box.setTextColor(Ui.FG);
            box.setChecked(isOn(a, id));
            box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { toggle(a, id); a.show(); }
            });
            row.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
            for (final int step : new int[]{-1, 1})
                row.addView(Ui.button(a, step < 0 ? "↑" : "↓", false, new View.OnClickListener() {
                    public void onClick(View v) {
                        int to = n + step;
                        if (to < 0 || to >= order.size()) return;
                        order.add(to, order.remove(n));
                        StringBuilder s = new StringBuilder();
                        for (String one : order) s.append(one).append(',');
                        Data.prefs(a).edit().putString("pageOrder", s.toString()).apply();
                        a.show();
                    }
                }));
            a.body.addView(row);
        }

        a.body.addView(Ui.label(a, "Clock places"));
        final JSONArray places = Weather.list(a, "places");
        for (int i = 0; i < places.length(); i++) {
            final int n = i;
            a.body.addView(Ui.button(a, places.optJSONObject(i).optString("name") + "  ✕", false, new View.OnClickListener() {
                public void onClick(View v) {
                    Weather.save(a, "places", Weather.without(places, n));
                    a.show();
                }
            }));
        }
        addClock(a, places);

        a.choices("Theme", Theme.NAMES, Theme.current(a), new NotchActivity.Pick() {
            public void pick(int i) {
                Data.prefs(a).edit().putString("theme", Theme.IDS[i]).apply();
                a.restyle();
            }
        });
        a.slider("Transparency %", "transparency", 0, 0, 70);
        a.slider("Window height %", "panelHeight", 70, 30, 95);
        a.slider("Window width %", "panelWidth", 100, 60, 100);
        a.check("24-hour clock", "h24", android.text.format.DateFormat.is24HourFormat(a), null);
        a.choices("Temperature", new String[]{"°C", "°F"}, Weather.unit(a).equals("F") ? 1 : 0, new NotchActivity.Pick() {
            public void pick(int i) { Data.prefs(a).edit().putString("tempUnit", i == 1 ? "F" : "C").apply(); }
        });
        a.check("Show international days", "international", true, null);
        a.check("Holiday names in Persian", "persianNames", false, null);
        a.check("Right-to-left pages", "rtl", false, new Runnable() {
            public void run() { a.restyle(); }
        });
    }

    static void notchSettings(final NotchActivity a) {
        a.body.addView(Ui.label(a, "Notch around the camera"));
        if (NotchOverlay.allowed(a)) add(a, "✓ On", 13, Ui.REST);
        else {
            a.hint("To sit around the camera (and be tappable there), turn on Grid Notch under Accessibility → Downloaded apps. It reads nothing on your screen.");
            a.body.addView(Ui.button(a, "Open Accessibility settings", true, new View.OnClickListener() {
                public void onClick(View v) { a.open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            }));
            a.hint("If it is greyed out or says “restricted”: tap Open app info, then ⋮ → “Allow restricted settings”, and try again.");
            a.body.addView(Ui.button(a, "Open app info", false, new View.OnClickListener() {
                public void onClick(View v) {
                    a.open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName())));
                }
            }));
        }
        if (!Listener.allowed(a)) access(a, "To show the song title and cover in the notch, allow notification access.");
        a.check("Show the notch", "showNotch", true, null);
        a.choices("Shape", new String[]{"Notch", "Island"}, Data.prefs(a).getInt("style", 0), new NotchActivity.Pick() {
            public void pick(int i) {
                Data.prefs(a).edit().putInt("style", i).apply();
                a.restyle();
            }
        });
        a.choices("Music in the small notch", new String[]{"Below the camera", "Beside the camera"}, Data.prefs(a).getInt("musicLayout", 0), new NotchActivity.Pick() {
            public void pick(int i) {
                Data.prefs(a).edit().putInt("musicLayout", i).apply();
                NotchOverlay.redraw();
            }
        });
        a.slider("Width with music below", "belowWidth", 150, 130, 340);
        a.check("Show the playing item in the small notch", "miniMedia", true, null);
        a.check("Keep showing it when paused", "miniKeep", false, null);
        a.check("Hide in landscape (videos, games)", "hideLandscape", true, null);
        a.slider("Width", "width2", 160, 120, 340);
        a.slider("Width with music beside", "musicWidth", 270, 180, 380);
        a.slider("Camera gap", "gap", 40, 20, 120);
        a.slider("Camera gap with music beside", "musicGap", 96, 20, 180);
        a.slider("Height (0 = status bar)", "height2", 0, 0, 60);
        a.slider("Move left / right", "shift", 0, -40, 40);
        a.slider("Move up (−) or down (+)", "offset2", 0, -30, 40);
    }
}

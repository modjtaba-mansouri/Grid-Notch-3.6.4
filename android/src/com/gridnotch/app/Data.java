package com.gridnotch.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.gridnotch.core.Reminders;
import com.gridnotch.core.Store;
import com.gridnotch.core.Sync;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

/** The app's shared state: data, settings, sync and alarm scheduling. */
final class Data {
    static final String ACTION_ALARM = "com.gridnotch.ALARM", ACTION_TICK = "com.gridnotch.TICK",
            ACTION_SNOOZE = "com.gridnotch.SNOOZE", ACTION_DONE = "com.gridnotch.DONE", ACTION_FOCUS = "com.gridnotch.FOCUS";
    private static final int IMMUTABLE = 0x04000000;

    private static Store store;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static final Handler main = new Handler(Looper.getMainLooper());
    /** Screens that redraw when data or status changes. */
    static final List<Runnable> listeners = new CopyOnWriteArrayList<Runnable>();
    static String status = "";

    static synchronized Store store(Context c) {
        if (store == null) store = new Store(c.getApplicationContext().getFilesDir());
        return store;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    static String device(Context c) {
        String name = android.provider.Settings.Global.getString(c.getContentResolver(), "device_name");
        return prefs(c).getString("device", name == null || name.length() == 0 ? Build.MODEL : name);
    }

    static void notifyListeners() {
        main.post(new Runnable() {
            public void run() { for (Runnable r : listeners) r.run(); }
        });
    }

    /** Call after any local change. */
    static void changed(Context c) {
        schedule(c);
        notifyListeners();
        sync(c, null);
    }

    static JSONObject account(Context c) {
        try { return new JSONObject(prefs(c).getString("account", "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    static boolean signedIn(Context c) { return account(c).optString("refreshToken").length() > 0; }

    static void saveAccount(Context c, JSONObject a) { prefs(c).edit().putString("account", a.toString()).apply(); }

    static void signIn(Context context, final String project, final String apiKey, final String email, final String password, final boolean create) {
        final Context c = context.getApplicationContext();
        status = "Signing in…";
        notifyListeners();
        worker.execute(new Runnable() {
            public void run() {
                try {
                    JSONObject a = account(c).put("project", project.trim()).put("apiKey", apiKey.trim()).put("email", email.trim());
                    saveAccount(c, a);
                    new Sync.Cloud(a).signIn(email.trim(), password, create);
                    saveAccount(c, a);
                    status = "Signed in";
                    syncNow(c);
                } catch (Exception e) {
                    status = "Sign-in failed: " + e.getMessage();
                }
                notifyListeners();
            }
        });
    }

    static void sync(Context context, final Runnable after) {
        final Context c = context.getApplicationContext();
        worker.execute(new Runnable() {
            public void run() {
                try { syncNow(c); }
                finally { if (after != null) main.post(after); }
            }
        });
    }

    /** Worker thread only. */
    private static void syncNow(final Context c) {
        JSONObject a = account(c);
        if (a.optString("refreshToken").length() == 0) return;
        File file = new File(c.getFilesDir(), "sync.json");
        JSONObject state = new JSONObject();
        try { if (file.exists()) state = new JSONObject(Store.read(file)); } catch (Exception ignored) { }
        final Sync.Result result;
        try {
            if (!state.optString("user").equals(a.optString("uid"))) state = new JSONObject().put("user", a.optString("uid"));
            try {
                result = Sync.run(new Sync.Cloud(a), state, store(c), device(c), System.currentTimeMillis());
            } finally { Store.write(file, state.toString()); }
            saveAccount(c, a);
            status = "Synced at " + Ui.clock(c, System.currentTimeMillis());
        } catch (Exception e) {
            status = "Not synced: " + e.getMessage();
            notifyListeners();
            return;
        }
        if (result.received > 0) {
            schedule(c);
            if (prefs(c).getBoolean("clipReceive", false)) for (String id : result.newClips) {
                JSONObject clip = store(c).get("clip", id);
                if (clip == null || System.currentTimeMillis() - clip.optLong("copied") > 20 * 60000) continue;
                final String text = clip.optString("text");
                main.post(new Runnable() {
                    public void run() { setClipboard(c, text); }
                });
            }
        }
        notifyListeners();
    }

    static void setClipboard(Context c, String text) {
        prefs(c).edit().putString("lastClip", text).apply();
        ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Grid Notch", text));
    }

    /** Sends what is on this phone's clipboard. Android only allows this while the app is on screen. */
    static boolean sendClipboard(Context c, boolean onlyIfNew) {
        ClipData data = ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        if (data == null || data.getItemCount() == 0) return false;
        CharSequence text = data.getItemAt(0).coerceToText(c);
        if (text == null) return false;
        if (isSensitive(data)) return false;
        String s = text.toString();
        if (onlyIfNew && s.equals(prefs(c).getString("lastClip", ""))) return false;
        prefs(c).edit().putString("lastClip", s).apply();
        if (!store(c).sendClip(s, device(c), System.currentTimeMillis())) return false;
        changed(c);
        return true;
    }

    /** Password managers mark what they copy as sensitive (a newer API than the build kit). */
    private static boolean isSensitive(ClipData data) {
        try {
            Object extras = data.getDescription().getClass().getMethod("getExtras").invoke(data.getDescription());
            return extras != null && (Boolean) extras.getClass().getMethod("getBoolean", String.class).invoke(extras, "android.content.extra.IS_SENSITIVE");
        } catch (Exception e) { return false; }
    }

    // ---------------------------------------------------------------- alarms

    static List<JSONObject> due(Context c) {
        long now = System.currentTimeMillis();
        List<JSONObject> due = new ArrayList<JSONObject>();
        for (String id : store(c).ids("reminder")) {
            JSONObject r = store(c).get("reminder", id);
            long at = r == null ? 0 : Reminders.ringAt(r);
            if (at == 0 || at > now) continue;
            try { due.add(r.put("_id", id)); } catch (JSONException ignored) { }
        }
        Collections.sort(due, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                int p = b.optInt("priority") - a.optInt("priority");
                return p != 0 ? p : a.optString("next").compareTo(b.optString("next"));
            }
        });
        return due;
    }

    /** When this reminder should next make itself heard, or 0. */
    private static long wakeFor(Context c, String id, JSONObject r, long now) {
        long at = Reminders.ringAt(r);
        if (at == 0) return 0;
        String[] rung = prefs(c).getString("rung_" + id, "").split(":");
        if (rung.length == 2 && rung[0].equals(String.valueOf(at))) {
            int nag = r.optInt("nag");
            if (nag <= 0 || r.optString("mode").equals("Blink")) return 0;
            return Long.parseLong(rung[1]) + nag * 60000L;
        }
        return Math.max(at, now + 500);
    }

    static PendingIntent broadcast(Context c, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, Receiver.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | IMMUTABLE);
    }

    static void schedule(Context c) {
        long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
        for (String id : store(c).ids("reminder")) {
            JSONObject r = store(c).get("reminder", id);
            long t = r == null ? 0 : wakeFor(c, id, r, now);
            if (t > 0) next = Math.min(next, t);
        }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent alarm = broadcast(c, ACTION_ALARM, 1);
        am.cancel(alarm);
        if (next != Long.MAX_VALUE) {
            PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, NotchActivity.class), IMMUTABLE);
            try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(next, open), alarm); }
            catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm); }
        }
        // Silence an alarm that was answered here or on another device.
        if (due(c).isEmpty()) stopAlarm(c);
        // Fetch changes now and then even while the phone sleeps.
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 15 * 60000, broadcast(c, ACTION_TICK, 3));
    }

    /** Called when the scheduled time arrives. */
    static void ring(Context c) {
        long now = System.currentTimeMillis();
        boolean fresh = false;
        List<JSONObject> due = due(c);
        for (JSONObject r : due) {
            String id = r.optString("_id");
            long t = wakeFor(c, id, r, now - 1000);
            if (t > 0 && t <= now + 1000) {
                prefs(c).edit().putString("rung_" + id, Reminders.ringAt(r) + ":" + now).apply();
                fresh = true;
            }
        }
        if (fresh) {
            JSONObject top = due.get(0);
            if (!top.optString("mode").equals("Blink")) Ringer.start(c, top.optString("sound"));
            Notify.alarm(c, top);
            try { c.startActivity(new Intent(c, AlarmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { /* the notification still shows */ }
        }
        schedule(c);
    }

    static void stopAlarm(Context c) {
        main.post(new Runnable() {
            public void run() { Ringer.stop(); }
        });
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(Notify.ALARM_ID);
        notifyListeners();
    }

    /** Snooze (minutes > 0) or Done (0) for the reminder that is ringing. */
    static void answer(Context c, int minutes) {
        List<JSONObject> due = due(c);
        if (due.isEmpty()) { stopAlarm(c); return; }
        JSONObject r = due.get(0);
        String id = (String) r.remove("_id");
        try {
            if (minutes > 0) Reminders.snooze(r, System.currentTimeMillis(), minutes);
            else Reminders.complete(r, System.currentTimeMillis());
        } catch (JSONException ignored) { }
        store(c).put("reminder", id, r);
        stopAlarm(c);
        changed(c);
    }
}

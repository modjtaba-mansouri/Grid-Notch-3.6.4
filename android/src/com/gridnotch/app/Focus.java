package com.gridnotch.app;

import android.app.AlarmManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.ToneGenerator;
import java.util.Random;

/** Pomodoro-style timer: focus, then a break, repeat. The same rules as the Windows app. */
final class Focus {
    static final String[] NOISES = {"off", "white", "pink", "brown"};
    private static AudioTrack noise;
    private static String playing = "off";

    private static SharedPreferences p(Context c) { return Data.prefs(c); }

    /** "", "Focus" or "Break". */
    static String phase(Context c) { return p(c).getString("phase", ""); }

    static boolean paused(Context c) { return p(c).getLong("pausedLeft", 0) > 0; }

    static boolean running(Context c) { return phase(c).length() > 0 && !paused(c); }

    static long remaining(Context c) {
        if (phase(c).length() == 0) return p(c).getInt("focusMinutes", 25) * 60000L;
        if (paused(c)) return p(c).getLong("pausedLeft", 0);
        return Math.max(0, p(c).getLong("endsAt", 0) - System.currentTimeMillis());
    }

    static String time(long ms) {
        long s = (ms + 999) / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private static void begin(Context c, String phase) {
        int minutes = phase.equals("Focus") ? p(c).getInt("focusMinutes", 25) : p(c).getInt("breakMinutes", 5);
        p(c).edit().putString("phase", phase).putLong("endsAt", System.currentTimeMillis() + minutes * 60000L).putLong("pausedLeft", 0).apply();
        wake(c);
        applyNoise(c);
    }

    static void toggle(Context c) {
        if (phase(c).length() == 0) begin(c, "Focus");
        else {
            if (paused(c)) p(c).edit().putLong("endsAt", System.currentTimeMillis() + remaining(c)).putLong("pausedLeft", 0).apply();
            else p(c).edit().putLong("pausedLeft", Math.max(1, remaining(c))).apply();
            wake(c);
            applyNoise(c);
        }
        Data.notifyListeners();
    }

    static void stop(Context c) {
        p(c).edit().putString("phase", "").putLong("pausedLeft", 0).apply();
        wake(c);
        applyNoise(c);
        Data.notifyListeners();
    }

    static void adjust(Context c, int delta) {
        int m = p(c).getInt("focusMinutes", 25);
        m = delta < 0 ? (m <= 5 ? m - 1 : m - 5) : (m < 5 ? m + 1 : m + 5);
        p(c).edit().putInt("focusMinutes", Math.max(1, Math.min(180, m))).apply();
    }

    private static void wake(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(Data.broadcast(c, Data.ACTION_FOCUS, 9));
        if (!running(c)) return;
        long at = p(c).getLong("endsAt", 0);
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, Data.broadcast(c, Data.ACTION_FOCUS, 9)); }
        catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, Data.broadcast(c, Data.ACTION_FOCUS, 9)); }
    }

    /** Moves on when the time is up; safe to call often. */
    static void check(Context c) {
        if (!running(c) || remaining(c) > 0) return;
        boolean wasFocus = phase(c).equals("Focus"), zen = p(c).getString("focusMode", "pomodoro").equals("zen");
        try {
            final ToneGenerator beep = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
            beep.startTone(ToneGenerator.TONE_PROP_BEEP2, 600);
            Data.main.postDelayed(new Runnable() {
                public void run() { beep.release(); }
            }, 1000);
        } catch (RuntimeException ignored) { }
        if (zen) stop(c);
        else {
            begin(c, wasFocus ? "Break" : "Focus");
            Data.notifyListeners();
        }
    }

    /** Background noise plays during focus, not during breaks or pauses. */
    static void applyNoise(Context c) {
        String kind = running(c) && phase(c).equals("Focus") ? p(c).getString("noise", "off") : "off";
        if (kind.equals(playing)) return;
        if (noise != null) noise.release();
        noise = null;
        playing = kind;
        if (kind.equals("off")) return;
        try {
            short[] s = make(kind);
            noise = new AudioTrack(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
                    new AudioFormat.Builder().setSampleRate(22050).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    s.length * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
            noise.write(s, 0, s.length);
            noise.setLoopPoints(0, s.length, -1);
            noise.play();
        } catch (RuntimeException e) {
            playing = "off";
        }
    }

    private static short[] make(String kind) {
        final int rate = 22050, fade = rate / 2;
        int n = rate * 12;
        float[] s = new float[n];
        Random random = new Random(7);
        double b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0, brown = 0;
        for (int i = 0; i < n; i++) {
            double w = random.nextDouble() * 2 - 1, v = w;
            if (kind.equals("pink")) { // Paul Kellet's filter
                b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759;
                b2 = 0.96900 * b2 + w * 0.1538520; b3 = 0.86650 * b3 + w * 0.3104856;
                b4 = 0.55000 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.0168980;
                v = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.11;
                b6 = w * 0.115926;
            } else if (kind.equals("brown")) {
                brown = Math.max(-1, Math.min(1, (brown + 0.02 * w) / 1.02));
                v = brown * 3.5;
            }
            s[i] = (float) v;
        }
        for (int i = 0; i < fade; i++) { // no click where the loop joins
            float t = i / (float) fade;
            s[i] = s[i] * t + s[n - fade + i] * (1 - t);
        }
        n -= fade;
        float peak = 1e-6f;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs(s[i]));
        short[] out = new short[n];
        for (int i = 0; i < n; i++) out[i] = (short) (s[i] * 0.22f / peak * 32767);
        return out;
    }
}

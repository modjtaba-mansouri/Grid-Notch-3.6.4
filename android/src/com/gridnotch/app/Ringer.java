package com.gridnotch.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.PowerManager;
import android.os.Vibrator;
import com.gridnotch.core.Tones;
import java.io.File;
import java.io.FileOutputStream;

/** Plays an alarm sound on the alarm volume, for at most a minute. */
final class Ringer {
    private static MediaPlayer player;
    private static Vibrator vibrator;
    private static final Runnable stop = new Runnable() {
        public void run() { stop(); }
    };

    static void start(Context c, String sound) { play(c, sound, true); }

    static void preview(Context c, String sound) { play(c, sound, false); }

    private static void play(Context c, String sound, boolean alarm) {
        stop();
        try {
            File file = new File(c.getCacheDir(), "tone.wav");
            FileOutputStream out = new FileOutputStream(file);
            try { out.write(Tones.wav(sound)); } finally { out.close(); }
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            player.setDataSource(file.getPath());
            player.setWakeMode(c.getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            player.setLooping(alarm);
            player.prepare();
            player.start();
            if (alarm) {
                vibrator = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
                vibrator.vibrate(new long[]{0, 500, 500}, 0);
                Data.main.postDelayed(stop, 60000);
            }
        } catch (Exception e) {
            stop();
        }
    }

    static void stop() {
        Data.main.removeCallbacks(stop);
        if (vibrator != null) vibrator.cancel();
        vibrator = null;
        if (player != null) player.release();
        player = null;
    }
}

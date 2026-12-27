package com.gridnotch.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.List;

/** What the phone is playing. Titles and controls need notification access. */
final class Media {
    String title = "", artist = "", app = "";
    Bitmap art;
    boolean playing;
    long position, duration;
    MediaController controller;

    /** Never null when something is playing or paused; null when there is nothing to show. */
    static Media now(Context c) {
        Media m = null;
        if (Listener.allowed(c)) {
            try {
                MediaSessionManager manager = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
                List<MediaController> all = manager.getActiveSessions(new ComponentName(c, Listener.class));
                for (MediaController controller : all) {
                    Media one = read(c, controller);
                    if (one == null) continue;
                    if (one.playing) return one;
                    if (m == null) m = one;
                }
            } catch (SecurityException ignored) { }
        }
        // Without that access Android still says whether sound is playing.
        if ((m == null || !m.playing) && ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).isMusicActive()) {
            if (m == null) {
                m = new Media();
                m.title = "Playing";
            }
            m.playing = true;
        }
        return m;
    }

    private static Media read(Context c, MediaController controller) {
        MediaMetadata data = controller.getMetadata();
        if (data == null) return null;
        Media m = new Media();
        m.controller = controller;
        CharSequence title = data.getText(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) title = data.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if (title == null || title.length() == 0) return null;
        m.title = title.toString();
        CharSequence artist = data.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null) artist = data.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        m.artist = artist == null ? "" : artist.toString();
        m.art = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (m.art == null) m.art = data.getBitmap(MediaMetadata.METADATA_KEY_ART);
        m.duration = data.getLong(MediaMetadata.METADATA_KEY_DURATION);
        PlaybackState state = controller.getPlaybackState();
        if (state != null) {
            m.playing = state.getState() == PlaybackState.STATE_PLAYING;
            m.position = state.getPosition();
            if (m.playing) m.position += (long) ((android.os.SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime()) * state.getPlaybackSpeed());
        }
        m.app = appName(c, controller.getPackageName());
        return m;
    }

    static String appName(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }
}

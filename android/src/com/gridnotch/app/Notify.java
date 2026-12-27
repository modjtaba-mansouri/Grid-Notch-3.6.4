package com.gridnotch.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import org.json.JSONObject;

/** Notifications. Channels are Android 8 APIs, newer than the build kit, hence the reflection. */
final class Notify {
    static final int SERVICE_ID = 1, ALARM_ID = 2;
    private static final int IMMUTABLE = 0x04000000;

    private static Notification.Builder builder(Context c, String id, String name, int importance) {
        Notification.Builder b = new Notification.Builder(c).setSmallIcon(R.drawable.status);
        try {
            Class<?> channel = Class.forName("android.app.NotificationChannel");
            Object ch = channel.getConstructor(String.class, CharSequence.class, int.class).newInstance(id, name, importance);
            // The app plays alarm sounds itself.
            if (importance > 3) channel.getMethod("setSound", android.net.Uri.class, android.media.AudioAttributes.class).invoke(ch, null, null);
            NotificationManager.class.getMethod("createNotificationChannel", channel)
                    .invoke(c.getSystemService(Context.NOTIFICATION_SERVICE), ch);
            Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, id);
        } catch (Exception e) { throw new IllegalStateException(e); }
        return b;
    }

    static Notification service(Context c) {
        PendingIntent open = PendingIntent.getActivity(c, 4, new Intent(c, NotchActivity.class), IMMUTABLE);
        PendingIntent send = PendingIntent.getActivity(c, 5, new Intent(c, NotchActivity.class).setAction("send-clipboard"), IMMUTABLE);
        return builder(c, "notch", "Notch is running", 1).setContentTitle("Grid Notch").setContentText("Tap to open")
                .setContentIntent(open).addAction(0, "Send clipboard", send).setOngoing(true).build();
    }

    static void alarm(Context c, JSONObject r) {
        PendingIntent show = PendingIntent.getActivity(c, 6, new Intent(c, AlarmActivity.class), IMMUTABLE);
        Notification n = builder(c, "alarm", "Reminders", 4).setContentTitle(r.optString("title"))
                .setContentText(r.optString("details")).setContentIntent(show).setFullScreenIntent(show, true)
                .setCategory(Notification.CATEGORY_ALARM).setColor(Ui.color(r.optString("color"), 0xFFFF5722))
                .addAction(0, "Snooze " + r.optInt("snooze", 10) + " min", Data.broadcast(c, Data.ACTION_SNOOZE, 7))
                .addAction(0, "Done", Data.broadcast(c, Data.ACTION_DONE, 8))
                .setDeleteIntent(Data.broadcast(c, Data.ACTION_SNOOZE, 7)).build();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(ALARM_ID, n);
    }
}

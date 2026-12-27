package com.gridnotch.app;

import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** With "Notification access" this shows notifications, messages and what is playing. */
public class Listener extends NotificationListenerService {
    static Listener running;

    static boolean allowed(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(new ComponentName(c, Listener.class).flattenToString());
    }

    @Override
    public void onListenerConnected() {
        running = this;
        Data.notifyListeners();
    }

    // Android 7+ calls this; the build kit is older, so it has no @Override.
    public void onListenerDisconnected() { running = null; }

    @Override
    public void onNotificationPosted(StatusBarNotification n) { Data.notifyListeners(); }

    @Override
    public void onNotificationRemoved(StatusBarNotification n) { Data.notifyListeners(); }
}

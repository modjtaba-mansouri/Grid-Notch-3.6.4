package com.gridnotch.app;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** Keeps the small notch at the top of the screen and syncs while the screen is on. */
public class NotchService extends Service {
    private FrameLayout handle;
    private static NotchService running;

    private final Runnable poll = new Runnable() {
        public void run() {
            Data.sync(NotchService.this, null);
            Focus.check(NotchService.this);
            Data.main.removeCallbacks(this);
            if (((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) Data.main.postDelayed(this, 30000);
        }
    };

    private final BroadcastReceiver screenOn = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) { Data.main.post(poll); }
    };

    static void start(Context c) {
        try {
            Context.class.getMethod("startForegroundService", Intent.class).invoke(c, new Intent(c, NotchService.class));
        } catch (Exception ignored) { /* not allowed right now; opening the app starts it */ }
    }

    /** Apply a changed size or position. */
    static void redraw() {
        if (running != null) running.showHandle();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        startForeground(Notify.SERVICE_ID, Notify.service(this));
        registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));
        Data.main.post(poll);
        Data.schedule(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(Notify.SERVICE_ID, Notify.service(this));
        showHandle();
        return START_STICKY;
    }

    private void showHandle() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (handle != null) { wm.removeView(handle); handle = null; }
        // The notch around the camera replaces this handle when it is allowed.
        if (NotchOverlay.active() || !Settings.canDrawOverlays(this) || !Data.prefs(this).getBoolean("showNotch", true)) return;

        float dp = getResources().getDisplayMetrics().density;
        int width = Data.prefs(this).getInt("width", 110), height = Data.prefs(this).getInt("height", 14);
        View pill = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xFF000000);
        float r = 14 * dp;
        shape.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        shape.setStroke((int) dp, 0x6638BDF8);
        pill.setBackground(shape);

        handle = new FrameLayout(this);
        handle.addView(pill, new FrameLayout.LayoutParams((int) (width * dp), (int) (height * dp), Gravity.CENTER_HORIZONTAL));
        handle.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                // A tap or a pull downwards opens the panel.
                if (e.getAction() == MotionEvent.ACTION_UP)
                    startActivity(new Intent(NotchService.this, NotchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            }
        });
        // The touch area is a little taller than what is drawn.
        WindowManager.LayoutParams p = new WindowManager.LayoutParams((int) (width * dp), (int) ((height + 8) * dp),
                2038 /* TYPE_APPLICATION_OVERLAY */, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = (int) (Data.prefs(this).getInt("offset", 0) * dp);
        wm.addView(handle, p);
    }

    @Override
    public void onDestroy() {
        running = null;
        Data.main.removeCallbacks(poll);
        unregisterReceiver(screenOn);
        if (handle != null) ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(handle);
        handle = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}

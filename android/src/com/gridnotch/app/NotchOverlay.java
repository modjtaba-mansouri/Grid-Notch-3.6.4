package com.gridnotch.app;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

/**
 * The small notch around the camera. Only an accessibility service may draw, and be tapped,
 * over the status bar. It asks for no screen content and receives no events.
 */
public class NotchOverlay extends AccessibilityService {
    private static NotchOverlay running;
    private static boolean panelOpen;

    private FrameLayout root;
    private LinearLayout pill, left, right;
    private View gap;
    private ImageView art;
    private TextView leftText, rightText;
    private Bars bars;
    private WindowManager.LayoutParams params;
    private int cameraOffset, cameraY;
    private LinearLayout column, below;
    private ImageView belowArt;
    private TextView belowText;
    private Bars belowBars;
    private boolean screenOn = true;

    static boolean allowed(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), "enabled_accessibility_services");
        return on != null && on.contains(new ComponentName(c, NotchOverlay.class).flattenToString());
    }

    static boolean active() { return running != null; }

    static void redraw() {
        if (running != null) running.update();
    }

    static void panel(boolean open) {
        panelOpen = open;
        redraw();
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            Data.main.removeCallbacks(this);
            if (!screenOn) return;
            update();
            Data.main.postDelayed(this, 1000);
        }
    };

    private final Runnable changed = new Runnable() {
        public void run() { update(); }
    };

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            screenOn = !Intent.ACTION_SCREEN_OFF.equals(i.getAction());
            Data.main.post(tick);
        }
    };

    @Override
    protected void onServiceConnected() {
        running = this;
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, f);
        screenOn = ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
        Data.listeners.add(changed);
        build();
        NotchService.redraw();
        NotchService.start(this);
        Data.main.post(tick);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        close();
        return false;
    }

    @Override
    public void onDestroy() {
        close();
        super.onDestroy();
    }

    private void close() {
        if (running != this) return;
        running = null;
        Data.main.removeCallbacks(tick);
        Data.listeners.remove(changed);
        unregisterReceiver(screen);
        if (root != null) ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(root);
        root = null;
        NotchService.redraw();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        update();
    }

    private TextView text(int gravity) {
        TextView t = Ui.text(this, "", 12, 0xFFF5F5F7);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(gravity | Gravity.CENTER_VERTICAL);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void build() {
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        leftText = text(Gravity.LEFT);
        rightText = text(Gravity.RIGHT);
        bars = new Bars(this);

        left = Ui.row(this);
        left.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        left.addView(leftText, new LinearLayout.LayoutParams(0, -2, 1));
        right = Ui.row(this);
        right.addView(rightText, new LinearLayout.LayoutParams(0, -2, 1));
        right.addView(bars, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 14)));

        gap = new View(this);
        pill = Ui.row(this);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pill.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        pill.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
        pill.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 40), -1));
        pill.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        pill.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(NotchOverlay.this, NotchActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });

        // A second line under the camera, for music that would not fit beside the phone's own island.
        belowArt = new ImageView(this);
        belowArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        belowText = text(Gravity.CENTER_HORIZONTAL);
        belowText.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        belowText.setMarqueeRepeatLimit(-1);
        belowText.setHorizontallyScrolling(true);
        belowText.setSelected(true);
        belowText.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        belowBars = new Bars(this);
        below = Ui.row(this);
        below.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        below.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 5));
        below.addView(belowArt, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        below.addView(belowText, new LinearLayout.LayoutParams(0, -2, 1));
        below.addView(belowBars, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 14)));
        below.setVisibility(View.GONE);

        column = Ui.column(this);
        column.addView(pill, new LinearLayout.LayoutParams(-1, 0, 1));
        column.addView(below, new LinearLayout.LayoutParams(-1, Ui.dp(this, 30)));
        column.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pill.performClick(); }
        });

        root = new FrameLayout(this);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        params = new WindowManager.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 34), 2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        intoCutout(params);
        ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(root, params);
    }

    /** Lets a window use the area beside the camera (an Android 9+ setting). */
    static void intoCutout(WindowManager.LayoutParams p) {
        try {
            // 3 = always (Android 11+), 1 = short edges (Android 9 and 10)
            p.getClass().getField("layoutInDisplayCutoutMode").setInt(p, android.os.Build.VERSION.SDK_INT >= 30 ? 3 : 1);
        } catch (Exception ignored) { }
    }

    /** How far the camera is from the middle of the screen, in pixels (0 when unknown or before Android 10). */
    private void findCamera() {
        cameraOffset = 0;
        cameraY = 0;
        try {
            android.view.Display display = ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
            Object cutout = android.view.Display.class.getMethod("getCutout").invoke(display);
            if (cutout == null) return;
            android.graphics.Point screen = new android.graphics.Point();
            display.getRealSize(screen);
            for (Object o : (List<?>) cutout.getClass().getMethod("getBoundingRects").invoke(cutout)) {
                Rect r = (Rect) o;
                if (r.top < screen.y / 8 && r.width() < screen.x / 2) {
                    cameraOffset = r.centerX() - screen.x / 2;
                    cameraY = r.centerY();
                }
            }
        } catch (Exception ignored) { }
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Ui.dp(this, 32);
    }

    private void update() {
        if (root == null) return;
        Focus.check(this);
        android.content.SharedPreferences p = Data.prefs(this);
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (!p.getBoolean("showNotch", true) || panelOpen || (landscape && p.getBoolean("hideLandscape", true))) {
            root.setVisibility(View.GONE);
            return;
        }
        root.setVisibility(View.VISIBLE);
        Theme.apply(this);

        int width = p.getInt("width2", 160), hole = p.getInt("gap", 40);
        long now = System.currentTimeMillis();
        List<JSONObject> due = Data.due(this);
        Media m = p.getBoolean("miniMedia", true) && Pages.isOn(this, "media") ? Media.now(this) : null;
        boolean music = m != null && (m.playing || p.getBoolean("miniKeep", false));

        art.setVisibility(View.GONE);
        bars.setVisibility(View.GONE);
        rightText.setVisibility(View.VISIBLE);
        left.setVisibility(View.VISIBLE);
        right.setVisibility(View.VISIBLE);
        leftText.setPadding(0, 0, 0, 0);
        leftText.setTextColor(Ui.FG);
        rightText.setTextColor(Ui.SUB);
        int edge = 0;
        boolean island = p.getInt("style", 0) == 1, under = false;

        if (!due.isEmpty()) {
            // A ringing reminder blinks the notch with its colour.
            int colour = Ui.color(due.get(0).optString("color"), Ui.ACCENT);
            leftText.setText("⏰ " + due.get(0).optString("title"));
            rightText.setText(Ui.clock(this, now));
            if (now / 1000 % 2 == 0) edge = colour;
            width = Math.max(width, 270);
        } else if (Focus.phase(this).length() > 0) {
            leftText.setText(Focus.phase(this) + (Focus.paused(this) ? " · paused" : ""));
            leftText.setTextColor(Focus.phase(this).equals("Break") ? Ui.REST : Ui.FOCUS);
            rightText.setText(Focus.time(Focus.remaining(this)));
            width = Math.max(width, 220);
        } else if (music && p.getInt("musicLayout", 0) == 0) {
            under = true;
            width = p.getInt("belowWidth", 150);
            left.setVisibility(View.INVISIBLE);
            right.setVisibility(View.INVISIBLE);
            belowArt.setVisibility(m.art != null ? View.VISIBLE : View.GONE);
            if (m.art != null) belowArt.setImageBitmap(m.art);
            String title = m.art == null ? "♫ " + m.title : m.title;
            if (!title.contentEquals(belowText.getText())) belowText.setText(title); // setting it again restarts the scroll
            belowText.setTextColor(Ui.FG);
            belowBars.set(Ui.ACCENT, m.playing && screenOn);
        } else if (music) {
            // Wider while something plays, with a wider middle to clear the phone's own island.
            width = p.getInt("musicWidth", 270);
            hole = p.getInt("musicGap", 96);
            if (m.art != null) {
                art.setVisibility(View.VISIBLE);
                art.setImageBitmap(m.art);
                leftText.setPadding(Ui.dp(this, 6), 0, 0, 0);
            }
            leftText.setText((m.art == null ? "♫ " : "") + m.title);
            rightText.setVisibility(View.GONE);
            bars.setVisibility(View.VISIBLE);
            bars.set(Ui.ACCENT, m.playing && screenOn);
        } else {
            leftText.setText(new SimpleDateFormat(p.getBoolean("h24", android.text.format.DateFormat.is24HourFormat(this)) ? "HH:mm" : "h:mm", Locale.US).format(new Date(now)));
            JSONObject w = Pages.isOn(this, "weather") ? Weather.cached(this) : null;
            Weather.refreshIfStale(this);
            rightText.setText(w != null && w.optJSONObject("current") != null
                    ? Math.round(w.optJSONObject("current").optDouble("temperature_2m")) + "°"
                    : new SimpleDateFormat("EEE d", Locale.US).format(new Date(now)));
        }

        findCamera();
        int top = p.getInt("height2", 0) > 0 ? Ui.dp(this, p.getInt("height2", 0))
                : island ? Math.max(statusBar() - Ui.dp(this, 4), Ui.dp(this, 30)) : Math.max(statusBar(), Ui.dp(this, 32));
        int h = under ? top + Ui.dp(this, 30) : top;
        below.setVisibility(under ? View.VISIBLE : View.GONE);
        float r = Ui.dp(this, 18);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Theme.background(this));
        if (island) {
            // Floating, rounded all round, like the phone's own island.
            shape.setCornerRadius(under ? Ui.dp(this, 24) : h / 2f);
            shape.setStroke(Ui.dp(this, 1), Ui.EDGE);
        } else shape.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        if (edge != 0) shape.setStroke(Ui.dp(this, 3), edge);
        column.setBackground(shape);

        LinearLayout.LayoutParams g = (LinearLayout.LayoutParams) gap.getLayoutParams();
        if (g.width != Ui.dp(this, hole)) {
            g.width = Ui.dp(this, hole);
            gap.setLayoutParams(g);
        }
        int w = Ui.dp(this, width);
        int x = cameraOffset + Ui.dp(this, p.getInt("shift", 0)), y = Ui.dp(this, p.getInt("offset2", 0));
        if (island) y += cameraY > 0 ? Math.max(0, cameraY - top / 2) : Ui.dp(this, 3);
        if (params.width != w || params.height != h || params.x != x || params.y != y) {
            params.width = w;
            params.height = h;
            params.x = x;
            params.y = y;
            ((WindowManager) getSystemService(WINDOW_SERVICE)).updateViewLayout(root, params);
        }
    }

    /** The little equalizer shown while something plays. */
    private static final class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean moving;

        Bars(Context c) { super(c); }

        void set(int colour, boolean move) {
            paint.setColor(colour);
            moving = move;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth() / 7f, h = getHeight();
            double t = System.currentTimeMillis() / 140.0;
            for (int i = 0; i < 4; i++) {
                float level = moving ? (float) (0.25 + 0.75 * Math.abs(Math.sin(t * (1 + i * 0.23) + i * 1.7))) : 0.25f;
                canvas.drawRoundRect(new android.graphics.RectF(i * w * 2, h * (1 - level), i * w * 2 + w, h), w / 2, w / 2, paint);
            }
            if (moving) postInvalidateDelayed(90);
        }
    }
}

package com.gridnotch.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.gridnotch.core.Jalali;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

/** Small helpers for building the dark panel in code. */
final class Ui {
    // The current theme (see Theme.apply); the same colours as the Windows app.
    static int BG = 0xFF0A0A0B, EDGE = 0xFF26262B, FG = 0xFFF5F5F7, SUB = 0xFF9A9AA3, FAINT = 0xFF55555C, FIELD = 0xFF1C1C1F,
            CARD = 0xFF1A1A1D, LINE = 0xFF2C2C31, ACCENT = 0xFF7DD3FC, ONACCENT = 0xFF0B0B0C, FOCUS = 0xFFFDBA74, REST = 0xFF86EFAC;
    static final String[] COLOURS = {"#F87171", "#FB923C", "#FACC15", "#4ADE80", "#38BDF8", "#A78BFA", "#F472B6"};
    static final String[] MONTHS = {"Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar", "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"};

    static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    static int color(String hex, int fallback) {
        try { return Color.parseColor(hex); } catch (Exception e) { return fallback; }
    }

    static String clock(Context c, long t) {
        boolean h24 = Data.prefs(c).getBoolean("h24", DateFormat.is24HourFormat(c));
        return new SimpleDateFormat(h24 ? "HH:mm" : "h:mm a", Locale.US).format(new Date(t));
    }

    static String day(long t) { return new SimpleDateFormat("EEE d MMM yyyy", Locale.US).format(new Date(t)); }

    static String shamsi(long t) {
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(t);
        int[] j = Jalali.of(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        return j[2] + " " + MONTHS[j[1] - 1] + " " + j[0];
    }

    static GradientDrawable round(Context c, int fill, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    static TextView text(Context c, String s, float size, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(colour);
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = text(c, s, 12, SUB);
        t.setPadding(0, dp(c, 10), 0, dp(c, 4));
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static Button button(Context c, String text, boolean on, View.OnClickListener click) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(on ? ONACCENT : FG);
        b.setBackground(round(c, on ? ACCENT : FIELD, 18));
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(c, 36));
        b.setMinimumHeight(dp(c, 36));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(c, 36));
        p.setMargins(0, dp(c, 3), dp(c, 6), dp(c, 3));
        b.setLayoutParams(p);
        b.setOnClickListener(click);
        return b;
    }

    static EditText field(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(SUB);
        e.setTextColor(FG);
        e.setText(value);
        e.setTextSize(15);
        e.setBackground(round(c, FIELD, 10));
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(c, 3), 0, dp(c, 3));
        e.setLayoutParams(p);
        return e;
    }

    /** A sideways strip of choices. */
    static HorizontalScrollView strip(Context c, LinearLayout content) {
        HorizontalScrollView s = new HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(content);
        return s;
    }
}

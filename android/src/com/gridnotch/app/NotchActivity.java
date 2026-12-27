package com.gridnotch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import com.gridnotch.core.Reminders;
import com.gridnotch.core.Store;
import com.gridnotch.core.Tones;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The expanded notch: the same pages as on Windows, with editors in place. */
public class NotchActivity extends Activity {
    private static final String[] PRIORITIES = {"Low", "Normal", "High", "Urgent"};
    private static final String[] REPEATS = {"Once", "Hourly", "Daily", "Weekly", "Monthly", "Yearly"};
    private static final String[] MODES = {"Both", "Sound", "Blink"};
    private static final String[] MODE_NAMES = {"Sound + blink", "Sound only", "Blink only"};
    private static final String[] WEEK = {"Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri"};
    private static final int[] WEEK_DAY = {6, 0, 1, 2, 3, 4, 5};

    private String page;
    private LinearLayout tabs, panel, root;
    private android.widget.HorizontalScrollView tabStrip;
    private int insetTop, insetBottom;
    private float downX, downY;
    private boolean swiped, noSideways, mayClose;
    LinearLayout body;
    /** Updates the open page every second. */
    Runnable ticker;
    String mediaShown = "";
    boolean seeking;
    Calendar month = new GregorianCalendar(), selected = new GregorianCalendar();
    private ScrollView scroll;
    /** The reminder or note being edited, with its id; null on lists. */
    private JSONObject draft;
    private String draftId, draftKind;
    private boolean sendOnFocus;

    private final Runnable refresh = new Runnable() {
        public void run() {
            if (draft != null) return;
            // Don't wipe what is being typed, or a slider being dragged.
            if (page.equals("settings") || getCurrentFocus() instanceof EditText) {
                if (statusText != null) statusText.setText(Data.status);
                return;
            }
            if (page.equals("mixer") || page.equals("focus")) return;
            if (page.equals("media") && (seeking || Pages.mediaKey(Media.now(NotchActivity.this)).equals(mediaShown))) return;
            show();
        }
    };

    private final Runnable every = new Runnable() {
        public void run() {
            if (draft == null) {
                if (ticker != null) ticker.run();
                if (page.equals("media") && !seeking && !Pages.mediaKey(Media.now(NotchActivity.this)).equals(mediaShown)) show();
            }
            Data.main.postDelayed(this, 1000);
        }
    };
    private TextView statusText;
    private boolean overlay;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Theme.apply(this);
        page = Data.prefs(this).getString("page", Settings.canDrawOverlays(this) ? "clock" : "settings");
        sendOnFocus = "send-clipboard".equals(getIntent().getAction());
        if (sendOnFocus) page = "clipboard";
        // The panel opens from the very top, around the camera, like the notch growing.
        android.view.Window w = getWindow();
        android.view.WindowManager.LayoutParams lp = w.getAttributes();
        NotchOverlay.intoCutout(lp);
        w.setAttributes(lp);
        w.setStatusBarColor(0);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

        panel = Ui.column(this);
        panel.setClickable(true);
        panel.setFocusableInTouchMode(true); // so no text box grabs the keyboard by itself
        tabs = Ui.row(this);
        tabStrip = Ui.strip(this, tabs);
        panel.addView(tabStrip);
        body = Ui.column(this);
        scroll = new ScrollView(this);
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        // The grab bar: swipe it up, or tap it, to close.
        FrameLayout grip = new FrameLayout(this);
        View bar = new View(this);
        bar.setBackground(Ui.round(this, 0x88888888, 3));
        grip.addView(bar, new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 5), Gravity.CENTER));
        grip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { close(); }
        });
        panel.addView(grip, new LinearLayout.LayoutParams(-1, Ui.dp(this, 26)));

        root = Ui.column(this);
        root.setBackgroundColor(0x66000000);
        root.addView(panel, new LinearLayout.LayoutParams(-1, 0));
        View outside = new View(this);
        outside.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { close(); }
        });
        root.addView(outside, new LinearLayout.LayoutParams(-1, 0, 1));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom(); // keyboard
                place();
                return insets;
            }
        });
        setContentView(root);
        paint();
        overridePendingTransition(0, 0);
        panel.post(new Runnable() {
            public void run() {
                panel.setPivotX(panel.getWidth() / 2f);
                panel.setPivotY(0);
                panel.setScaleX(0.4f);
                panel.setScaleY(0.1f);
                panel.animate().scaleX(1).scaleY(1).setDuration(200).start();
            }
        });

        Data.listeners.add(refresh);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        NotchService.start(this);
        show();
        Data.sync(this, null);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if ("send-clipboard".equals(intent.getAction())) {
            saveNote();
            draft = null;
            sendOnFocus = true;
            page = "clipboard";
            show();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        // Android only lets an app read the clipboard while it has the screen.
        if (sendOnFocus) {
            sendOnFocus = false;
            toast(Data.sendClipboard(this, false) ? "Clipboard sent" : "Nothing new on the clipboard");
        } else if (Data.prefs(this).getBoolean("clipAll", false)) Data.sendClipboard(this, true);
    }

    @Override
    protected void onPause() {
        saveNote();
        Data.prefs(this).edit().putString("page", page).apply();
        Data.main.removeCallbacks(every);
        NotchOverlay.panel(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        Data.listeners.remove(refresh);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (draft != null) { saveNote(); draft = null; show(); }
        else finish();
    }

    private void paint() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.background(this));
        float r = Ui.dp(this, 28);
        if (island()) bg.setCornerRadius(Ui.dp(this, 34));
        else bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        bg.setStroke(Ui.dp(this, 1), Ui.EDGE);
        panel.setBackground(bg);
        panel.setLayoutDirection(Data.prefs(this).getBoolean("rtl", false) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    }

    private boolean island() { return Data.prefs(this).getInt("style", 0) == 1; }

    /** Notch: joined to the top edge. Island: floating, with space all round. */
    private void place() {
        boolean island = island();
        int side = island ? Ui.dp(this, 10) : 0, gap = island ? Ui.dp(this, 6) : 0;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panel.getLayoutParams();
        // The size chosen in Settings, but never under the keyboard.
        android.graphics.Point screen = new android.graphics.Point();
        getWindowManager().getDefaultDisplay().getRealSize(screen);
        side = Math.max(side, screen.x * (100 - Data.prefs(this).getInt("panelWidth", 100)) / 200);
        lp.height = Math.min(screen.y * Data.prefs(this).getInt("panelHeight", 70) / 100, screen.y - insetBottom - gap);
        lp.setMargins(side, gap, side, 0);
        panel.setLayoutParams(lp);
        panel.setPadding(Ui.dp(this, 14), Math.max(Ui.dp(this, 10), insetTop + Ui.dp(this, 4) - gap), Ui.dp(this, 14), 0);
        root.setPadding(0, 0, 0, insetBottom);
    }

    /** Shrinks back into the top of the screen. */
    private void close() {
        panel.animate().scaleX(0.4f).scaleY(0.05f).alpha(0).setDuration(160).withEndAction(new Runnable() {
            public void run() {
                finish();
                overridePendingTransition(0, 0);
            }
        }).start();
    }

    private static boolean under(View v, float x, float y) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return x >= at[0] && x < at[0] + v.getWidth() && y >= at[1] && y < at[1] + v.getHeight();
    }

    /** Is there something here that needs sideways dragging for itself? */
    private static boolean dragsSideways(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE || !under(v, x, y)) return false;
        if (v instanceof SeekBar || v instanceof EditText) return true;
        if (v instanceof android.widget.HorizontalScrollView && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (dragsSideways(g.getChildAt(i), x, y)) return true;
        }
        return false;
    }

    /** Swipe left or right for the next page; swipe up (at the end of a page) to close. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int action = e.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            downX = e.getRawX();
            downY = e.getRawY();
            swiped = false;
            noSideways = dragsSideways(panel, downX, downY);
            // Decided at the start, so scrolling down a long page never closes it by accident.
            mayClose = !under(scroll, downX, downY) || !scroll.canScrollVertically(1);
        }
        if (swiped) return true;
        if (action == android.view.MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            boolean sideways = draft == null && !noSideways && Math.abs(dx) > Ui.dp(this, 56) && Math.abs(dx) > 2 * Math.abs(dy);
            // An unsaved reminder must not be swiped away.
            boolean up = mayClose && (draft == null || "note".equals(draftKind)) && -dy > Ui.dp(this, 64) && -dy > 2 * Math.abs(dx);
            if (sideways || up) {
                swiped = true;
                android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel); // so the button under the finger is not pressed
                cancel.recycle();
                if (up) close();
                else turn((dx < 0) == !Data.prefs(this).getBoolean("rtl", false) ? 1 : -1);
                return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private List<String> shownPages() {
        List<String> pages = Pages.order(this);
        for (int i = pages.size() - 1; i >= 0; i--) if (!Pages.isOn(this, pages.get(i))) pages.remove(i);
        pages.add("settings");
        return pages;
    }

    private void turn(int step) {
        List<String> pages = shownPages();
        int to = pages.indexOf(page) + step;
        if (to < 0 || to >= pages.size()) return;
        go(pages.get(to));
        body.setTranslationX(step * (Data.prefs(this).getBoolean("rtl", false) ? -1 : 1) * Ui.dp(this, 80));
        body.animate().translationX(0).setDuration(160).start();
    }

    /** After the theme, shape or transparency changed. */
    void restyle() {
        Theme.apply(this);
        paint();
        place();
        NotchOverlay.redraw();
    }

    void go(String to) {
        saveNote();
        draft = null;
        page = to;
        scroll.scrollTo(0, 0);
        show();
    }

    void newReminder(Calendar day) {
        Calendar c = new GregorianCalendar();
        c.add(Calendar.HOUR_OF_DAY, 1);
        if (day != null) day.set(Calendar.HOUR_OF_DAY, c.get(Calendar.HOUR_OF_DAY)); else day = c;
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        try { edit("reminder", Store.newId(), Reminders.create(day.getTimeInMillis(), Data.device(this))); }
        catch (JSONException ignored) { }
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void show() {
        int y = scroll.getScrollY();
        List<String> pages = shownPages();
        if (!pages.contains(page)) page = pages.get(0);
        tabs.removeAllViews();
        for (final String id : pages) {
            boolean on = page.equals(id);
            tabs.addView(Ui.button(this, Pages.icon(id) + (on ? " " + Pages.name(id) : ""), on, new View.OnClickListener() {
                public void onClick(View v) { go(id); }
            }));
        }
        // Keep the open page's button in view.
        final int at = pages.indexOf(page);
        tabStrip.post(new Runnable() {
            public void run() {
                View b = tabs.getChildAt(at);
                if (b != null) tabStrip.smoothScrollTo(b.getLeft() - (tabStrip.getWidth() - b.getWidth()) / 2, 0);
            }
        });
        body.removeAllViews();
        statusText = null;
        ticker = null;
        if (draft != null) {
            if (draftKind.equals("reminder")) reminderEditor(); else noteEditor();
        } else if (page.equals("clock")) Pages.clock(this);
        else if (page.equals("calendar")) Pages.calendar(this);
        else if (page.equals("reminders")) reminderList();
        else if (page.equals("weather")) Pages.weather(this);
        else if (page.equals("media")) Pages.media(this);
        else if (page.equals("focus")) Pages.focus(this);
        else if (page.equals("notes")) noteList();
        else if (page.equals("clipboard")) clipList();
        else if (page.equals("notifications")) Pages.inbox(this, false);
        else if (page.equals("messages")) Pages.inbox(this, true);
        else if (page.equals("mixer")) Pages.mixer(this);
        else if (page.equals("about")) Pages.about(this);
        else settings();
        final int keep = y;
        scroll.post(new Runnable() {
            public void run() { scroll.scrollTo(0, keep); }
        });
    }

    private void edit(String kind, String id, JSONObject value) {
        draftKind = kind;
        draftId = id;
        draft = value;
        scroll.scrollTo(0, 0);
        show();
    }

    private List<String> sorted(final String kind, final Comparator<JSONObject> order) {
        final Store store = Data.store(this);
        List<String> ids = store.ids(kind);
        Collections.sort(ids, new Comparator<String>() {
            public int compare(String a, String b) { return order.compare(store.get(kind, a), store.get(kind, b)); }
        });
        return ids;
    }

    /** A list entry with a colour stripe. */
    LinearLayout card(String colour, String title, String sub, View.OnClickListener click) {
        LinearLayout card = Ui.row(this);
        card.setBackground(Ui.round(this, Ui.CARD, 14));
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        View stripe = new View(this);
        stripe.setBackground(Ui.round(this, Ui.color(colour, 0x00000000), 3));
        card.addView(stripe, new LinearLayout.LayoutParams(Ui.dp(this, 5), Ui.dp(this, 36)));
        LinearLayout text = Ui.column(this);
        text.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView t = Ui.text(this, title, 15, Ui.FG);
        t.setMaxLines(3);
        text.addView(t);
        if (sub.length() > 0) text.addView(Ui.text(this, sub, 12, Ui.SUB));
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        card.setOnClickListener(click);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        card.setLayoutParams(p);
        body.addView(card);
        return card;
    }

    void hint(String s) {
        TextView t = Ui.text(this, s, 13, Ui.SUB);
        t.setPadding(0, Ui.dp(this, 12), 0, 0);
        body.addView(t);
    }

    private String from(JSONObject o) {
        String d = o.optString("device");
        return d.length() == 0 || d.equals(Data.device(this)) ? "" : " · from " + d;
    }

    // ------------------------------------------------------------ reminders

    private void reminderList() {
        body.addView(Ui.button(this, "+ New reminder", true, new View.OnClickListener() {
            public void onClick(View v) { newReminder(null); }
        }));
        final Store store = Data.store(this);
        List<String> ids = sorted("reminder", new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                long x = Reminders.ringAt(a), y = Reminders.ringAt(b);
                if (x == 0) x = Long.MAX_VALUE;
                if (y == 0) y = Long.MAX_VALUE;
                return x < y ? -1 : x > y ? 1 : 0;
            }
        });
        if (ids.isEmpty()) hint("No reminders yet.");
        for (final String id : ids) {
            final JSONObject r = store.get("reminder", id);
            long at = Reminders.ringAt(r), next = Reminders.time(r.optString("next"));
            String when = at == 0 ? "Finished" : Ui.day(next) + " · " + Ui.clock(this, next) + "  ·  " + Ui.shamsi(next);
            if (r.optString("snoozedUntil").length() > 0) when = "Snoozed to " + Ui.clock(this, at);
            if (!r.optString("repeat").equals("Once")) when += " · " + r.optString("repeat");
            card(r.optString("color"), r.optString("title"), when + from(r), new View.OnClickListener() {
                public void onClick(View v) { edit("reminder", id, Data.store(NotchActivity.this).get("reminder", id)); }
            });
        }
    }

    interface Pick { void pick(int i); }

    void choices(String label, String[] names, int selected, final Pick pick) {
        if (label.length() > 0) body.addView(Ui.label(this, label));
        LinearLayout row = Ui.row(this);
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            row.addView(Ui.button(this, names[i], i == selected, new View.OnClickListener() {
                public void onClick(View v) {
                    pick.pick(n);
                    show();
                }
            }));
        }
        body.addView(Ui.strip(this, row));
    }

    private void colours(boolean allowNone) {
        body.addView(Ui.label(this, "Colour"));
        LinearLayout row = Ui.row(this);
        List<String> all = new ArrayList<String>();
        if (allowNone) all.add("");
        Collections.addAll(all, Ui.COLOURS);
        for (final String hex : all) {
            View dot = new View(this);
            GradientDrawable d = Ui.round(this, Ui.color(hex, 0x00000000), 20);
            boolean on = draft.optString("color").equals(hex);
            d.setStroke(Ui.dp(this, on ? 3 : 1), on ? 0xFFFFFFFF : 0xFF64748B);
            dot.setBackground(d);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32));
            p.setMargins(0, 0, Ui.dp(this, 8), 0);
            dot.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { set("color", hex); show(); }
            });
            row.addView(dot, p);
        }
        body.addView(Ui.strip(this, row));
    }

    private void set(String key, Object value) {
        try { draft.put(key, value); } catch (JSONException ignored) { }
    }

    private void bind(final EditText box, final String key) {
        box.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable s) { set(key, s.toString()); }
        });
    }

    private EditText number(String label, final String key, final int min) {
        body.addView(Ui.label(this, label));
        final EditText box = Ui.field(this, "0", String.valueOf(draft.optInt(key)));
        box.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable s) {
                try { set(key, Math.max(min, Integer.parseInt(s.toString()))); } catch (NumberFormatException ignored) { set(key, min); }
            }
        });
        body.addView(box);
        return box;
    }

    private Calendar startTime() {
        Calendar c = new GregorianCalendar();
        c.setTimeInMillis(Reminders.time(draft.optString("start")));
        return c;
    }

    private void reminderEditor() {
        EditText title = Ui.field(this, "Remind me to…", draft.optString("title"));
        bind(title, "title");
        body.addView(title);
        EditText details = Ui.field(this, "Details", draft.optString("details"));
        bind(details, "details");
        body.addView(details);
        colours(false);
        choices("Priority", PRIORITIES, draft.optInt("priority"), new Pick() {
            public void pick(int i) { set("priority", i); }
        });

        body.addView(Ui.label(this, "When"));
        final Calendar start = startTime();
        LinearLayout when = Ui.row(this);
        when.addView(Ui.button(this, Ui.day(start.getTimeInMillis()), false, new View.OnClickListener() {
            public void onClick(View v) {
                new DatePickerDialog(NotchActivity.this, new DatePickerDialog.OnDateSetListener() {
                    public void onDateSet(DatePicker p, int y, int m, int d) {
                        Calendar c = startTime();
                        c.set(y, m, d);
                        set("start", Reminders.text(c.getTimeInMillis()));
                        show();
                    }
                }, start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH)).show();
            }
        }));
        when.addView(Ui.button(this, Ui.clock(this, start.getTimeInMillis()), false, new View.OnClickListener() {
            public void onClick(View v) {
                new TimePickerDialog(NotchActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    public void onTimeSet(TimePicker p, int h, int m) {
                        Calendar c = startTime();
                        c.set(Calendar.HOUR_OF_DAY, h);
                        c.set(Calendar.MINUTE, m);
                        set("start", Reminders.text(c.getTimeInMillis()));
                        show();
                    }
                }, start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE), Data.prefs(NotchActivity.this).getBoolean("h24", true)).show();
            }
        }));
        body.addView(when);
        body.addView(Ui.text(this, Ui.shamsi(start.getTimeInMillis()), 13, Ui.SUB));

        final String repeat = draft.optString("repeat");
        int selected = 0;
        for (int i = 0; i < REPEATS.length; i++) if (REPEATS[i].equals(repeat)) selected = i;
        choices("Repeat", REPEATS, selected, new Pick() {
            public void pick(int i) { set("repeat", REPEATS[i]); }
        });
        if (!repeat.equals("Once")) {
            number("Every (number of " + repeat.toLowerCase().replace("daily", "days").replace("ly", "s") + ")", "every", 1);
            if (repeat.equals("Weekly")) {
                body.addView(Ui.label(this, "On these days"));
                LinearLayout days = Ui.row(this);
                for (int i = 0; i < WEEK.length; i++) {
                    final int day = WEEK_DAY[i];
                    days.addView(Ui.button(this, WEEK[i], hasDay(day), new View.OnClickListener() {
                        public void onClick(View v) { toggleDay(day); show(); }
                    }));
                }
                body.addView(Ui.strip(this, days));
            }
            if (repeat.equals("Monthly") || repeat.equals("Yearly"))
                choices("Count in", new String[]{"Gregorian", "Shamsi"}, draft.optBoolean("shamsi") ? 1 : 0, new Pick() {
                    public void pick(int i) { set("shamsi", i == 1); }
                });
            number("Stop after this many times (0 = never)", "endCount", 0);
        }

        int mode = 0;
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(draft.optString("mode"))) mode = i;
        choices("Alarm", MODE_NAMES, mode, new Pick() {
            public void pick(int i) { set("mode", MODES[i]); }
        });
        if (mode != 2) {
            final String[] sounds = Tones.names();
            int s = 0;
            for (int i = 0; i < sounds.length; i++) if (sounds[i].equals(draft.optString("sound"))) s = i;
            body.addView(Ui.label(this, "Sound"));
            final int current = s;
            body.addView(Ui.button(this, "♪ " + sounds[s], false, new View.OnClickListener() {
                public void onClick(View v) {
                    new AlertDialog.Builder(NotchActivity.this).setTitle("Alarm sound")
                            .setSingleChoiceItems(sounds, current, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int i) {
                                    set("sound", sounds[i]);
                                    Ringer.preview(NotchActivity.this, sounds[i]);
                                }
                            })
                            .setPositiveButton("OK", null)
                            .setOnDismissListener(new DialogInterface.OnDismissListener() {
                                public void onDismiss(DialogInterface d) { Ringer.stop(); show(); }
                            }).show();
                }
            }));
        }
        number("Snooze for (minutes)", "snooze", 1);
        number("Warn this many minutes early", "early", 0);
        number("Ring again if unanswered after (minutes, 0 = no)", "nag", 0);

        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 14), 0, 0);
        actions.addView(Ui.button(this, "Save", true, new View.OnClickListener() {
            public void onClick(View v) {
                if (draft.optString("title").trim().length() == 0) { toast("Give it a title first"); return; }
                try { Reminders.schedule(draft, System.currentTimeMillis()); } catch (JSONException ignored) { }
                Data.store(NotchActivity.this).put("reminder", draftId, draft);
                draft = null;
                Data.changed(NotchActivity.this);
                show();
            }
        }));
        actions.addView(cancelButton("Cancel"));
        if (Data.store(this).get("reminder", draftId) != null) actions.addView(deleteButton());
        body.addView(actions);
    }

    private boolean hasDay(int day) {
        JSONArray a = draft.optJSONArray("weekDays");
        for (int i = 0; a != null && i < a.length(); i++) if (a.optInt(i) == day) return true;
        return false;
    }

    private void toggleDay(int day) {
        JSONArray out = new JSONArray();
        boolean had = hasDay(day);
        for (int d = 0; d < 7; d++) if (d == day ? !had : hasDay(d)) out.put(d);
        set("weekDays", out);
    }

    private Button cancelButton(String text) {
        return Ui.button(this, text, false, new View.OnClickListener() {
            public void onClick(View v) { draft = null; show(); }
        });
    }

    private Button deleteButton() {
        return Ui.button(this, "Delete", false, new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(NotchActivity.this).setMessage("Delete this from all your devices?")
                        .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                Data.store(NotchActivity.this).remove(draftKind, draftId);
                                draft = null;
                                Data.changed(NotchActivity.this);
                                show();
                            }
                        }).setNegativeButton("Keep", null).show();
            }
        });
    }

    // ------------------------------------------------------------ notes

    private String groupFilter = "";

    private void noteList() {
        body.addView(Ui.button(this, "+ New note", true, new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    edit("note", Store.newId(), new JSONObject().put("title", "").put("body", "").put("pinned", false)
                            .put("color", "").put("group", groupFilter).put("device", Data.device(NotchActivity.this)).put("updated", 0L));
                } catch (JSONException ignored) { }
            }
        }));
        Store store = Data.store(this);
        final List<String> groups = new ArrayList<String>();
        for (String id : store.ids("note")) {
            String g = store.get("note", id).optString("group");
            if (g.length() > 0 && !groups.contains(g)) groups.add(g);
        }
        Collections.sort(groups);
        if (!groups.isEmpty()) {
            groups.add(0, "All");
            choices("", groups.toArray(new String[0]), Math.max(0, groups.indexOf(groupFilter)), new Pick() {
                public void pick(int i) { groupFilter = i == 0 ? "" : groups.get(i); }
            });
        }
        if (!groups.contains(groupFilter)) groupFilter = "";
        List<String> ids = sorted("note", new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                if (a.optBoolean("pinned") != b.optBoolean("pinned")) return a.optBoolean("pinned") ? -1 : 1;
                long x = a.optLong("updated"), y = b.optLong("updated");
                return x > y ? -1 : x < y ? 1 : 0;
            }
        });
        if (ids.isEmpty()) hint("No notes yet.");
        for (final String id : ids) {
            JSONObject n = store.get("note", id);
            if (groupFilter.length() > 0 && !n.optString("group").equals(groupFilter)) continue;
            String title = n.optString("title").length() > 0 ? n.optString("title") : n.optString("body");
            String sub = (n.optBoolean("pinned") ? "📌 " : "") + (n.optString("group").length() > 0 ? n.optString("group") + " · " : "")
                    + Ui.day(n.optLong("updated")) + from(n);
            card(n.optString("color"), title, sub, new View.OnClickListener() {
                public void onClick(View v) { edit("note", id, Data.store(NotchActivity.this).get("note", id)); }
            });
        }
    }

    private void noteEditor() {
        EditText title = Ui.field(this, "Title", draft.optString("title"));
        bind(title, "title");
        body.addView(title);
        EditText text = Ui.field(this, "Note", draft.optString("body"));
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(7);
        text.setGravity(Gravity.TOP);
        bind(text, "body");
        body.addView(text);
        EditText group = Ui.field(this, "Group or category", draft.optString("group"));
        bind(group, "group");
        body.addView(group);
        colours(true);
        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 14), 0, 0);
        actions.addView(Ui.button(this, "Save", true, new View.OnClickListener() {
            public void onClick(View v) { saveNote(); draft = null; show(); }
        }));
        actions.addView(Ui.button(this, draft.optBoolean("pinned") ? "Unpin" : "Pin", false, new View.OnClickListener() {
            public void onClick(View v) { set("pinned", !draft.optBoolean("pinned")); show(); }
        }));
        if (Data.store(this).get("note", draftId) != null) actions.addView(deleteButton());
        body.addView(actions);
    }

    /** Notes keep themselves: saved on Save, Back, switching tab or leaving. */
    private void saveNote() {
        if (draft == null || !"note".equals(draftKind)) return;
        JSONObject old = Data.store(this).get("note", draftId);
        if (draft.optString("title").length() == 0 && draft.optString("body").length() == 0) return;
        if (old != null) {
            boolean same = true;
            for (String key : new String[]{"title", "body", "group", "color"}) same &= old.optString(key).equals(draft.optString(key));
            if (same && old.optBoolean("pinned") == draft.optBoolean("pinned")) return;
        }
        set("updated", System.currentTimeMillis());
        Data.store(this).put("note", draftId, draft);
        Data.changed(this);
    }

    // ------------------------------------------------------------ clipboard

    private void clipList() {
        body.addView(Ui.button(this, "Send my clipboard", true, new View.OnClickListener() {
            public void onClick(View v) {
                toast(Data.sendClipboard(NotchActivity.this, false) ? "Sent" : "Nothing new on the clipboard");
            }
        }));
        hint("Tap an item to copy it. To send only some text, select it in any app and choose “Send with Grid Notch”.");
        List<String> ids = sorted("clip", new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                long x = a.optLong("copied"), y = b.optLong("copied");
                return x > y ? -1 : x < y ? 1 : 0;
            }
        });
        for (final String id : ids) {
            final JSONObject c = Data.store(this).get("clip", id);
            String text = c.optString("text");
            LinearLayout card = card("", text.length() > 200 ? text.substring(0, 200) + "…" : text,
                    Ui.clock(this, c.optLong("copied")) + " · " + c.optString("device"), new View.OnClickListener() {
                        public void onClick(View v) {
                            Data.setClipboard(NotchActivity.this, c.optString("text"));
                            toast("Copied");
                        }
                    });
            card.addView(Ui.button(this, "✕", false, new View.OnClickListener() {
                public void onClick(View v) {
                    Data.store(NotchActivity.this).remove("clip", id);
                    Data.changed(NotchActivity.this);
                }
            }));
        }
    }

    // ------------------------------------------------------------ settings

    void check(String label, final String key, boolean fallback, final Runnable after) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(Ui.FG);
        box.setChecked(Data.prefs(this).getBoolean(key, fallback));
        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Data.prefs(NotchActivity.this).edit().putBoolean(key, ((CheckBox) v).isChecked()).apply();
                if (after != null) after.run();
                NotchService.redraw();
                NotchOverlay.redraw();
            }
        });
        body.addView(box);
    }

    void slider(final String label, final String key, int fallback, final int min, int max) {
        final TextView text = Ui.label(this, label + ": " + Data.prefs(this).getInt(key, fallback));
        body.addView(text);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Data.prefs(this).getInt(key, fallback) - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                text.setText(label + ": " + (v + min));
                Data.prefs(NotchActivity.this).edit().putInt(key, v + min).apply();
                NotchService.redraw();
                if (key.equals("transparency")) restyle(); else NotchOverlay.redraw();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) {
                // On release, so the slider doesn't move from under the finger while dragging.
                if (key.startsWith("panel")) restyle();
            }
        });
        body.addView(bar);
    }

    void open(Intent i) {
        try { startActivity(i); } catch (Exception e) { toast("Open it from the phone's Settings app"); }
    }

    private void remember(EditText box, final String name) {
        box.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable s) {
                JSONObject a = Data.account(NotchActivity.this);
                try { a.put(name, s.toString()); } catch (JSONException ignored) { }
                Data.saveAccount(NotchActivity.this, a);
            }
        });
    }

    private void settings() {
        overlay = Settings.canDrawOverlays(this);
        if (!overlay && !NotchOverlay.allowed(this)) {
            hint("To show the notch at the top of the screen, allow Grid Notch to display over other apps.");
            body.addView(Ui.button(this, "Allow display over other apps", true, new View.OnClickListener() {
                public void onClick(View v) {
                    open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                }
            }));
        }
        body.addView(Ui.label(this, "Sync with my devices"));
        final JSONObject account = Data.account(this);
        if (Data.signedIn(this)) {
            body.addView(Ui.text(this, account.optString("email"), 14, Ui.FG));
            LinearLayout row = Ui.row(this);
            row.addView(Ui.button(this, "Sync now", false, new View.OnClickListener() {
                public void onClick(View v) { Data.sync(NotchActivity.this, null); }
            }));
            row.addView(Ui.button(this, "Sign out", false, new View.OnClickListener() {
                public void onClick(View v) {
                    JSONObject a = Data.account(NotchActivity.this);
                    a.remove("refreshToken");
                    Data.saveAccount(NotchActivity.this, a);
                    Data.status = "Not signed in";
                    show();
                }
            }));
            body.addView(row);
        } else {
            final EditText project = Ui.field(this, "Firebase project ID", account.optString("project"));
            final EditText key = Ui.field(this, "Firebase web API key", account.optString("apiKey"));
            final EditText email = Ui.field(this, "Email", account.optString("email"));
            final EditText password = Ui.field(this, "Password (6 characters or more)", "");
            int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            project.setInputType(plain);
            key.setInputType(plain);
            email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            // Keep what is typed while switching to another app to copy a value.
            remember(project, "project");
            remember(key, "apiKey");
            remember(email, "email");
            body.addView(project);
            body.addView(key);
            body.addView(email);
            body.addView(password);
            LinearLayout row = Ui.row(this);
            for (final boolean create : new boolean[]{false, true})
                row.addView(Ui.button(this, create ? "Create account" : "Sign in", !create, new View.OnClickListener() {
                    public void onClick(View v) {
                        v.clearFocus();
                        Data.signIn(NotchActivity.this, project.getText().toString(), key.getText().toString(),
                                email.getText().toString(), password.getText().toString(), create);
                    }
                }));
            body.addView(row);
        }
        statusText = Ui.text(this, Data.status, 12, Ui.SUB);
        body.addView(statusText);

        body.addView(Ui.label(this, "Clipboard"));
        check("Everything: send my clipboard whenever I open Grid Notch", "clipAll", false, null);
        check("Copy arriving text to this phone's clipboard", "clipReceive", false, null);

        body.addView(Ui.label(this, "This device"));
        final EditText name = Ui.field(this, "Device name", Data.device(this));
        body.addView(name);
        body.addView(Ui.button(this, "Save name", false, new View.OnClickListener() {
            public void onClick(View v) {
                String n = name.getText().toString().trim();
                if (n.length() > 0) Data.prefs(NotchActivity.this).edit().putString("device", n).apply();
                toast("Saved");
            }
        }));
        Pages.lookAndPages(this);
        Pages.notchSettings(this);
        if (!NotchOverlay.allowed(this)) {
            body.addView(Ui.label(this, "Simple handle below the status bar (until Accessibility is on)"));
            slider("Handle width", "width", 110, 40, 260);
            slider("Handle height", "height", 14, 4, 40);
            slider("Handle distance from top", "offset", 0, 0, 60);
        }

        body.addView(Ui.label(this, "Xiaomi / POCO phones"));
        hint("HyperOS stops background apps. In App info: turn on Autostart, set Battery saver to “No restrictions”, and under Other permissions allow “Display pop-up windows while running in the background” and “Show on Lock screen”.");
        body.addView(Ui.button(this, "Open app info", false, new View.OnClickListener() {
            public void onClick(View v) {
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }
        }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from a permission screen.
        NotchService.start(this);
        NotchOverlay.panel(true);
        Data.main.removeCallbacks(every);
        Data.main.postDelayed(every, 1000);
        // Redraw, but never while something is being typed.
        if (draft == null && !(getCurrentFocus() instanceof EditText)) show();
    }
}

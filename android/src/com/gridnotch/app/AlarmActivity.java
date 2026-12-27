package com.gridnotch.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.gridnotch.core.Reminders;
import java.util.List;
import org.json.JSONObject;

/** The ringing state: the notch drops down and blinks in the reminder's colour. */
public class AlarmActivity extends Activity {
    private LinearLayout notch;
    private JSONObject reminder;
    private boolean lit;

    private final Runnable blink = new Runnable() {
        public void run() {
            lit = !lit;
            paint();
            Data.main.postDelayed(this, 500);
        }
    };

    private final Runnable refresh = new Runnable() {
        public void run() { build(); }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Theme.apply(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Data.listeners.add(refresh);
        build();
    }

    private void build() {
        List<JSONObject> due = Data.due(this);
        Data.main.removeCallbacks(blink);
        if (due.isEmpty()) { finish(); return; }
        reminder = due.get(0);

        notch = Ui.column(this);
        notch.setPadding(Ui.dp(this, 20), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 14));
        TextView title = Ui.text(this, reminder.optString("title"), 22, Ui.FG);
        notch.addView(title);
        String info = new String[]{"Low", "Normal", "High", "Urgent"}[Math.max(0, Math.min(3, reminder.optInt("priority")))]
                + " priority · " + Ui.clock(this, Reminders.time(reminder.optString("next")));
        if (reminder.optString("details").length() > 0) info += "\n" + reminder.optString("details");
        if (due.size() > 1) info += "\n+" + (due.size() - 1) + " more";
        notch.addView(Ui.text(this, info, 14, Ui.FG));

        LinearLayout buttons = Ui.row(this);
        final int snooze = reminder.optInt("snooze", 10);
        buttons.addView(answer("Snooze " + snooze + " min", snooze));
        buttons.addView(answer("1 hour", 60));
        buttons.addView(answer("1 day", 1440));
        buttons.addView(answer("Done", 0));
        buttons.setPadding(0, Ui.dp(this, 10), 0, 0);
        notch.addView(Ui.strip(this, buttons));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.addView(notch, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        setContentView(root);

        lit = true;
        paint();
        if (!reminder.optString("mode").equals("Sound")) Data.main.postDelayed(blink, 500);
    }

    private Button answer(String text, final int minutes) {
        return Ui.button(this, text, minutes == 0, new View.OnClickListener() {
            public void onClick(View v) { Data.answer(AlarmActivity.this, minutes); }
        });
    }

    private void paint() {
        float r = Ui.dp(this, 26);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(lit ? Ui.color(reminder.optString("color"), 0xFFFF5722) : 0xFF000000);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        notch.setBackground(bg);
    }

    /** Leaving without answering only silences it. */
    @Override
    public void onBackPressed() {
        Ringer.stop();
        finish();
    }

    @Override
    protected void onDestroy() {
        Data.main.removeCallbacks(blink);
        Data.listeners.remove(refresh);
        super.onDestroy();
    }
}

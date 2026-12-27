package com.gridnotch.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.util.List;
import org.json.JSONObject;

public class Receiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (Data.ACTION_ALARM.equals(action)) {
            NotchService.start(c);
            Data.ring(c);
        } else if (Data.ACTION_SNOOZE.equals(action)) {
            List<JSONObject> due = Data.due(c);
            Data.answer(c, due.isEmpty() ? 10 : due.get(0).optInt("snooze", 10));
        } else if (Data.ACTION_DONE.equals(action)) {
            Data.answer(c, 0);
        } else if (Data.ACTION_FOCUS.equals(action)) {
            NotchService.start(c);
            Focus.check(c);
        } else if (Data.ACTION_TICK.equals(action)) {
            Data.schedule(c);
            final PendingResult pending = goAsync();
            Data.sync(c, new Runnable() {
                public void run() { pending.finish(); }
            });
        } else {
            NotchService.start(c);
            Data.schedule(c);
        }
    }
}

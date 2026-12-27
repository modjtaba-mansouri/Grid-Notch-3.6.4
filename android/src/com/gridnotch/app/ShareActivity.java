package com.gridnotch.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** "Send with Grid Notch" from the share sheet or the text selection menu. */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Theme.apply(this);
        Intent i = getIntent();
        CharSequence text = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null) text = i.getCharSequenceExtra("android.intent.extra.PROCESS_TEXT");
        boolean ok = text != null && Data.store(this).sendClip(text.toString(), Data.device(this), System.currentTimeMillis());
        if (ok) Data.changed(this);
        Toast.makeText(this, !ok ? "Nothing new to send" : Data.signedIn(this) ? "Sent to your devices" : "Saved. Sign in to send it", Toast.LENGTH_SHORT).show();
        finish();
    }
}

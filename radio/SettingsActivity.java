// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash.settings;
import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Informational only. An exported launcher never reads preferences or accepts outside data. */
public final class SettingsActivity extends Activity {
    private TextView status;
    private void text(LinearLayout row, String label, int size, int ink) {
        TextView view = new TextView(this);
        view.setText(label); view.setTextSize(size); view.setTextColor(ink); view.setPadding(0, 6, 0, 9);
        row.addView(view);
        status = view;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true); scroll.setBackgroundColor(0xff10161e);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL); body.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        body.setPadding(pad, pad / 2, pad, pad / 2);
        text(body, "NDash  /  Settings backup", 24, 0xfff4f8ff);
        text(body, "Keep this app installed when updating NDash. Open NDash 0.4.1 or later to save your dashboard settings here. A clean install of NDash restores them on first launch.", 17, 0xffd0deee);
        text(body, "Local to this radio. No drive logs or diagnostic reports. Removing this app erases the backup.", 15, 0xffa9b9ca);
        text(body, "", 18, 0xff89cdff);
        Button close = new Button(this); close.setText("Close"); close.setOnClickListener(v -> finish());
        body.addView(close); scroll.addView(body); setContentView(scroll);
    }
    @Override protected void onResume() {
        super.onResume();
        status.setText(SettingsProvider.hasBackup(this) ? "Backup file present · check its status in NDash" : "Ready · no backup yet");
    }
}

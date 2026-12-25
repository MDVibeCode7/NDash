// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Unit;
import one.ndash.ShiftPattern.Cue;

/** Native cue replay using a private clock and synthetic RPM. Never updates the feed or logs. */
final class ShiftPreview extends LinearLayout {
    interface ParkGate { boolean allowed(); }
    private static final String START = "Play parked preview";
    private static final String IDLE = "Simulation only · No vehicle RPM";
    private static final String NEED_PARK = "Preview needs fresh stopped speed and factory Park.";
    private final ParkGate park;
    private final ShiftLamp lamp;
    private final ShiftAccent accent;
    private final TextView value, status;
    private final Button button;
    private ShiftLab lab;
    private ShiftPattern sequence;
    private long started = -1;
    private Cue shown = Cue.NORMAL;
    private float lastRpm = Float.NaN;
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (started < 0) return;
            if (!park.allowed()) { losePark(); return; }
            long now = SystemClock.elapsedRealtime();
            float rpm = ShiftPattern.previewRpm(lab, now - started);
            if (Float.isNaN(rpm)) { stop(); return; }
            Cue cue = sequence.step(true, rpm, now, now);
            if (rpm != lastRpm) {
                value.setText(Unit.RPM.display(rpm) + " RPM");
                lastRpm = rpm;
            }
            if (cue != shown) {
                status.setText(cue == Cue.NORMAL ? "SIMULATION · Below Get ready" : ShiftAccent.ready(cue)
                        ? "SIMULATION · Get ready" : "SIMULATION · Shift now");
                shown = cue;
            }
            lamp.show(cue);
            accent.show(cue);
            postDelayed(this, 50);
        }
    };

    ShiftPreview(Context context, DashStyle style, ShiftLab initial, ParkGate park) {
        super(context);
        this.park = park;
        setOrientation(VERTICAL);
        LinearLayout row = style.row();
        row.setPadding(style.dp(12), style.dp(9), style.dp(12), style.dp(9));
        row.setBackground(style.box(style.theme.panel, style.theme.border));
        value = style.number("— RPM", 23, style.theme.text);
        style.share(row, value, 1, 0, -2);
        lamp = new ShiftLamp(context, style, false);
        style.beside(row, lamp, 6);
        accent = new ShiftAccent(context, style);
        style.below(this, accent.layer(row, -1), 5, 54);
        status = style.label(IDLE, 14, style.theme.dim);
        style.below(this, status, 6, -2);
        button = style.button(START, v -> toggle());
        style.below(this, button, 5, 48);
        configure(initial);
    }

    private void toggle() {
        if (started >= 0) { stop(); return; }
        if (!park.allowed()) { status.setText(NEED_PARK); return; }
        started = SystemClock.elapsedRealtime();
        button.setText("Stop preview");
        status.setText("SIMULATION · Below Get ready");
        frame.run();
    }

    void configure(ShiftLab next) {
        stop();
        lab = next;
        sequence = new ShiftPattern(lab);
        lamp.configure(lab);
        accent.configure(lab);
    }

    void stop() {
        removeCallbacks(frame);
        started = -1;
        if (sequence != null) sequence.reset();
        shown = Cue.NORMAL;
        lastRpm = Float.NaN;
        value.setText("— RPM");
        lamp.show(Cue.NORMAL);
        accent.show(Cue.NORMAL);
        status.setText(IDLE);
        button.setText(START);
    }

    void losePark() {
        if (started < 0) return;
        stop();
        status.setText(NEED_PARK);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}

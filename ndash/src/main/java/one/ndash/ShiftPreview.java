package one.ndash;

import android.content.Context;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Unit;

/** Settings-only playback. It never publishes a sample to the dashboard or recorder. */
final class ShiftPreview extends LinearLayout {
    private static final String START = "Play on-screen preview";
    private final int threshold;
    private final ShiftPattern sequence;
    private final ShiftLamp lamp;
    private final TextView status;
    private final Button button;
    private long started = -1;
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (started < 0) return;
            long now = SystemClock.elapsedRealtime();
            float rpm = ShiftPattern.previewRpm(threshold, now - started);
            if (Float.isNaN(rpm)) { stop(); return; }
            lamp.show(sequence.step(true, rpm, now, now));
            status.setText("Preview RPM · " + Unit.RPM.display(rpm));
            postDelayed(this, 50);
        }
    };

    ShiftPreview(Context context, DashStyle style, int threshold, ShiftPattern.Mode mode) {
        super(context);
        this.threshold = threshold;
        sequence = new ShiftPattern(threshold, mode.pulses);
        setOrientation(VERTICAL);
        LinearLayout row = style.row();
        status = style.label("Preview only · No vehicle data", 16, style.theme.dim);
        style.share(row, status, 1, 0, -2);
        lamp = new ShiftLamp(context, style);
        style.beside(row, lamp, 6);
        style.below(this, row, 0, 28);
        button = style.button(START, v -> {
            if (started >= 0) { stop(); return; }
            started = SystemClock.elapsedRealtime();
            buttonLabel("Stop on-screen preview");
            frame.run();
        });
        style.below(this, button, 4, 48);
    }

    private void buttonLabel(String label) { button.setText(label); }

    void stop() {
        removeCallbacks(frame);
        started = -1;
        sequence.reset();
        lamp.show(ShiftPattern.Cue.NORMAL);
        status.setText("Preview only · No vehicle data");
        buttonLabel(START);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}

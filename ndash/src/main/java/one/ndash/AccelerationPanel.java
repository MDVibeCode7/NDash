package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.AccelerationTimer.Target;
import one.ndash.PerformanceTelemetry.Unit;

/** Readout and controls in the active NDash theme; the timer owns all measurement state. */
final class AccelerationPanel extends LinearLayout {
    interface ChooseTarget { void choose(Target target); }

    private final int accent;
    private final int dim;
    private final Unit speedUnit;
    private final TextView clock, status, speed, last, scaleLeft, scaleRight, sixty, eighth, finishSpeed;
    private final View splitRow, eighthCell;
    private final Target[] choices = Target.values();
    private final Button[] targets = new Button[choices.length];
    private final Button arm, history;
    private final Progress progress;

    AccelerationPanel(Context context, DashStyle style, Unit speedUnit, boolean narrow,
                      ChooseTarget choose, Runnable toggle, Runnable browseRuns) {
        super(context);
        setOrientation(VERTICAL);
        accent = style.theme.accent;
        dim = style.theme.dim;
        this.speedUnit = speedUnit;

        LinearLayout row = style.row();
        LinearLayout readout = style.panel(narrow ? 13 : 12);
        readout.setGravity(Gravity.CENTER_VERTICAL);
        style.below(readout, style.rule(accent), 0, 1);
        style.below(readout, style.label("DRAG TIMER  /  ESTIMATE", 15, dim), 7, -2);
        // Leave room for the distance splits and the full telemetry strip at 1920 × 720.
        clock = style.number("—", narrow ? 52 : 66, style.theme.text);
        style.below(readout, clock, 1, -2);
        status = style.title("", narrow ? 18 : 22);
        style.below(readout, status, 2, -2);
        progress = new Progress(context, style);
        style.below(readout, progress, 8, 8);
        LinearLayout scale = style.row();
        scaleLeft = style.label("", 14, dim);
        scaleRight = style.label("", 14, dim);
        style.share(scale, scaleLeft, 1, 0, -2);
        style.beside(scale, scaleRight, 0);
        style.below(readout, scale, 4, -2);
        LinearLayout splits = style.row();
        sixty = split(style, splits, "60 FT", 0);
        eighth = split(style, splits, "1/8 MI SPLIT", 7);
        eighthCell = (View) eighth.getParent();
        finishSpeed = split(style, splits, "FINISH SPEED", 7);
        splitRow = splits;
        style.below(readout, splits, narrow ? 8 : 6, -2);
        style.share(row, readout, 3, 0, -1);

        LinearLayout controls = style.panel(narrow ? 10 : 13);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.addView(style.label("TARGET", 15, dim));
        int perRow = narrow ? 2 : 4;
        for (int i = 0; i < choices.length; i += perRow) {
            LinearLayout buttons = style.row();
            for (int j = 0; j < perRow && i + j < choices.length; j++) {
                Target choice = choices[i + j];
                Button button = style.button(choice.label, v -> choose.choose(choice));
                button.setPadding(style.dp(3), 0, style.dp(3), 0);
                targets[i + j] = button;
                style.share(buttons, button, 1, j == 0 ? 0 : 4, -2);
            }
            style.below(controls, buttons, i == 0 ? 5 : 3, -2);
        }
        style.below(controls, style.rule(style.theme.border), 8, 1);

        LinearLayout numbers = style.row();
        LinearLayout currentSpeed = style.column();
        currentSpeed.addView(style.label("FACTORY SPEED", 14, dim));
        speed = style.number("—", narrow ? 24 : 31, style.theme.text);
        style.below(currentSpeed, speed, 4, -2);
        style.share(numbers, currentSpeed, 1, 0, -2);
        LinearLayout previous = style.column();
        previous.addView(style.label("LAST COMPLETED", 14, dim));
        last = style.number("—", narrow ? 24 : 31, style.theme.text);
        style.below(previous, last, 4, -2);
        style.share(numbers, previous, 1, 8, -2);
        style.below(controls, numbers, 7, -2);
        arm = style.button("Arm run", v -> toggle.run());
        style.below(controls, arm, 8, -2);
        style.share(row, controls, 2, 9, -1);
        style.below(this, row, 4, -2);
        TextView safety = style.title("Closed course only · Read-only timer", 16);
        TextView source = style.label("Factory-speed estimates · No GPS or track timing · No rollout", 14, dim);
        LinearLayout footer = style.row();
        LinearLayout detail = style.column();
        detail.addView(safety);
        style.below(detail, source, 3, -2);
        style.share(footer, detail, 1, 0, -2);
        history = style.button("Run history", v -> browseRuns.run());
        style.beside(footer, history, 8);
        style.below(this, footer, 7, -2);
    }

    private TextView split(DashStyle style, LinearLayout bar, String label, int margin) {
        LinearLayout cell = style.column();
        cell.addView(style.label(label, 13, dim));
        TextView value = style.number("—", 21, style.theme.text);
        value.setContentDescription(label + ": unavailable");
        style.below(cell, value, 1, -2);
        style.share(bar, cell, 1, margin, -2);
        return value;
    }

    void present(AccelerationTimer timer, Target target, long previousMs, long now) {
        boolean active = timer.active();
        float kmhReading = timer.speedAt(now);
        Unit unit = target.distance() ? speedUnit : target == Target.MPH_60 ? Unit.MPH : Unit.KMH;
        boolean available = !Float.isNaN(kmhReading);
        boolean complete = timer.phase() == AccelerationTimer.Phase.COMPLETE;
        text(speed, unit.displayWithUnit(kmhReading));
        text(last, DashTime.seconds(previousMs));
        text(clock, DashTime.seconds(timer.elapsedMs(now)));
        splitRow.setVisibility(target.distance() ? VISIBLE : GONE);
        if (target.distance()) {
            eighthCell.setVisibility(target == Target.MILE_4 ? VISIBLE : GONE);
            text(scaleLeft, Math.round(timer.distanceMeters() / 0.3048) + " ft");
            text(scaleRight, Math.round(target.finishMeters / 0.3048) + " ft");
            progress.setFraction((float) (timer.distanceMeters() / target.finishMeters));
            splitText(sixty, "60 feet", DashTime.seconds(timer.feet60Ms()));
            splitText(eighth, "Eighth mile split", DashTime.seconds(timer.eighthMs()));
            splitText(finishSpeed, "Finish speed", unit.displayWithUnit(timer.finishSpeedKmh()));
        } else {
            text(scaleLeft, "0 " + unit.label);
            text(scaleRight, unit.displayWithUnit((float) target.finishKmh));
            progress.setFraction(complete ? 1 : available ? (float) (kmhReading / target.finishKmh) : 0);
        }
        for (int i = 0; i < choices.length; i++) {
            targets[i].setSelected(target == choices[i]);
            targets[i].setEnabled(!active);
        }
        history.setEnabled(!active);
        text(arm, active ? "Cancel run" : "Arm run");
        boolean ready = timer.canArm(now);
        arm.setEnabled(active || ready);
        arm.setSelected(!active && ready);
        arm.setTextColor(active || ready ? accent : dim);
        String message;
        switch (timer.phase()) {
            case ARMED: message = "Armed · waiting for movement"; break;
            case RUNNING: message = "Timing run"; break;
            case COMPLETE: message = "Complete · estimated time"; break;
            case ABORTED: message = timer.fault().message; break;
            default: message = !available ? "Waiting for factory speed" : ready ? "Ready to arm" : "Stop fully to arm";
        }
        text(status, message);
    }

    private static void text(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
    }

    private static void splitText(TextView view, String label, String value) {
        text(view, value);
        String description = label + ": " + value;
        if (!TextUtils.equals(view.getContentDescription(), description)) view.setContentDescription(description);
    }

    private static final class Progress extends View {
        private static final int COUNT = 20;
        private final Paint paint = new Paint();
        private final int accent, track, gap;
        private int lit;

        Progress(Context context, DashStyle style) {
            super(context);
            accent = style.theme.accent;
            track = style.theme.track;
            gap = style.dp(3);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setFraction(float fraction) {
            int segments = Math.min(COUNT, (int) (fraction * COUNT));
            if (segments != lit) { lit = segments; invalidate(); }
        }

        @Override protected void onDraw(Canvas canvas) {
            float cell = getWidth() / (float) COUNT;
            float space = Math.min(gap, cell / 3);
            for (int i = 0; i < COUNT; i++) {
                paint.setColor(i < lit ? accent : track);
                canvas.drawRect(i * cell, 0, (i + 1) * cell - space, getHeight(), paint);
            }
        }
    }
}

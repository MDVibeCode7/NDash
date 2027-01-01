// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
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
    interface RunAction { void click(AccelerationPanel panel, RunHistory.Capture attempt); }

    private static final String SPEED_LABEL = "FACTORY SPEED", LAST_LABEL = "LAST COMPLETED";
    private final int accent;
    private final int dim;
    private final Unit speedUnit;
    private final TextView clock, status, speed, last, scaleLeft, scaleRight, sixty, eighth, finishSpeed;
    private final View splitRow, eighthCell;
    private final Target[] choices = Target.values();
    private final Button[] targets = new Button[choices.length];
    private final Button history;
    private final DashStyle style;
    private final LinearLayout controls;
    private final RunAction action;
    private Button arm;
    private RunHistory.Capture shownAttempt;
    private final Progress progress;

    AccelerationPanel(Context context, DashStyle style, Unit speedUnit, boolean narrow,
                      ChooseTarget choose, RunAction action, Runnable browseRuns) {
        super(context);
        setOrientation(VERTICAL);
        this.style = style;
        this.action = action;
        accent = style.theme.accent;
        dim = style.theme.dim;
        this.speedUnit = speedUnit;

        LinearLayout row = style.row();
        if (style.compact) {
            // Use the entire width for the five choices. Do not stack two button rows
            // and a history footer on top of the instruments on a short radio.
            LinearLayout targetsRow = style.row();
            for (int i = 0; i < choices.length; i++) {
                Target target = choices[i];
                Button choice = style.button(target.label, v -> choose.choose(target));
                choice.setPadding(style.dp(2), 0, style.dp(2), 0);
                targets[i] = choice;
                style.share(targetsRow, choice, target.distance() ? 4 : 5, i == 0 ? 0 : 3, 48);
            }
            style.below(this, targetsRow, 0, 48);
            style.below(this, style.rule(style.theme.border), 2, 1);
            LinearLayout readout = style.panel(2);
            LinearLayout header = style.row();
            clock = style.fitted("—", 38, style.theme.text);
            status = style.fitted("", 16, style.theme.text);
            LinearLayout description = style.column();
            style.fill(description, style.fitted("DRAG TIMER  /  ESTIMATE", 13, dim));
            style.fill(description, status);
            style.share(header, clock, 4, 0, -1);
            style.share(header, description, 6, 2, -1);
            style.fill(readout, header);
            LinearLayout scale = style.row();
            scaleLeft = style.fitted("", 13, dim);
            scaleRight = style.fitted("", 13, dim);
            progress = new Progress(context, style);
            style.share(scale, scaleLeft, 2, 0, 17);
            style.share(scale, progress, 5, 2, 6);
            style.share(scale, scaleRight, 2, 2, 17);
            style.below(readout, scale, 1, 18);
            LinearLayout splits = style.row();
            sixty = split(style, splits, "60 FT", 0);
            eighth = split(style, splits, "1/8 MI SPLIT", 2);
            eighthCell = (View) eighth.getParent();
            finishSpeed = split(style, splits, "FINISH SPEED", 2);
            splitRow = splits;
            style.fill(readout, splits);
            style.share(row, readout, 53, 0, -1);

            LinearLayout right = style.panel(2);
            LinearLayout telemetry = style.row();
            speed = split(style, telemetry, SPEED_LABEL, 0);
            last = split(style, telemetry, LAST_LABEL, 3);
            style.fill(right, telemetry);
            LinearLayout commands = style.row();
            controls = style.column();
            showAction(null);
            arm.setEnabled(false);
            style.share(commands, controls, 1, 0, 48);
            history = style.button("Run history", v -> browseRuns.run());
            style.share(commands, history, 1, 3, 48);
            style.below(right, commands, 1, 48);
            style.share(row, right, 47, 4, -1);
            style.fill(this, row);
            style.below(this, style.fitted("Closed course only · Read-only timer · Factory-speed estimates · No GPS or track timing · No rollout", 13, dim), 0, 14);
            return;
        }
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

        controls = style.panel(narrow ? 10 : 13);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.addView(style.label("TARGET", 15, dim));
        // On compact screens put the three speed targets above the two distances.
        int perRow = narrow ? 3 : choices.length;
        boolean stackUnits = getResources().getConfiguration().screenWidthDp < 1200;
        for (int i = 0; i < choices.length; i += perRow) {
            LinearLayout buttons = style.row();
            for (int j = 0; j < perRow && i + j < choices.length; j++) {
                Target choice = choices[i + j];
                Button button = style.button(choice.label, v -> choose.choose(choice));
                if (stackUnits && !choice.distance()) {
                    // Keep km/h together rather than breaking the label at the slash.
                    button.setText(choice.label.replace(' ', '\n'));
                    button.setContentDescription(choice.label);
                }
                button.setPadding(style.dp(3), 0, style.dp(3), 0);
                targets[i + j] = button;
                style.share(buttons, button, 1, j == 0 ? 0 : 4, -2);
            }
            style.below(controls, buttons, i == 0 ? 5 : 3, -2);
        }
        style.below(controls, style.rule(style.theme.border), 8, 1);

        LinearLayout numbers = style.row();
        LinearLayout currentSpeed = style.column();
        currentSpeed.addView(style.label(SPEED_LABEL, 14, dim));
        speed = style.number("—", narrow ? 24 : 31, style.theme.text);
        style.below(currentSpeed, speed, 4, -2);
        style.share(numbers, currentSpeed, 1, 0, -2);
        LinearLayout previous = style.column();
        previous.addView(style.label(LAST_LABEL, 14, dim));
        last = style.number("—", narrow ? 24 : 31, style.theme.text);
        style.below(previous, last, 4, -2);
        style.share(numbers, previous, 1, 8, -2);
        style.below(controls, numbers, 7, -2);
        showAction(null);
        arm.setEnabled(false);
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
        if (style.compact) {
            TextView value = style.fitted("—", 21, style.theme.text);
            value.setContentDescription(label + ": unavailable");
            style.fill(cell, style.fitted(label, 12, dim));
            style.fill(cell, value);
            style.share(bar, cell, 1, margin, -1);
            return value;
        }
        cell.addView(style.label(label, 13, dim));
        TextView value = style.number("—", 21, style.theme.text);
        value.setContentDescription(label + ": unavailable");
        style.below(cell, value, 1, -2);
        style.share(bar, cell, 1, margin, -2);
        return value;
    }

    // A press or queued click must keep its original intent. Only a new button can arm again.
    private void showAction(RunHistory.Capture attempt) {
        if (arm != null && shownAttempt == attempt) return;
        if (arm != null) controls.removeView(arm);
        shownAttempt = attempt;
        arm = style.button(attempt == null ? "Arm run" : "Cancel run", v -> {
            if (v == arm && v.isEnabled()) action.click(this, attempt);
        });
        if (style.compact) style.below(controls, arm, 0, 48);
        else style.below(controls, arm, 8, -2);
    }

    void present(AccelerationTimer timer, Target target, RunHistory.Capture attempt, long previousMs, long now) {
        boolean active = timer.active();
        float kmhReading = timer.speedAt(now);
        Unit unit = target.distance() ? speedUnit : target == Target.KMH_100 ? Unit.KMH : Unit.MPH;
        boolean available = !Float.isNaN(kmhReading);
        boolean complete = timer.phase() == AccelerationTimer.Phase.COMPLETE;
        reading(speed, SPEED_LABEL, unit.displayWithUnit(kmhReading));
        reading(last, LAST_LABEL, DashTime.seconds(previousMs));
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
            text(scaleLeft, unit.displayWithUnit((float) target.startKmh));
            text(scaleRight, unit.displayWithUnit((float) target.finishKmh));
            double range = target.finishKmh - target.startKmh;
            double fraction = available ? Math.max(0, kmhReading - target.startKmh) / range : 0;
            progress.setFraction(timer.phase() == AccelerationTimer.Phase.ARMED ? 0 : complete ? 1 : (float) fraction);
        }
        for (int i = 0; i < choices.length; i++) {
            targets[i].setSelected(target == choices[i]);
            targets[i].setEnabled(!active);
        }
        history.setEnabled(!active);
        boolean restoreFocus = shownAttempt != attempt && arm.isFocused();
        showAction(attempt);
        boolean ready = timer.canArm(now);
        arm.setEnabled(active || ready);
        arm.setSelected(!active && ready);
        arm.setTextColor(active || ready ? accent : dim);
        String message;
        switch (timer.phase()) {
            case ARMED:
                if (timer.waitingForStop()) message = "Armed · waiting for a stop";
                else if (timer.waitingForBelowStart()) message = "Armed · waiting for <60 mph";
                else message = target.rolling() ? "Armed · waiting for 60 mph" : "Armed · waiting for movement";
                break;
            case RUNNING: message = target.rolling() ? "Timing 60–130 mph" : "Timing run"; break;
            case COMPLETE: message = "Complete · estimated time"; break;
            case ABORTED: message = timer.fault().message; break;
            default: message = available ? "Ready to arm" : "Waiting for factory speed";
        }
        text(status, message);
        if (restoreFocus && arm.isEnabled()) arm.requestFocus();
    }

    private static void text(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
    }

    private void reading(TextView view, String label, String value) {
        if (TextUtils.equals(view.getText(), value)) return;
        if (style.compact) splitText(view, label, value);
        else view.setText(value);
    }

    private void splitText(TextView view, String label, String value) {
        text(view, value);
        String spoken = style.compact && PerformanceTelemetry.UNAVAILABLE.equals(value) ? "unavailable" : value;
        String description = label + ": " + spoken;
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

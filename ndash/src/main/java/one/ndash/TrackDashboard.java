// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.DashboardTheme.SlateDial;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;
import one.ndash.SignalHealth.State;

/** A wide RPM sweep and speed readout, with thermal and cornering telemetry in view. */
final class TrackDashboard extends LinearLayout {
    private final InstrumentPanel instruments;
    private final LinearLayout upper;
    private final int upperMinimum, lowerHeight;
    private final DashboardReadout speed, oil, coolant, boost, peak;
    private final SelectorReadout selector;
    private final GForceCard force;
    private final Tachometer tach;
    private final ShiftAccent shiftAccent;

    TrackDashboard(Context context, DashStyle style, DashboardUnits units, PerformanceHistory history, LiveDashboard.Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        if (style.useInstrumentPanel()) {
            instruments = new InstrumentPanel(context, style, units, history, null, actions);
            selector = instruments.selector;
            addView(instruments, new LayoutParams(-1, -1));
            upper = null;
            upperMinimum = lowerHeight = 0;
            speed = oil = coolant = boost = peak = null;
            force = null;
            tach = null;
            shiftAccent = null;
            return;
        }
        instruments = null;
        Configuration config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp >= 900;
        boolean sideBySide = config.screenWidthDp >= 620;
        boolean shortScreen = config.screenHeightDp < 420;
        int topHeight = wide ? 236 : sideBySide ? 199 : 190;
        int vitals = shortScreen ? 80 : 98;
        upperMinimum = style.dp(topHeight);

        LinearLayout cluster = style.column();
        tach = new Tachometer(context, style, units.get(Metric.RPM), () -> actions.metric(Metric.RPM));
        shiftAccent = new ShiftAccent(context, style);
        style.below(cluster, style.shiftLab != null && style.shiftLab.placement != ShiftLab.Placement.BADGE
                ? shiftAccent.layer(tach, -2) : tach, 0, -2);
        LinearLayout primary = style.row();
        speed = new DashboardReadout(context, style, Metric.SPEED, units.get(Metric.SPEED), "SPEED", null, null,
                wide ? 93 : sideBySide ? 64 : 54, () -> actions.metric(Metric.SPEED));
        selector = new SelectorReadout(context, style, false, wide ? 76 : 55, () -> actions.metric(Metric.GEAR_SELECTOR));
        style.share(primary, speed, 68, 0, -1);
        style.share(primary, selector, 32, 7, -1);
        LayoutParams rest = new LayoutParams(-1, 0, 1);
        rest.topMargin = style.dp(7);
        cluster.addView(primary, rest);
        force = new GForceCard(context, style, units, v -> actions.gForceGraphs());
        upper = style.row();
        style.share(upper, cluster, 67, 0, -1);
        if (sideBySide) style.share(upper, force, 33, 8, -1);
        style.below(this, upper, 0, topHeight);
        if (!sideBySide) style.below(this, force, 7, 125);

        int valueSize = wide ? 44 : 34;
        oil = readout(style, units, actions, Metric.OIL_TEMP, "ENGINE OIL", null, null, valueSize);
        coolant = readout(style, units, actions, Metric.COOLANT_TEMP, "COOLANT", null, null, valueSize);
        boost = readout(style, units, actions, Metric.BOOST, "TURBO BOOST", null, null, valueSize);
        peak = readout(style, units, actions, Metric.SPEED, "PEAK SPEED", "Peak speed", "Since NDash opened", valueSize);
        if (sideBySide) {
            LinearLayout readings = style.row();
            style.share(readings, oil, 1, 0, -1);
            style.share(readings, coolant, 1, 7, -1);
            style.share(readings, boost, 1, 7, -1);
            style.share(readings, peak, 1, 7, -1);
            style.below(this, readings, 8, vitals);
            lowerHeight = style.dp(8) + style.dp(vitals);
        } else {
            pair(style, oil, coolant, vitals);
            pair(style, boost, peak, vitals);
            lowerHeight = style.dp(7) * 3 + style.dp(125) + style.dp(vitals) * 2;
        }
    }

    private void pair(DashStyle style, View first, View second, int height) {
        LinearLayout row = style.row();
        style.share(row, first, 1, 0, -1);
        style.share(row, second, 1, 7, -1);
        style.below(this, row, 7, height);
    }

    private DashboardReadout readout(DashStyle style, DashboardUnits units, LiveDashboard.Actions actions,
                                    Metric metric, String heading, String spoken, String caption, int digits) {
        return new DashboardReadout(getContext(), style, metric, units.get(metric), heading, spoken, caption, digits,
                () -> actions.metric(metric));
    }

    void updateTraces(long elapsed) {
        if (instruments != null) instruments.traces(elapsed);
    }

    void useViewport(int available) {
        if (instruments != null) return;
        int height = Math.max(upperMinimum, available - lowerHeight);
        LayoutParams size = (LayoutParams) upper.getLayoutParams();
        if (size.height != height) { size.height = height; upper.setLayoutParams(size); }
    }

    boolean selectorVisible() { return selector.valueVisible(); }

    void previewSelector(DctSelectorPreview.Sample preview) { selector.preview(preview); }

    void show(Frame frame, Timeline.Peaks peaks, TemperatureSamples temperatures, long now, ShiftPattern.Cue shift,
              ConfirmedDctSelector.Readout gear, String manualGear, boolean manualEstimated) {
        if (instruments != null) {
            selector.show(gear, manualGear, manualEstimated);
            instruments.show(frame, peaks, temperatures, now, shift);
            return;
        }
        tach.shiftLamp.show(shift);
        shiftAccent.show(shift);
        tach.show(frame.get(Metric.RPM));
        speed.show(frame.get(Metric.SPEED), false);
        selector.show(gear, manualGear, manualEstimated);
        boost.show(frame.get(Metric.BOOST), false);
        peak.show(peaks.high(Metric.SPEED), false);
        oil.show(temperatures.oil.display(now), temperatures.oil.state(now) == State.HELD);
        coolant.show(temperatures.coolant.display(now), temperatures.coolant.state(now) == State.HELD);
        force.update(frame.get(Metric.G_LATERAL), frame.get(Metric.G_LONGITUDINAL));
    }

    private static final class Tachometer extends LinearLayout {
        private final Unit unit;
        private final TextView number;
        private final ShiftLamp shiftLamp;
        private final Sweep sweep;
        private float shown = Float.POSITIVE_INFINITY;

        Tachometer(Context context, DashStyle style, Unit unit, Runnable graph) {
            super(context);
            setOrientation(VERTICAL);
            this.unit = unit;
            int inset = style.dp(12);
            setPadding(inset, style.dp(9), inset, style.dp(7));
            style.action(this, v -> graph.run());
            LinearLayout top = style.row();
            style.share(top, style.label("ENGINE SPEED", 15, style.theme.dim), 1, 0, -2);
            shiftLamp = new ShiftLamp(context, style, false);
            style.beside(top, shiftLamp, 6);
            number = style.number("—", 24, style.theme.text);
            style.beside(top, number, 6);
            style.beside(top, style.label(unit.label, 15, style.theme.dim), 6);
            style.below(this, top, 0, -2);
            sweep = new Sweep(context, style);
            style.below(this, sweep, 5, 19);
            LinearLayout ticks = style.row();
            for (int i = 0; i <= 4; i++) {
                TextView tick = style.label(tickLabel(i), 12, style.theme.dim);
                if (i < 4) style.share(ticks, tick, 1, 0, -2);
                else style.beside(ticks, tick, 0);
            }
            style.below(this, ticks, 4, -2);
            show(Float.NaN);
        }

        private String tickLabel(int tick) {
            float rpm = PerformanceTelemetry.RPM_SCALE * tick / 4;
            if (unit == Unit.RPM && tick > 0) return (int) (rpm / 1000) + "k";
            return tick == 0 ? "0" : unit.display(rpm);
        }

        void show(float rpm) {
            if (Float.compare(shown, rpm) == 0) return;
            shown = rpm;
            sweep.show(rpm);
            String text = unit.display(rpm);
            if (!TextUtils.equals(number.getText(), text)) number.setText(text);
            setContentDescription("Engine speed " + (Float.isNaN(rpm) ? "unavailable" : text + " " + unit.label) + ". Open graph.");
        }
    }

    private static final class Sweep extends View {
        private static final int SEGMENTS = 40;
        private final Paint ink = new Paint();
        private final DashStyle style;
        private int lit;
        private float slateProgress = -1;

        Sweep(Context context, DashStyle style) {
            super(context);
            this.style = style;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(float rpm) {
            float next = SlateDial.progress(rpm);
            int active = Math.max(0, Math.round(SEGMENTS * next));
            boolean exact = style.theme.preset == DashboardTheme.N_SLATE || Math.max(next, slateProgress) > style.redline;
            boolean changed = active != lit || (exact && next != slateProgress);
            lit = active;
            slateProgress = next;
            if (changed) invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (style.theme.preset == DashboardTheme.N_SLATE) {
                drawSlate(canvas);
                return;
            }
            float width = getWidth() / (float) SEGMENTS;
            float gap = Math.min(width * .28f, style.dp(3));
            float red = getWidth() * style.redline;
            for (int i = 0; i < SEGMENTS; i++) {
                ink.setColor(i < lit ? style.theme.accent : style.theme.track);
                float start = i * width;
                float top = getHeight() * .38f * (1 - (float) i / (SEGMENTS - 1));
                float end = start + width - (i == SEGMENTS - 1 ? 0 : gap);
                canvas.drawRect(start, top, end, getHeight(), ink);
                float highStart = Math.max(start, red);
                if (end > highStart) {
                    ink.setColor(style.redGuide());
                    canvas.drawRect(highStart, top, end, getHeight(), ink);
                    float highEnd = Math.min(end, getWidth() * slateProgress);
                    if (highEnd > highStart) {
                        ink.setColor(style.redFill());
                        canvas.drawRect(highStart, top, highEnd, getHeight(), ink);
                    }
                }
            }
            if (style.theme.custom) drawCustomRedline(canvas, red, style.dp(4), getHeight());
            else {
                ink.setColor(style.redGuide());
                canvas.drawRect(red, 0, red + Math.max(1, style.dp(1)), getHeight() * .28f, ink);
            }
        }

        private void drawSlate(Canvas canvas) {
            int left = style.dp(2), right = getWidth() - left;
            int top = style.dp(3), bottom = Math.max(top + 1, getHeight() - style.dp(6));
            float red = left + (right - left) * style.redline;
            ink.setColor(style.theme.custom ? style.theme.border : SlateDial.STEEL);
            canvas.drawRect(left, top, red, bottom, ink);
            ink.setColor(style.redGuide());
            canvas.drawRect(red, top, right, bottom, ink);
            float marker = left + (right - left) * slateProgress;
            if (slateProgress > 0) {
                ink.setColor(style.theme.accent);
                canvas.drawRect(left, top, Math.min(marker, red), bottom, ink);
            }
            if (slateProgress > style.redline) {
                ink.setColor(style.redFill());
                canvas.drawRect(red, top, marker, bottom, ink);
            }
            if (style.theme.custom) drawCustomRedline(canvas, red, top, bottom);
            ink.setColor(style.theme.dim);
            ink.setStrokeWidth(style.dp(1));
            for (int i = 0; i <= 8; i++) {
                float x = left + (right - left) * i / 8f;
                canvas.drawLine(x, bottom + style.dp(1), x, getHeight() - style.dp(i % 2 == 0 ? 0 : 2), ink);
            }
            if (slateProgress >= 0) {
                ink.setColor(style.theme.custom ? style.theme.text : SlateDial.POINTER);
                ink.setStrokeWidth(style.dp(2));
                canvas.drawLine(marker, 0, marker, bottom + style.dp(1), ink);
            }
        }

        private void drawCustomRedline(Canvas canvas, float x, int top, int bottom) {
            int half = Math.max(1, style.dp(1));
            // Readable against the panel above the band and the high fill inside it.
            ink.setColor(style.theme.text);
            canvas.drawRect(x - half, 0, x + half, top, ink);
            ink.setColor(style.redlineNotch());
            canvas.drawRect(x - half, top, x + half, bottom, ink);
        }
    }
}

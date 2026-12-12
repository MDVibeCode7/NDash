package one.ndash;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;
import one.ndash.SignalHealth.State;

/** A wide RPM sweep and speed readout, with thermal and cornering telemetry in view. */
final class TrackDashboard extends LinearLayout {
    private final LinearLayout upper;
    private final int upperMinimum, lowerHeight;
    private final DashboardReadout speed, selector, oil, coolant, boost, peak;
    private final GForceCard force;
    private final Tachometer tach;

    TrackDashboard(Context context, DashStyle style, DashboardUnits units, LiveDashboard.Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        Configuration config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp >= 900;
        boolean sideBySide = config.screenWidthDp >= 620;
        boolean shortScreen = config.screenHeightDp < 420;
        int topHeight = wide ? 236 : sideBySide ? 199 : 190;
        int vitals = shortScreen ? 80 : 98;
        upperMinimum = style.dp(topHeight);

        LinearLayout cluster = style.column();
        tach = new Tachometer(context, style, units.get(Metric.RPM), () -> actions.metric(Metric.RPM));
        style.below(cluster, tach, 0, -2);
        LinearLayout primary = style.row();
        speed = new DashboardReadout(context, style, Metric.SPEED, units.get(Metric.SPEED), "SPEED", null, null,
                wide ? 93 : sideBySide ? 64 : 54, () -> actions.metric(Metric.SPEED));
        selector = new DashboardReadout(context, style, Metric.GEAR_SELECTOR, units.get(Metric.GEAR_SELECTOR),
                "SELECTOR", null, "Position only", wide ? 76 : 55, () -> actions.metric(Metric.GEAR_SELECTOR));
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
        boost = readout(style, units, actions, Metric.BOOST, "TURBO BOOST", null, "Scale unverified", valueSize);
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

    void useViewport(int available) {
        int height = Math.max(upperMinimum, available - lowerHeight);
        LayoutParams size = (LayoutParams) upper.getLayoutParams();
        if (size.height != height) { size.height = height; upper.setLayoutParams(size); }
    }

    void show(Frame frame, float peakSpeed, TemperatureSamples temperatures, long now, ShiftPattern.Cue shift,
              float selectorPosition) {
        tach.shiftLamp.show(shift);
        tach.show(frame.get(Metric.RPM));
        speed.show(frame.get(Metric.SPEED), false);
        selector.show(selectorPosition, false);
        boost.show(frame.get(Metric.BOOST), false);
        peak.show(peakSpeed, false);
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
            shiftLamp = new ShiftLamp(context, style);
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

        Sweep(Context context, DashStyle style) {
            super(context);
            this.style = style;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(float rpm) {
            int active = Float.isNaN(rpm) ? 0 : Math.round(SEGMENTS * Math.max(0, Math.min(1, rpm / PerformanceTelemetry.RPM_SCALE)));
            if (active != lit) { lit = active; invalidate(); }
        }

        @Override protected void onDraw(Canvas canvas) {
            float width = getWidth() / (float) SEGMENTS;
            float gap = Math.min(width * .28f, style.dp(3));
            for (int i = 0; i < SEGMENTS; i++) {
                ink.setColor(i < lit ? style.theme.accent : style.theme.track);
                float start = i * width;
                canvas.drawRect(start, getHeight() * .38f * (1 - (float) i / (SEGMENTS - 1)),
                        start + width - (i == SEGMENTS - 1 ? 0 : gap), getHeight(), ink);
            }
        }
    }
}

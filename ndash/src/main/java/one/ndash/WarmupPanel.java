// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TextView;


import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

final class WarmupPanel extends LinearLayout {
    static final int WINDOW_MS = 300_000;
    static final int INTERVAL_MS = 1000;
    private final Temperature oil, coolant;
    private final PerformanceHistory history;

    WarmupPanel(Context context, DashStyle style, DashboardUnits units, PerformanceHistory history, boolean narrow) {
        super(context);
        setOrientation(VERTICAL);
        this.history = history;
        style.below(this, style.title("LIVE TEMPERATURES", 19), 0, -2);
        style.below(this, style.label("Factory readings and trends, not a ready-to-drive indicator.", 15, style.theme.dim), 3, -2);
        oil = new Temperature(context, style, units.get(Metric.OIL_TEMP), history, Metric.OIL_TEMP, "Engine oil", narrow);
        coolant = new Temperature(context, style, units.get(Metric.COOLANT_TEMP), history, Metric.COOLANT_TEMP, "Coolant", narrow);
        LinearLayout row = style.row();
        style.share(row, oil, 1, 0, -1);
        style.share(row, coolant, 1, 8, -1);
        style.below(this, row, 10, -2);
        style.below(this, style.label("Up to 5 minutes while NDash is open. Missing samples leave a gap.", 14, style.theme.dim), 8, -2);
    }

    void show(TemperatureSamples samples, long now) {
        oil.update(samples.oil, now);
        coolant.update(samples.coolant, now);
    }

    void trend(long elapsed) {
        long since = 0;
        for (int i = 0; i < history.size(); i++) {
            long at = history.timeAt(i);
            if (elapsed - at > WINDOW_MS) continue;
            if (!Float.isNaN(history.valueAt(i, Metric.OIL_TEMP)) || !Float.isNaN(history.valueAt(i, Metric.COOLANT_TEMP))) {
                since = elapsed - at;
                break;
            }
        }
        // Keep both plots on the same time scale; expand in 10-second steps until full.
        int span = (int) Math.min(WINDOW_MS, Math.max(10_000, (since + 9999) / 10000 * 10000));
        oil.trend(elapsed, span);
        coolant.trend(elapsed, span);
    }

    private static final class Temperature extends LinearLayout {
        final GaugeViews.MiniTrace plot;
        private final Unit unit;
        private final TextView reading, state, period;
        private float previous = Float.POSITIVE_INFINITY;

        Temperature(Context context, DashStyle style, Unit unit, PerformanceHistory history, Metric metric, String title, boolean narrow) {
            super(context);
            this.unit = unit;
            setOrientation(VERTICAL);
            int padding = style.dp(narrow ? 11 : 19);
            setPadding(padding, padding, padding, padding);
            setBackground(style.box(style.theme.panel, style.theme.border));
            LinearLayout top = style.row();
            state = style.label("Not seen", 16, style.theme.dim);
            style.share(top, style.title(title, 23), 1, 0, -2);
            style.beside(top, state, 6);
            style.below(this, top, 0, -2);
            reading = style.number("—", narrow ? 42 : 64, style.theme.text);
            style.below(this, reading, 6, -2);
            style.below(this, style.rule(style.theme.border), 10, 1);
            plot = new GaugeViews.MiniTrace(context, style, history, metric, -50, 155);
            style.below(this, plot, 12, narrow ? 70 : 104);
            LinearLayout scale = style.row();
            period = style.label("−10 s", 15, style.theme.dim);
            style.share(scale, period, 1, 0, -2);
            style.beside(scale, style.label("Now", 15, style.theme.dim), 0);
            style.below(this, scale, 4, -2);
        }

        void update(TemperatureSamples.Reading sample, long now) {
            SignalHealth.State health = sample.state(now);
            float value = sample.display(now);
            if (Float.compare(value, previous) != 0) {
                previous = value;
                reading.setText(unit.displayWithUnit(value));
            }
            if (!TextUtils.equals(state.getText(), health.label)) state.setText(health.label);
        }

        void trend(long elapsed, int span) {
            plot.update(elapsed, span);
            String label = span == WINDOW_MS ? "−5 min" : "−" + span / 1000 + " s";
            if (!TextUtils.equals(period.getText(), label)) period.setText(label);
        }
    }
}

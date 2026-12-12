package one.ndash;

import android.content.Context;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Diagnostics are about sample availability. A live value does not imply known calibration. */
final class SignalPanel extends LinearLayout {
    static final long POLL_AGE_MS = 1500;
    private static final Metric[] POLLED = {Metric.SPEED, Metric.GEAR_SELECTOR, Metric.PEDAL_INPUT, Metric.BRAKE_INPUT,
            Metric.STEERING_ANGLE, Metric.BATTERY_CHARGE};
    private static final Metric[] ENGINE = {Metric.RPM, Metric.BOOST, Metric.OIL_TEMP, Metric.COOLANT_TEMP,
            Metric.G_LONGITUDINAL, Metric.G_LATERAL, Metric.POWER, Metric.TORQUE};
    private final List<Reading> readings = new ArrayList<>();
    private final TextView feed;
    private long previousUpdate = Long.MIN_VALUE;

    SignalPanel(Context context, DashStyle style, DashboardUnits units, boolean narrow, Runnable goToLogs,
                Runnable gearTools) {
        super(context);
        setOrientation(VERTICAL);
        LinearLayout top = style.row();
        feed = style.label("Checking factory feeds…", 15, style.theme.dim);
        style.share(top, feed, 1, 0, -2);
        style.beside(top, style.button("Compare boost from a log  ›", v -> goToLogs.run()), 6);
        style.below(this, top, 0, -2);
        style.below(this, style.button("Gear & volunteer report  ›", v -> gearTools.run()), 4, -2);
        style.below(this, style.label("Age is time since NDash last read a valid value. Live does not mean calibrated.", 15, style.theme.dim), 6, -2);

        LinearLayout sources = style.row();
        sources.setGravity(android.view.Gravity.TOP);
        LinearLayout poll = group(style, units, "FACTORY POLL", POLLED, false);
        LinearLayout callbacks = group(style, units, "N MODE CALLBACKS", ENGINE, true);
        LinearLayout unavailable = unavailable(style);
        if (narrow) {
            style.below(this, poll, 10, -2);
            style.below(this, callbacks, 7, -2);
            style.below(this, unavailable, 8, -2);
        } else {
            LinearLayout left = style.column();
            style.below(left, poll, 0, -2);
            style.below(left, unavailable, 7, -2);
            style.share(sources, left, 1, 0, -2);
            style.share(sources, callbacks, 1, 8, -2);
            style.below(this, sources, 9, -2);
        }
    }

    private LinearLayout unavailable(DashStyle style) {
        LinearLayout unavailable = style.panel(9);
        unavailable.addView(style.title("NO VERIFIED SOURCE ON THIS FIRMWARE", 16));
        LinearLayout pair = null;
        String[] labels = {"Actual engaged gear", "Drive mode / N Custom", "DCT fluid temperature", "Individual tire pressures"};
        for (int i = 0; i < labels.length; i++) {
            if (i % 2 == 0) { pair = style.row(); style.below(unavailable, pair, 4, -2); }
            style.share(pair, style.label(labels[i], 15, style.theme.dim), 1, i % 2 == 0 ? 0 : 5, -2);
        }
        return unavailable;
    }

    private LinearLayout group(DashStyle style, DashboardUnits units, String title, Metric[] channels, boolean fromEngine) {
        LinearLayout group = style.panel(9);
        group.addView(style.title(title, 17));
        style.below(group, style.rule(style.theme.border), 5, 1);
        for (Metric metric : channels) {
            LinearLayout row = style.row();
            String name = metric.label + (metric == Metric.BOOST ? " *" : "");
            style.share(row, style.label(name, 16, style.theme.text), 4, 0, -2);
            TextView value = style.number("—", 17, style.theme.text);
            style.share(row, value, 3, 6, -2);
            TextView health = style.label("Not seen", 15, style.theme.dim);
            style.share(row, health, 4, 6, -2);
            style.below(group, row, 3, 27);
            readings.add(new Reading(row, value, health, units.get(metric), metric, fromEngine));
        }
        if (fromEngine) style.below(group, style.label("* Boost scale unverified", 14, style.theme.dim), 3, -2);
        return group;
    }

    void show(long now, Frame hscan, SignalHealth polled, FactoryTelemetryFeed.Status carStatus, FactoryNModeFeed engine) {
        if (previousUpdate != Long.MIN_VALUE && now - previousUpdate < 200) return;
        previousUpdate = now;
        Frame motor = engine.readings(now);
        TemperatureSamples temperatures = engine.temperatureSamples();
        text(feed, carStatus.label + "  /  " + engine.status(motor, now));
        for (Reading row : readings) {
            Metric metric = row.metric;
            TemperatureSamples.Reading temp = temperatures.forMetric(metric);
            if (temp != null) {
                row.render(temp.state(now), now - temp.seenAt, temp.display(now));
                continue;
            }
            long seenAt = row.fromEngine ? engine.lastValidAt(metric) : polled.last(metric);
            float value = (row.fromEngine ? motor : hscan).get(metric);
            SignalHealth.State state = SignalHealth.state(value, seenAt, now, window(metric, row.fromEngine));
            row.render(state, now - seenAt, value);
        }
    }

    private static long window(Metric metric, boolean engine) {
        if (!engine) return POLL_AGE_MS;
        if (metric == Metric.G_LONGITUDINAL || metric == Metric.G_LATERAL) return GForceSignal.MAX_AGE_MS;
        return PerformanceTelemetry.ENGINE_SAMPLE_MAX_AGE_MS;
    }

    private static void text(TextView view, String value) {
        if (!TextUtils.equals(view.getText(), value)) view.setText(value);
    }

    private static final class Reading {
        final LinearLayout row;
        final TextView value, health;
        final Unit unit;
        final Metric metric;
        final boolean fromEngine;
        SignalHealth.State previous;
        Reading(LinearLayout row, TextView value, TextView health, Unit unit, Metric metric, boolean fromEngine) {
            this.row = row;
            this.value = value;
            this.health = health;
            this.unit = unit;
            this.metric = metric;
            this.fromEngine = fromEngine;
        }
        void render(SignalHealth.State state, long age, float sample) {
            if (state != previous) { row.setContentDescription(metric.label + " · " + state.label); previous = state; }
            text(value, state == SignalHealth.State.LIVE || state == SignalHealth.State.HELD ? unit.displayWithUnit(sample) : "—");
            text(health, state.label + (state == SignalHealth.State.UNSEEN ? "" : " · " + (age < 10_000 ? DashTime.seconds(age) : DashTime.elapsed(age))));
        }
    }
}

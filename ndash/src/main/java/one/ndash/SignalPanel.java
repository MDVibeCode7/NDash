// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import one.ndash.FeedHealth.Feed;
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
    private final List<FeedRow> feedRows = new ArrayList<>();
    private final TextView feed;
    private long previousUpdate = Long.MIN_VALUE;
    private boolean gHidden;

    SignalPanel(Context context, DashStyle style, DashboardUnits units, boolean narrow, Runnable goToLogs,
                Runnable advancedLogs) {
        super(context);
        setOrientation(VERTICAL);
        feed = style.label("Checking factory feeds…", 15, style.theme.dim);
        Button boost = style.button("Compare boost from a log  ›", v -> goToLogs.run());
        Button gear = style.button("Advanced Logs V10  ›", v -> advancedLogs.run());
        if (narrow) {
            style.below(this, feed, 0, -2);
            style.below(this, boost, 5, -2);
            style.below(this, gear, 4, -2);
        } else {
            LinearLayout top = style.row();
            style.share(top, feed, 1, 0, -2);
            style.beside(top, boost, 6);
            style.beside(top, gear, 6);
            style.below(this, top, 0, -2);
        }
        style.below(this, feedHealth(style, narrow), 7, -2);
        style.below(this, style.label("Oil and coolant age separately. Held = last valid value, not a live reading. Cold oil uses live readings only.", 15, style.theme.dim), 6, -2);

        LinearLayout poll = group(style, units, "FACTORY POLL", POLLED, false);
        LinearLayout callbacks = group(style, units, "N MODE CALLBACKS", ENGINE, true);
        LinearLayout unavailable = unavailable(style);
        if (narrow) {
            style.below(this, poll, 10, -2);
            style.below(this, callbacks, 7, -2);
            style.below(this, unavailable, 8, -2);
        } else {
            LinearLayout sources = style.row();
            sources.setGravity(Gravity.TOP);
            LinearLayout left = style.column();
            style.below(left, poll, 0, -2);
            style.below(left, unavailable, 7, -2);
            style.share(sources, left, 1, 0, -2);
            style.share(sources, callbacks, 1, 8, -2);
            style.below(this, sources, 9, -2);
        }
    }

    private LinearLayout feedHealth(DashStyle style, boolean narrow) {
        LinearLayout panel = style.panel(9);
        panel.addView(style.title("SIGNAL HEALTH", 17));
        LinearLayout table = style.column();
        feedLine(style, table, "Feed", style.title("Avg Hz", 15), style.title("Age", 15), "Limit", style.title("Gaps", 15));
        style.below(table, style.rule(style.theme.border), 4, 1);
        feedRows.add(new FeedRow(style, table, Feed.HSCAN, "HSCAN"));
        feedRows.add(new FeedRow(style, table, Feed.POWER, "Power"));
        feedRows.add(new FeedRow(style, table, Feed.GEAR, "Gear"));
        feedRows.add(new FeedRow(style, table, Feed.TEMPERATURE, "Temps"));
        feedRows.add(new FeedRow(style, table, Feed.CHASSIS, "Chassis"));
        feedRows.add(new FeedRow(style, table, Feed.MODE, "Mode"));
        TextView guide = style.label("Avg Hz: valid polls or callbacks per second since each feed’s first update this session. "
                + "Rates need two updates. Age: time since the latest.\nA pause counts as one gap when it reaches the limit. "
                + "Mode is event-driven, so gaps don’t apply.", 15, style.theme.dim);
        if (narrow) {
            style.below(panel, table, 0, -2);
            style.below(panel, guide, 7, -2);
        } else {
            LinearLayout body = style.row();
            style.share(body, table, 3, 0, -2);
            style.share(body, guide, 2, 24, -2);
            style.below(panel, body, 0, -2);
        }
        return panel;
    }

    private static void feedLine(DashStyle style, LinearLayout table, String name, TextView rate, TextView age,
                                 String limit, TextView gaps) {
        LinearLayout row = style.row();
        TextView threshold = style.label(limit, 15, style.theme.dim);
        rate.setGravity(Gravity.END);
        age.setGravity(Gravity.END);
        threshold.setGravity(Gravity.END);
        gaps.setGravity(Gravity.END);
        style.share(row, style.title(name, 15), 5, 0, -2);
        style.share(row, rate, 4, 4, -2);
        style.share(row, age, 5, 4, -2);
        style.share(row, threshold, 4, 4, -2);
        style.share(row, gaps, 3, 4, -2);
        style.below(table, row, 4, -2);
    }

    private static final class FeedRow {
        final Feed source;
        final TextView rate, age, gaps;

        FeedRow(DashStyle style, LinearLayout table, Feed source, String name) {
            this.source = source;
            rate = new FittedDigits(table.getContext(), 15, style.theme.text);
            age = new FittedDigits(table.getContext(), 15, style.theme.text);
            gaps = new FittedDigits(table.getContext(), 15, style.theme.text);
            feedLine(style, table, name, rate, age, source.gapMs == 0 ? "n/a" : duration(source.gapMs), gaps);
        }

        void render(FeedHealth.Snapshot s) {
            text(rate, Double.isNaN(s.hz) ? "—" : s.hz < 0.01 ? "<0.01"
                    : String.format(Locale.CANADA, s.hz < 1 ? "%.2f" : "%.1f", s.hz));
            text(age, s.count == 0 ? "—" : duration(s.ageMs));
            text(gaps, s.gaps < 0 ? "n/a" : s.count == 0 ? "—" : Long.toString(s.gaps));
        }

        private static String duration(long ms) {
            if (ms < 1000) return ms + " ms";
            if (ms < 60_000) return DashTime.seconds(ms - ms % 100); // Don't round up to the gap limit.
            if (ms < 3_600_000) return ms / 60_000 + "m " + ms / 1000 % 60 + "s";
            return ms / 3_600_000 + "h " + ms / 60_000 % 60 + "m";
        }
    }

    private LinearLayout unavailable(DashStyle style) {
        LinearLayout unavailable = style.panel(9);
        unavailable.addView(style.title("NO VERIFIED SOURCE ON THIS FIRMWARE", 16));
        style.below(unavailable, style.label("Actual engaged gear · DCT fluid temperature · Individual tire pressures",
                15, style.theme.dim), 4, -2);
        return unavailable;
    }

    private LinearLayout group(DashStyle style, DashboardUnits units, String title, Metric[] channels, boolean fromEngine) {
        LinearLayout group = style.panel(9);
        group.addView(style.title(title, 17));
        style.below(group, style.rule(style.theme.border), 5, 1);
        for (Metric metric : channels) {
            LinearLayout row = style.row();
            style.share(row, style.label(metric.label, 16, style.theme.text), 4, 0, -2);
            TextView value = new FittedDigits(getContext(), 17, style.theme.text);
            style.share(row, value, 3, 6, -2);
            TextView health = style.label("Not seen", 15, style.theme.dim);
            style.share(row, health, 4, 6, -2);
            row.setMinimumHeight(style.dp(27));
            style.below(group, row, 3, -2);
            readings.add(new Reading(row, value, health, units.get(metric), metric, fromEngine));
        }
        return group;
    }

    void show(long now, Frame hscan, SignalHealth polled, FactoryTelemetryFeed.Status carStatus,
              FactoryNModeFeed engine, FeedHealth feeds, BatteryCharge.Reading charge, boolean hideG) {
        // A stop transition updates just the G rows without postponing the next full refresh.
        boolean fullUpdate = previousUpdate == Long.MIN_VALUE || now - previousUpdate >= 200;
        if (!fullUpdate && hideG == gHidden) return;
        gHidden = hideG;
        Frame motor = engine.readings(now);
        TemperatureSamples temperatures = engine.temperatureSamples();
        if (fullUpdate) {
            previousUpdate = now;
            String recovery = engine.recoveryStatus();
            text(feed, carStatus.label + "  /  " + engine.status(motor, now) + (recovery.isEmpty() ? "" : "\n" + recovery));
            for (FeedRow row : feedRows) row.render(feeds.snapshot(row.source, now));
        }
        for (Reading row : readings) {
            Metric metric = row.metric;
            boolean gAxis = isGAxis(metric);
            if (!fullUpdate && !gAxis) continue;
            if (metric == Metric.BATTERY_CHARGE) {
                if (charge == null) row.render(SignalHealth.State.MISSING, -1, Float.NaN);
                else row.render(SignalHealth.State.LIVE, now - charge.at, charge.percent);
                continue;
            }
            TemperatureSamples.Reading temp = temperatures.forMetric(metric);
            if (temp != null) {
                row.render(temp.state(now), now - temp.seenAt, temp.display(now));
                continue;
            }
            long seenAt = row.fromEngine ? engine.lastValidAt(metric) : polled.last(metric);
            float value = (row.fromEngine ? motor : hscan).get(metric);
            SignalHealth.State state = SignalHealth.state(value, seenAt, now, window(metric, row.fromEngine));
            row.render(state, now - seenAt, hideG && gAxis ? Float.NaN : value);
        }
    }

    private static boolean isGAxis(Metric metric) {
        return metric == Metric.G_LONGITUDINAL || metric == Metric.G_LATERAL;
    }

    private static long window(Metric metric, boolean engine) {
        if (!engine) return POLL_AGE_MS;
        if (isGAxis(metric)) return GForceSignal.MAX_AGE_MS;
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
            text(health, state.label + (state == SignalHealth.State.UNSEEN || age < 0 ? "" : " · " + (age < 10_000 ? DashTime.seconds(age) : DashTime.elapsed(age))));
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** UI-thread state shared by every My Dash tile. No vehicle requests, timers or disk access here. */
final class MyDashData {
    private static final Gauge[] GAUGES = Gauge.values();
    private static final Readout[] SELECTORS = Readout.values();
    private static final int SAMPLES = 48;
    private static final int STEP = PerformanceHistory.SAMPLE_INTERVAL_MS;
    private static final float MISSING = Float.NaN;
    private final DashboardUnits units;
    // Separate from the shared Street/Track highs. Reset with the rest of My Dash, including while hidden.
    final Timeline.Peaks pagePeaks = new Timeline.Peaks();
    private final float[] values = new float[GAUGES.length];
    private final float[] highs = new float[GAUGES.length], lows = new float[GAUGES.length];
    private final float[][] trace = new float[SAMPLES][GAUGES.length];
    private final boolean[] held = new boolean[GAUGES.length];
    private final Unit[] displayed = new Unit[GAUGES.length];
    private long lastSample = -1, revision;
    private int next, count;
    private boolean boostEstimated, boostLowEstimated, boostHighEstimated;
    private int boostTraceRemaining;

    MyDashData(DashboardUnits units) {
        this.units = units;
        Arrays.fill(values, MISSING);
        clearPeaks();
        for (Gauge g : GAUGES) displayed[g.ordinal()] = selectedUnit(g);
    }

    // Mirror SelectorReadout: only OFF falls through.
    static Readout displayedSelector(Readout main, Sample preview) {
        return preview == Sample.OFF ? main : preview.readout;
    }

    // Supplied Frame contains fresh values only. A stale HSCAN round is stripped by the caller
    // independently of temperatures, the power callback and the two G axes.
    void update(Frame fresh, TemperatureSamples temperatures, long now, Readout selector) {
        update(fresh, temperatures, now, selector, false);
    }

    void update(Frame fresh, TemperatureSamples temperatures, long now, Readout selector, boolean estimatedBoost) {
        if (fresh == null) fresh = PerformanceTelemetry.vehicleUnavailable();
        pagePeaks.add(now, fresh);
        boolean sample = lastSample < 0 || now - lastSample >= STEP;
        if (sample && lastSample >= 0 && now - lastSample > 3L * STEP) next = count = boostTraceRemaining = 0;
        for (Gauge g : GAUGES) {
            int i = g.ordinal();
            Unit u = selectedUnit(g);
            if (displayed[i] != u) { displayed[i] = u; revision++; }
            if (g.saved()) continue;
            float x = freshValue(g, fresh, selector);
            if (Float.isInfinite(x)) x = MISSING;
            if (g == Gauge.BOOST) boostEstimated = estimatedBoost && !Float.isNaN(x);
            if (sample && g.numeric()) trace[next][i] = x;
            if (g.numeric() && !Float.isNaN(x)) {
                if (Float.isNaN(lows[i]) || x < lows[i]) {
                    lows[i] = x;
                    if (g == Gauge.BOOST) boostLowEstimated = boostEstimated;
                    revision++;
                }
                if (Float.isNaN(highs[i]) || x > highs[i]) {
                    highs[i] = x;
                    if (g == Gauge.BOOST) boostHighEstimated = boostEstimated;
                    revision++;
                }
            }
            // LAST is a display substitution, never a peak, temperature difference or history point.
            held[i] = false;
            if (Float.isNaN(x) && temperatures != null && (g == Gauge.OIL || g == Gauge.COOLANT)) {
                TemperatureSamples.Reading last = temperatures.forMetric(metric(g));
                if (last.state(now) == SignalHealth.State.HELD) {
                    x = last.display(now);
                    held[i] = true;
                }
            }
            values[i] = x;
        }
        // The trace and extrema above retain the measured axes. Only the live
        // digits and scope are blank when the current speed confirms a stop.
        if (fresh.stoppedForGDisplay()) {
            values[Gauge.LAT_G.ordinal()] = MISSING;
            values[Gauge.LONG_G.ordinal()] = MISSING;
            values[Gauge.COMBINED_G.ordinal()] = MISSING;
        }
        if (sample) {
            // The newest estimated point leaves the ring after SAMPLES more writes, including gaps.
            boostTraceRemaining = boostEstimated ? SAMPLES : Math.max(0, boostTraceRemaining - 1);
            next = (next + 1) % SAMPLES;
            count = Math.min(count + 1, SAMPLES);
            lastSample = now;
            revision++;
        }
    }

    private static Metric metric(Gauge g) {
        switch (g) {
            case SPEED: case FINISH_QUARTER: return Metric.SPEED;
            case RPM: return Metric.RPM;
            case BOOST: return Metric.BOOST;
            case OIL: case TEMP_DELTA: return Metric.OIL_TEMP;
            case COOLANT: return Metric.COOLANT_TEMP;
            case LAT_G: case COMBINED_G: return Metric.G_LATERAL;
            case LONG_G: return Metric.G_LONGITUDINAL;
            case PEDAL: return Metric.PEDAL_INPUT;
            case BRAKE: return Metric.BRAKE_INPUT;
            case STEERING: return Metric.STEERING_ANGLE;
            case CHARGE: return Metric.BATTERY_CHARGE;
            case POWER: return Metric.POWER;
            case TORQUE: return Metric.TORQUE;
            default: return null; // saved durations and qualified DCT labels are not live metrics
        }
    }

    private static float freshValue(Gauge g, Frame frame, Readout selector) {
        switch (g) {
            case DCT: return selector == null || selector == Readout.UNAVAILABLE ? MISSING : selector.ordinal() - 1;
            case COMBINED_G: return (float) Math.hypot(frame.get(Metric.G_LATERAL), frame.get(Metric.G_LONGITUDINAL));
            case TEMP_DELTA: return frame.get(Metric.OIL_TEMP) - frame.get(Metric.COOLANT_TEMP);
            default: return frame.get(metric(g));
        }
    }

    private Unit selectedUnit(Gauge g) {
        Metric channel = metric(g);
        return channel == null ? null : units.get(channel);
    }

    private static Readout selector(float raw) {
        return raw >= 0 && raw < SELECTORS.length - 1 && raw == (int)raw
                ? SELECTORS[(int)raw + 1] : Readout.UNAVAILABLE;
    }

    String number(Gauge g, float raw) {
        if (Float.isNaN(raw) || Float.isInfinite(raw)) return PerformanceTelemetry.UNAVAILABLE;
        if (g == Gauge.DCT) return selector(raw).label;
        Unit unit = displayed[g.ordinal()];
        if (unit == null) return String.format(Locale.CANADA, "%.2f", raw);
        if (g == Gauge.TEMP_DELTA && unit == Unit.FAHRENHEIT) return Long.toString(Math.round(raw * 1.8));
        return unit.display(raw);
    }

    String unit(Gauge g) {
        Unit unit = displayed[g.ordinal()];
        return unit != null ? unit.label : g == Gauge.DCT ? "" : "s";
    }

    String title(Gauge g) {
        if (g == Gauge.DCT) return selector(value(g)).dctCaption();
        return g.label;
    }

    float value(Gauge g) { return values[g.ordinal()]; }
    boolean held(Gauge g) { return held[g.ordinal()]; }
    float low(Gauge g) { return lows[g.ordinal()]; }
    float high(Gauge g) { return highs[g.ordinal()]; }
    boolean boostEstimated() { return boostEstimated; }
    boolean boostLowEstimated() { return boostLowEstimated; }
    boolean boostHighEstimated() { return boostHighEstimated; }
    boolean boostTraceHasEstimates() { return boostTraceRemaining > 0; }
    int count() { return count; }
    long revision() { return revision; }
    float history(Gauge g, int index) {
        if (index < 0 || index >= count || !g.numeric()) return MISSING;
        return trace[(next + SAMPLES - count + index) % SAMPLES][g.ordinal()];
    }

    void disconnect() {
        for (Gauge g : GAUGES) if (!g.saved()) values[g.ordinal()] = MISSING;
        Arrays.fill(held, false);
        boostEstimated = false;
        next = count = boostTraceRemaining = 0;
        lastSample = -1;
        revision++;
    }

    // A My Dash reset must not change Street, Track, live review or any saved file.
    void clearPeaks() {
        pagePeaks.clear();
        Arrays.fill(lows, MISSING);
        Arrays.fill(highs, MISSING);
        boostLowEstimated = boostHighEstimated = false;
        revision++;
    }

    /** RunHistory.list supplies newest first. Never combine one run's time with another's split. */
    void runs(List<RunHistory.Entry> entries) {
        for (Gauge g : GAUGES) if (g.saved()) values[g.ordinal()] = MISSING;
        boolean distance = false;
        for (RunHistory.Entry e : entries) {
            if (e.elapsedMs <= 0) continue;
            float seconds = e.elapsedMs / 1000f;
            if (!distance && e.target.distance()) {
                distance = true;
                if (e.feet60Ms > 0) values[Gauge.LAST_60FT.ordinal()] = e.feet60Ms / 1000f;
            }
            switch (e.target) {
                case MPH_60: record(Gauge.LAST_60, Gauge.BEST_60, seconds); break;
                case KMH_100: record(Gauge.LAST_100, Gauge.BEST_100, seconds); break;
                case MILE_8:
                    if (Float.isNaN(value(Gauge.LAST_EIGHTH))) values[Gauge.LAST_EIGHTH.ordinal()] = seconds;
                    break;
                case MILE_4:
                    if (Float.isNaN(value(Gauge.LAST_QUARTER)) && PerformanceTelemetry.isSpeedSample(e.finishKmh)) {
                        values[Gauge.FINISH_QUARTER.ordinal()] = e.finishKmh;
                    }
                    record(Gauge.LAST_QUARTER, Gauge.BEST_QUARTER, seconds);
                    break;
            }
        }
        revision++;
    }

    private void record(Gauge last, Gauge best, float seconds) {
        if (Float.isNaN(value(last))) values[last.ordinal()] = seconds;
        if (Float.isNaN(value(best)) || seconds < value(best)) values[best.ordinal()] = seconds;
    }
}

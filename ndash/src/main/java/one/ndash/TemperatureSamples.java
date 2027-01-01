// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.SignalHealth.State;

/** Separate the current data written to logs from last-known values shown to the driver. */
final class TemperatureSamples {
    private static final long FRESH_MS = 10_000;
    private static final long HOLD_UNTIL_MS = 30_000;
    private static final Metric[] CHANNELS = {Metric.OIL_TEMP, Metric.COOLANT_TEMP};
    static final TemperatureSamples EMPTY = new TemperatureSamples(-1, Reading.EMPTY, Reading.EMPTY);

    final Reading oil, coolant;
    private final long packetAt;

    private TemperatureSamples(long packetAt, Reading oil, Reading coolant) {
        this.packetAt = packetAt;
        this.oil = oil;
        this.coolant = coolant;
    }

    // Carry only displayable values. Original receipt times still govern each expiry;
    // no packet, fresh frame or recovery evidence is created for the new session.
    TemperatureSamples forResume(long now) {
        Reading a = oil.held(now), b = coolant.held(now);
        return a == Reading.EMPTY && b == Reading.EMPTY ? EMPTY : new TemperatureSamples(-1, a, b);
    }

    TemperatureSamples accept(Frame frame, long now) {
        if (now < 0 || now < packetAt) return this;
        return new TemperatureSamples(now, oil.accept(frame.get(Metric.OIL_TEMP), now), coolant.accept(frame.get(Metric.COOLANT_TEMP), now));
    }

    // These snapshots are never handed to the factory receiver or retained after adapter loss.
    static TemperatureSamples fromAdapter(float oil, long oilAt, float coolant, long coolantAt) {
        return new TemperatureSamples(-1, Reading.EMPTY.accept(oil, oilAt), Reading.EMPTY.accept(coolant, coolantAt));
    }

    TemperatureSamples fillMissing(TemperatureSamples adapter, long now) {
        Reading a = oil.state(now) != State.LIVE && adapter.oil.state(now) == State.LIVE ? adapter.oil : oil;
        Reading b = coolant.state(now) != State.LIVE && adapter.coolant.state(now) == State.LIVE ? adapter.coolant : coolant;
        return a == oil && b == coolant ? this : new TemperatureSamples(-1, a, b);
    }

    Reading forMetric(Metric metric) {
        if (metric == Metric.OIL_TEMP) return oil;
        if (metric == Metric.COOLANT_TEMP) return coolant;
        return null;
    }

    Frame freshFrame(long now) {
        float a = oil.fresh(now), b = coolant.fresh(now);
        return Float.isNaN(a) && Float.isNaN(b) ? PerformanceTelemetry.vehicleUnavailable()
                : Frame.fromValues(CHANNELS, new float[]{a, b});
    }

    static final class Reading {
        private static final Reading EMPTY = new Reading(Float.NaN, -1, false);
        private final float value;
        final long seenAt;
        private final boolean latestValid;

        private Reading(float value, long seenAt, boolean latestValid) {
            this.value = value;
            this.seenAt = seenAt;
            this.latestValid = latestValid;
        }

        private Reading held(long now) {
            if (Float.isNaN(display(now))) return EMPTY;
            return latestValid ? new Reading(value, seenAt, false) : this;
        }

        private Reading accept(float sample, long now) {
            if (Float.isNaN(sample)) return latestValid ? new Reading(value, seenAt, false) : this;
            return new Reading(sample, now, true);
        }

        State state(long now) {
            if (seenAt < 0 || seenAt > now) return State.UNSEEN;
            long age = now - seenAt;
            if (age >= HOLD_UNTIL_MS) return State.STALE;
            return latestValid && age < FRESH_MS ? State.LIVE : State.HELD;
        }

        float display(long now) {
            State state = state(now);
            return state == State.LIVE || state == State.HELD ? value : Float.NaN;
        }

        private float fresh(long now) { return state(now) == State.LIVE ? value : Float.NaN; }
    }
}

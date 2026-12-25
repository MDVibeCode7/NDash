// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** The age is since an app observation, not a measurement of ECU latency. */
final class SignalHealth {
    enum State {
        UNSEEN("Not seen"), LIVE("Live"), HELD("Last known"), MISSING("Missing"), STALE("Stale");
        final String label;
        State(String label) { this.label = label; }
    }

    private static final Metric[] CHANNELS = Metric.values();
    private final long[] seen = new long[CHANNELS.length];

    SignalHealth() { clear(); }
    void clear() { Arrays.fill(seen, -1); }

    void observe(Metric metric, float value, long at) {
        int slot = metric.ordinal();
        if (at >= 0 && at > seen[slot] && finite(value)) seen[slot] = at;
    }

    void observe(Frame readings, long at) {
        for (Metric metric : CHANNELS) observe(metric, readings.get(metric), at);
    }

    long last(Metric metric) { return seen[metric.ordinal()]; }

    static State state(float value, long seenAt, long now, long maxAge) {
        if (seenAt < 0 || seenAt > now) return State.UNSEEN;
        if (now - seenAt >= maxAge) return State.STALE;
        return finite(value) ? State.LIVE : State.MISSING;
    }

    private static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }
}

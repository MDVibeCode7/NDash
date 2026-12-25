// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Local delivery statistics, not a sensor clock. Timestamps are elapsedRealtime milliseconds. */
final class FeedHealth {
    enum Feed {
        HSCAN(1500), POWER(PerformanceTelemetry.ENGINE_SAMPLE_MAX_AGE_MS), GEAR(ConfirmedDctSelector.DISPLAY_AGE_MS),
        TEMPERATURE(30_000), // TemperatureSamples expires a held reading at this age.
        CHASSIS(GForceSignal.MAX_AGE_MS), MODE(0); // Mode changes are events, not a heartbeat.

        final long gapMs;
        Feed(long gapMs) { this.gapMs = gapMs; }
    }

    private static final class Counter {
        long first, last, count, closedGaps;
    }

    static final class Snapshot {
        final long count, ageMs, gaps;
        final double hz;

        private Snapshot(Feed f, Counter c, long now) {
            count = c.count;
            ageMs = count == 0 ? -1 : now - c.last;
            // Only observe closes a gap. Reading during silence never advances the counter.
            gaps = f.gapMs == 0 ? -1 : c.closedGaps + (ageMs >= f.gapMs ? 1 : 0);
            // The first receipt starts the clock. Include the quiet tail up to this read.
            hz = count < 2 || now <= c.first ? Double.NaN : (count - 1) * 1000.0 / (now - c.first);
        }
    }

    private final Counter[] counters = new Counter[Feed.values().length];

    FeedHealth() {
        for (int i = 0; i < counters.length; i++) counters[i] = new Counter();
    }

    synchronized void reset() {
        for (Counter c : counters) c.first = c.last = c.count = c.closedGaps = 0;
    }

    synchronized void observe(Feed f, long at) {
        Counter c = counters[f.ordinal()];
        if (at < c.last) return; // Equal milliseconds can represent distinct callbacks.
        if (c.count == 0) c.first = at;
        else if (f.gapMs > 0 && at - c.last >= f.gapMs) c.closedGaps++;
        c.last = at;
        c.count++;
    }

    synchronized Snapshot snapshot(Feed f, long now) {
        Counter c = counters[f.ordinal()];
        // A new receipt can race the frame timestamp.
        return new Snapshot(f, c, Math.max(now, c.last));
    }
}

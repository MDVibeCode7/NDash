// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Bounded history of displayed dashboard samples for the rolling graphs. */
final class PerformanceHistory implements Timeline {
    static final int WINDOW_MS = 20000;
    static final int SAMPLE_INTERVAL_MS = 125;
    final int windowMs, intervalMs;
    private final Frame[] samples;
    private final long[] timestamps;
    private int next;
    private int size;

    PerformanceHistory() { this(WINDOW_MS, SAMPLE_INTERVAL_MS); }

    PerformanceHistory(int windowMs, int intervalMs) {
        this.windowMs = windowMs;
        this.intervalMs = intervalMs;
        int capacity = windowMs / intervalMs + 2;
        samples = new Frame[capacity];
        timestamps = new long[capacity];
    }

    void add(long now, Frame frame) {
        long cutoff = now - windowMs;
        // Samples arrive in timestamp order, so expiration only removes a prefix.
        while (size > 0) {
            int oldest = slot(0);
            if (timestamps[oldest] >= cutoff) break;
            samples[oldest] = null;
            size--;
        }
        timestamps[next] = now;
        samples[next] = frame;
        next = (next + 1) % samples.length;
        size = Math.min(size + 1, samples.length);
    }

    void clear() {
        Arrays.fill(samples, null);
        next = 0;
        size = 0;
    }

    @Override public int size() { return size; }
    @Override public long timeAt(int index) { return timestamps[slot(index)]; }
    @Override public float valueAt(int index, Metric metric) { return samples[slot(index)].get(metric); }

    SessionLog.Data snapshot(long minTime) {
        SessionLog.Data result = new SessionLog.Data();
        for (int i = lowerBound(minTime); i < size; i++) {
            int slot = slot(i);
            result.add(new SessionLog.Sample(timestamps[slot], samples[slot]));
        }
        return result;
    }

    private int slot(int index) { return (next + samples.length - size + index) % samples.length; }
}

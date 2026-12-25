// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.PerformanceTelemetry.Metric;

final class TraceAlignment {
    static Timeline shifted(Timeline source, long offsetMs) {
        if (offsetMs == 0) return source;
        return new Timeline() {
            @Override public int size() { return source.size(); }
            @Override public long timeAt(int index) { return source.timeAt(index) + offsetMs; }
            @Override public float valueAt(int index, Metric metric) { return source.valueAt(index, metric); }
        };
    }

    /** A shared-time cursor. Don't extend a trace or draw through missing/old data. */
    static float at(Timeline source, Metric metric, long time) {
        if (source == null || source.size() == 0 || time < source.timeAt(0)
                || time > source.timeAt(source.size() - 1)) return Float.NaN;
        int nearest = source.nearestIndex(time);
        long when = source.timeAt(nearest);
        if (when == time) {
            float value = source.valueAt(nearest, metric);
            return finite(value) ? value : Float.NaN;
        }
        int before = when < time ? nearest : nearest - 1;
        int after = before + 1;
        long start = source.timeAt(before), span = source.timeAt(after) - start;
        float first = source.valueAt(before, metric), last = source.valueAt(after, metric);
        if (span > Timeline.BREAK_MS || !finite(first) || !finite(last)) return Float.NaN;
        return first + (last - first) * (time - start) / span;
    }

    private static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }
    private TraceAlignment() {}
}

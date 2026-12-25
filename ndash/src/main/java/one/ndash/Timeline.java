// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

interface Timeline {
    int BREAK_MS = 750;

    int size();
    long timeAt(int index);
    float valueAt(int index, Metric metric);

    default int lowerBound(long time) { return bound(time, false); }
    default int upperBound(long time) { return bound(time, true); }

    default int bound(long time, boolean afterEqual) {
        int left = 0, right = size();
        while (left < right) {
            int middle = (left + right) >>> 1;
            long at = timeAt(middle);
            if (at < time || (afterEqual && at == time)) left = middle + 1;
            else right = middle;
        }
        return left;
    }

    /** Find the closest timestamp, without pretending that a gap contained a reading. */
    default int nearestIndex(long time) {
        if (size() == 0) return -1;
        int left = Math.min(size() - 1, lowerBound(time));
        return left > 0 && time - timeAt(left - 1) <= timeAt(left) - time ? left - 1 : left;
    }

    final class Peaks {
        private static final Metric[] METRICS = Metric.values();
        private final float[] highs = new float[METRICS.length];
        private final float[] lows = new float[METRICS.length];
        private final long[] highTimes = new long[METRICS.length];

        Peaks() { clear(); }

        void clear() {
            Arrays.fill(highs, Float.NaN);
            Arrays.fill(lows, Float.NaN);
            Arrays.fill(highTimes, -1);
        }

        void add(long millis, Frame values) {
            for (Metric metric : METRICS) {
                if (!metric.numeric()) continue;
                int slot = metric.ordinal();
                float sample = values.get(metric);
                if (Float.isNaN(sample) || Float.isInfinite(sample)) continue;
                if (Float.isNaN(lows[slot]) || sample < lows[slot]) lows[slot] = sample;
                if (Float.isNaN(highs[slot]) || sample > highs[slot]) {
                    highs[slot] = sample;
                    highTimes[slot] = millis;
                }
            }
        }

        Peaks copy() {
            Peaks copy = new Peaks();
            System.arraycopy(highs, 0, copy.highs, 0, highs.length);
            System.arraycopy(lows, 0, copy.lows, 0, lows.length);
            System.arraycopy(highTimes, 0, copy.highTimes, 0, highTimes.length);
            return copy;
        }

        float high(Metric metric) { return highs[metric.ordinal()]; }
        float low(Metric metric) { return lows[metric.ordinal()]; }
        long at(Metric metric) { return highTimes[metric.ordinal()]; }
    }
}

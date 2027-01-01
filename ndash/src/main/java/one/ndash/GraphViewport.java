// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** A time window over an immutable review, independent of view pixels and recording. */
final class GraphViewport {
    private static final long MIN_SPAN_MS = 1000;
    private final long start, end, minSpan;
    private long from, to;

    GraphViewport(long start, long end) {
        this.start = from = start;
        this.end = to = Math.max(end, start + SessionLog.SAMPLE_MS);
        minSpan = Math.min(MIN_SPAN_MS, span());
    }

    long from() { return from; }
    long to() { return to; }
    long span() { return to - from; }
    boolean isFull() { return from == start && to == end; }
    boolean canZoomIn() { return span() > minSpan; }
    boolean canPan(int direction) { return direction < 0 ? from > start : to < end; }
    boolean contains(long time) { return time >= from && time <= to; }

    long timeAt(double position) { return from + Math.round(span() * fraction(position)); }

    /** Move the time beneath an old touch centroid to the new centroid as the span changes. */
    boolean zoom(double spanRatio, double oldPosition, double newPosition) {
        if (!(spanRatio > 0) || Double.isInfinite(spanRatio)) return false;
        long width = Math.max(minSpan, Math.min(end - start, Math.round(span() * spanRatio)));
        return place(timeAt(oldPosition) - Math.round(width * fraction(newPosition)), width);
    }

    boolean pan(long delta) {
        long offset = Math.max(start - from, Math.min(end - to, delta));
        return offset != 0 && place(from + offset, span());
    }

    boolean reset() { return place(start, end - start); }

    // Copy the interval, not the mutable viewport owned by the old graph's controls.
    void restoreWindow(GraphViewport previous) {
        if (start == previous.start && end == previous.end) place(previous.from, previous.span());
    }

    int nearest(Timeline series, long time) {
        int first = series.lowerBound(from), last = series.upperBound(to) - 1;
        if (first > last) return -1;
        return Math.max(first, Math.min(last, series.nearestIndex(Math.max(from, Math.min(to, time)))));
    }

    private boolean place(long left, long width) {
        long next = Math.max(start, Math.min(end - width, left));
        if (next == from && next + width == to) return false;
        from = next;
        to = next + width;
        return true;
    }

    private static double fraction(double position) {
        return Double.isNaN(position) ? .5 : Math.max(0, Math.min(1, position));
    }
}
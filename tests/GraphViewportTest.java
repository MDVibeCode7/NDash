package one.ndash;

import java.util.Collections;

import static one.ndash.NDashSettingsTest.require;

/** Scrubbing and navigation must operate on actual time and rows, not on pixel buckets. */
final class GraphViewportTest {
    public static void main(String[] args) {
        zoomAndPanStayInsideSnapshot();
        twoFingerMotionKeepsItsTimeAnchor();
        cursorAndTimeLabelsKeepOriginalPrecision();
        System.out.println("PASS: graph zoom and pan bounds, actual samples, millisecond cursor and untouched two-hour logs.");
    }

    private static void zoomAndPanStayInsideSnapshot() {
        GraphViewport graph = new GraphViewport(900000, 2700000);
        require(graph.isFull() && graph.canZoomIn() && !graph.canPan(-1) && !graph.canPan(1), "open shows the entire snapshot");
        require(graph.zoom(.5, .75, .75) && graph.span() == 900000 && graph.timeAt(.75) == 2250000, "zoom keeps the sample under the anchor");
        require(graph.pan(-Long.MAX_VALUE) && graph.from() == 900000 && graph.canPan(1), "left edge clamps");
        require(graph.pan(Long.MAX_VALUE) && graph.to() == 2700000 && !graph.canPan(1), "right edge clamps");
        require(!graph.zoom(Double.NaN, .5, .5), "invalid pinch does not move the view");
        require(graph.zoom(.000001, 1, 1) && graph.span() == 1000 && graph.to() == 2700000, "zoom can isolate one second but never less");
        require(!graph.canZoomIn() && !graph.zoom(.01, .5, .5), "the minimum does not shrink or jitter");
        require(graph.reset() && graph.isFull() && !graph.reset(), "full span restored exactly");
        GraphViewport empty = new GraphViewport(611, 611);
        require(empty.span() >= 1 && !empty.canZoomIn() && !empty.pan(2000), "empty or very short graph does not divide by zero");
        require(SessionLog.MAX_DURATION_MS == 7200000 && SessionLog.SAMPLE_MS == 125, "no smaller recording cap or change in capture cadence");
    }

    private static void twoFingerMotionKeepsItsTimeAnchor() {
        GraphViewport graph = new GraphViewport(0, 10000);
        require(graph.zoom(.5, .5, .5) && graph.from() == 2500, "zoom about center");
        require(graph.zoom(1, .5, .7) && graph.from() == 1500 && graph.timeAt(.7) == 5000, "translate two fingers to pan without resizing");
        require(graph.zoom(.5, .7, .6) && graph.span() == 2500 && graph.timeAt(.6) == 5000, "moving pinch scales and pans around same time");
    }

    private static void cursorAndTimeLabelsKeepOriginalPrecision() {
        SessionLog.Data series = new SessionLog.Data();
        PerformanceTelemetry.Frame reading = PerformanceTelemetry.factoryReadings(42, Collections.emptyMap());
        series.add(new SessionLog.Sample(3000, reading));
        series.add(new SessionLog.Sample(3127, reading));
        series.add(new SessionLog.Sample(3262, PerformanceTelemetry.vehicleUnavailable()));
        series.add(new SessionLog.Sample(4090, reading));
        require(series.lowerBound(3127) == 1 && series.upperBound(3127) == 2, "index limits do not drop an exact boundary sample");
        require(series.lowerBound(1) == 0 && series.upperBound(9999) == series.size(), "binary bounds cover both ends");
        GraphViewport window = new GraphViewport(3110, 4110);
        require(window.nearest(series, 0) == 1, "cannot select a closer sample outside the window");
        int missing = window.nearest(series, 3250);
        require(missing == 2 && Float.isNaN(series.valueAt(missing, PerformanceTelemetry.Metric.SPEED)), "preserve a real missing row, not an interpolated value");
        require(new GraphViewport(10000, 12000).nearest(series, 11000) == -1, "no cursor point in an empty range");
        require("00:03.127".equals(DashTime.precise(series.timeAt(1))), "cursor shows stored millisecond timestamp exactly");
        require("30:00.003".equals(DashTime.precise(1800003)), "minutes and zero padding at long positions");
    }
}

package one.ndash;

import java.util.Collections;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

public final class LiveGraphWindowTest {
    public static void main(String[] args) {
        restoresOnlySupportedWindows();
        holdsThirtyMinutesWithoutGrowing();
        expiresActualSamplesAfterForegroundGap();
        System.out.println("PASS: live graph presets, bounded history, cutoff and stable snapshots.");
    }

    private static void restoresOnlySupportedWindows() {
        check(LiveGraphWindow.restore(null).millis == 20000, "default stays at 20 seconds");
        check(LiveGraphWindow.restore("").millis == 20000, "blank setting falls back");
        check(LiveGraphWindow.restore("86400000").millis == 20000, "unsupported duration cannot expand the buffer");
        int[] expected = {20000, 30000, 60000, 120000, 300000, 600000, 900000, 1800000};
        LiveGraphWindow[] choices = LiveGraphWindow.values();
        check(choices.length == expected.length, "supported preset count");
        for (int i = 0; i < choices.length; i++) {
            LiveGraphWindow choice = choices[i];
            check(choice.millis == expected[i] && LiveGraphWindow.restore(choice.name()) == choice, "preset round-trip");
            check(choice.startAt(5000) == 0, "never shows negative history on startup");
            check(choice.startAt(3600000) == 3600000 - expected[i], "preset chooses its own cutoff");
        }
    }

    private static void holdsThirtyMinutesWithoutGrowing() {
        PerformanceHistory history = LiveGraphWindow.newHistory();
        Frame speed = PerformanceTelemetry.factoryReadings(42, Collections.emptyMap());
        long end = 3600000;
        int interval = PerformanceHistory.SAMPLE_INTERVAL_MS;
        for (long time = 0; time <= end; time += interval) history.add(time, speed);
        check(history.size() <= 1800000 / interval + 2 && history.timeAt(0) > 0, "history stays bounded as the ring wraps");
        for (LiveGraphWindow choice : LiveGraphWindow.values()) {
            long start = choice.startAt(end);
            SessionLog.Data snapshot = history.snapshot(start);
            check(snapshot.size() == choice.millis / interval + 1, "cutoff includes exactly one endpoint at each edge");
            check(snapshot.timeAt(0) == start && snapshot.duration() == end, "wrapped snapshot is chronological and reaches both endpoints");
            check(snapshot.valueAt(snapshot.size() - 1, Metric.SPEED) == 42, "original reading is preserved");
        }
        SessionLog.Data frozen = history.snapshot(LiveGraphWindow.DEFAULT.startAt(end));
        history.add(end + interval, PerformanceTelemetry.vehicleUnavailable());
        check(frozen.duration() == end, "open snapshot does not shift while live samples arrive");
        SessionLog.Data resumed = history.snapshot(end + interval);
        check(resumed.size() == 1 && Float.isNaN(resumed.valueAt(0, Metric.SPEED)), "unavailable sample remains unavailable");
        check(history.snapshot(end + interval + 1).size() == 0, "expired history is not replayed as a reading");
    }

    private static void expiresActualSamplesAfterForegroundGap() {
        PerformanceHistory history = LiveGraphWindow.newHistory();
        Frame speed = PerformanceTelemetry.factoryReadings(42, Collections.emptyMap());
        Frame missing = PerformanceTelemetry.vehicleUnavailable();
        history.add(1000, speed);
        history.add(2000, speed);
        history.add(1802000, missing);
        check(history.size() == 2, "expired frame must leave the ring even before hitting its sample-count cap (size=" + history.size() + ")");
        check(history.timeAt(0) == 2000 && history.timeAt(1) == 1802000, "exact cutoff is kept and samples stay chronological");
        history.add(3723000, speed);
        check(history.size() == 1 && history.timeAt(0) == 3723000 && history.valueAt(0, Metric.SPEED) == 42,
                "first sample after a pause longer than 30 minutes stands alone in the ring");
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }
}

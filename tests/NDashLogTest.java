package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

import java.io.File;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static one.ndash.NDashSettingsTest.require;

final class NDashLogTest {
    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("ndash-session-").toFile();
        try {
            Frame first = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.BOOST, Metric.GEAR_SELECTOR},
                    new float[]{0, 1.5f, 3});
            Frame later = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.BOOST, Metric.STEERING_ANGLE,
                    Metric.G_LONGITUDINAL, Metric.G_LATERAL}, new float[]{92, 17.2f, -4.2f, 0.24f, 0.15f});
            Frame last = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.STEERING_ANGLE,
                    Metric.G_LONGITUDINAL, Metric.G_LATERAL}, new float[]{64, -18.7f, -0.52f, -0.38f});
            long start = 1796000000000L;
            CountDownLatch done = new CountDownLatch(1);
            Recording.Result[] result = new Recording.Result[1];
            Recording recorder = new Recording(dir, start, saved -> { result[0] = saved; done.countDown(); });
            require(recorder.offer(0, first), "record valid first sample");
            require(recorder.offer(250, PerformanceTelemetry.vehicleUnavailable()), "record a signal gap");
            require(recorder.offer(500, later), "record sample after gap");
            require(recorder.offer(750, last), "record final sample");
            recorder.finish();
            require(done.await(3, TimeUnit.SECONDS), "recording drains and closes");
            require(result[0].entry != null && result[0].error == null, "session saved successfully");
            require(!recorder.offer(1000, first), "finished recorder rejects new samples");

            require(SessionLog.list(dir).size() == 1, "saved session can be found again");
            SessionLog.Entry entry = SessionLog.list(dir).get(0);
            require(entry.startedAt == start, "session wall clock time round trips");
            try (FileWriter interrupted = new FileWriter(new File(dir, entry.id), true)) {
                interrupted.write("1000,9"); // Process interrupted while writing the last row.
            }
            SessionLog.Data log = SessionLog.read(dir, entry);
            require(log.size() == 4 && log.timeAt(3) == 750, "valid rows survive a truncated tail");
            require(log.valueAt(0, Metric.SPEED) == 0, "zero is real data, not an empty value");
            require(Float.isNaN(log.valueAt(1, Metric.BOOST)), "missing values stay missing in a saved graph");
            require(log.valueAt(0, Metric.GEAR_SELECTOR) == 3, "gear is recorded as a category");
            require(log.peaks.high(Metric.BOOST) == 17.2f && log.peaks.at(Metric.BOOST) == 500, "tracks the peak and its time");
            require(log.peaks.high(Metric.STEERING_ANGLE) == -4.2f
                    && log.peaks.low(Metric.STEERING_ANGLE) == -18.7f, "signed channels retain both extremes");
            require(Float.isNaN(log.peaks.high(Metric.GEAR_SELECTOR)), "selector has no numeric peak");
            require(Float.isNaN(log.peaks.high(Metric.POWER)), "never invents an unobserved peak");
            require(log.nearestIndex(260) == 1, "scrub cursor selects actual sample nearest the time, including gaps");
            require(log.peaks.high(Metric.G_LONGITUDINAL) == .24f && log.peaks.low(Metric.G_LONGITUDINAL) == -.52f,
                    "both longitudinal extremes are kept in a saved log");
            require(log.peaks.high(Metric.G_LATERAL) == .15f && log.valueAt(3, Metric.G_LATERAL) == -.38f,
                    "lateral is a separate, signed log channel");
            require(Float.isNaN(log.valueAt(1, Metric.G_LONGITUDINAL)), "a log never fills missing G-force with zero");
            require(SessionLog.delete(dir, entry) && SessionLog.list(dir).isEmpty(), "delete removes only that session");

            File legacyFile = new File(dir, "NDash-1796000000001-00000000000000000000000000000000.csv");
            String legacy = "# NDASH 1\nelapsed_ms,speed_kmh,rpm,boost_psi,power_hp,torque_lb_ft,oil_c,coolant_c,charge_pct,steering_deg,accelerator_raw,brake_raw,selector_code,record_end\n"
                    + "0,45,1200,3.4,25,52,85,88,95,-4.2,20,0,3,.\n";
            Files.write(legacyFile.toPath(), legacy.getBytes(StandardCharsets.UTF_8));
            SessionLog.Entry previousRelease = SessionLog.list(dir).get(0);
            SessionLog.Data old = SessionLog.read(dir, previousRelease);
            require(old.size() == 1 && old.valueAt(0, Metric.SPEED) == 45, "0.1.0 log still opens");
            require(Float.isNaN(old.valueAt(0, Metric.G_LONGITUDINAL)) && Float.isNaN(old.valueAt(0, Metric.G_LATERAL)),
                    "0.1.0 logs do not gain invented G-force data");
            require(SessionLog.delete(dir, previousRelease), "legacy log still deletable");

            CountDownLatch discarded = new CountDownLatch(1);
            Recording noFeed = new Recording(dir, start + 5000, saved -> {
                result[0] = saved;
                discarded.countDown();
            });
            require(noFeed.offer(0, PerformanceTelemetry.vehicleUnavailable()), "can start while awaiting data");
            noFeed.finish();
            require(discarded.await(3, TimeUnit.SECONDS) && result[0].entry == null && result[0].error == null,
                    "no-data session is reported without a fake log");
            require(SessionLog.list(dir).isEmpty(), "no-data session leaves no file");
            System.out.println("NDash recording, persistence, missing samples, peaks, and scrub checks passed.");
        } finally {
            File[] items = dir.listFiles();
            if (items != null) for (File item : items) item.delete();
            dir.delete();
        }
    }
}

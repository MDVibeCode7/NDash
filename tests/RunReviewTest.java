package one.ndash;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import one.ndash.AccelerationTimer.Target;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

final class RunReviewTest {
    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("ndash-runs").toFile();
        try {
            RunHistory.Entry first = completed(dir, Target.MPH_60, 1700000001000L);
            RunHistory.Entry second = completed(dir, Target.KMH_100, 1700000002000L);
            List<RunHistory.Entry> list = RunHistory.list(dir);
            require(list.size() == 2 && list.get(0).id.equals(second.id) && list.get(1).id.equals(first.id),
                    "completed history comes from disk, newest first; unfinished runs never appear");
            require(list.get(1).target == Target.MPH_60 && list.get(1).elapsedMs == 2955, "target and interpolated time survive reopen");
            require(list.get(0).target == Target.KMH_100 && list.get(0).elapsedMs == 3063, "metric run has separate target and time");
            SessionLog.Data trace = RunHistory.read(dir, list.get(1));
            require(trace.size() == 26 && trace.timeAt(0) == 0 && trace.timeAt(1) == 63, "trace is aligned to estimated first movement");
            require(trace.valueAt(0, Metric.SPEED) == 0 && trace.valueAt(25, Metric.SPEED) == 100, "keep both observed sides of the finish");
            require(trace.valueAt(1, Metric.BOOST) == 4.5f && Float.isNaN(trace.valueAt(3, Metric.BOOST)), "retain boost without inventing missing readings");
            require(trace.valueAt(4, Metric.G_LONGITUDINAL) == .25f, "retain G-force");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            SessionLog.exportCsv(trace, out);
            String[] csv = new String(out.toByteArray(), StandardCharsets.UTF_8).split("\n");
            require(csv[0].startsWith("elapsed_ms,speed_kmh,rpm,boost_psi,") && csv[0].endsWith(",longitudinal_g,lateral_g")
                    && !csv[0].contains("record_end"), "plain canonical CSV with one header");
            require(csv.length == trace.size() + 1 && csv[2].startsWith("63,4.0,2500.0,4.5,"), "export contains raw values in canonical units");
            require(csv[4].split(",", -1)[3].isEmpty(), "export leaves unavailable readings blank");
            try { SessionLog.exportCsv(new SessionLog.Data(), new ByteArrayOutputStream()); throw new AssertionError("empty export"); }
            catch (IOException expected) { /* no data */ }
            AccelerationTimer stopped = new AccelerationTimer();
            stopped.onSpeed(1000, 0, 1000);
            require(stopped.arm(Target.MPH_60, 1000), "armed at zero");
            RunHistory.Capture incomplete = new RunHistory.Capture(Target.MPH_60, 1700000003000L);
            incomplete.observe(stopped, 1000, sample(0));
            stopped.onSpeed(1125, 4, 1125);
            incomplete.observe(stopped, 1125, sample(4));
            stopped.lostSpeed();
            try { RunHistory.save(dir, incomplete.finish(stopped)); throw new AssertionError("aborted run archived"); }
            catch (IOException expected) { require(RunHistory.list(dir).size() == 2, "no file for abort"); }
            require(RunHistory.delete(dir, first) && RunHistory.list(dir).size() == 1, "delete one run only");
            distanceRunReopens(dir);
            crawlingFinishReopens(dir);
            rollingRunReopens(dir);
            movingArmReopens(dir);
            System.out.println("NDash completed run capture, durable history, missing values and spreadsheet CSV checks passed.");
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }

    private static void distanceRunReopens(File dir) throws IOException {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(Target.MILE_4, 1000), "quarter-mile run arms from zero");
        RunHistory.Capture capture = new RunHistory.Capture(Target.MILE_4, 1700000004000L);
        capture.observe(timer, 1000, sample(0));
        for (int i = 1; i <= 64 && timer.active(); i++) {
            long at = 1000 + 250L * i;
            int speed = Math.min(8 * i, 120);
            timer.onSpeed(at, speed, at + 11);
            capture.observe(timer, at, sample(speed));
        }
        RunHistory.Entry saved = RunHistory.save(dir, capture.finish(timer));
        List<RunHistory.Entry> rows = RunHistory.list(dir);
        require(rows.size() == 2 && rows.get(0).id.equals(saved.id) && rows.get(0).target == Target.MILE_4
                && rows.get(0).elapsedMs == 13824, "distance run is visible after rebuilding the archive list");
        require(rows.get(0).feet60Ms == 1911 && rows.get(0).eighthMs == 7789 && rows.get(0).finishKmh == 120,
                "distance slip survives reopening alongside speed-only archives");
        require(rows.get(1).feet60Ms == -1 && Float.isNaN(rows.get(1).finishKmh), "old rows have no fabricated splits");
        SessionLog.Data trace = RunHistory.read(dir, rows.get(0));
        require(trace.duration() > rows.get(0).elapsedMs && trace.valueAt(trace.size() - 1, Metric.SPEED) == 120,
                "last real sample at or beyond the estimated finish is kept");
    }

    private static void crawlingFinishReopens(File dir) throws IOException {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(Target.MILE_8, 1000), "eighth mile arms from standstill");
        RunHistory.Capture capture = new RunHistory.Capture(Target.MILE_8, 1700000005000L);
        capture.observe(timer, 1000, sample(0));
        AccelerationTimerTest.brakingTrace(9, 927, (at, speed) -> {
            timer.onSpeed(at, speed, at);
            capture.observe(timer, at, sample((int) speed));
        });
        require(timer.completedMs() == 10782 && Math.abs(timer.finishSpeedKmh() - .32f) < .001,
                "an interpolated finish can be slower than the stopped threshold");
        RunHistory.Entry saved = RunHistory.save(dir, capture.finish(timer));
        List<RunHistory.Entry> reopened = RunHistory.list(dir);
        require(reopened.size() == 3 && reopened.get(0).id.equals(saved.id) && reopened.get(0).finishKmh == .3f,
                "reopening run history must not discard a valid low-speed finish");
        SessionLog.Data trace = RunHistory.read(dir, reopened.get(0));
        require(trace.valueAt(trace.size() - 1, Metric.SPEED) == 0, "the archive keeps the observed stopped sample");
    }

    private static void movingArmReopens(File dir) throws IOException {
        for (Target target : new Target[]{Target.MPH_60_130, Target.KMH_100, Target.MILE_4}) {
            AccelerationTimer timer = new AccelerationTimer();
            timer.onSpeed(1000, 112, 1000);
            require(timer.arm(target, 1000), "arm without a stop: " + target);
            RunHistory.Capture capture = new RunHistory.Capture(target, 1700000007000L);
            capture.observe(timer, 1000, sample(112));
            int low = target.rolling() ? 92 : 0;
            long at = 1000;
            for (int speed = 108; speed >= low; speed -= 4) {
                at += 200;
                timer.onSpeed(at, speed, at);
                capture.observe(timer, at, sample(speed));
                require(timer.phase() == AccelerationTimer.Phase.ARMED && capture.finish(timer) == null,
                        "a decelerating approach never creates a result: " + target);
            }
            for (int i = 1; i <= 100 && timer.active(); i++) {
                at += 200;
                int speed = Math.min(212, low + i * 4);
                timer.onSpeed(at, speed, at + 9);
                capture.observe(timer, at, sample(speed));
            }
            RunHistory.Entry saved = RunHistory.save(dir, capture.finish(timer));
            SessionLog.Data data = RunHistory.read(dir, saved);
            if (target.rolling()) {
                require(saved.elapsedMs == 5633 && data.timeAt(0) == 172 && data.valueAt(0, Metric.SPEED) == 100
                        && data.size() == 29, "re-approach after arming above 60 must not enter rolling history");
            } else {
                require(data.timeAt(0) == 0 && data.valueAt(0, Metric.SPEED) == 0 && data.timeAt(1) == 100
                        && data.valueAt(1, Metric.SPEED) == 4, "a moving arm cannot substitute for the stopped sample");
            }
            require(RunHistory.delete(dir, saved), "remove only the new run");
        }
    }

    private static void rollingRunReopens(File dir) throws IOException {
        Target target = Target.MPH_60_130;
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(target, 1000), "arm the rolling comparison at rest");
        RunHistory.Capture capture = new RunHistory.Capture(target, 1700000006000L);
        for (int i = 0; i <= 53; i++) {
            long at = 1000 + i * 200L;
            timer.onSpeed(at, i * 4, at + 9);
            capture.observe(timer, at, sample(i * 4));
        }
        RunHistory.Entry saved = RunHistory.save(dir, capture.finish(timer));
        List<RunHistory.Entry> entries = RunHistory.list(dir);
        require(entries.size() == 4 && entries.get(0).id.equals(saved.id) && entries.get(0).target == target
                && entries.get(0).elapsedMs == 5633 && entries.get(0).feet60Ms == -1,
                "60–130 must reopen as its own target beside existing speed and distance runs");
        SessionLog.Data trace = RunHistory.read(dir, entries.get(0));
        require(trace.timeAt(0) == 172 && trace.valueAt(0, Metric.SPEED) == 100 && trace.size() == 29,
                "do not label the below-60 approach sample as a time-zero observation");
        require(Float.isNaN(TraceAlignment.at(trace, Metric.SPEED, 0)) && trace.duration() == 5772
                && trace.valueAt(trace.size() - 1, Metric.SPEED) == 212, "preserve real observations for review");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SessionLog.exportCsv(trace, out);
        String[] lines = out.toString("UTF-8").split("\n");
        require(lines.length == 30 && lines[1].startsWith("172,100.0,") && lines[29].startsWith("5772,212.0,"),
                "rolling CSV uses crossing-relative times and raw km/h");
        require(RunHistory.delete(dir, saved) && RunHistory.list(dir).size() == 3, "delete only the rolling run");
    }

    private static RunHistory.Entry completed(File dir, Target target, long wallTime) throws IOException {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(target, 1050), "fresh stopped reading");
        RunHistory.Capture capture = new RunHistory.Capture(target, wallTime);
        for (int i = 0; i <= 25; i++) {
            long at = 1100 + 125L * i;
            timer.onSpeed(at, 4 * i, at + 11);
            capture.observe(timer, at, sample(4 * i));
        }
        return RunHistory.save(dir, capture.finish(timer));
    }

    private static Frame sample(int speed) {
        return Frame.fromValues(new Metric[]{Metric.SPEED, Metric.RPM, Metric.BOOST, Metric.G_LONGITUDINAL},
                new float[]{speed, 2500, speed == 12 ? Float.NaN : 4.5f, .25f});
    }
}

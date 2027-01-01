// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import one.ndash.AccelerationTimer.Phase;
import one.ndash.AccelerationTimer.Target;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Completed timer runs are independent of manually recorded drives. */
final class RunHistory {
    static final int LIMIT = 50;
    private static final int MAX_SAMPLES = 1024;
    private static final Pattern NAME = Pattern.compile("NDash-run-([0-9]{1,16})-(MPH_60|KMH_100|MPH_60_130|MILE_8|MILE_4)"
            + "-([0-9]{1,5})(?:-s([0-9]{1,5})-e([0-9]{1,5})-v([0-9]{1,4}))?-[0-9a-f]{32}\\.csv");

    static final class Entry {
        final String id;
        final Target target;
        final long startedAt, elapsedMs;
        final long feet60Ms, eighthMs;
        final float finishKmh;
        private Entry(String id, Target target, long startedAt, long elapsedMs, long feet60Ms, long eighthMs, float finishKmh) {
            this.id = id;
            this.target = target;
            this.startedAt = startedAt;
            this.elapsedMs = elapsedMs;
            this.feet60Ms = feet60Ms;
            this.eighthMs = eighthMs;
            this.finishKmh = finishKmh;
        }
    }

    static final class Capture {
        private final Target target;
        private final long armedWall;
        private final SessionLog.Data trace = new SessionLog.Data();
        private Frame stopped;
        private long lastObservation = -1;
        private boolean overflow;
        private boolean sealed;

        Capture(Target target, long armedWall) {
            this.target = target;
            this.armedWall = armedWall;
        }

        void observe(AccelerationTimer timer, long seenAt, Frame frame) {
            if (sealed || seenAt != timer.observedSpeedAt() || seenAt <= lastObservation
                    || Float.isNaN(frame.get(Metric.SPEED))) return;
            if (timer.phase() == Phase.ARMED) {
                // Only standing starts anchor a stopped sample at zero. Never retime an approach sample.
                if (!target.rolling() && !timer.waitingForStop()) stopped = frame;
                lastObservation = seenAt;
                return;
            }
            long elapsed = timer.timeFromStart(seenAt);
            if (elapsed < 0) return;
            lastObservation = seenAt;
            if (trace.size() == 0 && elapsed > 0 && stopped != null) trace.add(new SessionLog.Sample(0, stopped));
            if (trace.size() >= MAX_SAMPLES) { overflow = true; return; }
            if (trace.size() == 0 || elapsed > trace.duration()) trace.add(new SessionLog.Sample(elapsed, frame));
        }

        Completed finish(AccelerationTimer timer) {
            if (sealed || timer.phase() != Phase.COMPLETE || overflow || trace.size() < 2
                    || trace.duration() < timer.completedMs()) return null;
            sealed = true;
            return new Completed(target, armedWall, timer, trace);
        }
    }

    static final class Completed {
        private final Target target;
        private final long startedAt, elapsedMs, feet60Ms, eighthMs;
        private final float finishKmh;
        private final SessionLog.Data trace;
        private Completed(Target target, long startedAt, AccelerationTimer timer, SessionLog.Data trace) {
            this.target = target;
            this.startedAt = startedAt;
            this.elapsedMs = timer.completedMs();
            this.feet60Ms = timer.feet60Ms();
            this.eighthMs = timer.eighthMs();
            this.finishKmh = timer.finishSpeedKmh();
            this.trace = trace;
        }
    }

    static List<Entry> list(File directory) throws IOException {
        if (!directory.exists()) return Collections.emptyList();
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Run storage is unavailable");
        List<Entry> entries = new ArrayList<>();
        for (File file : files) {
            Entry entry = entry(file.getName());
            if (entry != null && file.isFile() && file.length() > 0) entries.add(entry);
        }
        Collections.sort(entries, (a, b) -> a.startedAt == b.startedAt ? a.id.compareTo(b.id)
                : a.startedAt > b.startedAt ? -1 : 1);
        return entries;
    }

    static Entry entry(String id) {
        Matcher parts = NAME.matcher(id);
        if (!parts.matches()) return null;
        long elapsed = Long.parseLong(parts.group(3));
        if (elapsed > 60_000) return null;
        Target target = Target.valueOf(parts.group(2));
        long feet60 = -1, eighth = -1;
        float finishKmh = Float.NaN;
        if (parts.group(4) != null) {
            feet60 = Long.parseLong(parts.group(4));
            eighth = Long.parseLong(parts.group(5));
            finishKmh = Integer.parseInt(parts.group(6)) / 10f;
            if (!target.distance() || feet60 <= 0 || feet60 > eighth || eighth > elapsed
                    || !PerformanceTelemetry.isSpeedSample(finishKmh)) return null;
        }
        return new Entry(id, target, Long.parseLong(parts.group(1)), elapsed, feet60, eighth, finishKmh);
    }

    static final int MAX_BYTES = (MAX_SAMPLES + 2) * 1025;
    static void validateArchive(File file, Entry entry, SessionLog.Check check) throws IOException {
        SessionLog.validateArchive(file, MAX_SAMPLES, entry.elapsedMs, check);
    }

    static Entry save(File directory, Completed run) throws IOException {
        if (run == null) throw new IOException("No completed run trace");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create run storage");
        if (list(directory).size() >= LIMIT) throw new IOException("Run history is full. Delete a run to save more.");
        int finishTenths = Math.round(run.finishKmh * 10);
        String splits = run.target.distance() ? "-s" + run.feet60Ms + "-e" + run.eighthMs + "-v" + finishTenths : "";
        String name = "NDash-run-" + run.startedAt + "-" + run.target.name() + "-" + run.elapsedMs + splits
                + "-" + UUID.randomUUID().toString().replace("-", "") + ".csv";
        File partial = File.createTempFile(".run-", ".part", directory);
        try {
            try (FileOutputStream bytes = new FileOutputStream(partial)) {
                SessionLog.writeArchive(run.trace, bytes);
                bytes.getFD().sync();
            }
            if (!partial.renameTo(new File(directory, name))) throw new IOException("Could not save run");
        } finally { if (partial.exists()) partial.delete(); }
        return new Entry(name, run.target, run.startedAt, run.elapsedMs, run.feet60Ms, run.eighthMs,
                run.target.distance() ? finishTenths / 10f : Float.NaN);
    }

    static SessionLog.Data read(File directory, Entry entry) throws IOException {
        SessionLog.Data trace = SessionLog.read(new File(directory, entry.id));
        if (trace.size() < 2 || trace.duration() < entry.elapsedMs) throw new IOException("Run trace is incomplete");
        return trace;
    }

    static boolean delete(File directory, Entry entry) { return new File(directory, entry.id).delete(); }

    private RunHistory() {}
}

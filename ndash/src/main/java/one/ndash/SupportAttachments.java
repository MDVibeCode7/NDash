// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Explicitly reviewed app-private archives. Re-serialize numeric fields, never copy arbitrary files. */
final class SupportAttachments {
    static final SupportAttachments NONE = new SupportAttachments(Collections.emptyList());
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private final List<Reviewed> selected;

    static final class Choice {
        final long startedAt;
        private final File directory, source;
        private final SessionLog.Entry drive;
        private final RunHistory.Entry run;
        private final long length, modified;
        private int ordinal;

        private Choice(File directory, SessionLog.Entry drive, RunHistory.Entry run) {
            this.directory = directory;
            this.drive = drive;
            this.run = run;
            startedAt = run == null ? drive.startedAt : run.startedAt;
            source = new File(directory, run == null ? drive.id : run.id);
            length = source.length();
            modified = source.lastModified();
        }

        String label() { return (run() ? "Timing run #" : "Saved drive #") + ordinal; }
        boolean run() { return run != null; }
        boolean same(Choice other) {
            return source.equals(other.source) && length == other.length && modified == other.modified;
        }

        private void verify() throws IOException {
            if (length <= 0 || !source.equals(source.getCanonicalFile()) || !source.isFile()
                    || source.length() != length || source.lastModified() != modified) {
                throw new GearUsbExport.Unavailable("A selected archive changed. Choose saved records again.");
            }
        }

        private SessionLog.Data read() throws IOException {
            verify();
            SessionLog.Data data;
            try { data = run == null ? SessionLog.read(directory, drive) : RunHistory.read(directory, run); }
            catch (IOException invalid) { throw new GearUsbExport.Unavailable("Cannot read a selected archive. Choose saved records again."); }
            verify();
            if (data.size() == 0) throw new GearUsbExport.Unavailable("A selected archive has no complete samples.");
            return data;
        }
    }

    static final class Reviewed {
        final Choice source;
        final int samples;
        final long duration;
        final float peakSpeed;
        private final byte[] fingerprint;

        private Reviewed(Choice source, SessionLog.Data data, byte[] fingerprint) {
            this.source = source;
            this.fingerprint = fingerprint;
            samples = data.size();
            duration = data.duration();
            peakSpeed = data.peaks.high(PerformanceTelemetry.Metric.SPEED);
        }
    }

    static List<Choice> list(File drives, File runs, long openDrive) throws IOException {
        File driveDir = drives.getCanonicalFile(), runDir = runs.getCanonicalFile();
        List<Choice> choices = new ArrayList<>();
        for (SessionLog.Entry drive : SessionLog.list(driveDir)) {
            if (drive.startedAt != openDrive) choices.add(new Choice(driveDir, drive, null));
        }
        for (RunHistory.Entry run : RunHistory.list(runDir)) choices.add(new Choice(runDir, null, run));
        Collections.sort(choices, (a, b) -> Long.compare(b.startedAt, a.startedAt));
        for (int i = 0; i < choices.size(); i++) choices.get(i).ordinal = i + 1;
        return choices;
    }

    static SupportAttachments review(List<Choice> choices) throws IOException {
        if (choices.isEmpty()) return NONE;
        int remaining = MAX_BYTES;
        List<Reviewed> records = new ArrayList<>();
        for (Choice choice : choices) {
            SessionLog.Data data = choice.read();
            Fingerprint check = fingerprint(choice, data, remaining);
            remaining -= check.bytes;
            records.add(new Reviewed(choice, data, check.digest.digest()));
        }
        return new SupportAttachments(records);
    }

    private SupportAttachments(List<Reviewed> selected) { this.selected = Collections.unmodifiableList(selected); }
    boolean empty() { return selected.isEmpty(); }
    int size() { return selected.size(); }
    List<Reviewed> records() { return selected; }

    void append(OutputStream out, GearUsbExport.SaveGuard guard) throws IOException {
        if (empty()) return;
        OutputStream bounded = new OutputStream() {
            private int remaining = MAX_BYTES;
            @Override public void write(int b) throws IOException { check(1); out.write(b); }
            @Override public void write(byte[] b, int off, int length) throws IOException { check(length); out.write(b, off, length); }
            private void check(int length) throws IOException {
                guard.check();
                if (length > remaining) throw tooLarge();
                remaining -= length;
            }
        };
        line(bounded, "\n# selected archive appendix v1\n# selected_archives=" + selected.size()
                + "\n# Each archive has its own elapsed clock. It is not synchronized with the main capture.\n");
        for (Reviewed record : selected) {
            guard.check();
            SessionLog.Data data = record.source.read();
            if (!MessageDigest.isEqual(record.fingerprint, fingerprint(record.source, data, MAX_BYTES).digest.digest())) {
                throw new GearUsbExport.Unavailable("A reviewed archive changed. Choose and review saved records again.");
            }
            // Write the same parsed snapshot that was compared, not a second read of the source path.
            writeRecord(record.source, data, bounded);
        }
        line(bounded, "# end selected archive appendix\n");
    }

    private static Fingerprint fingerprint(Choice choice, SessionLog.Data data, int limit) throws IOException {
        Fingerprint sink = new Fingerprint(limit);
        writeRecord(choice, data, sink);
        return sink;
    }

    private static final class Fingerprint extends OutputStream {
        final MessageDigest digest;
        final int limit;
        int bytes;
        Fingerprint(int limit) throws IOException {
            this.limit = limit;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException missing) { throw new IOException("Archive verification unavailable", missing); }
        }
        @Override public void write(int b) throws IOException { count(1); digest.update((byte)b); }
        @Override public void write(byte[] b, int off, int length) throws IOException { count(length); digest.update(b, off, length); }
        private void count(int length) throws IOException {
            if (length > limit - bytes) throw tooLarge();
            bytes += length;
        }
    }

    private static GearUsbExport.Unavailable tooLarge() {
        return new GearUsbExport.Unavailable("Selected history exceeds 8 MiB. Choose fewer saved records.");
    }

    private static void writeRecord(Choice choice, SessionLog.Data data, OutputStream out) throws IOException {
        line(out, "# archive_kind=" + (choice.run() ? "run" : "drive") + "\n");
        if (choice.run()) {
            line(out, "# target=" + choice.run.target.name() + "\n# result_ms=" + choice.run.elapsedMs + "\n");
            if (choice.run.feet60Ms >= 0) line(out, "# split_60_ft_ms=" + choice.run.feet60Ms
                    + "\n# split_eighth_ms=" + choice.run.eighthMs + "\n# finish_kmh=" + choice.run.finishKmh + "\n");
        }
        line(out, "# archive_sample_rows=" + data.size() + "\n");
        SessionLog.exportCsv(data, out);
        line(out, "# end archive\n");
    }

    private static void line(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }
}

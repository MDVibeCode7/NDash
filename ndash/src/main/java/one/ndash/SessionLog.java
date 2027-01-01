// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Private, versioned CSV. Readings use fixed canonical units regardless of display settings. */
final class SessionLog {
    static final int SAMPLE_MS = 125;
    static final long MAX_DURATION_MS = 2L * 60 * 60 * 1000;
    static final int MAX_SESSIONS = 40;
    private static final int MAX_ROWS = (int) (MAX_DURATION_MS / SAMPLE_MS) + 2;
    // Bounded read size, with room for two hours of the denser 14-channel CSV.
    static final long MAX_BYTES = 16L * 1024 * 1024;
    private static final Pattern FILENAME = Pattern.compile("NDash-([0-9]{1,16})-[0-9a-f]{32}\\.csv");
    private static final Metric[] V1_COLUMNS = {
            Metric.SPEED, Metric.RPM, Metric.BOOST, Metric.POWER, Metric.TORQUE, Metric.OIL_TEMP,
            Metric.COOLANT_TEMP, Metric.BATTERY_CHARGE, Metric.STEERING_ANGLE, Metric.PEDAL_INPUT,
            Metric.BRAKE_INPUT, Metric.GEAR_SELECTOR
    };
    private static final String V1_MAGIC = "# NDASH 1";
    private static final String V2_MAGIC = "# NDASH 2";
    private static final String HEADER_FIELDS = "elapsed_ms,speed_kmh,rpm,boost_psi,power_hp,torque_lb_ft,oil_c,coolant_c,charge_pct,steering_deg,accelerator_raw,brake_raw,selector_code";
    private static final String V1_HEADER = HEADER_FIELDS + ",record_end";
    private static final String CSV_HEADER = HEADER_FIELDS + ",longitudinal_g,lateral_g";
    private static final String V2_HEADER = CSV_HEADER + ",record_end";
    private static final Metric[] V2_COLUMNS = Arrays.copyOf(V1_COLUMNS, V1_COLUMNS.length + 2);
    static {
        V2_COLUMNS[V1_COLUMNS.length] = Metric.G_LONGITUDINAL;
        V2_COLUMNS[V1_COLUMNS.length + 1] = Metric.G_LATERAL;
    }

    static final class Entry {
        final String id;
        final long startedAt;
        private Entry(String id, long startedAt) {
            this.id = id;
            this.startedAt = startedAt;
        }
    }

    static final class Sample {
        final long time;
        final Frame values;
        Sample(long time, Frame values) { this.time = time; this.values = values; }
    }

    static final class Data implements Timeline {
        final Timeline.Peaks peaks = new Timeline.Peaks();
        private final List<Sample> samples = new ArrayList<>();

        void add(Sample sample) {
            samples.add(sample);
            peaks.add(sample.time, sample.values);
        }

        @Override public int size() { return samples.size(); }
        @Override public long timeAt(int index) { return samples.get(index).time; }
        @Override public float valueAt(int index, Metric metric) { return samples.get(index).values.get(metric); }
        long duration() { return size() == 0 ? 0 : timeAt(size() - 1); }
    }

    static List<Entry> list(File directory) throws IOException {
        if (!directory.exists()) return Collections.emptyList();
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Log storage is unavailable");
        List<Entry> entries = new ArrayList<>();
        for (File file : files) {
            Matcher m = FILENAME.matcher(file.getName());
            if (m.matches() && file.isFile() && file.length() > 0) {
                entries.add(new Entry(file.getName(), Long.parseLong(m.group(1))));
            }
        }
        Collections.sort(entries, (a, b) -> a.startedAt == b.startedAt ? a.id.compareTo(b.id)
                : a.startedAt > b.startedAt ? -1 : 1);
        return entries;
    }

    static Data read(File directory, Entry entry) throws IOException {
        return read(new File(directory, entry.id));
    }

    static Data read(File file) throws IOException {
        Data data = new Data();
        scan(file, data, null, MAX_ROWS, -1);
        return data;
    }

    static boolean archiveName(String id) { return FILENAME.matcher(id).matches(); }
    interface Check { void check() throws IOException; }

    // Local crash recovery deliberately skips bad rows. A portable copy must be complete:
    // check every row with the same versioned reader, without retaining two hours of Frames.
    static void validateArchive(File file, int limit, long runMs, Check guard) throws IOException {
        scan(file, null, guard, Math.min(limit, MAX_ROWS), runMs);
    }

    private static final Pattern NUMBER = Pattern.compile("-?[0-9]+(?:\\.[0-9]+)?(?:E-?[0-9]+)?");

    private static void scan(File file, Data data, Check guard, int limit, long runMs) throws IOException {
        if (file.length() > MAX_BYTES) throw new IOException("Log is too large");
        boolean strict = data == null;
        try (FileInputStream input = new FileInputStream(file);
             BufferedReader in = new BufferedReader(new InputStreamReader(
                     strict ? new CheckedRows(input, guard) : input, StandardCharsets.UTF_8))) {
            String magic = in.readLine();
            String header = in.readLine();
            Metric[] columns;
            if (V1_MAGIC.equals(magic) && V1_HEADER.equals(header)) columns = V1_COLUMNS;
            else if (V2_MAGIC.equals(magic) && V2_HEADER.equals(header)) columns = V2_COLUMNS;
            else throw new IOException("Unrecognized log format");
            long previous = -1;
            String line;
            int seen = 0;
            for (; seen < limit && (line = in.readLine()) != null; seen++) {
                if (line.length() > 1024) {
                    if (strict) throw new IOException();
                    continue;
                }
                String[] fields = line.split(",", -1);
                // The terminator distinguishes a complete record from a partially written final row.
                if (fields.length != columns.length + 2 || !".".equals(fields[fields.length - 1])) {
                    if (strict) throw new IOException();
                    continue;
                }
                long time;
                try { time = Long.parseLong(fields[0]); }
                catch (NumberFormatException malformed) {
                    if (strict) throw new IOException();
                    continue;
                }
                if (time <= previous || time > MAX_DURATION_MS) {
                    if (strict) throw new IOException();
                    continue;
                }
                if (strict && !Long.toString(time).equals(fields[0])) throw new IOException();
                float[] values = new float[columns.length];
                for (int i = 0; i < values.length; i++) {
                    String field = fields[i + 1];
                    if (strict && field.length() > 24) throw new IOException();
                    float value = values[i] = parse(field);
                    if (strict && !field.isEmpty() && (Float.isNaN(value) || Float.isInfinite(value)
                            || !NUMBER.matcher(field).matches()
                            || columns[i] == Metric.SPEED && !PerformanceTelemetry.isSpeedSample(value)
                            || columns[i] == Metric.GEAR_SELECTOR && (value < 0 || value > 3 || value != (int)value)))
                        throw new IOException();
                }
                if (runMs >= 0 && Float.isNaN(values[0])) throw new IOException();
                if (!strict) data.add(new Sample(time, Frame.fromValues(columns, values)));
                previous = time;
            }
            if (strict && (seen == 0 || in.read() != -1 || runMs >= 0 && (seen < 2 || previous < runMs
                    || previous > runMs + 500))) throw new IOException("Incomplete recording");
        }
    }

    /** Bound readLine before it can allocate an entire single-line input. */
    private static final class CheckedRows extends java.io.FilterInputStream {
        private final Check guard;
        private int line, total;
        CheckedRows(FileInputStream input, Check guard) { super(input); this.guard = guard; }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            guard.check();
            int n = super.read(b, off, len);
            if (n < 0) {
                if (line != 0) throw new IOException("Incomplete final row");
                return -1;
            }
            total += n;
            if (total > MAX_BYTES) throw new IOException();
            for (int i = off; i < off + n; i++) {
                if (b[i] == '\n') line = 0;
                else if (b[i] < 32 || b[i] > 126 || ++line > 1024) throw new IOException();
            }
            return n;
        }
    }

    static boolean delete(File directory, Entry entry) { return new File(directory, entry.id).delete(); }

    static void exportCsv(Timeline data, OutputStream out) throws IOException {
        write(data, out, false);
    }

    static void writeArchive(Timeline data, OutputStream out) throws IOException {
        write(data, out, true);
    }

    /** The caller owns the supplied stream; all fields are canonical numeric data or blank. */
    private static void write(Timeline data, OutputStream out, boolean internal) throws IOException {
        if (data.size() == 0) throw new IOException("No complete samples to save");
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        if (internal) writer.write(V2_MAGIC + "\n");
        writer.write((internal ? V2_HEADER : CSV_HEADER) + "\n");
        StringBuilder row = new StringBuilder(160);
        for (int i = 0; i < data.size(); i++) {
            row.setLength(0);
            row.append(data.timeAt(i));
            for (Metric metric : V2_COLUMNS) append(row, data.valueAt(i, metric));
            if (internal) row.append(",.");
            row.append('\n');
            writer.write(row.toString());
        }
        writer.flush();
    }

    private static void append(StringBuilder row, float value) {
        row.append(',');
        if (!Float.isNaN(value) && !Float.isInfinite(value)) row.append(value);
    }

    private static float parse(String field) {
        if (field.isEmpty()) return Float.NaN;
        try { return Float.parseFloat(field); }
        catch (NumberFormatException malformed) { return Float.NaN; }
    }

    static final class Writer implements AutoCloseable {
        final Entry entry;
        private final FileOutputStream bytes;
        private final BufferedWriter writer;
        private final StringBuilder row = new StringBuilder(160);

        Writer(File directory, long startedAt) throws IOException {
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create log directory");
            if (list(directory).size() >= MAX_SESSIONS) throw new IOException("Logs are full. Delete a saved session first.");
            String id = "NDash-" + startedAt + "-" + UUID.randomUUID().toString().replace("-", "") + ".csv";
            File file = new File(directory, id);
            entry = new Entry(id, startedAt);
            bytes = new FileOutputStream(file);
            writer = new BufferedWriter(new OutputStreamWriter(bytes, StandardCharsets.UTF_8));
            try {
                writer.write(V2_MAGIC);
                writer.newLine();
                writer.write(V2_HEADER);
                writer.newLine();
            } catch (IOException failure) {
                try { bytes.close(); } finally { file.delete(); }
                throw failure;
            }
        }

        void append(Sample sample) throws IOException {
            row.setLength(0);
            row.append(sample.time);
            for (Metric metric : V2_COLUMNS) SessionLog.append(row, sample.values.get(metric));
            row.append(",.\n");
            writer.write(row.toString());
            // Keep complete rows recoverable if Android terminates the foreground process.
            writer.flush();
        }

        @Override public void close() throws IOException {
            try (BufferedWriter closing = writer) {
                closing.flush();
                bytes.getFD().sync();
            }
        }
    }

    private SessionLog() {}
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Import numeric reference data, never infer whether a pressure column is absolute or gauge. */
final class BoostReference {
    private static final double KPA_PER_PSI = 6.894757293168;
    private static final int MAX_ROWS = 60_000;
    private static final int MAX_LINE = 4096;
    private static final int MAX_CHARS = 16 * 1024 * 1024;
    private static final Metric[] CHANNEL = {Metric.BOOST};

    static SessionLog.Data read(InputStream bytes) throws IOException {
        if (bytes == null) throw new IOException("Reference file is unavailable");
        BufferedReader in = new BufferedReader(new InputStreamReader(bytes, StandardCharsets.UTF_8));
        String header = line(in);
        if (header == null) throw new IOException("Reference CSV is empty");
        if (header.startsWith("\ufeff")) header = header.substring(1);
        List<String> names = fields(header);
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i).trim().toLowerCase(Locale.US);
            if (!name.isEmpty() && columns.put(name, i) != null) throw new IOException("Duplicate CSV column: " + name);
        }
        int millis = column(columns, "elapsed_ms"), seconds = column(columns, "time_s");
        int psi = column(columns, "boost_psi"), kpa = column(columns, "boost_kpa");
        int map = column(columns, "map_kpa"), baro = column(columns, "baro_kpa");
        if ((millis < 0 && seconds < 0) || (psi < 0 && kpa < 0 && (map < 0 || baro < 0))) {
            throw new IOException("Use elapsed_ms or time_s and boost_psi, boost_kpa, or map_kpa + baro_kpa");
        }
        SessionLog.Data trace = new SessionLog.Data();
        int rows = 0, chars = header.length(), valid = 0;
        long previous = -1;
        String text;
        while ((text = line(in)) != null) {
            chars += text.length() + 1;
            if (++rows > MAX_ROWS || chars > MAX_CHARS) throw new IOException("Reference CSV is too large");
            if (text.trim().isEmpty()) continue;
            List<String> row = fields(text);
            if (row.size() != names.size()) throw rowError(rows, "column count differs from the header");
            double elapsed = millis >= 0 ? number(row, millis) : number(row, seconds) * 1000;
            long at = Math.round(elapsed);
            if (Double.isNaN(elapsed) || elapsed < 0 || elapsed > SessionLog.MAX_DURATION_MS || at <= previous) {
                throw rowError(rows, "timestamps must be increasing, nonnegative and within two hours");
            }
            double value;
            if (psi >= 0) value = number(row, psi);
            else if (kpa >= 0) value = number(row, kpa) / KPA_PER_PSI;
            else {
                double absolute = number(row, map), atmosphere = number(row, baro);
                value = absolute > 0 && atmosphere > 0 ? (absolute - atmosphere) / KPA_PER_PSI : Double.NaN;
            }
            float gauge = value >= -30 && value <= 250 ? (float) value : Float.NaN;
            if (!Float.isNaN(gauge)) valid++;
            trace.add(new SessionLog.Sample(at, Frame.fromValues(CHANNEL, new float[]{gauge})));
            previous = at;
        }
        if (valid < 2) throw new IOException("Reference needs at least two valid boost readings");
        return trace;
    }

    private static IOException rowError(int index, String detail) {
        return new IOException("CSV line " + (index + 1) + ": " + detail);
    }

    private static int column(Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        return index == null ? -1 : index;
    }

    private static double number(List<String> row, int index) {
        try { return Double.parseDouble(row.get(index).trim()); }
        catch (NumberFormatException invalid) { return Double.NaN; }
    }

    private static String line(BufferedReader in) throws IOException {
        StringBuilder text = new StringBuilder(96);
        int c;
        while ((c = in.read()) != -1 && c != '\n') {
            if (text.length() >= MAX_LINE) throw new IOException("Reference CSV line is too long");
            text.append((char) c);
        }
        if (c == -1 && text.length() == 0) return null;
        if (text.length() > 0 && text.charAt(text.length() - 1) == '\r') text.setLength(text.length() - 1);
        return text.toString();
    }

    /** Ordinary comma CSV, including quoted cells and escaped quotes; no multiline cells. */
    private static List<String> fields(String line) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quotes = false, closed = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quotes) {
                if (c != '"') cell.append(c);
                else if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cell.append('"'); i++; }
                else { quotes = false; closed = true; }
            } else if (c == ',') {
                fields.add(cell.toString()); cell.setLength(0); closed = false;
            } else if (c == '"' && cell.length() == 0 && !closed) quotes = true;
            else if (c == '"' || (closed && !Character.isWhitespace(c))) throw new IOException("Malformed quoted CSV cell");
            else if (!closed) cell.append(c);
        }
        if (quotes) throw new IOException("Unterminated or multiline CSV cell");
        fields.add(cell.toString());
        return fields;
    }

    private BoostReference() {}
}

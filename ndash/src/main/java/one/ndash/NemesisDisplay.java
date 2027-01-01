// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import one.ndash.PerformanceTelemetry.Metric;

/** Publicly readable package settings: legacy basic copy or a bounded dashboard group. */
class NemesisDisplay {
    private static final String KEY = "display_v1";

    // v1 fields: pages, preset, style, flags, then one unit per metric in this fixed order.
    private static final Metric[] METRICS = {
        Metric.SPEED, Metric.RPM, Metric.BOOST, Metric.POWER, Metric.TORQUE, Metric.OIL_TEMP,
        Metric.COOLANT_TEMP, Metric.BATTERY_CHARGE, Metric.STEERING_ANGLE, Metric.PEDAL_INPUT,
        Metric.BRAKE_INPUT, Metric.GEAR_SELECTOR, Metric.G_LONGITUDINAL, Metric.G_LATERAL
    };

    private static final String MY_DASH = "mydash.enabled.v1";
    private static final String[] FLAGS = {InstrumentStyle.COLORS, InstrumentStyle.FACES,
            "dashboard.buttons.hidden.v1", "driveModeClock"};

    private static IOException invalid() { return new IOException("Invalid display settings"); }

    private static boolean flag(Map<String,?> prefs, String key, boolean fallback) throws IOException {
        if (!prefs.containsKey(key)) return fallback;
        Object value = prefs.get(key);
        if (!(value instanceof Boolean)) throw invalid();
        return (Boolean)value;
    }

    private static String choice(Map<String,?> prefs, String key, Enum<?> fallback, Enum<?>[] allowed) throws IOException {
        if (!prefs.containsKey(key)) return fallback.name();
        Object value = prefs.get(key);
        for (Enum<?> option : allowed) if (option.name().equals(value)) return option.name();
        throw invalid();
    }

    static String encode(Map<String,?> prefs) throws IOException {
        if (prefs == null) throw invalid();
        boolean legacy = flag(prefs, MY_DASH, false);
        Object saved = prefs.get(DashboardPages.KEY);
        if (prefs.containsKey(DashboardPages.KEY) && !(saved instanceof String)) throw invalid();
        String pages = DashboardPages.restore((String)saved, legacy).encode();
        if (saved != null && !pages.equals(saved)) throw invalid(); // Do not accept restore's silent fallback.
        StringBuilder wire = new StringBuilder("v1.").append(pages)
                .append('.').append(choice(prefs, "theme", DashboardTheme.CARBON, DashboardTheme.values()))
                .append('.').append(choice(prefs, InstrumentStyle.KEY, InstrumentStyle.CLASSIC, InstrumentStyle.values()))
                .append('.');
        for (String key : FLAGS) wire.append(flag(prefs, key, !InstrumentStyle.FACES.equals(key)) ? '1' : '0');
        for (Metric m : METRICS) wire.append('.').append(choice(prefs, "unit." + m.name(), m.defaultUnit(), m.units()));
        String result = wire.toString();
        if (!result.matches("[a-zA-Z0-9_.,:-]{1,255}")) throw invalid();
        return result;
    }

    static Map<String,Object> decode(String payload) throws IOException {
        if (payload == null || payload.length() > 255) throw invalid();
        String[] fields = payload.split("\\.", -1);
        if (fields.length != 5 + METRICS.length || !"v1".equals(fields[0]) || fields[4].length() != FLAGS.length)
            throw invalid();
        Map<String,Object> prefs = new HashMap<>();
        prefs.put(DashboardPages.KEY, fields[1]);
        prefs.put(MY_DASH, DashboardPages.restore(fields[1], false).index(DashboardPages.Dashboard.MY_DASH) >= 0);
        prefs.put("theme", fields[2]);
        prefs.put(InstrumentStyle.KEY, fields[3]);
        for (int i = 0; i < FLAGS.length; i++) prefs.put(FLAGS[i], fields[4].charAt(i) == '1');
        for (int i = 0; i < METRICS.length; i++) prefs.put("unit." + METRICS[i].name(), fields[5 + i]);
        // Reuse the same allowlists; reject any repaired pages, invalid flag or extra data.
        if (!payload.equals(encode(prefs))) throw invalid();
        return prefs;
    }

    // NEMESIS writes every key, including empty defaults, followed by LF. Read the whole
    // bounded file even after a match: a duplicate or a torn last line invalidates it.
    // Metadata for the original one-key package and the complete, atomic 1.18 group.
    static final int PARTS = 13;
    static final class Values {
        final String basic;     // null = no package settings
        final String full;      // null = old descriptor, empty = ready for opt-in

        Values(String basic, String full) { this.basic = basic; this.full = full; }
        boolean same(Values that) {
            return that != null && java.util.Objects.equals(basic, that.basic)
                    && java.util.Objects.equals(full, that.full);
        }
    }

    static String parse(InputStream input) throws IOException {
        Values values = parseValues(input);
        return values.full == null ? values.basic : null;
    }

    static Values parseValues(InputStream input) throws IOException {
        byte[] bytes = new byte[4097];
        int size = 0;
        while (size < bytes.length) {
            int n = input.read(bytes, size, bytes.length - size);
            if (n < 0) break;
            if (n == 0) throw invalid();
            size += n;
        }
        if (size == 0 || size == bytes.length || bytes[size - 1] != '\n') throw invalid();
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString();
        Set<String> seen = new HashSet<>();
        String result = null;
        String[] parts = new String[PARTS];
        int found = 0;
        for (String line : text.split("\\r?\\n")) {
            if (!line.matches("[^\\x00-\\x1f\\x7f]*")) throw invalid();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq < 1) throw invalid();
            String key = line.substring(0, eq), value = line.substring(eq + 1);
            if (!key.matches("[A-Za-z0-9_][A-Za-z0-9_-]{0,31}") || !seen.add(key) || seen.size() > 256
                    || value.codePointCount(0, value.length()) > 255 || !value.equals(value.trim())) throw invalid();
            if (KEY.equals(key)) {
                if (!value.matches("[ -~]*")) throw invalid();
                result = value;
            } else if (key.startsWith("dash2_")) {
                int index = -1;
                for (int k = 0; k < PARTS; k++) if (key.equals("dash2_" + k)) index = k;
                if (index < 0 || !value.matches("[A-Za-z0-9_.-]*")) throw invalid();
                parts[index] = value;
                found++;
            }
        }
        if (found == 0) return new Values(result, null);
        if (found != PARTS || result == null) throw invalid();
        StringBuilder full = new StringBuilder();
        boolean ended = false;
        for (String part : parts) {
            if (ended && !part.isEmpty()) throw invalid();
            full.append(part);
            if (part.length() < 255) ended = true;
        }
        if (full.length() > 0 && !result.isEmpty()) throw invalid();
        return new Values(result, full.toString());
    }

    Values load() throws IOException {
        File file = new File("/data/nemesis/settings/one.ndash");
        try {
            if (!file.exists()) return new Values(null, null);
            if (!file.isFile()) throw invalid();
            try (InputStream input = new FileInputStream(file)) { return parseValues(input); }
        } catch (SecurityException denied) {
            throw new IOException("Cannot read NEMESIS settings");
        }
    }

    // Never update a lone legacy key against the new descriptor.
    String read() throws IOException {
        Values values = load();
        return values.full == null ? values.basic : null;
    }

    // One transaction, including the retired display_v1 value and every unused tail.
    // NEMESIS permits 14 key/value pairs per invocation by the package's ordinary UID.
    static ProcessBuilder command(String next) throws IOException {
        if (next == null || next.length() > 255 * PARTS ||
                (!next.isEmpty() && !next.matches("v2\\.[A-Za-z0-9_.-]+"))) throw invalid();
        java.util.List<String> args = new java.util.ArrayList<>();
        java.util.Collections.addAll(args, "/system/xbin/nemesis", "setting", "set", "--quiet", "one.ndash", KEY, "");
        for (int i = 0; i < PARTS; i++) {
            args.add("dash2_" + i);
            args.add(next.substring(Math.min(255 * i, next.length()), Math.min(255 * (i + 1), next.length())));
        }
        return new ProcessBuilder(args).redirectErrorStream(true);
    }

    void replace(Values expected, String next) throws IOException {
        ProcessBuilder request = command(next);
        if (expected.full == null || expected.basic == null || !expected.same(load())) throw invalid();
        long started = System.nanoTime();
        await(start(request), started);
        if (!new Values("", next).same(load())) throw new IOException("Automatic backup not confirmed");
    }

    final ProcessBuilder prepare(String payload) throws IOException {
        if (!"".equals(payload)) decode(payload);
        if (read() == null) throw new IOException("NEMESIS setting unavailable");
        return new ProcessBuilder("/system/xbin/nemesis", "setting", "set", "--quiet", "one.ndash", KEY, payload)
                .redirectErrorStream(true);
    }

    // API 19 has no timed waitFor. Bound the whole launch, discarding merged output without logging it.
    final void finish(Process process, String payload, long started) throws IOException {
        await(process, started);
        if (!payload.equals(read())) throw new IOException("NEMESIS save not confirmed");
    }

    private static void await(Process process, long started) throws IOException {
        try (InputStream out = process.getInputStream()) {
            process.getOutputStream().close();
            process.getErrorStream().close();
            byte[] discard = new byte[1024];
            while (System.nanoTime() - started < 3_000_000_000L) {
                int status;
                try { status = process.exitValue(); }
                catch (IllegalThreadStateException running) {
                    if (out.available() > 0) out.read(discard);
                    Thread.sleep(20);
                    continue;
                }
                if (status != 0) throw new IOException("NEMESIS save not confirmed");
                return;
            }
            throw new IOException("NEMESIS save timed out");
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
            throw new IOException("NEMESIS save interrupted");
        } finally {
            process.destroy();
        }
    }

    void write(String payload) throws IOException {
        ProcessBuilder command = prepare(payload);
        long started = System.nanoTime();
        finish(start(command), payload, started);
    }

    private static Process start(ProcessBuilder command) throws IOException {
        try { return command.start(); }
        catch (IOException | SecurityException denied) { throw new IOException("Cannot start NEMESIS"); }
    }
}

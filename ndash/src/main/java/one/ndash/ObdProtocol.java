// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Single-worker ELM327 reader. Only literal service 01 queries can reach the vehicle. */
final class ObdProtocol {
    interface Port {
        // Return one ASCII reply without the prompt. Throw on timeout or transport failure.
        String exchange(String command, int timeoutMs) throws IOException;
    }

    interface Clock {
        // Monotonic elapsed milliseconds, shared with the caller's freshness checks.
        long now();
    }

    enum Pid {
        SPEED("010D", 1), RPM("010C", 2), COOLANT("0105", 1), OIL("015C", 1),
        MAP("010B", 1), BARO("0133", 1), IAT("010F", 1), LOAD("0104", 1),
        THROTTLE("0111", 1), STFT1("0106", 1), LTFT1("0107", 1), STFT2("0108", 1),
        LTFT2("0109", 1), ADVANCE("010E", 1), VOLTS("0142", 2), RAIL("0123", 2),
        MAF("0110", 2), FUEL("012F", 1), AMBIENT("0146", 1), FUEL_RATE("015E", 2);

        final int code;
        private final String command;
        private final int bytes;

        Pid(String command, int bytes) {
            this.command = command;
            this.code = Integer.parseInt(command.substring(2), 16);
            this.bytes = bytes;
        }

        // SAE J1979 service 01. raw is the unsigned, big-endian data after the echoed PID.
        private float metric(int raw) {
            switch (this) {
                case SPEED: return raw;                             // km/h
                case RPM: return raw / 4f;
                case COOLANT: case OIL: case IAT: case AMBIENT: return raw - 40; // Celsius
                case MAP: case BARO: return raw;                    // absolute kPa
                case LOAD: case THROTTLE: case FUEL: return raw * 100f / 255;
                case STFT1: case LTFT1: case STFT2: case LTFT2: return (raw - 128) * 100f / 128;
                case ADVANCE: return raw / 2f - 64;                 // degrees
                case VOLTS: return raw / 1000f;
                case RAIL: return raw * 10;                         // gauge kPa, not PID 22 or 59
                case MAF: return raw / 100f;                        // g/s
                case FUEL_RATE: return raw / 20f;                   // L/h
                default: throw new AssertionError(this);
            }
        }
    }

    // Restore adapter defaults, require headers, disable protocol memory and try
    // automatic detection without asking the adapter to save a protocol.
    private static final String[] SETUP = {"ATD", "ATE0", "ATL0", "ATH1", "ATS1", "ATM0", "ATTP0"};
    private static final String[] PAGES = {"0100", "0120", "0140"};
    private static final int SETUP_MS = 1500;
    private static final int SEARCH_MS = 10000;
    private static final int READ_MS = 1000;
    private static final Pid[] PIDS = Pid.values();

    private final float[] values = new float[PIDS.length];
    private final long[] times = new long[PIDS.length];
    private final EnumSet<Pid> available = EnumSet.noneOf(Pid.class);
    private final ArrayDeque<Pid> primary = new ArrayDeque<>();
    private final ArrayDeque<Pid> secondary = new ArrayDeque<>();
    private boolean secondaryTurn;
    private final Port port;
    private final Clock clock;
    private String responder;

    ObdProtocol(Port port, Clock clock) {
        this.port = port;
        this.clock = clock;
        reset();
    }

    private void reset() {
        responder = null;
        available.clear();
        primary.clear();
        secondary.clear();
        secondaryTurn = false;
        Arrays.fill(values, Float.NaN);
        Arrays.fill(times, -1);
    }

    boolean supported(Pid pid) { return available.contains(pid); }
    float value(Pid pid) { return values[pid.ordinal()]; }
    long sampledAt(Pid pid) { return times[pid.ordinal()]; }

    void discover() throws IOException {
        reset();
        for (String command : SETUP) {
            if (!"OK".equals(reply(command, SETUP_MS))) throw new IOException("ELM setup failed: " + command);
        }
        Map<String, Long> first = read(PAGES[0], 4, SEARCH_MS);
        String address = choose(first);
        if (address == null) throw new IOException("No supported OBD CAN responder");
        long bits = first.get(address);
        EnumSet<Pid> found = advertised(bits, 0);
        for (int page = 1; page < PAGES.length && (bits & 1) != 0; page++) {
            Long next = read(PAGES[page], 4, READ_MS).get(address);
            if (next == null) break; // No guessing later pages; keep only earlier verified bits.
            bits = next;
            found.addAll(advertised(bits, page));
        }
        if (found.isEmpty()) throw new IOException("No supported live PIDs");
        responder = address;
        available.addAll(found);
        for (Pid pid : available) {
            if (pid == Pid.SPEED || pid == Pid.RPM || pid == Pid.MAP) primary.add(pid);
            else secondary.add(pid);
        }
        if (primary.isEmpty() || secondary.size() <= primary.size()) {
            primary.addAll(secondary);
            secondary.clear();
        }
    }

    private static EnumSet<Pid> advertised(long bits, int page) {
        EnumSet<Pid> fields = EnumSet.noneOf(Pid.class);
        for (Pid pid : PIDS) {
            int bit = pid.code - page * 32;
            if (bit >= 1 && bit <= 32 && (bits & (1L << (32 - bit))) != 0) fields.add(pid);
        }
        return fields;
    }

    // Prefer the conventional engine when useful, then RPM, then most fields.
    // read() orders equal candidates by CAN ID, not by arrival time.
    private static String choose(Map<String, Long> first) {
        String best = null;
        int bestScore = -1;
        for (Map.Entry<String, Long> entry : first.entrySet()) {
            String address = entry.getKey();
            if (entry.getValue() == null) continue;
            long bits = entry.getValue();
            EnumSet<Pid> fields = advertised(bits, 0);
            if (fields.isEmpty() && (bits & 1) == 0) continue;
            if (!fields.isEmpty() && (address.equals("7E8") || address.equals("18DAF110"))) return address;
            int score = fields.size() + (fields.contains(Pid.RPM) ? PIDS.length : 0);
            if (score > bestScore) {
                best = address;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * One request, even on a miss. Alternate speed/RPM/MAP and the other sensors,
     * each round-robin. Use one ring when there are no fast PIDs or the other
     * group is no larger. Worst gaps: 6 calls fast, 34 others (900 / 5100 ms
     * at 150 ms between starts). The caller owns pacing, leases and retries.
     */
    Pid poll() throws IOException {
        if (primary.isEmpty()) throw new IOException("No supported PIDs");
        ArrayDeque<Pid> ring = secondaryTurn ? secondary : primary;
        Pid pid = ring.remove();
        ring.add(pid);
        secondaryTurn = !secondaryTurn && !secondary.isEmpty();
        int i = pid.ordinal();
        values[i] = Float.NaN;
        times[i] = -1;
        long start = clock.now();
        Long raw = read(pid.command, pid.bytes, READ_MS).get(responder);
        if (raw != null) {
            values[i] = pid.metric(raw.intValue());
            times[i] = start;
        }
        return pid;
    }

    private static final Pattern ASCII = Pattern.compile("[ -~\r\n]*");
    private static final Pattern LINES = Pattern.compile("\r+");

    private String reply(String command, int timeoutMs) throws IOException {
        String text = port.exchange(command, timeoutMs);
        if (text == null || text.length() > 4096 || !ASCII.matcher(text).matches()) return "";
        text = skipLine(text.trim().toUpperCase(Locale.US).replace('\n', '\r'), command);
        return command.equals(PAGES[0]) ? skipLine(text, "SEARCHING...") : text;
    }

    // An optional echo or search banner must occupy a complete leading line.
    private static String skipLine(String text, String expected) {
        int end = text.indexOf('\r');
        if (end < 0 || !text.substring(0, end).trim().equals(expected)) return text;
        return text.substring(end + 1).trim();
    }

    // Require an OBD reply ID and intact byte boundaries. Extended headers can be
    // one word or four octets; some adapters render the entire frame without spaces.
    private static final String CAN_ID = "(?:7E[89A-F]|18DAF1[0-9A-F]{2})";
    private static final Pattern FRAME = Pattern.compile(
            "(?:" + CAN_ID + "|18 +DA +F1 +[0-9A-F]{2})(?: +[0-9A-F]{2}){4,8}"
            + "|" + CAN_ID + "(?:[0-9A-F]{2}){4,8}");
    private static final Pattern PADDING = Pattern.compile("(00|55|AA|CC|FF)\\1*");

    private Map<String, Long> read(String command, int bytes, int timeoutMs) throws IOException {
        String prefix = "0" + (bytes + 2) + "41" + command.substring(2);
        Map<String, Long> frames = new TreeMap<>();
        int width = 0;
        for (String line : LINES.split(reply(command, timeoutMs))) {
            line = line.trim();
            if (!FRAME.matcher(line).matches()) return Collections.emptyMap();
            String hex = line.replace(" ", "");
            int header = hex.startsWith("7") ? 3 : 8;
            if (width != 0 && header != width) return Collections.emptyMap();
            width = header;
            String address = hex.substring(0, header);
            // Tester, null and broadcast addresses aren't physical responders.
            if (address.equals("18DAF1F1") || address.equals("18DAF1FE") || address.equals("18DAF1FF")) {
                return Collections.emptyMap();
            }
            String data = hex.substring(header);
            boolean negative = data.startsWith("037F01");
            int end = negative ? 8 : 6 + bytes * 2;
            if (!negative && !data.startsWith(prefix)) return Collections.emptyMap();
            // Either the adapter stripped all padding or CAN carried eight bytes.
            if (data.length() != end && (data.length() != 16 || !PADDING.matcher(data.substring(end)).matches())) {
                return Collections.emptyMap();
            }
            // A service 01 refusal is not data. Remember its sender so a contradictory
            // positive from that same address cannot win by arriving first (or last).
            Long raw = negative ? null : Long.valueOf(data.substring(6, end), 16);
            if (frames.containsKey(address) && !Objects.equals(frames.get(address), raw)) return Collections.emptyMap();
            frames.put(address, raw);
        }
        return frames;
    }
}

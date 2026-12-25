// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import static one.ndash.UnifiedEvidence.count;

/** V9. Capture-local counters. No packets, vehicle queries, or new display interpretations. */
final class ComparisonEvidence {
    static final String MARK = "# Passive comparison: local observations only, not sensor support or a Park test.\n";
    private static final String MOTION = "# Poll precision: stopped <= 0.5 km/h, moving > 0.5; unknown without fresh valid speed."
            + " Repeats count. Valid includes zero.\n"
            + "# comparison_motion,motion,polls,rpm_valid,rpm_zero,rpm_missing,boost_valid,boost_zero,boost_missing\n";
    private static final String[] STATES = {"stopped", "moving", "unknown"};
    private static final int STOPPED = 0, MOVING = 1, UNKNOWN = 2;

    // Column order is shared by the saver and the consistency checks. Only the first three count polls.
    private static final int SPAN = 10_000;
    private static final int POWER = 3, RPM = 4, RPM_ZERO = 5, BOOST = 6, BOOST_ZERO = 7,
            THERMAL = 8, VALID_TEMP = 9, GEAR = 10, LONG_GEAR = 11, PAIRS = 12, CHANGES = 13,
            POS20 = 14, POS21 = 15, CHASSIS = 16, MODE = 17, WIDTH = 18;
    private static final String COUNTERS = "power_callbacks,rpm_valid,rpm_zero,boost_valid,boost_zero,"
            + "temperature_callbacks,temperature_valid,gear_callbacks,gear_41,gear41_pairs,gear41_changes,"
            + "pos20_changes,pos21_changes,chassis_callbacks,mode_events\n";
    private static final String WINDOW = "# 10000 ms windows from consent. Callbacks by receipt, not polling rate. Valid temperature = either channel.\n"
            + "# N Add Info: consecutive 41-byte pairs, counted at second receipt. Positions 20/21 zero-based, changes only; no decoding.\n"
            + "# comparison_window,start_ms,stopped_polls,moving_polls,unknown_polls," + COUNTERS;
    private static final String LISTENER = "# First automatic listener attempt in this log: by receipt, ties in recorder order. Includes later manual reconnects."
            + " Registration is not a receipt or proof of recovery.\n"
            + "# comparison_listener,phase,first_auto_ms," + COUNTERS;
    private final int[] before = new int[WIDTH];
    private long firstAuto = -1;

    private void sumInto(int[] totals) {
        for (int i = 0; i <= lastWindow; i++) {
            for (int j = POWER; j < WIDTH; j++) totals[j] += windows[i][j];
        }
    }

    // One bounded snapshot, never another listener or per-callback record. Ties follow the capture lock.
    void automaticAttempt(long ms) {
        if (firstAuto >= 0) return;
        firstAuto = ms;
        sumInto(before);
    }

    private final int[][] windows = new int[(int) (AdvancedLog.LIMIT_MS / SPAN)][WIDTH];
    private int lastWindow;

    private int[] window(long ms) {
        int i = (int) ms / SPAN;
        if (i > lastWindow) lastWindow = i;
        return windows[i];
    }

    private void record(long ms, int[] row, int column) {
        row[column]++;
        // A delayed, still-eligible receipt can arrive after the retry marker. Keep its original side.
        if (ms < firstAuto) before[column]++;
    }

    void power(long ms, float rpm, float boost) {
        int[] row = window(ms);
        record(ms, row, POWER);
        if (!Float.isNaN(rpm)) record(ms, row, RPM);
        if (rpm == 0) record(ms, row, RPM_ZERO);
        if (!Float.isNaN(boost)) record(ms, row, BOOST);
        if (boost == 0) record(ms, row, BOOST_ZERO);
    }

    void gear(long ms, int length, long changed) {
        int[] row = window(ms);
        record(ms, row, GEAR);
        if (length == 41) record(ms, row, LONG_GEAR);
        if (changed < 0) return;
        record(ms, row, PAIRS);
        if (changed != 0) record(ms, row, CHANGES);
        if ((changed & 1L << 20) != 0) record(ms, row, POS20);
        if ((changed & 1L << 21) != 0) record(ms, row, POS21);
    }

    void thermal(long ms, boolean valid) {
        int[] row = window(ms);
        record(ms, row, THERMAL);
        if (valid) record(ms, row, VALID_TEMP);
    }

    void chassis(long ms) { record(ms, window(ms), CHASSIS); }
    void mode(long ms) { record(ms, window(ms), MODE); }

    private static void appendCounts(StringBuilder out, int[] row, int first) {
        for (int i = first; i < WIDTH; i++) out.append(',').append(row[i]);
        out.append('\n');
    }

    private static final class Polls {
        int polls, rpmValid, rpmZero, boostValid, boostZero;

        void add(int rpm, int boost) {
            polls++;
            if (rpm >= 0) rpmValid++;
            if (rpm == 0) rpmZero++;
            if (boost >= 0) boostValid++;
            if (boost == 0) boostZero++;
        }

        void appendTo(StringBuilder out, String state) {
            out.append("comparison_motion,").append(state).append(',').append(polls)
                    .append(',').append(rpmValid).append(',').append(rpmZero).append(',').append(polls - rpmValid)
                    .append(',').append(boostValid).append(',').append(boostZero).append(',').append(polls - boostValid).append('\n');
        }
    }

    private final Polls[] motion = {new Polls(), new Polls(), new Polls()};

    // Use precisely the cells recorded in the poll. Unknown is not zero or a stale moving state.
    void poll(long elapsed, int speedX10, int rpm, int boost) {
        int state = speedX10 < 0 ? UNKNOWN : speedX10 <= 5 ? STOPPED : MOVING;
        motion[state].add(rpm, boost);
        window(elapsed)[state]++;
    }

    private void appendMotion(StringBuilder out) {
        out.append(MARK).append(MOTION);
        for (int i = 0; i < motion.length; i++) motion[i].appendTo(out, STATES[i]);
    }

    void appendTo(StringBuilder out, long duration) {
        appendMotion(out);
        out.append(WINDOW);
        int last = Math.max(lastWindow, (int) (duration - 1) / SPAN);
        for (int w = 0; w <= last; w++) {
            out.append("comparison_window,").append(w * SPAN);
            appendCounts(out, windows[w], 0);
        }
        out.append(LISTENER);
        int[] totals = new int[WIDTH];
        sumInto(totals);
        if (firstAuto < 0) {
            out.append("comparison_listener,NO_AUTO,");
        } else {
            out.append("comparison_listener,BEFORE_AUTO,").append(firstAuto);
            appendCounts(out, before, POWER);
            for (int j = POWER; j < WIDTH; j++) totals[j] -= before[j];
            out.append("comparison_listener,AFTER_AUTO,").append(firstAuto);
        }
        appendCounts(out, totals, POWER);
    }

    static boolean present(String text) {
        return text.contains("\n# Passive comparison:") || text.contains("\n# comparison_") || text.contains("\ncomparison_");
    }

    // A bounded numeric cell reader: no split of a full log or allocation for every poll field.
    private static int number(String text, int at, int end) {
        if (end == at) return -1;
        if (end < at || end - at > 6 || end > at + 1 && text.charAt(at) == '0') throw new NumberFormatException();
        int value = 0;
        for (int i = at; i < end; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') throw new NumberFormatException();
            value = value * 10 + c - '0';
        }
        return value;
    }

    // Rebuild the motion table from the existing poll cells; never count a pre-consent or future sample.
    private boolean replay(String text) {
        String header = "\n" + AdvancedLog.COLUMNS + "\n";
        int pos = text.indexOf(header);
        if (pos < 0) return false;
        pos += header.length();
        int[] cell = new int[14];
        int last = -1, rows = 0, speeds = 0, rpms = 0, boosts = 0;
        while (text.startsWith("poll,", pos)) {
            int end = text.indexOf('\n', pos);
            if (end < 0 || end - pos > 1024) return false;
            pos += 5;
            // elapsed, HSCAN age, speed; skip pedal through Park; power age, size, RPM and boost.
            for (int i = 1; i < cell.length; i++) {
                int comma = text.indexOf(',', pos);
                if (comma < 0 || comma >= end) return false;
                if (i <= 3 || i >= 10) cell[i] = number(text, pos, comma);
                pos = comma + 1;
            }
            int ms = cell[1], age = cell[2], speed = cell[3], powerAge = cell[10], bytes = cell[11];
            int rpm = cell[12], boost = cell[13];
            if (ms <= 0 || ms >= AdvancedLog.LIMIT_MS || last >= 0 && ms - last < AdvancedLog.STEP
                    || age >= AdvancedLog.AGE || age >= ms || speed > 4000 || speed >= 0 && age < 0
                    || powerAge >= AdvancedLog.AGE || powerAge >= ms || (bytes < 0) != (powerAge < 0)
                    || rpm >= 0 && bytes != 8 || boost >= 0 && rpm < 0) return false;
            poll(ms, speed, rpm, boost);
            if (speed >= 0) speeds++;
            if (rpm >= 0) rpms++;
            if (boost >= 0) boosts++;
            rows++;
            last = ms;
            pos = end + 1;
        }
        return rows == count(text, "rows") && speeds == count(text, "speed_rows")
                && rpms == count(text, "rpm_rows") && boosts == count(text, "boost_rows");
    }

    private static int readCounts(String text, int at, int[] row, int first) {
        int end = text.indexOf('\n', at);
        if (end < 0 || end - at > WIDTH * 7) return -1;
        for (int i = first; i < WIDTH; i++) {
            int next = i == WIDTH - 1 ? end : text.indexOf(',', at);
            if (next < 0 || next > end || (row[i] = number(text, at, next)) < 0) return -1;
            at = next + 1;
        }
        return row[RPM] <= row[POWER] && row[RPM_ZERO] <= row[RPM]
                && row[BOOST] <= row[RPM] && row[BOOST_ZERO] <= row[BOOST]
                && row[VALID_TEMP] <= row[THERMAL] && row[LONG_GEAR] <= row[GEAR]
                && row[PAIRS] <= row[LONG_GEAR] && row[CHANGES] <= row[PAIRS]
                && row[POS20] <= row[CHANGES] && row[POS21] <= row[CHANGES] ? at : -1;
    }

    private static String field(String text, String name, int limit) {
        String key = "\n" + name + "=";
        int at = text.indexOf(key);
        if (at < 0 || text.indexOf(key, at + 1) >= 0) throw new NumberFormatException();
        at += key.length();
        int end = text.indexOf('\n', at);
        if (end < at || end - at > limit) throw new NumberFormatException();
        return text.substring(at, end);
    }

    // V8 retains at most 128 changed-pair masks. Reconcile that prefix even in a long capture.
    private boolean checkChanges(String text, int[] totals) {
        int pairs = totals[PAIRS], changes = totals[CHANGES], omitted = count(text, "gear41_trace_omitted");
        if (pairs != count(text, "gear41_pairs") || pairs >= Math.max(1, totals[LONG_GEAR])
                || pairs < totals[LONG_GEAR] - (totals[GEAR] - totals[LONG_GEAR]) - 1
                || omitted != Math.max(0, changes - VolunteerHealth.TRACE_LIMIT)
                || !field(text,"gear41_changes",6).equals(pairs == 0 ? "" : Integer.toString(changes))) return false;
        int packet = text.indexOf("\npacket_change,gear,41,") + 1;
        if ((totals[LONG_GEAR] > 0) != (packet > 0)) return false;
        long seen = 0;
        if (packet > 0) {
            String[] row = text.substring(packet, text.indexOf('\n',packet)).split(",", -1);
            if (row.length != 7 || !row[3].equals(Integer.toString(totals[LONG_GEAR]))) return false;
            if (!row[6].isEmpty()) for (String pos : row[6].split("\\|")) seen |= 1L << Integer.parseInt(pos);
        }
        if (totals[POS20] > 0 && (seen & 1L << 20) == 0 || totals[POS21] > 0 && (seen & 1L << 21) == 0) return false;
        String trace = field(text, "gear41_change_trace", VolunteerHealth.TRACE_LIMIT * 20);
        if (changes == 0) return trace.isEmpty();
        String[] entries = trace.split(";", -1);
        if (entries.length != changes - omitted) return false;
        int index = 0, previous = 0;
        for (int w = 0; w < windows.length; w++) {
            int[] row = windows[w];
            int n = Math.min(entries.length - index, row[CHANGES]), a = 0, b = 0;
            for (int j = 0; j < n; j++) {
                String event = entries[index++];
                int colon = event.indexOf(':');
                int ms = number(event, 0, colon);
                if (ms <= 0 || ms < previous || ms / SPAN != w) return false;
                previous = ms;
                String bits = event.substring(colon + 1);
                long mask = Long.parseLong(bits, 16);
                if (mask <= 0 || (mask & ~seen) != 0 || !bits.equals(Long.toHexString(mask))) return false;
                if ((mask & 1L << 20) != 0) a++;
                if ((mask & 1L << 21) != 0) b++;
            }
            int missing = row[CHANGES] - n;
            if (row[POS20] < a || row[POS20] > a + missing || row[POS21] < b || row[POS21] > b + missing) return false;
        }
        return true;
    }

    // A coordinated change to both new tables must still agree with V8's accepted RPM range.
    private static boolean checkRpmZeros(String text, int[] totals) {
        int at = text.indexOf("\nsignal,rpm,") + 1;
        if (at <= 0) return false;
        String[] row = text.substring(at, text.indexOf('\n', at)).split(",", -1);
        if (row.length != 11) return false;
        if (totals[RPM] == 0) return row[8].isEmpty() && row[9].isEmpty();
        float minimum = Float.parseFloat(row[8]), maximum = Float.parseFloat(row[9]);
        return minimum >= 0 && maximum >= minimum && !Float.isInfinite(maximum)
                && (minimum == 0) == (totals[RPM_ZERO] > 0) && (maximum == 0) == (totals[RPM_ZERO] == totals[RPM]);
    }

    // Activity has already been validated against the original feed, signal and rejection counts.
    private static final int[] LINKED = {POWER, RPM, BOOST, THERMAL, GEAR, CHASSIS, MODE};
    private static final String[] ACTIVITY = {"power,callback", "power,rpm", "power,boost_est_psi",
            "thermal,callback", "gear,callback", "chassis,callback", "mode_event,callback"};

    private int validateWindows(String text, int at) {
        if (!text.startsWith(WINDOW, at)) return -1;
        at += WINDOW.length();
        int[] first = new int[WIDTH], last = new int[WIDTH], expected = new int[WIDTH], totals = new int[WIDTH];
        int end = Math.max(lastWindow, (count(text,"duration_ms") - 1) / SPAN);
        for (int i = 0; i < LINKED.length; i++) {
            int col = LINKED[i];
            int pos = text.indexOf("\nactivity," + ACTIVITY[i] + ",") + 1;
            if (pos == 0) return -1;
            String[] row = text.substring(pos, text.indexOf('\n', pos)).split(",", -1);
            if (row.length != 12) return -1;
            expected[col] = Integer.parseInt(row[4]);
            if (expected[col] == 0) continue;
            first[col] = Integer.parseInt(row[6]);
            last[col] = Integer.parseInt(row[7]);
            // The stop stamp can precede the final accepted receipt while waiting for the lock.
            end = Math.max(end, last[col] / SPAN);
        }
        if (end >= windows.length) return -1;
        for (int w = 0; w <= end; w++) {
            String prefix = "comparison_window," + w * SPAN + ",";
            if (!text.startsWith(prefix, at)) return -1;
            int[] row = windows[w];
            int stopped = row[STOPPED], moving = row[MOVING], unknown = row[UNKNOWN];
            at = readCounts(text, at + prefix.length(), row, 0);
            if (at < 0 || row[STOPPED] != stopped || row[MOVING] != moving || row[UNKNOWN] != unknown
                    || totals[LONG_GEAR] == 0 && row[PAIRS] > 0 && row[PAIRS] == row[LONG_GEAR]) return -1;
            for (int col : LINKED) {
                int begin = first[col] / SPAN, finish = last[col] / SPAN;
                if (row[col] > 0 && (w < begin || w > finish)
                        || row[col] == 0 && expected[col] > 0 && (w == begin || w == finish)) return -1;
            }
            for (int i = POWER; i < WIDTH; i++) totals[i] += row[i];
        }
        for (int col : LINKED) if (totals[col] != expected[col]) return -1;
        if (totals[BOOST_ZERO] != count(text, "boost_zero")
                || totals[THERMAL] - totals[VALID_TEMP] != count(text, "thermal_neither")
                || totals[LONG_GEAR] != count(text, "gear_41")
                || totals[GEAR] - totals[LONG_GEAR] != count(text, "gear_shape_other")
                || !checkRpmZeros(text, totals) || !checkChanges(text, totals)) return -1;
        return validateListener(text, at, totals, first, last);
    }

    private static boolean trailAgrees(String text, int retries, int first) {
        int omitted = count(text, "listener_events_omitted");
        String trail = field(text, "listener_events_ms", 2100);
        if (omitted < 0 || omitted > 0 && trail.length() < 2048) return false;
        int attempts = 0, manual = 0, returns = 0;
        if (!trail.isEmpty()) for (String event : trail.split(";", -1)) {
            int colon = event.indexOf(':');
            int ms = number(event, 0, colon);
            if (ms <= 0 || ms >= AdvancedLog.LIMIT_MS) return false;
            String kind = event.substring(colon + 1);
            if (kind.equals("MANUAL")) { manual++; continue; }
            if (kind.equals("TEMP_RETURN")) { returns++; continue; }
            if (kind.equals("RESTORE_ATTEMPT")) continue;
            boolean known = false;
            for (FeedRecovery.Reason reason : FeedRecovery.Reason.values()) {
                if (!kind.equals(reason.name())) continue;
                if (attempts++ == 0 && ms != first) return false;
                known = true;
            }
            for (FeedRecovery.State state : FeedRecovery.State.values()) if (kind.equals(state.name())) known = true;
            if (!known) return false;
        }
        int unlisted = retries - attempts;
        int extraManual = count(text,"manual_reconnects") - manual;
        int extraReturns = count(text,"temp_returns") - returns;
        return unlisted >= 0 && extraManual >= 0 && extraReturns >= 0 && unlisted + extraManual + extraReturns <= omitted;
    }

    private int validateListener(String text, int at, int[] totals, int[] first, int[] last) {
        if (!text.startsWith(LISTENER, at)) return -1;
        at += LISTENER.length();
        int retries = count(text, "auto_retries");
        if (retries < 0) return -1;
        int boundary = -1;
        String prefix = "comparison_listener,NO_AUTO,,";
        if (retries > 0) {
            String label = "comparison_listener,BEFORE_AUTO,";
            if (!text.startsWith(label, at)) return -1;
            at += label.length();
            int comma = text.indexOf(',', at);
            boundary = number(text, at, comma);
            if (boundary <= 0 || boundary >= AdvancedLog.LIMIT_MS) return -1;
            at = readCounts(text, comma + 1, before, POWER);
            if (at < 0) return -1;
            // Only the window containing the marker can mix the two sides of a normal handoff.
            int split = boundary / SPAN;
            for (int j = POWER; j < WIDTH; j++) {
                int early = 0;
                for (int w = 0; w < split; w++) early += windows[w][j];
                if (before[j] < early || before[j] > early + windows[split][j]) return -1;
            }
            for (int j : LINKED) {
                if (totals[j] == 0) continue;
                if (first[j] < boundary && before[j] == 0 || first[j] > boundary && before[j] > 0
                        || last[j] < boundary && before[j] != totals[j] || last[j] > boundary && before[j] == totals[j]) return -1;
            }
            prefix = "comparison_listener,AFTER_AUTO," + boundary + ",";
        }
        if (!text.startsWith(prefix, at) || !trailAgrees(text, retries, boundary)) return -1;
        int[] remaining = new int[WIDTH];
        at = readCounts(text, at + prefix.length(), remaining, POWER);
        if (at < 0) return -1;
        for (int j = POWER; j < WIDTH; j++) if (before[j] + remaining[j] != totals[j]) return -1;
        return at;
    }

    static int validate(String text, int at) {
        if (!text.startsWith(MARK, at) || text.indexOf("\n# Passive comparison:") != at - 1
                || text.indexOf("\n# comparison_") < at || text.indexOf("\ncomparison_") < at) return -1;
        ComparisonEvidence expected = new ComparisonEvidence();
        try {
            if (!expected.replay(text)) return -1;
            StringBuilder out = new StringBuilder();
            expected.appendMotion(out);
            if (!text.startsWith(out.toString(), at)) return -1;
            return expected.validateWindows(text, at + out.length());
        } catch (NumberFormatException invalid) { return -1; }
    }

    private static String callbackSummary(String text, int pos) {
        if (!text.startsWith(WINDOW, pos)) return "";
        pos += WINDOW.length();
        String prefix = "comparison_window,";
        int[] row = new int[WIDTH];
        int moving = 0, power = 0, gear = 0;
        try {
            for (int w = 0; w < AdvancedLog.LIMIT_MS / SPAN && text.startsWith(prefix, pos); w++) {
                pos += prefix.length();
                int comma = text.indexOf(',', pos);
                if (number(text, pos, comma) != w * SPAN) return "";
                pos = readCounts(text, comma + 1, row, 0);
                if (pos < 0) return "";
                if (row[MOVING] == 0) continue;
                moving++;
                if (row[POWER] > 0) power++;
                if (row[GEAR] > 0) gear++;
            }
        } catch (NumberFormatException invalid) { return ""; }
        if (!text.startsWith(LISTENER, pos)) return "";
        String windows = moving == 0 ? "" : "10 s windows with movement: " + moving
                + "  ·  Power in " + power + "  ·  N Add Info in " + gear + "\n";
        return windows + listenerSummary(text, pos + LISTENER.length());
    }

    private static String listenerSummary(String text, int pos) {
        boolean split = text.startsWith("comparison_listener,BEFORE_AUTO,", pos);
        int[][] rows = new int[2][WIDTH];
        try {
            for (int i = split ? 0 : 1; i < 2; i++) {
                for (int j = 0; j < 3; j++) {
                    pos = text.indexOf(',', pos) + 1;
                    if (pos == 0) return "";
                }
                pos = readCounts(text, pos, rows[i], POWER);
                if (pos < 0) return "";
            }
        } catch (NumberFormatException invalid) { return ""; }
        int[] a = rows[0], b = rows[1];
        String attempts = split ? "Before → after first auto attempt: power messages " + a[POWER] + " → " + b[POWER]
                + "  ·  N Add Info " + a[GEAR] + " → " + b[GEAR]
                + "  ·  Valid RPM " + a[RPM] + " → " + b[RPM] + "  ·  Boost " + a[BOOST] + " → " + b[BOOST]
                : "No automatic listener attempt in this log.";
        int pairs = a[PAIRS] + b[PAIRS];
        String changes = pairs == 0 ? "no comparable pairs" : "position 20 / 21 changes: "
                + (a[POS20] + b[POS20]) + " / " + (a[POS21] + b[POS21]) + " in " + pairs + " pairs";
        int messages = a[POWER] + b[POWER];
        String power = messages > 0 ? "Power messages: " + messages
                + "  ·  Valid RPM: " + (a[RPM] + b[RPM]) + " (" + (a[RPM_ZERO] + b[RPM_ZERO]) + " zero)"
                + "  ·  Valid boost: " + (a[BOOST] + b[BOOST]) + " (" + (a[BOOST_ZERO] + b[BOOST_ZERO]) + " zero)\n"
                : a[GEAR] + b[GEAR] > 0 ? "N Add Info arrived, but there was no power input for RPM/boost.\n" : "";
        return power + attempts + "\nN Add Info (41 bytes) · " + changes + "\n";
    }

    static String summary(String text) {
        int pos = text.indexOf(MOTION);
        if (pos < 0) return "";
        pos += MOTION.length();
        String[][] rows = new String[3][];
        for (int i = 0; i < rows.length; i++) {
            int end = text.indexOf('\n', pos);
            if (end < 0 || end - pos > 96) return "";
            rows[i] = text.substring(pos, end).split(",", -1);
            if (rows[i].length != 9) return "";
            pos = end + 1;
        }
        String[] moving = rows[MOVING];
        String scope = !moving[2].equals("0") ? "Moving: " + moving[2] + " polls  ·  Valid RPM: " + moving[3]
                + "  ·  Valid boost: " + moving[6] + " (" + moving[7] + " zero)"
                : rows[STOPPED][2].equals("0") ? "No fresh speed in sampled polls."
                : "No movement observed above this threshold.";
        return "Movement: recorded speed > 0.5 km/h (rounded to tenths).\n"
                + scope + "\nStopped: " + rows[STOPPED][2] + "  ·  Unknown speed: " + rows[UNKNOWN][2] + " polls\n"
                + callbackSummary(text, pos);
    }
}

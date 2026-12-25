// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** V6 evidence from the existing receive path only. Owned by AdvancedLog's capture lock. */
final class UnifiedEvidence {
    static final String GEAR = "# gear_detail,elapsed_ms,packet_bytes,sel,scu,ems_current,reverse,tcu_target,tcu_alternate,tcu_drive_warning_raw,ems_up,ems_down,ems_desired,at_word_raw,gear_type,target_confirm,at_word_below_sentinel\n";
    static final String MANUAL = "# manual_b4,elapsed_ms,packet_bytes,candidate_b4_raw\n";
    static final String CONTEXT = "# indexed_poll,elapsed_ms,hscan_state,gear_sample_age_ms,dct_qualification,profile_mask,profile_age_ms,power_est_hp_x10,torque_est_lbft_x10\n";
    private static final int GEAR_BUDGET = 192 * 1024;
    private static final int GEAR_SPACING = 125, HEARTBEAT = 1000;
    private static final int MANUAL_BUDGET = 96 * 1024;

    static final class Device {
        static final Device UNKNOWN = new Device("", "", "", -1);
        final String model, device, android;
        final int sdk;
        Device(String model, String device, String android, int sdk) {
            this.model = softwareToken(model);
            this.device = softwareToken(device);
            this.android = softwareToken(android);
            this.sdk = sdk >= 1 && sdk <= 999 ? sdk : -1;
        }
        private static String softwareToken(String value) {
            // Only the caller's fixed software descriptors. No unique identifiers, free-form notes or control chars.
            return value != null && value.length() <= 96 && value.matches("[A-Za-z0-9_.() +/-]+") ? value : "";
        }
        String fields() {
            return "\nhead_unit_model=" + model + "\nhead_unit_device=" + device + "\nandroid_release=" + android
                    + "\nandroid_sdk=" + (sdk < 0 ? "" : Integer.toString(sdk));
        }
    }

    private final boolean legacyLayout, manual, manualEligible;
    private final GearFeedback.Transmission ownerChoice;
    private final StringBuilder gear = new StringBuilder(), b4 = new StringBuilder(), context = new StringBuilder();
    private final StringBuilder columns = new StringBuilder(80);
    private String previous;
    private long lastGear = -1;
    private int gearRows, gearOmitted, gearReduced, rawReceipts, manualDistinct, manualRows, manualOmitted;
    private int manualOutsideWindow, manualInputRows;
    // Pack a local time, insertion index, and one qualified byte (0 encodes a shape break). No packets are retained.
    private long[] manualReceipts;
    private int contextRows, outputRows, profileRows;

    UnifiedEvidence(boolean legacyLayout, GearFeedback.Transmission choice, String product, String incremental) {
        this.legacyLayout = legacyLayout;
        ownerChoice = choice;
        manual = choice == GearFeedback.Transmission.MANUAL;
        manualEligible = manual && ManualGearCapture.candidateProfile(product, incremental);
        if (manualEligible) manualReceipts = new long[ManualGearCapture.CALLBACK_LIMIT];
    }

    void gear(long at, byte[] packet) {
        int length = packet == null ? -1 : packet.length;
        // Preserve the exact prior gear-only layout; other radios always get lengths and coverage, never these offsets.
        if (lastGear < 0 || at - lastGear >= GEAR_SPACING) {
            columns.setLength(0);
            number(columns, length);
            GearFeedback.appendGearFields(columns, legacyLayout, packet);
            String sample = columns.toString();
            if (!sample.equals(previous) || at - lastGear >= HEARTBEAT) {
                previous = sample;
                lastGear = at;
                if (gear.length() + sample.length() + 32 <= GEAR_BUDGET) {
                    gear.append("gear_detail,").append(at).append(sample).append('\n');
                    gearRows++;
                } else gearOmitted++;
            } else gearReduced++;
        } else gearReduced++;
    }

    void manualReceipt(long at, byte[] packet) {
        if (manualReceipts == null) return;
        boolean valid = packet != null && packet.length == 41;
        if (at >= ManualGearCapture.DURATION_MS) { if (valid) manualOutsideWindow++; return; }
        if (manualInputRows >= manualReceipts.length) { if (valid) manualOmitted++; return; }
        int code = valid ? (packet[4] & 255) + 1 : 0;
        manualReceipts[manualInputRows] = (at << 32) | ((long) manualInputRows << 9) | code;
        manualInputRows++;
    }

    void finishManual(long end) {
        if (manualReceipts == null) return;
        Arrays.sort(manualReceipts, 0, manualInputRows);
        boolean[] seen = new boolean[256];
        int lastCode = -1;
        long lastAt = -1;
        for (int i = 0; i < manualInputRows; i++) {
            long receipt = manualReceipts[i], at = receipt >>> 32;
            if (at >= end) break;
            int code = (int) (receipt & 511) - 1;
            if (code < 0) { lastCode = -1; continue; }
            rawReceipts++;
            if (!seen[code]) { seen[code] = true; manualDistinct++; }
            if (code == lastCode && at - lastAt < HEARTBEAT) continue;
            lastCode = code;
            lastAt = at;
            if (b4.length() + 32 <= MANUAL_BUDGET) {
                b4.append("manual_b4,").append(at).append(",41,").append(code).append('\n');
                manualRows++;
            } else manualOmitted++;
        }
        manualReceipts = null;
    }

    void poll(long elapsed, String hscan, long gearAge, ConfirmedDctSelector.Detection detection,
              int profileMask, long profileAge, Frame output) {
        context.append("indexed_poll,").append(elapsed).append(',').append(hscan == null ? "NOT_REPORTED" : hscan);
        number(context, gearAge);
        context.append(',');
        // Qualification is identity context, not a range. Do not use the profile from before capture.
        if (detection != null && legacyLayout) context.append(detection.name());
        boolean hasProfile = profileMask >= 0 && profileAge >= 0;
        number(context, hasProfile ? profileMask : -1);
        number(context, hasProfile ? profileAge : -1);
        float power = output == null ? Float.NaN : output.get(Metric.POWER);
        float torque = output == null ? Float.NaN : output.get(Metric.TORQUE);
        boolean powerValid = scaled(context, power), torqueValid = scaled(context, torque);
        if (powerValid || torqueValid) outputRows++;
        if (hasProfile) profileRows++;
        contextRows++;
        context.append('\n');
    }

    static boolean anyTable(String s) { return has(s, GEAR) || has(s, MANUAL) || has(s, CONTEXT); }
    private static boolean has(String s, String columns) { return s.contains("\n" + columns); }

    // V7 prefixes two tables to the unchanged V6 writer order. Discovery reconciles its own counts.
    private static final class Table {
        final String header, row, countKey;
        Table(String name, String countKey) {
            row = name + ",";
            header = "# " + row;
            this.countKey = countKey;
        }
    }
    private static final Table[] TABLES = {
            new Table("discovery", null), new Table("hscan_read", "hscan_read_rows"),
            new Table("capability", "signal_rows"), new Table("signal", "signal_rows"),
            new Table("cadence", "cadence_rows"), new Table("shape", null), new Table("getter", null),
            new Table("health", "health_rows"), new Table("selector_check", "selector_check_rows"),
            new Table("thermal_delta", null), new Table("candidate", null),
            new Table("shift", "shift_rows"), new Table("engine", "engine_rows"),
            new Table("thermal", "thermal_rows"), new Table("gear_detail", "gear_detail_rows"),
            new Table("manual_b4", "manual_b4_rows"), new Table("indexed_poll", "indexed_poll_rows"),
            new Table("mode", "mode_events"), new Table("poll", "rows")
    };

    // Early V7 reports lack these fields. If present, require one consistent snapshot.
    private static boolean validLiveStats(String report, String row, int rounds) {
        String[] names = {"hscan_mean_round_gap_ms", "hscan_mean_delivery_age_ms", "hscan_charge_zero",
                "hscan_charge_out_of_range", "listener_session_attempts_at_snapshot"};
        int present = 0;
        for (String name : names) if (report.contains("\n" + name + "=")) present++;
        if (present == 0) return !AdvancedLog.hasDeep(report);
        if (present != names.length) return false;
        if (!validMean(report, names[0], "hscan_max_round_gap_ms", rounds - 1, 1)
                || !validMean(report, names[1], "hscan_max_delivery_age_ms", rounds, 0)
                || count(report,"hscan_max_delivery_age_ms") >= 500) return false;
        int attempts = count(report, names[4]);
        if (!emptyOnce(report, names[4]) && (attempts < 0 || attempts > 5)) return false;
        int zeros = count(report, names[2]), outOfRange = count(report, names[3]);
        // HscanEvidence.validRow has already checked the charge row and its bounded counts.
        return zeros >= 0 && outOfRange >= 0 && zeros + outOfRange <= Integer.parseInt(row.split(",",-1)[3]);
    }

    private static boolean validMean(String report, String meanKey, String maxKey, int samples, int minimum) {
        if (samples <= 0) return emptyOnce(report, meanKey) && emptyOnce(report, maxKey);
        int mean = count(report, meanKey), max = count(report, maxKey);
        if (max < minimum || mean > max) return false;
        // At least one sample hit the maximum. Match HscanEvidence's nearest-ms rounding.
        long smallestSum = max + (samples - 1L) * minimum;
        return mean >= (smallestSum + samples / 2) / samples;
    }

    private static boolean emptyOnce(String report, String name) {
        String key = "\n" + name + "=";
        int at = report.indexOf(key);
        return at >= 0 && at < report.indexOf("\n" + TABLES[0].header)
                && report.startsWith(key + "\n", at) && report.indexOf(key, at + 1) < 0;
    }

    /** Consume each table once. An intervening comment or blank line closes the block;
     * checking only the first line after it would miss stray rows later in the report. */
    private static boolean rowBlocksComplete(String report) {
        boolean v7 = AdvancedLog.hasDiscovery(report);
        VehicleDiscovery.Validation discovery = v7 ? new VehicleDiscovery.Validation() : null;
        int at = AdvancedLog.isV9(report) ? AdvancedLog.HEADER.length()
                : AdvancedLog.isV8(report) ? AdvancedLog.V8_HEADER.length()
                : v7 ? AdvancedLog.V7_HEADER.length() : AdvancedLog.V6_HEADER.length();
        int first = v7 ? 0 : 2;
        int rounds = v7 ? count(report,"hscan_rounds") : 0;
        if (v7 && (rounds<0 || count(report,"hscan_expired")<0 || count(report,"hscan_read_rows")!=HscanEvidence.channels())) return false;
        for (int i=first; i<TABLES.length; i++) {
            Table table = TABLES[i];
            while (!report.startsWith(table.header, at)) {
                int end = report.indexOf('\n', at);
                if (end < 0) return false;
                if (report.charAt(at) == '#') {
                    // A duplicate or out-of-order table is not a comment.
                    for (Table known : TABLES) if (report.startsWith(known.header, at)) return false;
                } else if (at != end) {
                    // Header comments can be interleaved with key=value metadata.
                    // Inventory values may contain commas, but their keys cannot.
                    if (i != first) return false;
                    int key = at;
                    while (key < end && report.charAt(key) != '=' && report.charAt(key) != ',') key++;
                    if (key == at || key == end || report.charAt(key) != '=') return false;
                    if (v7 && !discovery.metadata(report, at, key, end)) return false;
                }
                at = end + 1;
            }
            String expected = i==0 ? VehicleDiscovery.HEADER : i==1 ? HscanEvidence.HEADER : null;
            if (expected!=null && !report.startsWith(expected,at)) return false;
            int end = report.indexOf('\n', at);
            if (end < 0) return false;
            at = end + 1;
            int rows = 0;
            while (report.startsWith(table.row, at)) {
                end = expected==null ? report.indexOf('\n', at) : rowEnd(report,at,expected);
                if (end < 0 || (i==0 && !discovery.row(report.substring(at,end)))
                        || (i==1 && !HscanEvidence.validRow(report.substring(at,end),rows,rounds))) return false;
                if (i == 1 && report.startsWith("hscan_read,charge,", at)
                        && !validLiveStats(report,report.substring(at,end),rounds)) return false;
                rows++;
                at = end + 1;
            }
            if (i==0 && !discovery.complete(rows)) return false;
            if (table.countKey != null && rows != count(report, table.countKey)) return false;
        }
        if (AdvancedLog.hasDeep(report)) {
            at = AdvancedLog.validateDeep(report, at);
            if (at < 0) return false;
            at = PacketChanges.validate(report, at);
            if (at < 0) return false;
            at = SignalActivity.validate(report, at);
            if (at < 0) return false;
        }
        if (AdvancedLog.isV9(report)) {
            at = ComparisonEvidence.validate(report, at);
            if (at < 0) return false;
        }
        String footer = AdvancedLog.isV9(report) ? AdvancedLog.FOOT
                : AdvancedLog.isV8(report) ? AdvancedLog.V8_FOOT : v7 ? AdvancedLog.V7_FOOT : AdvancedLog.V6_FOOT;
        return report.startsWith(footer, at) && at + footer.length() == report.length();
    }

    /** New lanes must agree with their declared counts and the exact primary poll times. */
    static boolean complete(String report, String primaryColumns) {
        if (!rowBlocksComplete(report)) return false;
        int gearCount = count(report, "gear_detail_rows"), manualCount = count(report, "manual_b4_rows");
        int contextCount = count(report, "indexed_poll_rows"), primaryCount = count(report, "rows");
        if (gearCount < 0 || manualCount < 0 || contextCount < 0 || contextCount != primaryCount) return false;
        if (!rowsComplete(report, GEAR, "gear_detail,", gearCount) || !rowsComplete(report, MANUAL, "manual_b4,", manualCount)) return false;
        int a = dataStart(report, primaryColumns), b = dataStart(report, CONTEXT);
        if (a < 0 || b < 0) return false;
        for (int i = 0; i < contextCount; i++) {
            if (!report.startsWith("poll,", a) || !report.startsWith("indexed_poll,", b)) return false;
            int aEnd = rowEnd(report, a, primaryColumns), bEnd = rowEnd(report, b, CONTEXT);
            if (aEnd < 0 || bEnd < 0) return false;
            int aStart = a + 5, bStart = b + 13;
            int aComma = report.indexOf(',', aStart), bComma = report.indexOf(',', bStart);
            int n = aComma - aStart;
            if (n <= 0 || n > 6 || aComma >= aEnd || bComma >= bEnd || n != bComma - bStart
                    || !report.regionMatches(aStart, report, bStart, n)) return false;
            for (int j = aStart; j < aComma; j++) if (!digit(report.charAt(j))) return false;
            a = aEnd + 1;
            b = bEnd + 1;
        }
        return true;
    }

    private static boolean rowsComplete(String report, String columns, String prefix, int expected) {
        int at = dataStart(report, columns);
        if (at < 0) return false;
        for (int i = 0; i < expected; i++) {
            if (!report.startsWith(prefix, at)) return false;
            int end = rowEnd(report, at, columns);
            if (end < 0) return false;
            at = end + 1;
        }
        return true;
    }

    private static int dataStart(String report, String columns) {
        String key = "\n" + columns;
        int found = report.indexOf(key);
        return found < 0 || report.indexOf(key, found + 1) >= 0 ? -1 : found + key.length();
    }

    private static int rowEnd(String report, int at, String columns) {
        int end = report.indexOf('\n', at);
        if (end < 0 || end - at > 1024) return -1;
        int commas = 0;
        for (int i = 0; i < columns.length(); i++) if (columns.charAt(i) == ',') commas++;
        for (int i = at; i < end; i++) if (report.charAt(i) == ',') commas--;
        return commas == 0 ? end : -1;
    }

    static int count(String report, String field) {
        String key = "\n" + field + "=";
        int start = report.indexOf(key);
        int boundary = report.indexOf("\n" + TABLES[AdvancedLog.hasDiscovery(report) ? 0 : 2].header);
        if (start < 0 || start >= boundary || report.indexOf(key, start + 1) >= 0) return -1;
        start += key.length();
        int end = report.indexOf('\n', start);
        if (end <= start || end - start > 6) return -1;
        int value = 0;
        for (int i = start; i < end; i++) {
            char c = report.charAt(i);
            if (!digit(c)) return -1;
            value = 10 * value + c - '0';
        }
        return value;
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }

    String counts() {
        return "capture_rule=" + (manual ? "manual_stopped" : "independent_park")
                + "\ntransmission_note=" + (manual ? "manual_owner_confirmed" : ownerChoice.id)
                + "\ngear_evidence=" + (legacyLayout ? "matched_legacy_layout" : "length_only")
                + "\ngear_detail_rows=" + gearRows + "\ngear_detail_rate_reduced=" + gearReduced
                + "\ngear_detail_omitted=" + gearOmitted + "\nmanual_b4_scope="
                + (manualEligible ? "candidate_on_matching_shape" : manual ? "length_only" : "not_selected")
                + "\nmanual_b4_samples=" + rawReceipts + "\nmanual_b4_distinct=" + manualDistinct
                + "\nmanual_b4_rows=" + manualRows + "\nmanual_b4_omitted=" + manualOmitted
                + "\nmanual_b4_outside_window=" + manualOutsideWindow
                + "\nindexed_poll_rows=" + contextRows + "\noutput_estimate_rows=" + outputRows + "\nprofile_context_rows=" + profileRows + "\n";
    }

    void appendTo(StringBuilder out) {
        out.append("# Gear detail is rate-reduced, with heartbeat samples. Unknown layouts report lengths only; selected raw fields are not decoded gears.\n")
                .append(GEAR).append(gear)
                .append("# Manual B4 requires an owner-confirmed clutch-pedal car and an exact known firmware/shape. Raw B4 is not a gear.\n")
                .append(MANUAL).append(b4)
                .append("# Compatibility context: estimates are not measured output; the profile mask is availability, not selected drive mode.\n")
                .append(CONTEXT).append(context);
    }

    private static void number(StringBuilder out, long number) {
        out.append(',');
        if (number >= 0) out.append(number);
    }

    private static boolean scaled(StringBuilder out, float value) {
        out.append(',');
        if (Float.isNaN(value) || Float.isInfinite(value)) return false;
        out.append(Math.round(value * 10));
        return true;
    }
}

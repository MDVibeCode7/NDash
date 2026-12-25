// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;

import one.ndash.GearFeedback.End;

/** Foreground diagnostic owned by GearFeedback, never a gear decoder or a source for a vehicle action. */
final class ManualGearCapture {
    private static final String LEGACY_HEADER = "NDash 6MT test v1\n";
    private static final String LEGACY_COLUMNS = "elapsed_ms,packet_bytes,candidate_b4_raw\n";
    static final String HEADER = "NDash 6MT test v2\n";
    static final String COLUMNS = "record,elapsed_ms,packet_bytes,candidate_b4_raw,speed_kmh_x10,speed_age_ms,rpm,rpm_age_ms\n";
    static final int DURATION_MINUTES = 5;
    static final int DURATION_MS = 60_000 * DURATION_MINUTES;
    // Keep the v2 stop=row_limit ID for this buffer cap; emitted rows are compressed separately.
    static final int CALLBACK_LIMIT = 8192;
    static final int POLL_MS = 250;
    private static final int POLL_LIMIT = DURATION_MS / POLL_MS;
    private static final int CONTEXT_AGE_MS = 500;
    private static final int HEARTBEAT_MS = 1000;
    private static final int FRESH_MS = 1200;
    private static final int REPORTED_LENGTH = 41;
    private static final int CANDIDATE_B4 = 4;

    enum Feed { WAITING, CANDIDATE, LENGTH_ONLY, STALE, UNSUPPORTED, ENDED }

    static final class Snapshot {
        final Feed feed;
        final int rawCode;

        Snapshot(Feed feed, int rawCode) {
            this.feed = feed;
            this.rawCode = rawCode;
        }
    }

    private final long start;
    private final int appBuild;
    private final String product, incremental;
    private final boolean candidateEnabled;
    // Sort by receipt time, then insertion index for equal milliseconds. The index locates the payload.
    private final long[] receipts = new long[CALLBACK_LIMIT];
    private final int[] lengths = new int[CALLBACK_LIMIT];
    private final short[] codes = new short[CALLBACK_LIMIT];
    private final int[] pollElapsed = new int[POLL_LIMIT], speed = new int[POLL_LIMIT], rpm = new int[POLL_LIMIT];
    private final int[] speedAge = new int[POLL_LIMIT], rpmAge = new int[POLL_LIMIT];
    private volatile long cutoffAt = Long.MAX_VALUE;
    private int callbacks, rows, polls, latestAt = -1, latestCode = -1, end;
    private boolean disordered;
    private End reason;

    ManualGearCapture(long start, String product, String incremental, int appBuild) {
        this.start = start;
        this.appBuild = appBuild;
        this.product = reportToken(product);
        this.incremental = reportToken(incremental);
        candidateEnabled = candidateProfile(product, incremental);
    }

    static boolean candidateProfile(String product, String incremental) {
        // Only the two reported US builds and the observed shape are eligible to compare, not decode.
        return "wp_daudioplus_cn7npe_us".equals(product)
                && ("eng.vmadmin.20260507.105519".equals(incremental) || "eng.vmadmin.20260903.174430".equals(incremental));
    }

    static boolean isReport(String report) {
        return report != null && (report.startsWith(HEADER) || report.startsWith(LEGACY_HEADER));
    }

    static boolean hasReportColumns(String report) {
        String columns = report.startsWith(HEADER) ? COLUMNS : LEGACY_COLUMNS;
        return report.contains("\n" + columns);
    }

    private static String reportToken(String value) {
        return value != null && value.length() <= 96 && value.matches("[A-Za-z0-9_.-]+") ? value : "unknown";
    }

    boolean isOpen() { return reason == null; }

    private int elapsedMillis(long now) { return now <= start ? 0 : (int) Math.min(DURATION_MS, now - start); }

    int elapsedSeconds(long now) { return elapsedMillis(now) / 1000; }

    void seal(long now) { cutoffAt = Math.min(cutoffAt, now); } // UI writes before waiting for GearFeedback.

    private boolean accepts(long now) {
        // Same-tick observations may have predated consent or arrived after pause.
        return isOpen() && now > start && now < cutoffAt && now - start < DURATION_MS;
    }

    void accept(byte[] packet, long now) {
        if (callbacks == CALLBACK_LIMIT || !accepts(now)) return;
        int t = (int) (now - start);
        int length = packet == null ? -1 : packet.length;
        int code = candidateEnabled && length == REPORTED_LENGTH ? packet[CANDIDATE_B4] & 255 : -1;
        receipts[callbacks] = ((long) t << 32) | callbacks;
        lengths[callbacks] = length;
        codes[callbacks++] = (short) code;
        if (t < latestAt) disordered = true;
        else {
            latestAt = t;
            latestCode = code;
        }
    }

    void poll(long now, float kmh, long speedAt, float engineRpm, long rpmAt) {
        if (!accepts(now)) return;
        int t = (int) (now - start);
        // The deadline and spacing bound this lane to POLL_LIMIT, independently of callback volume.
        if (polls > 0 && t - pollElapsed[polls - 1] < POLL_MS) return;
        int sAge = PerformanceTelemetry.isSpeedSample(kmh) ? contextAge(speedAt, now) : -1;
        int rAge = engineRpm >= 0 && engineRpm <= 10000 ? contextAge(rpmAt, now) : -1;
        pollElapsed[polls] = t;
        speed[polls] = sAge < 0 ? -1 : Math.round(kmh * 10);
        speedAge[polls] = sAge;
        rpm[polls] = rAge < 0 ? -1 : Math.round(engineRpm);
        rpmAge[polls++] = rAge;
    }

    private int contextAge(long observedAt, long now) {
        return observedAt > start && observedAt <= now && now - observedAt < CONTEXT_AGE_MS
                ? (int) (now - observedAt) : -1;
    }

    void tick(long now) {
        if (now >= cutoffAt) finish(End.BACKGROUND, now);
        else if (elapsedMillis(now) == DURATION_MS) finish(End.TIME_LIMIT, now);
        // Wait until the tick's window includes the full buffer, even if the UI clock was stamped before a receipt.
        else if (callbacks == CALLBACK_LIMIT && elapsedMillis(now) > latestAt) finish(End.ROW_LIMIT, now);
    }

    void finish(End stop, long now) {
        if (!isOpen()) return;
        long sealedAt = cutoffAt;
        end = elapsedMillis(Math.min(now, sealedAt));
        reason = end == DURATION_MS ? End.TIME_LIMIT : sealedAt <= now ? End.BACKGROUND : stop;

        if (disordered) Arrays.sort(receipts, 0, callbacks);
        // A receipt may have passed the cutoff check before the UI published pause. Trim both lanes
        // before counting or emitting rows, then compact actual changes and heartbeats in place.
        int previous = -1, lastEmittedAt = 0;
        for (int i = 0; i < callbacks; i++) {
            long receipt = receipts[i];
            int t = receiptElapsed(receipt);
            if (t >= end) {
                callbacks = i;
                break;
            }
            int index = (int) receipt;
            if (previous >= 0 && lengths[previous] == lengths[index] && codes[previous] == codes[index]
                    && t - lastEmittedAt < HEARTBEAT_MS) continue;
            receipts[rows++] = receipt;
            previous = index;
            lastEmittedAt = t;
        }
        while (polls > 0 && pollElapsed[polls - 1] >= end) polls--;
    }

    private static int receiptElapsed(long receipt) { return (int) (receipt >>> 32); }

    Snapshot snapshot(long now) {
        if (!isOpen() || now >= cutoffAt || elapsedMillis(now) == DURATION_MS) return new Snapshot(Feed.ENDED, -1);
        if (!candidateEnabled) return new Snapshot(Feed.UNSUPPORTED, -1);
        if (latestAt < 0) return new Snapshot(Feed.WAITING, -1);
        long age = now < start ? -1 : now - start - latestAt;
        if (age < 0 || age > FRESH_MS) return new Snapshot(Feed.STALE, -1);
        return new Snapshot(latestCode < 0 ? Feed.LENGTH_ONLY : Feed.CANDIDATE, latestCode);
    }

    String report() {
        if (isOpen()) throw new IllegalStateException("Capture is still running");
        boolean[] seen = new boolean[256];
        int lengthSamples = 0, b4Samples = 0, distinct = 0, speedSamples = 0, rpmSamples = 0;
        for (int i = 0; i < rows; i++) {
            int index = (int) receipts[i];
            int code = codes[index];
            if (lengths[index] >= 0) lengthSamples++;
            if (code >= 0) {
                b4Samples++;
                if (!seen[code]) distinct++;
                seen[code] = true;
            }
        }
        for (int i = 0; i < polls; i++) {
            if (speedAge[i] >= 0) speedSamples++;
            if (rpmAge[i] >= 0) rpmSamples++;
        }
        StringBuilder out = new StringBuilder(1024 + rows * 24 + polls * 34);
        out.append(HEADER).append("app_version=").append(GearFeedback.APP_VERSION)
                .append("\napp_build=").append(appBuild > 0 ? Integer.toString(appBuild) : "unknown")
                .append("\nproduct=").append(product).append("\nfirmware=").append(incremental)
                .append("\ntransmission=manual_owner_confirmed\nscope=").append(candidateEnabled ? "candidate_b4_unverified" : "length_only")
                .append("\nduration_ms=").append(end).append("\nstop=").append(reason.id)
                .append("\ncallbacks=").append(callbacks).append("\nrows=").append(rows + polls)
                .append("\ngear_rows=").append(rows).append("\npoll_rows=").append(polls)
                .append("\nlength_samples=").append(lengthSamples).append("\nb4_samples=").append(b4Samples)
                .append("\nb4_distinct=").append(distinct).append("\nspeed_samples=").append(speedSamples).append("\nrpm_samples=").append(rpmSamples)
                .append("\n# All rows share the same elapsed clock, starting at confirmation. Times are local, not ECU timestamps.")
                .append("\n# gear: callback at a change or a 1000 ms heartbeat; do not fill callback gaps.")
                .append("\n# poll: cached factory speed and RPM sampled at most every 250 ms; each value has its own age.")
                .append("\n# For each populated poll field, observed elapsed time = elapsed_ms minus its age.")
                .append("\n# B4 is unsigned raw byte at index 4, unverified; blank means unavailable. No gear labels.\n")
                .append(COLUMNS);
        int g = 0, p = 0;
        while (g < rows || p < polls) {
            if (g < rows && (p == polls || receiptElapsed(receipts[g]) <= pollElapsed[p])) {
                long receipt = receipts[g++];
                int index = (int) receipt;
                out.append("gear,").append(receiptElapsed(receipt));
                appendValue(out, lengths[index]);
                appendValue(out, codes[index]);
                out.append(",,,,\n");
            } else {
                out.append("poll,").append(pollElapsed[p]).append(",,");
                appendValue(out, speed[p]);
                appendValue(out, speedAge[p]);
                appendValue(out, rpm[p]);
                appendValue(out, rpmAge[p++]);
                out.append('\n');
            }
        }
        return out.toString();
    }

    private static void appendValue(StringBuilder out, int value) {
        out.append(',');
        if (value >= 0) out.append(value);
    }

    static String summary(String report) {
        if (report.startsWith(LEGACY_HEADER)) return "Earlier 6MT format: no time-aligned speed/RPM or capture summary.";
        int end = report.indexOf("\n#");
        if (!report.startsWith(HEADER) || end < 0 || end > 1024) return "Open the report to inspect capture data.";
        String header = report.substring(0, end + 1);
        long callbacks = count(header, "callbacks");
        long lengths = count(header, "length_samples");
        long b4 = count(header, "b4_samples");
        long distinct = count(header, "b4_distinct");
        long speedCount = count(header, "speed_samples");
        long rpmCount = count(header, "rpm_samples");
        if (callbacks < 0 || lengths < 0 || b4 < 0 || distinct < 0 || speedCount < 0 || rpmCount < 0) {
            return "Open the report to inspect capture data.";
        }
        String result = callbacks == 0 ? "No gear callbacks received."
                : lengths == 0 ? "Gear callbacks had no packet length."
                : b4 == 0 ? "Length-only gear data; no raw B4 samples."
                : b4 + " raw B4 " + (b4 == 1 ? "sample" : "samples") + " · " + (distinct == 1 ? "one value observed." : distinct + " different values observed.");
        return result + "\nCallbacks: " + callbacks + " · Speed rows: " + speedCount + " · RPM rows: " + rpmCount;
    }

    private static long count(String header, String key) {
        String prefix = "\n" + key + "=";
        int start = header.indexOf(prefix);
        if (start < 0) return -1;
        start += prefix.length();
        try { return Long.parseLong(header.substring(start, header.indexOf('\n', start))); }
        catch (NumberFormatException badCount) { return -1; }
    }
}
// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Locale;

/** Receipt statistics, never estimates for a live gauge. The 500 ms window is the log's own. */
final class SignalActivity {
    static final String HEADER = "# activity,source,channel,observations,accepted,changes,first_ms,last_ms,mean_hz_x100,pattern,age_ms,at_stop\n";
    private static final String[] FEEDS = {"power", "thermal", "gear", "chassis", "mode_event"};
    private static final String[] TOTALS = {"power_callbacks", "temperature_callbacks", "gear_callbacks", "chassis_callbacks", "mode_events"};
    private static final String[] METRICS = {"rpm", "boost_est_psi", "oil_c", "coolant_c", "g_long", "g_lat"};
    private static final int[] SOURCE = {0,0,1,1,3,3};

    static String row(String source, String channel, int events, int count, int changes, long first, long last, long end) {
        StringBuilder out = new StringBuilder(96);
        out.append("activity,").append(source).append(',').append(channel).append(',').append(events)
                .append(',').append(count).append(',');
        if (count == 0) return out.append(",,,,").append(events == 0 ? "NO_INPUT" : "NO_VALID").append(",,NONE\n").toString();
        if (changes >= 0) out.append(changes);
        out.append(',').append(first).append(',').append(last).append(',');
        long span = last - first;
        if (span > 0) out.append(((count - 1) * 100000L + span / 2) / span);
        String pattern = changes < 0 ? "RECEIVED" : count == 1 ? "SINGLE" : changes == 0 ? "CONSTANT" : "VARYING";
        out.append(',').append(pattern).append(',');
        // A callback can reach the recorder while the stop request is waiting for the monitor.
        long age = end - last;
        if (age >= 0) out.append(age);
        return out.append(',').append(age < 0 ? "AFTER_STAMP" : age < AdvancedLog.AGE ? "RECENT" : "STALE").append('\n').toString();
    }

    static void appendCallbacks(StringBuilder out, CaptureCoverage.Timing[] feeds, CaptureCoverage.Channel[] channels, long end) {
        for (int i = 0; i < FEEDS.length; i++) {
            CaptureCoverage.Timing t = feeds[i + 1]; // after sampled HSCAN
            out.append(row(FEEDS[i], "callback", t.count, t.count, -1, t.first, t.last, end));
        }
        for (int i = 0; i < METRICS.length; i++) {
            CaptureCoverage.Channel c = channels[i + 7]; // after sampled HSCAN fields
            out.append(row(FEEDS[SOURCE[i]], METRICS[i], feeds[SOURCE[i]+1].count, c.count, c.changes, c.first, c.last, end));
        }
    }

    static String summary(String text) {
        return "RPM: " + describe(text, "rpm") + "  ·  Boost: " + describe(text, "boost_est_psi") + "\n";
    }
    private static String describe(String text, String name) {
        String[] f = fields(text, text.indexOf("\nactivity,power," + name + ",") + 1, 12);
        if (f == null) return "unknown";
        String pattern = f[9].toLowerCase(Locale.ROOT).replace('_',' ');
        if (f[9].equals("NO_VALID")) return "no valid reading";
        return pattern + (f[11].equals("STALE") ? " (stale at stop)" : "");
    }

    private static String[] fields(String text, int at, int width) {
        int stop = text.indexOf('\n', at);
        if (at <= 0 || stop < at || stop - at > 256) return null;
        String[] values = text.substring(at,stop).split(",", -1);
        return values.length == width ? values : null;
    }
    private static int number(String field) {
        if (field.isEmpty()) return -1;
        if (field.length() > 6) throw new NumberFormatException();
        return Integer.parseInt(field);
    }

    // Reconstruct canonical rows from independent receipt tables. Only per-getter timestamps are new.
    static int validate(String text, int at) {
        if (!text.startsWith(HEADER,at) || text.indexOf("\n# activity,") != at-1) return -1;
        at += HEADER.length();
        int end = UnifiedEvidence.count(text,"duration_ms"), rounds = UnifiedEvidence.count(text,"hscan_rounds");
        if (end < 0 || end > AdvancedLog.LIMIT_MS) return -1;
        int[] totals = new int[FEEDS.length];
        for (int i=0; i<totals.length; i++) totals[i] = UnifiedEvidence.count(text,TOTALS[i]);
        int badShape = UnifiedEvidence.count(text,"power_shape_other");
        int badRpm = UnifiedEvidence.count(text,"power_invalid_rpm");
        int missing = UnifiedEvidence.count(text,"boost_unavailable_code");
        int rejected = UnifiedEvidence.count(text,"boost_rejected_range");
        int zero = UnifiedEvidence.count(text,"boost_zero"), positive = UnifiedEvidence.count(text,"boost_positive");
        if (badShape < 0 || badRpm < 0 || missing < 0 || rejected < 0 || zero < 0 || positive < 0
                || badShape + badRpm + missing + rejected + zero + positive != totals[0]) return -1;
        int getters = HscanEvidence.channels();
        try {
            for (int n = -getters; n < FEEDS.length + METRICS.length; n++) {
                boolean getter = n < 0, callback = !getter && n < FEEDS.length;
                int index = n - FEEDS.length;
                int feed = getter ? -1 : callback ? n : SOURCE[index];
                String source = getter ? "hscan" : FEEDS[feed];
                String channel = getter ? HscanEvidence.channel(n+getters) : callback ? "callback" : METRICS[index];
                String key = getter ? "hscan_read,"+channel : callback ? "cadence,"+source : "signal,"+channel;
                String[] original = fields(text, text.indexOf("\n"+key+",")+1, getter ? 15 : 11);
                String[] activity = fields(text, at, 12);
                if (original == null || activity == null) return -1;
                int events = getter ? rounds : totals[feed], count = number(original[2]);
                int changes = callback || count == 0 ? -1 : number(original[getter ? 14 : 10]);
                int first = number(getter ? activity[6] : original[3]), last = number(getter ? activity[7] : original[4]);
                if (count < 0 || count > events || callback && count != events) return -1;
                if (index == 0 && count != totals[0] - badShape - badRpm || index == 1 && count != zero + positive) return -1;
                if (count > 0 && (first <= 0 || last < first || last >= AdvancedLog.LIMIT_MS
                        || count == 1 && first != last || getter && last-first < count-1
                        || !callback && (changes < 0 || changes >= count))) return -1;
                String expected = row(source,channel,events,count,changes,first,last,end);
                if (!text.startsWith(expected,at)) return -1;
                at += expected.length();
            }
        } catch (NumberFormatException bad) { return -1; }
        return at;
    }
}

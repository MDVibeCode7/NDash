// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import one.ndash.ListenerEvidence.Channel;
import one.ndash.ListenerEvidence.Event;
import one.ndash.ListenerEvidence.Feed;
import one.ndash.ListenerEvidence.Snapshot;
import one.ndash.ListenerEvidence.State;

/** V10 extends a byte-preserved V9 core. Only the two version sentinels change on disk. */
final class DiagReport {
    static final int MAX_BYTES = 3 * 1024 * 1024;
    static final String HEADER = "NDash Advanced Log v10\n";
    static final String FOOT = "# end advanced v10\n";
    private static final String V9_FOOT = "# end advanced v9\n";
    private static final String SECTION = "# V10 passive signal observations\n";
    private static final String NOTE = "# Values are unlabeled callback arguments. Other events record only receipt metadata.\n";
    private static final String FEEDS = "# diag_feed,source,outcome,received,omitted";
    private static final String EVENTS = "# diag_event,source,elapsed_ms,callback,arg0_raw,arg1_raw";
    private static final String PURPOSE = "diagnostic_purpose=";
    private static final String ROWS = "diag_event_rows=";
    private static final String OMITTED = "diag_event_omitted=";

    enum Purpose {
        ISSUE("issue", "Diagnose an issue"), DISCOVERY("feature_discovery", "Look for new signals");
        final String id, label;
        Purpose(String id, String label) { this.id = id; this.label = label; }
        @Override public String toString() { return label; }
    }

    private DiagReport() { }

    /** Only for parked review of a validated capture. Never consult the current notes or profile. */
    static String summary(String text) {
        String reason = get(text, "diagnostic_purpose");
        String rows = get(text, "diag_event_rows");
        VehicleProfile captured = vehicleProfile(text);
        return "Purpose: " + (Purpose.DISCOVERY.id.equals(reason) ? Purpose.DISCOVERY : Purpose.ISSUE)
                + "  ·  " + rows + ("1".equals(rows) ? " listener event" : " listener events")
                + "  ·  " + get(text, "diag_event_omitted") + " omitted\n"
                + (captured.isEmpty() ? "" : "Vehicle (owner-reported): " + captured.description() + "\n");
    }

    static String finish(String base, Snapshot evidence, String purpose) {
        return finish(base, evidence, purpose, VehicleProfile.EMPTY);
    }

    static String finish(String base, Snapshot evidence, String purpose, VehicleProfile vehicle) {
        if (!AdvancedLog.isV9(base) || !AdvancedLog.complete(base) || !base.endsWith(V9_FOOT)
                || evidence == null || !purpose(purpose)) throw new IllegalArgumentException("No complete V9 capture to finalize");
        return finish(new StringBuilder(base.length() + 12_000).append(base, 0, base.length() - V9_FOOT.length()),
                evidence, purpose, vehicle);
    }

    // Consume the in-progress V9 builder just before its footer. Avoid making and reparsing a
    // second multi-MiB report under the receive lock. The store and exporter validate off-thread.
    static String finish(StringBuilder b, Snapshot evidence, String purpose, VehicleProfile vehicle) {
        if (b.indexOf(AdvancedLog.HEADER) != 0 || !purpose(purpose)) throw new IllegalArgumentException("Not a V9 core");
        int omitted = 0;
        for (Channel value : evidence.feeds.values()) omitted += value.omitted;
        b.replace(0, AdvancedLog.HEADER.length(), HEADER)
                .append(SECTION).append(PURPOSE).append(purpose).append('\n')
                .append(ROWS).append(evidence.events.size()).append('\n').append(OMITTED).append(omitted).append('\n').append(NOTE)
                .append(FEEDS).append('\n');
        for (Feed f : Feed.values()) {
            Channel c = evidence.feeds.get(f);
            b.append("diag_feed,").append(f.id).append(',').append(c.result()).append(',').append(c.seen).append(',').append(c.omitted).append('\n');
        }
        b.append(EVENTS).append('\n');
        for (Event event : evidence.events) {
            b.append("diag_event,").append(event.feed.id).append(',').append(event.at).append(',').append(event.name).append(',');
            if (event.a != null) b.append(event.a);
            b.append(',');
            if (event.b != null) b.append(event.b);
            b.append('\n');
        }
        return b.append(vehicle.reportBlock()).append(FOOT).toString();
    }

    private static int section(String text) {
        if (text == null || text.length() > MAX_BYTES || !text.startsWith(HEADER) || !text.endsWith(FOOT)) return -1;
        int at = text.indexOf("\n" + SECTION, HEADER.length());
        if (at < 0 || text.indexOf("\n" + SECTION, at + 1) >= 0) return -1;
        return at + 1;
    }

    static String v9Core(String text) {
        int at = section(text);
        if (at < 0) return null;
        String base = text.substring(HEADER.length(), at);
        if (base.contains("\ndiag_") || base.contains("\n# diag_") || base.contains("\n" + PURPOSE)
                || base.contains("\n" + V9_FOOT) || base.contains("\n" + VehicleProfile.HEADER)
                || base.contains("\nowner_vehicle_")) return null;
        return AdvancedLog.HEADER + base + V9_FOOT;
    }

    static boolean manual(String text) {
        return text != null && text.startsWith(HEADER) && text.contains("\ncapture_rule=manual_stopped\n");
    }

    /** Read only the captured details from a validated stored report, not the current preferences. */
    static VehicleProfile vehicleProfile(String text) {
        int section = section(text);
        if (section < 0) return VehicleProfile.EMPTY;
        int at = text.indexOf("\n" + VehicleProfile.HEADER, section);
        if (at < 0) return VehicleProfile.EMPTY;
        return VehicleProfile.fromReportBlock(text.substring(at+1, text.length()-FOOT.length()));
    }

    static String get(String text, String key) {
        if (text == null) return "";
        String prefix = "\n" + key + '=';
        int from = text.indexOf(prefix), to = from < 0 ? -1 : text.indexOf('\n', from + prefix.length());
        return to < 0 ? "" : text.substring(from + prefix.length(), to);
    }

    private static boolean unique(String text, String key, String value) {
        String prefix = "\n" + key + "=";
        int at = text.indexOf(prefix);
        return at >= 0 && text.startsWith(value + '\n', at + prefix.length()) && text.indexOf(prefix, at + 1) < 0;
    }

    static boolean complete(String text) {
        String base = v9Core(text);
        if (base == null || !AdvancedLog.complete(base) || text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return false;
        // Review authority comes from the original capture rule, never an owner-entered description.
        if (!unique(base, "app_package", "one.ndash")) return false;
        if (manual(text)) {
            if (!unique(base, "capture_rule", "manual_stopped") || !unique(base, "transmission_note", "manual_owner_confirmed")) return false;
        } else if (!unique(base, "capture_rule", "independent_park")
                || !(unique(base, "transmission_note", "unspecified") || unique(base, "transmission_note", "dct"))) return false;
        int start = section(text) + SECTION.length();
        int end = text.length() - FOOT.length();
        if (end < start || end - start > 80_000) return false;
        try {
            int duration = count(get(base, "duration_ms"), (int) AdvancedLog.LIMIT_MS);
            String[] lines = text.substring(start,end).split("\n", -1);
            int minimum = 7 + Feed.values().length;
            if (lines.length < minimum || !lines[0].startsWith(PURPOSE) || !purpose(lines[0].substring(PURPOSE.length()))
                    || !lines[1].startsWith(ROWS) || !lines[2].startsWith(OMITTED) || !(lines[3]+'\n').equals(NOTE)
                    || !FEEDS.equals(lines[4])) return false;
            int total = count(lines[1].substring(ROWS.length()), ListenerEvidence.RAW_LIMIT + ListenerEvidence.META_LIMIT);
            int omitted = count(lines[2].substring(OMITTED.length()), Feed.values().length * ListenerEvidence.MAX_COUNT);
            int eventEnd = minimum + total - 1;
            boolean hasVehicle = lines.length == eventEnd + VehicleProfile.REPORT_LINES + 1;
            if ((!hasVehicle && lines.length != eventEnd + 1) || !lines[lines.length-1].isEmpty()) return false;
            EnumMap<Feed,Integer> remaining = new EnumMap<>(Feed.class);
            int at = 5, observedOmitted = 0;
            for (Feed feed : Feed.values()) {
                String[] f = lines[at++].split(",", -1);
                if (f.length != 5 || !f[0].equals("diag_feed") || !f[1].equals(feed.id)) return false;
                State status = State.valueOf(f[2]);
                int seen = count(f[3], ListenerEvidence.MAX_COUNT), dropped = count(f[4], seen);
                if (status == State.LISTENING && seen > 0 || status == State.RECEIVING && seen == 0
                        || (feed == Feed.CLUSTER || feed == Feed.MICOM) && (seen != 0 || status.attempted() || status == State.RECEIVING)
                        || (status == State.NOT_PROBED || status == State.DISCOVERED_ONLY) && seen > 0) return false;
                observedOmitted += dropped;
                remaining.put(feed, seen - dropped);
            }
            if (observedOmitted != omitted || !EVENTS.equals(lines[at++])) return false;
            int raw = 0, meta = 0, last = 0;
            for (; at < eventEnd; at++) {
                String[] f = lines[at].split(",", -1);
                if (f.length != 6 || !f[0].equals("diag_event")) return false;
                Feed feed = Feed.of(f[1]);
                int elapsed = count(f[2], duration);
                if (elapsed < 1 || elapsed < last || remaining.get(feed) <= 0) return false;
                last = elapsed;
                remaining.put(feed,remaining.get(feed)-1);
                int arity = ListenerEvidence.arity(feed, f[3]);
                if (arity < 0) return false;
                if (arity > 0) { signed(f[4]); raw++; } else if (f[4].isEmpty()) meta++; else return false;
                if (arity == 2) signed(f[5]); else if (!f[5].isEmpty()) return false;
            }
            if (raw > ListenerEvidence.RAW_LIMIT || meta > ListenerEvidence.META_LIMIT) return false;
            for (int n : remaining.values()) if (n != 0) return false;
            if (hasVehicle) {
                StringBuilder saved = new StringBuilder();
                for (; at < lines.length-1; at++) saved.append(lines[at]).append('\n');
                if (VehicleProfile.fromReportBlock(saved.toString()).isEmpty()) return false;
            }
            return true;
        } catch (IllegalArgumentException | IndexOutOfBoundsException bad) { return false; }
    }

    private static boolean purpose(String p) { return Purpose.DISCOVERY.id.equals(p) || Purpose.ISSUE.id.equals(p); }
    private static int count(String text, int max) {
        int n = signed(text);
        if (n < 0 || n > max) throw new IllegalArgumentException("Count out of range");
        return n;
    }
    private static int signed(String s) {
        if (s.length() > 11) throw new IllegalArgumentException("Invalid decimal");
        int n = Integer.parseInt(s);
        if (!Integer.toString(n).equals(s)) throw new IllegalArgumentException("Invalid decimal");
        return n;
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;

/** Only callbacks the regular app already receives. Never persist a payload or interpret an offset. */
final class PacketChanges {
    static final String SHAPES = "# shape,source,bytes,count\n";
    static final String HEADER = "# packet_change,source,bytes,received,examined,pattern,changed_offsets_zero_based\n";
    private static final String[] SOURCES = {"power", "thermal", "gear", "chassis"};
    private static final String[] TOTALS = {"power_callbacks", "temperature_callbacks", "gear_callbacks", "chassis_callbacks"};
    static final int POWER = 0, THERMAL = 1, GEAR = 2, CHASSIS = 3;
    private static final int OVERFLOW = 66; // 0 = null/unknown; 1..65 = 0..64 bytes
    private final Group[][] groups = new Group[SOURCES.length][OVERFLOW + 1];

    private static final class Group {
        int received, examined;
        byte[] baseline;
        long changed;

        // Hold at most one transient comparison value per unchanged position. The caller may reuse its array.
        void observe(int length, byte[] data) {
            received++;
            if (data == null || length < 1 || length > 64 || length != data.length) return;
            if (examined++ == 0) {
                baseline = data.clone();
                return;
            }
            for (int i = 0; i < length; i++) {
                if (data[i] != baseline[i]) {
                    changed |= 1L << i;
                    baseline[i] = 0;
                }
            }
        }
        void clear() {
            if (baseline != null) Arrays.fill(baseline, (byte) 0);
            baseline = null;
        }
    }

    void observe(int source, int length, byte[] data) {
        int bucket = length < 0 ? 0 : length > 64 ? OVERFLOW : length + 1;
        Group group = groups[source][bucket];
        if (group == null) group = groups[source][bucket] = new Group();
        group.observe(length, data);
    }

    private static String pattern(int examined, boolean changed) {
        return examined == 0 ? "UNAVAILABLE" : examined == 1 ? "SINGLE" : changed ? "VARYING" : "CONSTANT";
    }
    private static String size(int bucket) {
        return bucket == 0 ? "unknown" : bucket == OVERFLOW ? "65+" : Integer.toString(bucket - 1);
    }

    void appendTo(StringBuilder out, boolean detail) {
        out.append(detail ? HEADER : SHAPES);
        for (int i = 0; i < groups.length; i++) {
            for (int j = 0; j <= OVERFLOW; j++) {
                Group group = groups[i][j];
                if (group == null) continue;
                group.clear();
                out.append(detail ? "packet_change," : "shape,").append(SOURCES[i]).append(',')
                        .append(size(j)).append(',').append(group.received);
                if (detail) {
                    out.append(',').append(group.examined).append(',').append(pattern(group.examined,group.changed != 0)).append(',');
                    for (long bits = group.changed; bits != 0; bits &= bits - 1) {
                        if (bits != group.changed) out.append('|');
                        out.append(Long.numberOfTrailingZeros(bits));
                    }
                }
                out.append('\n');
            }
        }
    }

    // Consume both tables in lockstep, including the unknown and oversized buckets.
    static int validate(String text, int at) {
        int shape = text.indexOf("\n" + SHAPES);
        if (shape < 0 || !text.startsWith(HEADER, at)) return -1;
        shape += 1 + SHAPES.length();
        at += HEADER.length();
        int powerEight = 0;
        for (int i = 0; i < SOURCES.length; i++) {
            long total = 0;
            String prefix = "shape," + SOURCES[i] + ",";
            for (int j = 0; j <= OVERFLOW && text.startsWith(prefix, shape); j++) {
                String key = prefix + size(j) + ",";
                if (!text.startsWith(key, shape)) continue;
                int stop = text.indexOf('\n', shape), end = text.indexOf('\n', at);
                if (stop < 0 || stop-shape > 48 || end < 0 || end-at > 260 || !text.startsWith("packet_change,",at)) return -1;
                String count = text.substring(shape + key.length(), stop);
                if (!count.matches("[1-9][0-9]{0,5}")) return -1;
                int received = Integer.parseInt(count);
                total += received;
                if (i == POWER && j == 9) powerEight = received;
                String row = text.substring(at,end);
                if (!row.startsWith("packet_change," + text.substring(shape + 6,stop) + ",")) return -1;
                String[] f = row.split(",", -1);
                if (f.length != 7 || !f[4].matches("0|[1-9][0-9]{0,5}")) return -1;
                int examined = Integer.parseInt(f[4]);
                boolean changed = !f[6].isEmpty();
                boolean withBytes = j > 1 && j < OVERFLOW;
                if (examined > received || !withBytes && examined != 0
                        || withBytes && (i == POWER || i == GEAR) && examined != received
                        || changed && examined < 2 || !f[5].equals(pattern(examined, changed))) return -1;
                int last = -1;
                if (changed) for (String item : f[6].split("\\|", -1)) {
                    if (!item.matches("0|[1-9][0-9]?")) return -1;
                    int pos = Integer.parseInt(item);
                    if (pos <= last || pos >= j-1) return -1;
                    last = pos;
                }
                shape = stop + 1;
                at = end + 1;
            }
            if (total != UnifiedEvidence.count(text, TOTALS[i])) return -1;
            if (i == POWER && total - powerEight != UnifiedEvidence.count(text, "power_shape_other")) return -1;
        }
        return text.startsWith("shape,",shape) ? -1 : at;
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Display-only N Mode experiment, scoped to one uninterrupted series of clear factory polls.
 * Session owns the lock. No recorder, selector, graph or vehicle action consumes these labels. */
final class ManualGearPreview {
    private static final String[] LABELS = {PerformanceTelemetry.UNAVAILABLE, "1?", "2?", "3?", "4?", "5?", "6?"};
    private long pollAt, lastAt = -1, lastOrdinal;
    private int candidate, shown;

    static boolean supported(String product, String build) {
        // The reference layout and the two US 41-byte test profiles. Do not broaden V9 raw capture.
        return ConfirmedDctSelector.matchesFirmware(product, build) || ManualGearCapture.candidateProfile(product, build);
    }

    private ManualGearPreview(long at) { pollAt = at; }

    static ManualGearPreview poll(ManualGearPreview prior, long now, long at, float speed, float selector, float park) {
        // Raw zero is only a lack of opposition on the test cars. It never means Park or neutral.
        if (!DctSelectorPreview.freshAt(at, now) || !PerformanceTelemetry.isSpeedSample(speed)
                || selector != 0 || park == 1) return null;
        if (prior == null || !DctSelectorPreview.freshAt(prior.pollAt, now)) return new ManualGearPreview(at);
        if (at < prior.pollAt) return null;
        prior.pollAt = at;
        return prior;
    }

    boolean receive(byte[] packet, long ordinal, long at, long now) {
        int code = 0;
        // Conservative vetoes only: require the adjacent byte to be clear and reject
        // the eight-speed type. Neither byte establishes reverse or clutch position.
        if (packet != null && packet.length == 41 && packet[5] == 0 && packet[38] != 8
                && DctSelectorPreview.freshAt(pollAt, now) && DctSelectorPreview.freshAt(at, now)) {
            int b4 = packet[4] & 255;
            if (b4 >= 1 && b4 <= 6) code = b4;
        }
        // A change, skipped callback or gap blanks the old digit immediately. A redraw is not a sample.
        int before = shown;
        boolean agrees = code != 0 && code == candidate && lastOrdinal + 1 == ordinal
                && DctSelectorPreview.freshAt(lastAt, at);
        shown = agrees && (at > lastAt || before == code) ? code : 0;
        candidate = code;
        lastAt = at;
        lastOrdinal = ordinal;
        return before != shown;
    }

    String label(long now) {
        return LABELS[DctSelectorPreview.freshAt(pollAt, now) && DctSelectorPreview.freshAt(lastAt, now) ? shown : 0];
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Display-only N Mode experiment, scoped to one uninterrupted series of clear factory polls.
 * Session owns the lock. No recorder, selector, graph or vehicle action consumes these labels. */
final class ManualGearPreview {
    private static final String[] LABELS = {PerformanceTelemetry.UNAVAILABLE, "1?", "2?", "3?", "4?", "5?", "6?"};
    enum State {
        WAITING("no gear samples"), STALE_POLL("stale speed poll"), STALE("stale gear data"),
        INVALID("invalid gear packet"), REVERSE("possible reverse"), EIGHT_SPEED("8-speed type"),
        GAP("gap in gear samples"), NO_NUMBER("no 1–6 code"), SINGLE("need second sample"),
        CHANGING("gear changed"), DUPLICATE("same-time samples"), AGREED("samples agree");
        final String reason;
        State(String reason) { this.reason = reason; }
    }

    private long pollAt, lastAt = -1, lastOrdinal;
    private int candidate;
    private State state = State.WAITING;

    static boolean supported(String product, String build) {
        // The reference layout and the two US 41-byte test profiles. Do not broaden V9 raw capture.
        return ConfirmedDctSelector.matchesFirmware(product, build) || ManualGearCapture.candidateProfile(product, build);
    }

    private ManualGearPreview(long at) { pollAt = at; }

    static String pollVeto(ManualGearPreview prior, boolean nativeLayout, long now, long at,
                           float speed, float selector, float park) {
        // Raw zero is only a lack of opposition on the test cars. It never means Park or neutral.
        if (park == 1) return "Park indicated";
        if (park != 0 && !Float.isNaN(park)) return "invalid Park signal";
        if (at < 0 || Float.isNaN(speed)) return "missing speed";
        if (!PerformanceTelemetry.isSpeedSample(speed)) return "invalid speed";
        if (!DctSelectorPreview.freshAt(at, now)) return "stale speed poll";
        if (prior != null && at < prior.pollAt) return "out-of-order speed";
        if (Float.isNaN(selector)) return nativeLayout ? "missing selector" : null;
        return selector == 0 ? null : "selector conflict";
    }

    static ManualGearPreview clearPoll(ManualGearPreview prior, long now, long at) {
        if (prior == null || !DctSelectorPreview.freshAt(prior.pollAt, now)) return new ManualGearPreview(at);
        prior.pollAt = at;
        return prior;
    }

    boolean receive(byte[] packet, long ordinal, long at, long now) {
        State before = state;
        int code = 0;
        // Conservative vetoes only. Neither byte establishes reverse or clutch position.
        if (!DctSelectorPreview.freshAt(pollAt, now)) state = State.STALE_POLL;
        else if (!DctSelectorPreview.freshAt(at, now)) state = State.STALE;
        else if (packet == null || packet.length != 41) state = State.INVALID;
        else if (packet[5] != 0) state = State.REVERSE;
        else if (packet[38] == 8) state = State.EIGHT_SPEED;
        // Only zero is a clear non-number. An unmapped code must retire both readings.
        else if ((packet[4] & 255) > 6) state = State.INVALID;
        else {
            code = packet[4];
            // A skipped receipt might itself have vetoed an estimate. A valid new
            // number can start agreement again, never complete it across the gap.
            if (lastAt >= 0 && (lastOrdinal + 1 != ordinal || !DctSelectorPreview.freshAt(lastAt, at))) state = State.GAP;
            else if (code == 0) state = State.NO_NUMBER;
            else if (candidate == 0) state = State.SINGLE;
            else if (candidate != code) state = State.CHANGING;
            else if (at == lastAt && before != State.AGREED) state = State.DUPLICATE;
            else state = State.AGREED;
        }
        candidate = code;
        lastAt = at;
        lastOrdinal = ordinal;
        return before != state;
    }

    State state(long now) {
        if (!DctSelectorPreview.freshAt(pollAt, now)) return State.STALE_POLL;
        if (lastAt >= 0 && !DctSelectorPreview.freshAt(lastAt, now)) return State.STALE;
        return state;
    }

    // Only an otherwise clear packet with no usable number admits the fallback.
    boolean permitsEstimate(long now) { return state(now) == State.NO_NUMBER; }
    String label(long now) { return LABELS[state(now) == State.AGREED ? candidate : 0]; }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Arming is activity-local, never written to disk, a profile, or a radio snapshot. */
final class RpmTribute {
    static final int THRESHOLD = 5500;
    static final int DISPLAY_MS = 1500;
    static final String TIME_KEY = "surprise.duration.v1", PULSE_KEY = "surprise.pulse.v1";

    enum Duration {
        ONE("1 s", 1000), STANDARD("1.5 s", DISPLAY_MS), TWO("2 s", 2000),
        THREE("3 s", 3000), FIVE("5 s", 5000);

        final String label;
        private final int ms;
        Duration(String label, int ms) { this.label = label; this.ms = ms; }
        int millis(boolean parked) { return parked ? ms : Math.min(ms, DISPLAY_MS); }
        static Duration restore(String name) {
            for (Duration value : values()) if (value.name().equals(name)) return value;
            return STANDARD;
        }
    }

    // Amber to red and back, with eased endpoints and no on/off flash.
    static int pulseColor(long elapsedMs) {
        double phase = (elapsedMs % 1200L) * (Math.PI / 600.0);
        int green = 108 + (int) Math.round(64 * Math.cos(phase));
        return 0xa6ff0018 | (green << 8);
    }

    /** Owned by one factory session and accessed under its lock. Not a tachometer sample. */
    static final class Receipts {
        private long qualifyingNs = -1;

        void observe(float rpm, boolean newest, long receivedNs) {
            if (newest && rpm >= THRESHOLD && rpm <= 10000) qualifyingNs = receivedNs;
        }

        long freshAt(long nowNs) {
            return qualifyingNs >= 0 && qualifyingNs <= nowNs && nowNs - qualifyingNs < 500_000_000L
                    ? qualifyingNs : -1;
        }
    }

    private long armedNs = -1, dashboardNs = -1;

    boolean armed() { return armedNs >= 0; }

    void toggle(long nowNs) { armedNs = armed() ? -1 : nowNs; }

    void dashboard(boolean focused, long nowNs) {
        if (!focused) dashboardNs = -1;
        else if (dashboardNs < 0) dashboardNs = nowNs;
    }

    boolean accept(long freshReceiptNs) {
        if (!armed() || dashboardNs < 0 || freshReceiptNs <= armedNs || freshReceiptNs <= dashboardNs) return false;
        armedNs = -1;
        return true;
    }
}
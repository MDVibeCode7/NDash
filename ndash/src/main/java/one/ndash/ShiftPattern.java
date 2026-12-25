// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Small, clock-driven cue. Each crossing has a finite pulse count and a lower reset point. */
final class ShiftPattern {
    enum Cue { NORMAL, GREEN, YELLOW, AMBER, RED, GAP, STEADY_RED }

    enum Mode {
        STEADY("Steady amber", 0), ONE("Progressive · Single red pulse", 1), THREE("Progressive · Three red pulses", 3);
        final String label;
        final int pulses;
        Mode(String label, int pulses) { this.label = label; this.pulses = pulses; }
        static Mode restore(String value) {
            for (Mode mode : values()) if (mode.name().equals(value)) return mode;
            return STEADY;
        }
    }

    private static final int GREEN_MARGIN = 1000, YELLOW_MARGIN = 500, REARM_MARGIN = 150;
    private static final long HALF_PULSE_MS = 400;
    static final long PREVIEW_MS = 6000;
    private final int threshold, pulses, ready;
    private long redSince = -1, lastNow = -1;

    ShiftPattern(int threshold, int pulses) {
        if (!ShiftLight.valid(threshold) || (pulses != 0 && pulses != 1 && pulses != 3)) {
            throw new IllegalArgumentException("Unsupported shift pattern");
        }
        this.threshold = threshold;
        this.pulses = pulses;
        ready = -1;
    }

    ShiftPattern(ShiftLab lab) {
        threshold = lab.shiftRpm;
        pulses = lab.mode.pulses;
        ready = lab.readyRpm;
    }

    Cue step(boolean enabled, float rpm, long observedAt, long now) {
        if (!enabled || now < lastNow || !ShiftLight.fresh(rpm, observedAt, now)) {
            reset();
            return Cue.NORMAL;
        }
        lastNow = now;
        if (ready >= 0) {
            if (rpm < threshold) {
                if (rpm < threshold - REARM_MARGIN) redSince = -1;
                return rpm >= ready ? Cue.YELLOW : Cue.NORMAL;
            }
            if (pulses == 0) return Cue.STEADY_RED;
            if (redSince < 0) redSince = now;
            return pulsed(now);
        }
        if (pulses == 0) return rpm >= threshold ? Cue.AMBER : Cue.NORMAL;
        if (redSince >= 0 && rpm < threshold - REARM_MARGIN) redSince = -1;
        if (redSince < 0 && rpm >= threshold) redSince = now;
        if (redSince >= 0) return pulsed(now);
        if (rpm >= threshold - YELLOW_MARGIN) return Cue.YELLOW;
        return rpm >= threshold - GREEN_MARGIN ? Cue.GREEN : Cue.NORMAL;
    }

    private Cue pulsed(long now) {
        long halfCycles = (now - redSince) / HALF_PULSE_MS;
        if (halfCycles >= 2L * pulses) return Cue.STEADY_RED;
        return (halfCycles & 1L) == 0 ? Cue.RED : Cue.GAP;
    }

    void reset() { redSince = lastNow = -1; }

    /** Deliberate, labeled settings replay; its values never enter the factory feed or logs. */
    static float previewRpm(int threshold, long elapsed) {
        if (elapsed < 0 || elapsed >= PREVIEW_MS) return Float.NaN;
        if (elapsed < 800) return threshold - GREEN_MARGIN - 300;
        if (elapsed < 1600) return threshold - GREEN_MARGIN + 200;
        if (elapsed < 2400) return threshold - YELLOW_MARGIN + 200;
        if (elapsed < 5400) return threshold + 150;
        return threshold - GREEN_MARGIN - 300;
    }

    static float previewRpm(ShiftLab lab, long elapsed) {
        if (elapsed < 0 || elapsed >= PREVIEW_MS) return Float.NaN;
        if (elapsed < 650 || elapsed >= 5200) return lab.readyRpm - 200;
        if (elapsed < 1550 || elapsed >= 4400) return lab.readyRpm;
        return Math.min(ShiftLab.MAX_RPM, lab.shiftRpm + 100);
    }
}

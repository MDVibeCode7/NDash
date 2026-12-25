// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Saved, on-screen shift cue only; independent of the tach red band and powertrain. */
final class ShiftLab {
    static final String PREF = "shift.lab.v1";
    static final String LEGACY_LIGHT = "shift.light.v1";
    static final String LEGACY_MODE = "shift.pattern.v1";
    static final int MIN_RPM = 2500, MAX_RPM = 8000, STEP_RPM = 50, MIN_GAP = 200;
    static final int STEPS = (MAX_RPM - MIN_RPM) / STEP_RPM;

    enum Placement {
        BADGE("SHIFT badge"), STRIP("LED strip"), HALO("Tach halo");
        final String label;
        Placement(String label) { this.label = label; }
    }
    enum Level {
        NORMAL("Normal", 255), DIM("Dim", 178);
        final String label;
        final int alpha;
        Level(String label, int alpha) { this.label = label; this.alpha = alpha; }
    }
    enum Ink {
        AMBER("Amber", 0xffffbc57), RED("Red", 0xfff55d72), ICE("Ice blue", 0xff63caff),
        LIME("Lime", 0xffa5db78), VIOLET("Violet", 0xffc5a0fb), WHITE("White", 0xfff1f5f9);
        final String label;
        final int argb;
        Ink(String label, int argb) { this.label = label; this.argb = argb; }
    }

    final boolean enabled;
    final int readyRpm, shiftRpm;
    final Placement placement;
    final ShiftPattern.Mode mode;
    final Level level;
    final Ink readyInk, shiftInk;

    private ShiftLab(boolean enabled, int ready, int shift, Placement placement, ShiftPattern.Mode mode,
                     Level level, Ink readyInk, Ink shiftInk) {
        if (!valid(ready) || !valid(shift) || ready + MIN_GAP > shift) throw new IllegalArgumentException("Invalid shift points");
        this.enabled = enabled;
        readyRpm = ready;
        shiftRpm = shift;
        this.placement = placement;
        this.mode = mode;
        this.level = level;
        this.readyInk = readyInk;
        this.shiftInk = shiftInk;
    }

    static ShiftLab defaults() { return restore(null, null, null); }

    static ShiftLab restore(String saved, String oldLight, String oldMode) {
        if (saved != null && saved.length() < 128) {
            String[] f = saved.split(",", -1);
            if (f.length == 9 && "v1".equals(f[0]) && ("on".equals(f[1]) || "off".equals(f[1]))) {
                try {
                    return new ShiftLab("on".equals(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                            Placement.valueOf(f[4]), ShiftPattern.Mode.valueOf(f[5]), Level.valueOf(f[6]),
                            Ink.valueOf(f[7]), Ink.valueOf(f[8]));
                } catch (IllegalArgumentException invalid) { /* Restore the known older setting or the safe default. */ }
            }
        }
        ShiftLight old = ShiftLight.restore(oldLight);
        return new ShiftLab(old.enabled, old.threshold - 500, old.threshold, Placement.BADGE,
                ShiftPattern.Mode.restore(oldMode), Level.NORMAL, Ink.AMBER, Ink.RED);
    }

    private static boolean valid(int rpm) {
        return rpm >= MIN_RPM && rpm <= MAX_RPM && (rpm - MIN_RPM) % STEP_RPM == 0;
    }

    static int rpmAt(int index) { return MIN_RPM + STEP_RPM * Math.max(0, Math.min(STEPS, index)); }
    static int indexOf(int rpm) { return (rpm - MIN_RPM) / STEP_RPM; }

    ShiftLab readyAt(int index) {
        return new ShiftLab(enabled, Math.min(rpmAt(index), shiftRpm - MIN_GAP), shiftRpm,
                placement, mode, level, readyInk, shiftInk);
    }
    ShiftLab shiftAt(int index) {
        return new ShiftLab(enabled, readyRpm, Math.max(rpmAt(index), readyRpm + MIN_GAP),
                placement, mode, level, readyInk, shiftInk);
    }
    ShiftLab enable(boolean value) {
        return new ShiftLab(value, readyRpm, shiftRpm, placement, mode, level, readyInk, shiftInk);
    }
    ShiftLab appearance(Placement placement, ShiftPattern.Mode mode, Level level, Ink readyInk, Ink shiftInk) {
        return new ShiftLab(enabled, readyRpm, shiftRpm, placement, mode, level, readyInk, shiftInk);
    }

    String save() {
        return "v1," + (enabled ? "on" : "off") + "," + readyRpm + "," + shiftRpm + "," + placement.name() + ","
                + mode.name() + "," + level.name() + "," + readyInk.name() + "," + shiftInk.name();
    }
}

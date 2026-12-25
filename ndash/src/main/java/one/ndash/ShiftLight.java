// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** User-set overlay only. It never changes the vehicle, RPM limit, or transmission. */
final class ShiftLight {
    static final int MIN_RPM = 3000;
    static final int MAX_RPM = 8000;
    static final int DEFAULT_RPM = 6000;
    static final int STEP_RPM = 250;
    private static final long MAX_AGE_MS = 500;

    final boolean enabled;
    final int threshold;

    ShiftLight(boolean enabled, int threshold) {
        if (!valid(threshold)) throw new IllegalArgumentException("Shift RPM is outside the supported choices");
        this.enabled = enabled;
        this.threshold = threshold;
    }

    static ShiftLight restore(String saved) {
        if (saved != null) {
            String[] fields = saved.split(",", -1);
            if (fields.length == 2 && ("on".equals(fields[0]) || "off".equals(fields[0]))) {
                try {
                    int rpm = Integer.parseInt(fields[1]);
                    if (valid(rpm)) return new ShiftLight("on".equals(fields[0]), rpm);
                } catch (NumberFormatException ignored) { }
            }
        }
        return new ShiftLight(false, DEFAULT_RPM);
    }

    boolean lit(float rpm, long observedAt, long now) {
        return enabled && rpm >= threshold && fresh(rpm, observedAt, now);
    }

    static boolean fresh(float rpm, long observedAt, long now) {
        return rpm >= 0 && rpm <= 10000 && observedAt >= 0 && observedAt <= now && now - observedAt <= MAX_AGE_MS;
    }

    String save() { return (enabled ? "on," : "off,") + threshold; }

    static boolean valid(int rpm) { return rpm >= MIN_RPM && rpm <= MAX_RPM && rpm % STEP_RPM == 0; }
}

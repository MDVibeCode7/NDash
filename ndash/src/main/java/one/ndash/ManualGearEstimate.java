// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

/** Display-only speed/RPM comparison for the owner-confirmed stock Elantra N 6MT. Session owns the lock. */
final class ManualGearEstimate {
    // Stock N manual ratios: 4.154 final in 1/2, 3.176 in 3–6; nominal 245/35R19 circumference.
    private static final double RPM_PER_SPEED = 1000 / (60 * Math.PI * (19 * 25.4 + 2 * 245 * .35) / 1000);
    private static final double[] GEARS = {3.083 * 4.154, 1.931 * 4.154, 1.696 * 3.176,
            1.276 * 3.176, 1.027 * 3.176, .854 * 3.176};
    private static final String[] LABELS = {PerformanceTelemetry.UNAVAILABLE, "1?", "2?", "3?", "4?", "5?", "6?"};
    private static final long FRESH_MS = 500, MAX_SKEW_MS = 150, MIN_SPAN_MS = 650;
    private static final float MIN_SPEED = 12, MIN_RPM_CHANGE = 35, MIN_SPEED_CHANGE = 1.5f;
    private static final double TOLERANCE = .07, MAX_SPREAD = .045;

    private long speedAt = -1, rpmAt = -1, latestSpeedAt = -1, start;
    private float lastSpeed, startSpeed, startRpm;
    private double lo, hi;
    private int gear, pairs;
    private boolean shown;

    void clear() { gear = 0; pairs = 0; shown = false; latestSpeedAt = speedAt = rpmAt = -1; }

    void poll(long now, long at, float speed, long rpmTime, float rpm) {
        if (!usableRpm(rpm) || !PerformanceTelemetry.isSpeedSample(speed) || speed < MIN_SPEED
                || !fresh(now, at) || !fresh(now, rpmTime) || Math.abs(at - rpmTime) > MAX_SKEW_MS) {
            clear();
            return;
        }
        double ratio = rpm / (double)speed;
        int next = match(ratio);
        if (next == 0 || at < latestSpeedAt || rpmTime < rpmAt) { clear(); return; }
        // Remember the latest speed even when it reuses RPM. A following RPM can
        // contradict that speed before the next poll, without renewing a paired lease.
        latestSpeedAt = at;
        lastSpeed = speed;
        boolean continueRun = next == gear && fresh(now, speedAt) && fresh(now, rpmAt)
                && Math.max(ratio, hi) - Math.min(ratio, lo) <= MAX_SPREAD * GEARS[next - 1] * RPM_PER_SPEED;
        // Repeated samples can contradict a displayed estimate but cannot confirm a new one or renew it.
        if (at == speedAt || rpmTime == rpmAt) {
            if (!continueRun) clear();
            return;
        }
        speedAt = at;
        rpmAt = rpmTime;
        if (!continueRun) {
            gear = next;
            pairs = 1;
            start = at;
            startSpeed = speed;
            startRpm = rpm;
            lo = hi = ratio;
            shown = false;
            return;
        }
        pairs = Math.min(4, pairs + 1);
        lo = Math.min(lo, ratio);
        hi = Math.max(hi, ratio);
        float ds = speed - startSpeed, dr = rpm - startRpm;
        // Seek a coupled change, not just a constant ratio that can occur with the clutch disengaged.
        if (pairs == 4 && at - start >= MIN_SPAN_MS && Math.abs(ds) >= MIN_SPEED_CHANGE
                && Math.abs(dr) >= MIN_RPM_CHANGE && ds * dr > 0) shown = true;
    }

    void onRpm(long at, float rpm) {
        if (gear == 0 || at < rpmAt) return;
        if (!usableRpm(rpm) || (Math.abs(at - latestSpeedAt) <= MAX_SKEW_MS && match(rpm / (double)lastSpeed) != gear)) clear();
    }

    String label(long now) { return LABELS[shown && fresh(now, speedAt) && fresh(now, rpmAt) ? gear : 0]; }

    private static int match(double ratio) {
        int result = 0;
        for (int i = 0; i < GEARS.length; i++) {
            double reference = GEARS[i] * RPM_PER_SPEED;
            if (Math.abs(ratio - reference) <= reference * TOLERANCE) {
                if (result != 0) return 0;
                result = i + 1;
            }
        }
        return result;
    }

    private static boolean fresh(long now, long at) { return at >= 0 && at <= now && now - at < FRESH_MS; }
    private static boolean usableRpm(float value) { return value >= 1000 && value <= 8000; }
}

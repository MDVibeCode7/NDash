// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.ArrayDeque;
import java.util.Arrays;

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

    // Only the immutable receipt snapshot is read outside the Session lock.
    static final class Speed {
        final long at, run;
        final float kmh;

        Speed(long at, float kmh, long run) {
            this.at = at;
            this.kmh = kmh;
            this.run = run;
        }
    }

    private final ArrayDeque<Speed> observations = new ArrayDeque<>();
    private volatile Speed latest;
    Speed latestSpeed() { return latest; }

    // A poll can finish after several RPM callbacks. Its eligible RPMs lie between
    // the speed stamp and the cached winner, at most MAX_SKEW_MS apart, inclusive.
    private final long[] rpmTimes = new long[(int) MAX_SKEW_MS + 1];
    private final float[] minRpm = new float[rpmTimes.length], maxRpm = new float[rpmTimes.length];
    private long revokedSpeedAt = -1, revokedRpmAt = -1;
    private long speedAt = -1, rpmAt = -1, start, run;
    private float startSpeed, startRpm;
    private double lo, hi;
    private int gear, pairs;
    private boolean shown;
    private String waiting = "need fresh pairs";

    void clear() {
        revokedSpeedAt = revokedRpmAt = -1;
        clear("need fresh pairs");
    }

    private void clear(String reason) {
        waiting = reason;
        gear = pairs = 0;
        shown = false;
        latest = null;
        observations.clear();
        speedAt = rpmAt = -1;
    }

    void poll(long now, long at, float speed, long rpmTime, float rpm) {
        if (!PerformanceTelemetry.isSpeedSample(speed)) { clear("invalid speed"); return; }
        if (!fresh(now, at)) { clear("stale speed"); return; }
        if (speed < MIN_SPEED) { clear("speed below 12 km/h"); return; }
        if (rpmTime < 0) { clear("missing RPM"); return; }
        if (!fresh(now, rpmTime)) { clear("stale RPM"); return; }
        if (!usableRpm(rpm)) { clear(rpmIssue(rpm)); return; }
        if (Math.abs(at - rpmTime) > MAX_SKEW_MS) { clear("speed/RPM skew >150 ms"); return; }
        if ((latest != null && at < latest.at) || rpmTime < rpmAt) { clear("out-of-order samples"); return; }
        if (at <= revokedSpeedAt || rpmTime <= revokedRpmAt) { clear("need fresh pairs"); return; }
        double ratio = rpm / (double)speed;
        int next = match(ratio);
        if (next == 0) { clear("ratio outside 1–6"); return; }
        boolean recent = fresh(now, speedAt) && fresh(now, rpmAt);
        boolean continueRun = next == gear && recent
                && Math.max(ratio, hi) - Math.min(ratio, lo) <= MAX_SPREAD * GEARS[next - 1] * RPM_PER_SPEED;
        // Check even a repeated poll, but never carry a veto across runs. Neither
        // half of a contradicted pair can seed requalification on the next poll.
        if (continueRun && at <= rpmTime && contradictsPoll(at, speed, rpmTime)) {
            revokedSpeedAt = at;
            revokedRpmAt = rpmTime;
            clear("RPM contradicts speed");
            return;
        }
        boolean repeated = at == speedAt || rpmTime == rpmAt;
        if (repeated && !continueRun) {
            clear(recent ? "unstable ratio" : "stale pair");
            return;
        }
        // Even a repeated sample updates the contradiction check, never the paired lease.
        if (!continueRun) {
            run++;
            observations.clear();
            Arrays.fill(rpmTimes, -1);
            revokedSpeedAt = revokedRpmAt = -1;
        } else if (at == latest.at) observations.removeFirst();
        // One observation per millisecond, covering a fresh RPM and its full skew window.
        while (!observations.isEmpty() && at - observations.getLast().at > FRESH_MS + MAX_SKEW_MS)
            observations.removeLast();
        Speed sample = new Speed(at, speed, run);
        observations.addFirst(sample);
        latest = sample;
        if (repeated) return;
        speedAt = at;
        rpmAt = rpmTime;
        if (!continueRun) {
            waiting = recent ? "unstable ratio" : "need 4 pairs";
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
        if (pairs < 4) waiting = "need 4 pairs";
        else if (at - start < MIN_SPAN_MS) waiting = "need 650 ms of pairs";
        else if (Math.abs(ds) >= MIN_SPEED_CHANGE && Math.abs(dr) >= MIN_RPM_CHANGE && ds * dr > 0) shown = true;
        else waiting = "too little paired change";
    }

    boolean onRpm(Speed atReceipt, long at, float rpm, boolean newest) {
        Speed current = latest;
        if (current == null) return false;
        boolean sameRun = atReceipt != null && atReceipt.run == current.run;
        if (!newest && !sameRun) return false;
        // A poll measured before this RPM can arrive after its snapshot. Use the
        // last such observation, not a later speed from after the RPM was superseded.
        if (sameRun && current != atReceipt) {
            for (Speed sample : observations) {
                if (sample.at <= at) {
                    atReceipt = sample;
                    break;
                }
            }
        }
        if (!usableRpm(rpm)) clear(rpmIssue(rpm));
        else if ((sameRun && contradicts(atReceipt, at, rpm))
                || (newest && current != atReceipt && contradicts(current, at, rpm)))
            clear("RPM contradicts speed");
        else {
            if (sameRun && at >= current.at) rememberRpm(at, rpm);
            return false;
        }
        return true;
    }

    private void rememberRpm(long at, float rpm) {
        int i = (int)(at % rpmTimes.length);
        if (rpmTimes[i] > at) return; // A delayed callback cannot evict a newer bucket.
        if (rpmTimes[i] != at) {
            rpmTimes[i] = at;
            minRpm[i] = maxRpm[i] = rpm;
        } else {
            minRpm[i] = Math.min(minRpm[i], rpm);
            maxRpm[i] = Math.max(maxRpm[i], rpm);
        }
    }

    private boolean contradictsPoll(long at, float speed, long rpmTime) {
        // Each gear has one contiguous ratio band. Both extrema must agree,
        // regardless of receipt order or the number of ties in a millisecond.
        for (int i = 0; i < rpmTimes.length; i++) {
            if (rpmTimes[i] < at || rpmTimes[i] > rpmTime) continue;
            if (match(minRpm[i] / (double)speed) != gear || match(maxRpm[i] / (double)speed) != gear)
                return true;
        }
        return false;
    }

    private boolean contradicts(Speed speed, long at, float rpm) {
        return Math.abs(at - speed.at) <= MAX_SKEW_MS && match(rpm / (double)speed.kmh) != gear;
    }

    String label(long now) { return LABELS[shown && fresh(now, speedAt) && fresh(now, rpmAt) ? gear : 0]; }

    String reason(long now) {
        if (speedAt >= 0 && !fresh(now, speedAt)) return "stale speed pair";
        if (rpmAt >= 0 && !fresh(now, rpmAt)) return "stale RPM pair";
        return shown ? "speed/RPM agree" : waiting;
    }

    private static String rpmIssue(float rpm) { return Float.isNaN(rpm) ? "invalid RPM" : "RPM outside 1,000–8,000"; }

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

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Read-only standing and rolling estimates from timestamped factory speed observations. */
final class AccelerationTimer {
    private static final float STOPPED_KMH = 0.5f;
    private static final long MAX_GAP_MS = 500;
    private static final long MAX_RUN_MS = 60_000;
    // Reject implausible steps, allowing roughly 2.5 g plus speed quantization.
    private static final double MAX_KMH_PER_MS = 0.09;
    private static final double QUANTIZATION_KMH = 2;
    private static final double FEET_60_METERS = 18.288;
    private static final double METERS_PER_KMH_MS = 1.0 / 3600.0;

    enum Target {
        MPH_60("0–60 mph", 0, 96.56064, 0), KMH_100("0–100 km/h", 0, 100, 0),
        MPH_60_130("60–130 mph", MPH_60.finishKmh, 209.21472, 0),
        MILE_8("1/8 mi", 0, 0, 201.168), MILE_4("1/4 mi", 0, 0, 402.336);

        final String label;
        final double startKmh, finishKmh, finishMeters;

        Target(String label, double startKmh, double finishKmh, double finishMeters) {
            this.label = label;
            this.startKmh = startKmh;
            this.finishKmh = finishKmh;
            this.finishMeters = finishMeters;
        }

        boolean distance() { return finishMeters > 0; }
        boolean rolling() { return startKmh > 0; }
    }

    enum Phase { IDLE, ARMED, RUNNING, COMPLETE, ABORTED }

    enum Fault {
        SPEED_LOST("Factory speed was lost."),
        SPEED_JUMP("Factory speed jumped unexpectedly."),
        ALREADY_MOVING("Vehicle was moving before the timer armed."),
        BELOW_START("Speed dropped below 60 mph."),
        STOPPED("Vehicle stopped before reaching the target."),
        TIME_LIMIT("Target not reached within 60 seconds.");

        final String message;
        Fault(String message) { this.message = message; }
    }

    private Phase phase = Phase.IDLE;
    private Fault fault;
    private Target target = Target.MPH_60;
    private long lastSpeedAt = -1;
    private float lastSpeed = Float.NaN;
    private long armedAt;
    private boolean needsStop;
    private double startedAt;
    private long completed = -1;
    private double meters;
    private long feet60 = -1, eighth = -1;
    private float finishSpeed = Float.NaN;

    Phase phase() { return phase; }
    Fault fault() { return fault; }
    long completedMs() { return completed; }
    long feet60Ms() { return feet60; }
    long eighthMs() { return eighth; }
    double distanceMeters() { return meters; }
    float finishSpeedKmh() { return finishSpeed; }
    long observedSpeedAt() { return lastSpeedAt; }

    long timeFromStart(long sampledAt) {
        return phase == Phase.RUNNING || phase == Phase.COMPLETE ? Math.round(sampledAt - startedAt) : -1;
    }

    boolean active() { return phase == Phase.ARMED || phase == Phase.RUNNING; }

    float speedAt(long now) {
        return lastSpeedAt >= 0 && now >= lastSpeedAt && now - lastSpeedAt <= MAX_GAP_MS
                ? lastSpeed : Float.NaN;
    }

    boolean canArm(long now) { return !active() && PerformanceTelemetry.isSpeedSample(speedAt(now)); }

    boolean waitingForStop() { return phase == Phase.ARMED && needsStop; }

    boolean waitingForBelowStart() {
        return phase == Phase.ARMED && target.rolling() && lastSpeed >= (float) target.startKmh;
    }

    boolean arm(Target choice, long now) {
        if (choice == null || !canArm(now)) return false;
        reset();
        target = choice;
        armedAt = now;
        needsStop = !target.rolling() && lastSpeed > STOPPED_KMH;
        phase = Phase.ARMED;
        return true;
    }

    void reset() {
        phase = Phase.IDLE;
        fault = null;
        clearMeasurement();
    }

    void lostSpeed() {
        lastSpeed = Float.NaN;
        if (active()) abort(Fault.SPEED_LOST);
    }

    void tick(long now) {
        if (!active()) return;
        if (Float.isNaN(speedAt(now))) abort(Fault.SPEED_LOST);
        // Allow a final in-time speed sample to arrive within the normal freshness window.
        else if (phase == Phase.RUNNING && now - startedAt > MAX_RUN_MS + MAX_GAP_MS) abort(Fault.TIME_LIMIT);
    }

    void onSpeed(long sampledAt, float kmh, long receivedAt) {
        if (sampledAt >= 0 && sampledAt <= lastSpeedAt) return; // No stale overwrite or double counting.
        if (sampledAt < 0 || receivedAt < sampledAt || receivedAt - sampledAt > MAX_GAP_MS
                || !PerformanceTelemetry.isSpeedSample(kmh)) {
            lostSpeed();
            return;
        }
        long previousAt = lastSpeedAt;
        float previousSpeed = lastSpeed;
        lastSpeedAt = sampledAt;
        lastSpeed = kmh;
        if (!active()) return;

        long interval = sampledAt - previousAt;
        if (previousAt < 0 || interval > MAX_GAP_MS) {
            abort(Fault.SPEED_LOST);
            return;
        }
        if (Math.abs(kmh - previousSpeed) > QUANTIZATION_KMH + MAX_KMH_PER_MS * interval) {
            abort(Fault.SPEED_JUMP);
            return;
        }
        boolean starting = phase == Phase.ARMED;
        if (starting) {
            if (target.rolling()) {
                // A tap at or above the start waits for a new, rising raw-speed bracket.
                if (kmh <= STOPPED_KMH && previousSpeed > STOPPED_KMH) {
                    abort(Fault.STOPPED);
                    return;
                }
                if (previousSpeed >= (float) target.startKmh || kmh < (float) target.startKmh) return;
                double fraction = (target.startKmh - previousSpeed) / (kmh - previousSpeed);
                double crossingAt = Math.min(sampledAt, previousAt + interval * fraction);
                // A delayed sample can bracket a crossing that happened before the tap.
                if (crossingAt < armedAt) return;
                startedAt = crossingAt;
            } else {
                // A moving arm is not a standing start. Discard the approach, including
                // any stopped observation that was already in flight when the user armed.
                if (needsStop) {
                    if (sampledAt >= armedAt && kmh <= STOPPED_KMH) needsStop = false;
                    return;
                }
                if (kmh <= STOPPED_KMH) return;
                if (sampledAt <= armedAt) {
                    abort(Fault.ALREADY_MOVING);
                    return;
                }
                // Estimate first movement halfway through the stopped → moving bracket.
                startedAt = Math.max(armedAt, previousAt + interval * 0.5);
            }
            phase = Phase.RUNNING;
        }
        if (target.distance()) {
            // At the estimated first-motion timestamp speed is zero. Do not count
            // the stopped portion of that first observation interval as distance.
            double segmentStart = starting ? startedAt : previousAt;
            // A sample at rest still brackets the last moving interval. It may contain the finish.
            integrate(segmentStart, sampledAt - segmentStart, starting ? 0 : previousSpeed, kmh);
            if (phase != Phase.RUNNING) return;
            if (kmh <= STOPPED_KMH) abort(Fault.STOPPED);
            else if (sampledAt - startedAt > MAX_RUN_MS) abort(Fault.TIME_LIMIT);
        } else if (kmh <= STOPPED_KMH) {
            abort(Fault.STOPPED);
        } else if (kmh < (float) target.startKmh) {
            abort(Fault.BELOW_START);
        } else if (kmh >= target.finishKmh && previousSpeed < target.finishKmh) {
            double fraction = (target.finishKmh - previousSpeed) / (kmh - previousSpeed);
            complete(previousAt - startedAt + interval * fraction, (float) target.finishKmh);
        } else if (sampledAt - startedAt > MAX_RUN_MS) abort(Fault.TIME_LIMIT);
    }

    private void integrate(double at, double interval, double before, double after) {
        double next = meters + segmentMeters(interval, before, after, 1);
        double since = at - startedAt;
        if (feet60 < 0 && next >= FEET_60_METERS) {
            feet60 = Math.round(since + interval * crossing(FEET_60_METERS, interval, before, after));
        }
        if (eighth < 0 && next >= Target.MILE_8.finishMeters) {
            eighth = Math.round(since + interval * crossing(Target.MILE_8.finishMeters, interval, before, after));
        }
        if (next >= target.finishMeters) {
            double ratio = crossing(target.finishMeters, interval, before, after);
            meters = target.finishMeters;
            complete(since + interval * ratio, (float) (before + (after - before) * ratio));
        } else meters = next;
    }

    private double crossing(double split, double interval, double before, double after) {
        // Non-negative speeds make the integral monotone, even while decelerating.
        double lo = 0, hi = 1;
        for (int i = 0; i < 24; i++) {
            double middle = (lo + hi) * 0.5;
            if (meters + segmentMeters(interval, before, after, middle) < split) lo = middle;
            else hi = middle;
        }
        return (lo + hi) * 0.5;
    }

    private static double segmentMeters(double interval, double before, double after, double fraction) {
        double atEnd = before + (after - before) * fraction;
        return (before + atEnd) * 0.5 * interval * fraction * METERS_PER_KMH_MS;
    }

    private void complete(double elapsed, float speed) {
        if (elapsed > MAX_RUN_MS) abort(Fault.TIME_LIMIT);
        else {
            completed = Math.round(elapsed);
            finishSpeed = speed;
            phase = Phase.COMPLETE;
        }
    }

    long elapsedMs(long now) {
        if (phase == Phase.COMPLETE) return completed;
        if (phase == Phase.RUNNING) return Math.round(Math.max(0, now - startedAt));
        return phase == Phase.ARMED ? 0 : -1;
    }

    private void abort(Fault reason) {
        phase = Phase.ABORTED;
        fault = reason;
        clearMeasurement();
    }

    private void clearMeasurement() {
        completed = feet60 = eighth = -1;
        meters = 0;
        finishSpeed = Float.NaN;
    }
}

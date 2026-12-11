package one.ndash;

import one.ndash.AccelerationTimer.Fault;
import one.ndash.AccelerationTimer.Phase;
import one.ndash.AccelerationTimer.Target;
import static one.ndash.NDashSettingsTest.require;

final class AccelerationTimerTest {
    public static void main(String[] args) {
        finishAtInterpolatedTarget();
        requiresFreshStandstill();
        rejectsBadRuns();
        ignoresDuplicateAndOutOfOrder();
        standingDistanceTargets();
        observesTheFinishBeforeStopping();
        System.out.println("NDash acceleration targets, interpolation, no-data and cancellation checks passed.");
    }

    private static void finishAtInterpolatedTarget() {
        AccelerationTimer miles = sweep(Target.MPH_60);
        require(miles.phase() == Phase.COMPLETE && miles.completedMs() == 2955,
                "60 mph is 96.56064 km/h; interpolate between the 96 and 100 km/h samples");
        require(miles.elapsedMs(9999) == 2955, "completed timer is frozen, not based on the UI clock");
        miles.lostSpeed();
        require(miles.phase() == Phase.COMPLETE && miles.completedMs() == 2955, "completed times survive feed loss");
        AccelerationTimer metric = sweep(Target.KMH_100);
        require(metric.phase() == Phase.COMPLETE && metric.completedMs() == 3063,
                "100 km/h finishes at the sample exactly equal to the target");
    }

    private static AccelerationTimer sweep(Target target) {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1008);
        require(timer.arm(target, 1050), "fresh stopped reading allows arming");
        timer.onSpeed(1100, 0, 1116);
        require(timer.phase() == Phase.ARMED, "stationary time is not counted");
        timer.onSpeed(1225, 4, 1250);
        require(timer.phase() == Phase.RUNNING && timer.elapsedMs(1250) == 88, "start uses the zero-to-motion bracket");
        for (int i = 2; i <= 25; i++) {
            long at = 1100 + 125L * i;
            timer.onSpeed(at, i * 4, at + ((i % 3) + 1) * 19); // uneven delivery, even speed sampling
        }
        return timer;
    }

    private static void requiresFreshStandstill() {
        AccelerationTimer timer = new AccelerationTimer();
        require(!timer.arm(Target.MPH_60, 1000), "no vehicle speed means no run");
        timer.onSpeed(1000, 7, 1000);
        require(!timer.arm(Target.MPH_60, 1000), "rolling starts cannot arm");
        timer.onSpeed(1200, 0, 1200);
        require(!timer.arm(Target.MPH_60, 1701), "old zero cannot arm");
        timer.onSpeed(1800, 0, 2301);
        require(!timer.arm(Target.MPH_60, 2301), "a late delivery does not become a fresh speed");
        timer.onSpeed(2400, 0, 2408);
        require(timer.arm(Target.MPH_60, 2410), "new stopped speed can arm again");
        timer.tick(2901);
        require(timer.phase() == Phase.ABORTED && timer.fault() == Fault.SPEED_LOST, "expired speed aborts even before movement");
    }

    private static void rejectsBadRuns() {
        AccelerationTimer gap = armed();
        gap.onSpeed(1125, 5, 1125);
        gap.onSpeed(1700, 9, 1700);
        require(gap.phase() == Phase.ABORTED && gap.fault() == Fault.SPEED_LOST && gap.completedMs() < 0,
                "cannot interpolate across a dropped section");
        AccelerationTimer spike = armed();
        spike.onSpeed(1125, 100, 1125);
        require(spike.fault() == Fault.SPEED_JUMP && spike.completedMs() < 0, "a single speed spike cannot win a run");
        AccelerationTimer stopped = armed();
        stopped.onSpeed(1125, 4, 1125);
        stopped.onSpeed(1250, 0, 1250);
        require(stopped.fault() == Fault.STOPPED && stopped.phase() == Phase.ABORTED, "stopping before the target cancels");
        AccelerationTimer canceled = armed();
        canceled.onSpeed(1125, 4, 1125);
        canceled.reset();
        require(canceled.phase() == Phase.IDLE && canceled.completedMs() < 0, "canceling clears active timing without a result");
        AccelerationTimer slow = armed();
        slow.onSpeed(1125, 4, 1125);
        for (long at = 1250; at <= 61250; at += 125) slow.onSpeed(at, 4, at + 1);
        require(slow.phase() == Phase.ABORTED && slow.fault() == Fault.TIME_LIMIT, "unfinished runs time out");
    }

    private static void ignoresDuplicateAndOutOfOrder() {
        AccelerationTimer timer = armed();
        timer.onSpeed(1125, 5, 1140);
        timer.onSpeed(1125, 220, 1142);
        timer.onSpeed(1100, 180, 1150);
        require(timer.phase() == Phase.RUNNING && timer.speedAt(1150) == 5,
                "duplicates and out-of-order samples cannot replace the latest speed");
        timer.onSpeed(1250, Float.NaN, 1250);
        require(timer.fault() == Fault.SPEED_LOST && Float.isNaN(timer.speedAt(1250)), "invalid data is not zero");
        AccelerationTimer late = new AccelerationTimer();
        late.onSpeed(1000, 0, 1000);
        require(late.arm(Target.KMH_100, 1100), "can arm from the last valid stopped sample");
        late.onSpeed(1080, 2, 1120);
        require(late.fault() == Fault.ALREADY_MOVING, "movement sampled before arming cannot start a run");
    }

    private static void standingDistanceTargets() {
        for (String name : new String[]{"MILE_8", "MILE_4"}) {
            Target choice;
            try { choice = Target.valueOf(name); }
            catch (IllegalArgumentException missing) { throw new AssertionError("Missing standing distance target " + name); }
            AccelerationTimer timer = new AccelerationTimer();
            timer.onSpeed(1000, 0, 1000);
            require(timer.arm(choice, 1000), "distance starts only from fresh standstill");
            // 32 km/h per second to 120 km/h, then an exact constant-speed section.
            for (int i = 1; i <= 64 && timer.active(); i++) {
                long at = 1000 + 250L * i;
                timer.onSpeed(at, Math.min(i * 8, 120), at + (i % 4) * 21);
            }
            long expected = name.equals("MILE_8") ? 7789 : 13824;
            require(timer.phase() == Phase.COMPLETE && timer.completedMs() == expected,
                    "interpolate the distance finish inside the surrounding speed interval: " + name);
            require(timer.feet60Ms() == 1911 && timer.eighthMs() == 7789, "retain both interpolated splits");
            require(Math.abs(timer.finishSpeedKmh() - 120) < .001
                    && Math.abs(timer.distanceMeters() - (name.equals("MILE_8") ? 201.168 : 402.336)) < .0001,
                    "freeze the finish speed and clamp distance to the line");
            timer.reset();
            require(timer.feet60Ms() == -1 && timer.eighthMs() == -1 && Double.compare(timer.distanceMeters(), 0) == 0
                    && Float.isNaN(timer.finishSpeedKmh()), "clear distance metrics on cancel or target change");
        }
        AccelerationTimer interrupted = new AccelerationTimer();
        interrupted.onSpeed(1000, 0, 1000);
        require(interrupted.arm(Target.MILE_4, 1000), "quarter-mile armed at rest");
        for (int i = 1; i <= 12; i++) interrupted.onSpeed(1000 + i * 250, i * 8, 1000 + i * 250);
        require(interrupted.feet60Ms() == 1911 && interrupted.eighthMs() == -1, "split is available during a live run");
        interrupted.onSpeed(4625, 100, 4625);
        require(interrupted.fault() == Fault.SPEED_LOST && interrupted.feet60Ms() == -1 && interrupted.completedMs() < 0,
                "distance runs never interpolate across lost data or save partial slips");
    }

    private static void observesTheFinishBeforeStopping() {
        AccelerationTimer quarter = new AccelerationTimer();
        quarter.onSpeed(1000, 0, 1000);
        require(quarter.arm(Target.MILE_4, 1000), "quarter mile arms from standstill");
        brakingTrace(33, 2052, (at, kmh) -> quarter.onSpeed(at, kmh, at));
        require(quarter.phase() == Phase.COMPLETE && quarter.completedMs() == 17734
                        && Math.abs(quarter.finishSpeedKmh() - 3.0901) < .001,
                "record a quarter-mile finish crossed between the last moving sample and the stop");

        AccelerationTimer shortRun = new AccelerationTimer();
        shortRun.onSpeed(1000, 0, 1000);
        require(shortRun.arm(Target.MILE_4, 1000), "short run arms from standstill");
        brakingTrace(33, 1950, (at, kmh) -> shortRun.onSpeed(at, kmh, at));
        require(shortRun.fault() == Fault.STOPPED && shortRun.completedMs() == -1 && shortRun.eighthMs() == -1,
                "braking short of the line must still abort without partial saved splits");
    }

    interface SpeedObservation { void read(long at, float speed); }

    /** Standstill at 1000 ms; the ramp up and down covers 125 m before cruising or crawling. */
    static void brakingTrace(int cruiseTicks, int crawlMs, SpeedObservation feed) {
        long at = 1000;
        for (int speed = 8; speed <= 120; speed += 8) feed.read(at += 250, speed);
        for (int i = 0; i < cruiseTicks; i++) feed.read(at += 250, 120);
        for (int speed = 112; speed >= 8; speed -= 8) feed.read(at += 250, speed);
        feed.read(at += 250, 4);
        while (crawlMs > 250) {
            feed.read(at += 250, 4);
            crawlMs -= 250;
        }
        if (crawlMs > 0) feed.read(at += crawlMs, 4);
        feed.read(at + 250, 0);
    }

    private static AccelerationTimer armed() {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(Target.MPH_60, 1000), "armed on real zero");
        return timer;
    }
}

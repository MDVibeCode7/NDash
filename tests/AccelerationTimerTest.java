package one.ndash;

import one.ndash.AccelerationTimer.Fault;
import one.ndash.AccelerationTimer.Phase;
import one.ndash.AccelerationTimer.Target;
import static one.ndash.NDashSettingsTest.require;

final class AccelerationTimerTest {
    public static void main(String[] args) {
        finishAtInterpolatedTarget();
        requiresFreshSpeed();
        rejectsBadRuns();
        ignoresDuplicateAndOutOfOrder();
        standingDistanceTargets();
        observesTheFinishBeforeStopping();
        armInMotion();
        standingArmInMotion();
        rollingInterval();
        rollingGuards();
        System.out.println("NDash acceleration targets, interpolation, no-data and cancellation checks passed.");
    }

    private static Target rollingTarget() {
        for (Target target : Target.values()) if ("60–130 mph".equals(target.label)) return target;
        throw new AssertionError("Missing 60–130 mph Drag target");
    }

    private static void armInMotion() {
        Target rolling = rollingTarget();
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 92, 1015);
        require(timer.canArm(1020) && timer.arm(rolling, 1020), "arm a 60–130 run on approach without stopping");
        require(!timer.canArm(1020) && !timer.arm(Target.MPH_60, 1020), "cannot switch an active target");
        for (int i = 1; i <= 30; ++i) {
            long at = 1000 + i * 200L;
            timer.onSpeed(at, 92 + 4 * i, at + 17);
            if (i == 1) require(timer.phase() == Phase.ARMED && timer.elapsedMs(at) == 0, "ignore display rounding");
            if (i == 2) require(timer.phase() == Phase.RUNNING && timer.elapsedMs(at) == 172, "interpolated moving start");
        }
        require(timer.completedMs() == 5633, "same elapsed time as a stopped arm, with no approach time");
        require(timer.arm(rolling, 7020), "can arm again while still above the finish");
        for (int i = 1; i <= 15; ++i) {
            long at = 7000 + 200L * i;
            timer.onSpeed(at, 212 - 8 * i, at);
            require(timer.phase() == Phase.ARMED && timer.elapsedMs(at) == 0, "a descending crossing cannot start the clock");
        }
        timer.onSpeed(10200, 100, 10200);
        require(timer.phase() == Phase.RUNNING && timer.elapsedMs(10200) == 86, "fresh upward crossing starts the next attempt");
        timer.reset();
        timer.onSpeed(10500, 96.56064f, 10500);
        require(timer.arm(rolling, 10500), "can arm at the exact threshold");
        timer.onSpeed(10700, 96.56064f, 10700);
        timer.onSpeed(10900, 100, 10900);
        require(timer.phase() == Phase.ARMED && timer.elapsedMs(10900) == 0, "no launch from an unbracketed plateau");
        timer.reset();
        timer.onSpeed(11000, 96, 11000);
        require(timer.arm(rolling, 11050), "arm between samples");
        timer.onSpeed(11200, 100, 11230);
        require(timer.phase() == Phase.ARMED && timer.elapsedMs(11230) == 0, "do not backdate a crossing before the tap");
        timer.onSpeed(11400, 96, 11400);
        timer.onSpeed(11600, 100, 11600);
        require(timer.phase() == Phase.RUNNING && timer.elapsedMs(11600) == 172, "recover at next full bracket");
        timer.reset();
        timer.onSpeed(11800, 96, 11800);
        require(timer.arm(rolling, 11810), "arm just before a valid crossing");
        timer.onSpeed(12000, 100, 12030);
        require(timer.phase() == Phase.RUNNING && timer.elapsedMs(12000) == 172, "keep a post-arm crossing in a straddling bracket");
        timer.reset();
        require(!timer.canArm(12501) && !timer.arm(rolling, 12501), "expired moving speed cannot arm");
        timer.onSpeed(12600, 100, 12600);
        require(timer.arm(rolling, 12600), "arm above 60");
        timer.onSpeed(12700, 102, 12700);
        timer.tick(13201);
        require(timer.fault() == Fault.SPEED_LOST && timer.completedMs() < 0, "waiting for a crossing still requires live speed");
    }

    private static void standingArmInMotion() {
        for (Target target : Target.values()) {
            if (target.rolling()) continue;
            AccelerationTimer timer = new AccelerationTimer();
            timer.onSpeed(1000, 105, 1000);
            require(timer.arm(target, 1010), "standing target accepts moving arm: " + target);
            for (int n = 1; n <= 26; n++) {
                long at = 1000 + n * 200L;
                timer.onSpeed(at, Math.max(0, 105 - n * 5), at);
                require(timer.phase() == Phase.ARMED && timer.elapsedMs(at) == 0 && timer.distanceMeters() == 0
                        && timer.feet60Ms() == -1 && timer.completedMs() < 0, "no timing or splits until a launch: " + target);
            }
            timer.onSpeed(6400, 4, 6401);
            require(timer.phase() == Phase.RUNNING && timer.elapsedMs(6400) == 100, "fresh stop to movement bracket: " + target);
            timer.reset();
            timer.onSpeed(6500, 3, 6500);
            require(timer.arm(target, 6750), "arming with a valid delayed observation");
            timer.onSpeed(6700, 0, 6770);
            timer.onSpeed(6850, 4, 6850);
            require(timer.phase() == Phase.ARMED && timer.elapsedMs(6850) == 0, "a pre-arm stop cannot qualify a moving arm");
            timer.onSpeed(7050, 0, 7050);
            timer.onSpeed(7250, 4, 7250);
            require(timer.phase() == Phase.RUNNING && timer.elapsedMs(7250) == 100, "arm survives delayed approach readings");
            timer.onSpeed(7450, 0, 7450);
            require(timer.fault() == Fault.STOPPED, "a real launch still aborts on stopping short");
        }
    }

    private static void rollingInterval() {
        AccelerationTimer timer = new AccelerationTimer();
        Target target = rollingTarget();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(target, 1000), "arm 60–130 while stopped");
        // 20 km/h per second. Neither crossing is a sample or a rounded display value.
        for (int i = 1; i <= 53; i++) {
            long at = 1000 + 200L * i;
            timer.onSpeed(at, i * 4, at + (i % 4) * 17);
            if (i == 24) require(timer.phase() == Phase.ARMED && timer.elapsedMs(at) == 0,
                    "96 km/h rounds to 60 mph on screen but is still below the start");
            if (i == 25) require(timer.phase() == Phase.RUNNING && timer.elapsedMs(at) == 172,
                    "clock uses the interpolated 60 mph crossing, not launch or UI delivery");
            if (i == 52) require(timer.phase() == Phase.RUNNING, "208 km/h is below the finish");
        }
        require(timer.phase() == Phase.COMPLETE && timer.completedMs() == 5633 && timer.elapsedMs(20000) == 5633,
                "96.56064 to 209.21472 km/h at 20 km/h/s takes 5632.704 ms");
        require(Math.abs(timer.finishSpeedKmh() - 209.21472) < .00001 && timer.feet60Ms() == -1
                && timer.eighthMs() == -1 && timer.distanceMeters() == 0, "no distance splits on a rolling run");
    }

    private static AccelerationTimer approach() {
        AccelerationTimer timer = new AccelerationTimer();
        timer.onSpeed(1000, 0, 1000);
        require(timer.arm(rollingTarget(), 1000), "arm before the approach");
        for (int i = 1; i <= 12; i++) timer.onSpeed(1000 + 250L * i, 8 * i, 1000 + 250L * i);
        require(timer.phase() == Phase.ARMED, "the approach is not timed");
        return timer;
    }

    private static void rollingGuards() {
        AccelerationTimer gate = new AccelerationTimer();
        gate.onSpeed(1000, 50, 1000);
        require(gate.arm(rollingTarget(), 1000), "an approach can arm on the move");
        gate.reset();
        gate.onSpeed(2000, 0, 2000);
        require(!gate.arm(rollingTarget(), 2501), "stale zero cannot arm a rolling interval");
        gate.onSpeed(3000, 0, 3000);
        require(gate.arm(rollingTarget(), 3100), "fresh stopped reading");
        gate.onSpeed(3050, 2, 3110);
        require(gate.phase() == Phase.ARMED && gate.elapsedMs(3110) == 0,
                "a late approach sample below 60 neither starts nor cancels the rolling timer");

        AccelerationTimer interrupted = approach();
        interrupted.onSpeed(4501, 100, 4501);
        require(interrupted.fault() == Fault.SPEED_LOST, "do not bridge a gap at 60 mph");
        AccelerationTimer spike = approach();
        spike.onSpeed(4125, 210, 4125);
        require(spike.fault() == Fault.SPEED_JUMP, "reject a spike through both thresholds");
        AccelerationTimer exact = approach();
        exact.onSpeed(4250, 96.56064f, 4270);
        exact.onSpeed(4500, 96.56064f, 4510);
        require(exact.phase() == Phase.RUNNING && exact.elapsedMs(4500) == 250, "a plateau at 60 cannot restart the clock");
        exact.onSpeed(4750, 96, 4750);
        require(exact.phase() == Phase.ABORTED && exact.completedMs() < 0, "falling below 60 must end the attempt");
        exact.onSpeed(5000, 104, 5000);
        require(!exact.active(), "a second crossing cannot silently rearm");

        AccelerationTimer stop = new AccelerationTimer();
        stop.onSpeed(1000, 0, 1000);
        require(stop.arm(rollingTarget(), 1000), "arm at rest");
        stop.onSpeed(1200, 0, 1200);
        stop.onSpeed(1400, 8, 1400);
        stop.onSpeed(1600, 0, 1600);
        require(stop.fault() == Fault.STOPPED, "do not leave a stopped approach armed for another departure");
        AccelerationTimer slow = approach();
        slow.onSpeed(4250, 96.56064f, 4250);
        for (long at = 4500; at <= 64250; at += 250) slow.onSpeed(at, 100, at);
        require(slow.phase() == Phase.RUNNING && slow.elapsedMs(64250) == 60000, "timeout excludes the approach");
        slow.onSpeed(64500, 100, 64500);
        require(slow.fault() == Fault.TIME_LIMIT, "limit still applies after the crossing");
        AccelerationTimer lost = approach();
        lost.onSpeed(4250, 100, 4250);
        lost.tick(4751);
        require(lost.fault() == Fault.SPEED_LOST && lost.completedMs() < 0, "mid-interval data loss cancels");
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

    private static void requiresFreshSpeed() {
        AccelerationTimer timer = new AccelerationTimer();
        require(!timer.arm(Target.MPH_60, 1000), "no vehicle speed means no run");
        timer.onSpeed(1000, 7, 1000);
        require(timer.arm(Target.MPH_60, 1000), "arming on the move does not time a rolling 0–60");
        require(timer.elapsedMs(1000) == 0, "no false launch at arm");
        timer.reset();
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

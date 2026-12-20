package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import static one.ndash.PerformanceTelemetry.Metric.*;

/** Per-consent, bounded coverage. Called only under AdvancedLog's lock, with elapsed milliseconds. */
final class CaptureCoverage {
    private static final String SIGNAL = "# signal,name,count,first_ms,last_ms,max_interval_ms,tail_ms,longest_quiet_ms,min,max,changes\n";
    private static final String HEALTH = "# health,elapsed_ms,oil_state,coolant_state,oil_age_ms,coolant_age_ms,basic_age_ms,power_age_ms,thermal_age_ms,gear_age_ms,chassis_age_ms,mode_age_ms\n";
    private static final String PROFILE = "# capability,name,observed\n";
    private static final String CADENCE = "# cadence,source,count,first_ms,last_ms,min_interval_ms,max_interval_ms,tail_ms,longest_quiet_ms,intervals_ge_1s,intervals_ge_10s\n";
    private static final String LENGTHS = "# shape,source,bytes,count\n";
    private final StringBuilder snapshots = new StringBuilder();
    private long lastSnapshot = -1;
    private int snapshotCount, both, onlyOil, onlyCoolant, neither, unknownMode;
    private int movingZero, movingKnown, movingMissing, repeated, noBasic, positivePark, noPark;
    private int shortGear, longGear, otherGear;
    private TemperatureSamples thermal = TemperatureSamples.EMPTY;

    private static class Timing {
        int count, second, ten;
        long first = -1, last = -1, longest = -1, shortest = Long.MAX_VALUE;
        void observe(long t) {
            if (last >= 0) {
                long dt = t - last;
                shortest = Math.min(shortest, dt);
                longest = Math.max(longest, dt);
                if (dt >= 1000) second++;
                if (dt >= 10000) ten++;
            } else first = t;
            last = t;
            count++;
        }
        void timing(StringBuilder out, long end, boolean source) {
            out.append(',').append(count);
            number(out,first);
            number(out,last);
            if (source) number(out,count > 1 ? shortest : -1);
            number(out,longest);
            number(out, last < 0 ? -1 : end - last);
            number(out, last < 0 ? end : Math.max(first, Math.max(longest, end - last)));
        }
    }

    private static final class Channel extends Timing {
        float low, high, previous;
        int changes;
        boolean add(long t, float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return false;
            if (count == 0) low = high = value;
            else {
                if (previous != value) changes++;
                low = Math.min(low,value);
                high = Math.max(high,value);
            }
            previous = value;
            observe(t);
            return true;
        }
        String observation() {
            if (count == 0) return "missing";
            if (count == 1) return "single";
            return changes > 0 ? "varying" : "constant";
        }
    }

    private static void number(StringBuilder out, long value) {
        out.append(',');
        if (value >= 0) out.append(value);
    }
    private final Channel speed = new Channel(), pedal = new Channel(), brake = new Channel(), steer = new Channel(),
            battery = new Channel(), selector = new Channel(), park = new Channel(), rpm = new Channel(),
            boost = new Channel(), oil = new Channel(), coolant = new Channel(), longitudinal = new Channel(), lateral = new Channel();
    private final Channel[] signals = {speed,pedal,brake,steer,battery,selector,park,rpm,boost,oil,coolant,longitudinal,lateral};
    private static final String[] NAMES = {"speed_kmh","pedal_raw","brake_raw","steering_deg","charge_pct","selector_raw",
            "park_raw","rpm","boost_est_psi","oil_c","coolant_c","g_long","g_lat"};
    private final Timing basic = new Timing(), power = new Timing(), temp = new Timing(), gear = new Timing(),
            chassis = new Timing(), mode = new Timing(), polls = new Timing();
    private final Timing[] sources = {basic,power,temp,gear,chassis,mode,polls};
    private static final String[] SOURCES = {"sampled_hscan","power","thermal","gear","chassis","mode_event","logger_poll"};
    // No bytes are retained. Lengths beyond 64 share one overflow bucket; -1 = not supplied.
    private final int[][] shapes = new int[4][67];
    private void shape(int source, int length) { shapes[source][length < 0 ? 0 : length > 64 ? 66 : length + 1]++; }

    void power(long t, Frame frame, int bytes) {
        power.observe(t); shape(0,bytes);
        rpm.add(t,frame.get(RPM)); boost.add(t,frame.get(BOOST));
    }
    void temperatures(long t, Frame frame, int bytes) {
        temp.observe(t); shape(1,bytes);
        thermal = thermal.accept(frame,t);
        boolean a = oil.add(t,frame.get(OIL_TEMP)), b = coolant.add(t,frame.get(COOLANT_TEMP));
        if (a && b) both++;
        else if (a) onlyOil++;
        else if (b) onlyCoolant++;
        else neither++;
    }
    void gear(long t, int bytes) {
        gear.observe(t); shape(2,bytes);
        if (bytes == 19) shortGear++;
        else if (bytes == 41) longGear++;
        else otherGear++;
    }
    void chassis(long t, Frame frame, int bytes) {
        chassis.observe(t); shape(3,bytes);
        longitudinal.add(t,frame.get(G_LONGITUDINAL)); lateral.add(t,frame.get(G_LATERAL));
    }
    void mode(long t, boolean known) {
        mode.observe(t);
        if (!known) unknownMode++;
    }
    void resetListener() { thermal = TemperatureSamples.EMPTY; }

    private static final String GETTER = "# getter,name,status,count\n";
    private static final String[] GETTERS = {"selector", "park", "charge"};
    private final int[][] getterCounts = new int[GETTERS.length][FactoryGetter.Status.values().length];
    private void count(int index, FactoryGetter.Status status) {
        if (status != null) getterCounts[index][status.ordinal()]++;
    }
    void poll(long t, long at, Frame frame, float range, float p, FactoryGetter.Status selectorStatus,
              FactoryGetter.Status parkStatus, FactoryGetter.Status chargeStatus) {
        polls.observe(t);
        if (at < 0) noBasic++;
        else if (at <= basic.last) repeated++;
        else {
            basic.observe(at);
            count(0,selectorStatus);
            count(1,parkStatus);
            count(2,chargeStatus);
            float v = frame.get(SPEED);
            if (PerformanceTelemetry.isSpeedSample(v)) {
                speed.add(at,v);
                if (v > 0) {
                    if (range == 0) movingZero++;
                    else if (Float.isNaN(range)) movingMissing++;
                    else movingKnown++;
                }
            }
            selector.add(at,range);
            if (p == 1) positivePark++;
            else if (p == 0) noPark++;
            park.add(at,p);
            battery.add(at,frame.get(BATTERY_CHARGE)); steer.add(at,frame.get(STEERING_ANGLE));
            pedal.add(at,frame.get(PEDAL_INPUT)); brake.add(at,frame.get(BRAKE_INPUT));
        }
        if (lastSnapshot >= 0 && t - lastSnapshot < 1000) return;
        // A callback may have overtaken the poll stamp before it acquired the log lock.
        // Keep this poll's counts, but wait for a coherent tick before consuming the snapshot.
        for (Timing source : sources) if (source.last > t) return;
        lastSnapshot = t;
        snapshotCount++;
        snapshots.append("health,").append(t).append(',').append(thermal.oil.state(t)).append(',').append(thermal.coolant.state(t));
        age(t,thermal.oil.seenAt); age(t,thermal.coolant.seenAt);
        for (int i = 0; i < sources.length - 1; i++) age(t,sources[i].last);
        snapshots.append('\n');
    }
    private void age(long t, long at) { number(snapshots,at < 0 ? -1 : t - at); }

    String counts() {
        return "thermal_both=" + both + "\nthermal_oil_only=" + onlyOil + "\nthermal_coolant_only=" + onlyCoolant
                + "\nthermal_neither=" + neither + "\noil_valid=" + oil.count + "\ncoolant_valid=" + coolant.count
                + "\ngear_19=" + shortGear + "\ngear_41=" + longGear + "\ngear_other=" + otherGear
                + "\nmode_unknown=" + unknownMode + "\nmoving_selector_zero=" + movingZero
                + "\nmoving_selector_nonzero=" + movingKnown + "\nmoving_selector_missing=" + movingMissing
                + "\npark_asserted=" + positivePark + "\npark_not_asserted=" + noPark
                + "\nhscan_unique=" + basic.count + "\nhscan_repeat_or_older=" + repeated + "\nhscan_not_fresh=" + noBasic
                + "\nhealth_rows=" + snapshotCount + "\nsignal_rows=" + signals.length + "\ncadence_rows=" + sources.length + "\n";
    }
    static boolean present(String s) {
        return s.contains("\n" + SIGNAL) && s.contains("\n" + HEALTH) && s.contains("\n" + PROFILE)
                && s.contains("\n" + CADENCE) && s.contains("\n" + LENGTHS) && s.contains("\n" + GETTER);
    }
    String summary() {
        StringBuilder received=new StringBuilder(), missing=new StringBuilder();
        for (int i=0; i<signals.length; i++) {
            StringBuilder target=signals[i].count==0 ? missing : received;
            if (target.length()>0) target.append(',');
            target.append(NAMES[i]);
        }
        return "observed_channels=" + received + "\nno_samples=" + missing + "\n";
    }
    void appendTo(StringBuilder out, long end) {
        out.append("# Capture only: fresh distinct sampled HSCAN timestamps; other feeds by accepted callback. Not sensor rates.\n")
           .append("# Longest quiet includes start/end. Event silence is not a fault. Missing/constant does not imply unsupported.\n")
           .append("# Health uses only in-capture receipts. Thermal states use dashboard timing, not 500 ms poll freshness.\n")
           .append("# Shape counts only; unknown = no length supplied. Mode is event-driven. No range inferred from zero.\n")
           .append(PROFILE);
        for (int i=0; i<signals.length; i++) {
            String observed = signals[i].observation();
            if (signals[i].count == 0 && ((i == 7 || i == 8) && power.count > 0
                    || (i == 9 || i == 10) && temp.count > 0 || i >= 11 && chassis.count > 0)) observed = "received_no_valid_value";
            out.append("capability,").append(NAMES[i]).append(',').append(observed).append('\n');
        }
        out.append(SIGNAL);
        for (int i=0; i<signals.length; i++) {
            Channel c = signals[i];
            out.append("signal,").append(NAMES[i]);
            c.timing(out,end,false);
            if (c.count > 0) out.append(',').append(c.low).append(',').append(c.high).append(',').append(c.changes);
            else out.append(",,,");
            out.append('\n');
        }
        out.append(CADENCE);
        for (int i=0; i<sources.length; i++) {
            Timing c = sources[i];
            out.append("cadence,").append(SOURCES[i]);
            c.timing(out,end,true);
            out.append(',').append(c.second).append(',').append(c.ten).append('\n');
        }
        out.append(LENGTHS);
        for (int i=0; i<shapes.length; i++) for (int j=0; j<shapes[i].length; j++) {
            if (shapes[i][j] != 0) out.append("shape,").append(SOURCES[i+1]).append(',')
                    .append(j == 0 ? "unknown" : j == 66 ? "65+" : Integer.toString(j-1)).append(',').append(shapes[i][j]).append('\n');
        }
        out.append(GETTER);
        for (int i=0; i<GETTERS.length; i++) for (FactoryGetter.Status status : FactoryGetter.Status.values()) {
            int n = getterCounts[i][status.ordinal()];
            if (n > 0) out.append("getter,").append(GETTERS[i]).append(',').append(status.name()).append(',').append(n).append('\n');
        }
        out.append(HEALTH).append(snapshots);
    }
}

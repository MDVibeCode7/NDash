// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Diagnostic counts only. Called under the opt-in AdvancedLog lock, after its time/order gates. */
final class VolunteerHealth {
    private int otherPower, invalidRpm, unavailable, rejected, zero, positive;
    private long lastBoost = -1, maxBoostInterval = -1;

    void power(long at, Frame frame, byte[] packet) {
        if (packet == null || packet.length != 8) { otherPower++; return; }
        if (Float.isNaN(frame.get(Metric.RPM))) { invalidRpm++; return; }
        float boost = frame.get(Metric.BOOST);
        if (Float.isNaN(boost)) {
            if (PerformanceTelemetry.pressureCode(packet) == 0xfff) unavailable++;
            else rejected++;
            return;
        }
        if (boost == 0) zero++;
        else positive++;
        if (lastBoost >= 0) maxBoostInterval = Math.max(maxBoostInterval, at - lastBoost);
        lastBoost = at;
    }

    // A transient comparison buffer only. Never retain the caller's packet or export byte values.
    private final byte[] previous = new byte[41];
    private boolean comparable;
    private int otherGear, pairs, changed;
    private long lastGear = -1, maxGearInterval = -1;
    static final int TRACE_LIMIT = 128;
    private final StringBuilder changes = new StringBuilder();

    // Return the already-computed difference mask, or -1 when there is no adjacent pair.
    long gear(long elapsed, byte[] packet) {
        if (packet == null || packet.length != previous.length) {
            otherGear++;
            comparable = false;
            return -1;
        }
        if (lastGear >= 0) maxGearInterval = Math.max(maxGearInterval, elapsed - lastGear);
        lastGear = elapsed;
        long mask = -1;
        if (comparable) {
            pairs++;
            mask = 0;
            for (int i = 0; i < previous.length; i++) {
                if (packet[i] != previous[i]) mask |= 1L << i;
            }
            if (mask != 0 && ++changed <= TRACE_LIMIT) {
                if (changes.length() > 0) changes.append(';');
                changes.append(elapsed).append(':').append(Long.toHexString(mask));
            }
        }
        System.arraycopy(packet, 0, previous, 0, previous.length);
        comparable = true;
        return mask;
    }

    void clearComparison() {
        java.util.Arrays.fill(previous, (byte) 0);
        comparable = false;
    }

    private static String observed(long n) { return n < 0 ? "" : Long.toString(n); }

    // Count nonblank cells in the sampled poll table, not unique receipts or sensor rates.
    private int pedalRows, brakeRows, steeringRows, chargeRows, parkRows, boostRows;
    private int oilRows, coolantRows, longitudinalRows, lateralRows;

    private static boolean present(float v) { return !Float.isNaN(v) && !Float.isInfinite(v); }

    void hscanRow(Frame f, float park) {
        if (present(f.get(Metric.PEDAL_INPUT))) pedalRows++;
        if (present(f.get(Metric.BRAKE_INPUT))) brakeRows++;
        if (present(f.get(Metric.STEERING_ANGLE))) steeringRows++;
        if (present(f.get(Metric.BATTERY_CHARGE))) chargeRows++;
        if (present(park)) parkRows++;
    }

    void powerRow(Frame f) { if (present(f.get(Metric.BOOST))) boostRows++; }

    void thermalRow(Frame f) {
        if (present(f.get(Metric.OIL_TEMP))) oilRows++;
        if (present(f.get(Metric.COOLANT_TEMP))) coolantRows++;
    }

    void chassisRow(Frame f) {
        if (present(f.get(Metric.G_LONGITUDINAL))) longitudinalRows++;
        if (present(f.get(Metric.G_LATERAL))) lateralRows++;
    }

    String counts() {
        return "compatibility_stats=1\npower_shape_other=" + otherPower + "\npower_invalid_rpm=" + invalidRpm
                + "\nboost_unavailable_code=" + unavailable + "\nboost_rejected_range=" + rejected
                + "\nboost_zero=" + zero + "\nboost_positive=" + positive
                + "\nboost_max_interval_ms=" + observed(maxBoostInterval)
                + "\ngear_shape_other=" + otherGear + "\ngear41_pairs=" + pairs
                + "\ngear41_changes=" + (pairs == 0 ? "" : Integer.toString(changed))
                + "\ngear41_max_interval_ms=" + observed(maxGearInterval)
                + "\ngear41_change_trace=" + changes
                + "\ngear41_trace_omitted=" + Math.max(0, changed - TRACE_LIMIT) + "\n"
                + "pedal_rows=" + pedalRows + "\nbrake_rows=" + brakeRows + "\nsteering_rows=" + steeringRows
                + "\ncharge_rows=" + chargeRows + "\npark_flag_rows=" + parkRows + "\nboost_rows=" + boostRows
                + "\noil_rows=" + oilRows + "\ncoolant_rows=" + coolantRows
                + "\ng_long_rows=" + longitudinalRows + "\ng_lat_rows=" + lateralRows + "\n"
                + "# gear41_change_trace: elapsed_ms:hex mask, bit i = position i changed, not a gear or value.\n";
    }
}

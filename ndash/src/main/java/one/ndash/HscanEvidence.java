// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.FactoryGetter.Status;
import one.ndash.PerformanceTelemetry.Frame;
import static one.ndash.PerformanceTelemetry.Metric.*;

/** All distinct, timely factory rounds delivered in this capture, not an additional poller. */
final class HscanEvidence {
    static final String HEADER = "# hscan_read,channel,valid,invalid,denied,not_exposed,no_service,unsupported,no_value,failed,skipped,not_seen,min,max,changes\n";
    private static final Status[] ISSUES = {Status.DENIED,Status.NOT_EXPOSED,Status.NO_SERVICE,Status.UNSUPPORTED_TYPE,
            Status.NO_VALUE,Status.FAILED,Status.SKIPPED,Status.NOT_SEEN};
    private static final class Field {
        final String name;
        final int[] counts=new int[Status.values().length];
        int valid, invalid, changes;
        float low, high, previous;
        long firstAt, lastAt;
        Field(String name) { this.name=name; }
        void add(long at, Status status, float value) {
            if (status!=Status.VALUE) { counts[(status==null ? Status.NOT_SEEN : status).ordinal()]++; return; }
            if (Float.isNaN(value) || Float.isInfinite(value)) { invalid++; return; }
            if (valid++==0) { firstAt=at; low=high=value; }
            else {
                if (previous!=value) changes++;
                low=Math.min(low,value); high=Math.max(high,value);
            }
            previous=value;
            lastAt=at;
        }
        void appendTo(StringBuilder out) {
            out.append("hscan_read,").append(name).append(',').append(valid).append(',').append(invalid);
            for (Status code : ISSUES) out.append(',').append(counts[code.ordinal()]);
            if (valid==0) out.append(",,,");
            else out.append(',').append(low).append(',').append(high).append(',').append(changes);
            out.append('\n');
        }
    }
    private static final String[] CHANNELS = {"speed_kmh", "pedal", "brake", "steering_deg", "selector_range", "factory_park", "charge"};
    private final Field[] fields = new Field[CHANNELS.length];
    HscanEvidence() {
        for (int i=0; i<fields.length; i++) fields[i]=new Field(CHANNELS[i]);
    }
    static int channels() { return CHANNELS.length; }

    static String channel(int index) { return CHANNELS[index]; }
    void appendActivity(StringBuilder out, long start, long end) {
        for (Field field : fields) {
            out.append(SignalActivity.row("hscan",field.name,rounds,field.valid,field.changes,
                    field.firstAt-start,field.lastAt-start,end));
        }
    }

    static boolean validRow(String row, int index, int rounds) {
        if (index >= CHANNELS.length) return false;
        String[] data = row.split(",",-1);
        if (data.length!=15 || !data[1].equals(CHANNELS[index])) return false;
        int total=0;
        try {
            for (int i=2; i<12; i++) {
                if (!data[i].matches("[0-9]{1,6}")) return false;
                total+=Integer.parseInt(data[i]);
            }
            if (total!=rounds) return false;
            int valid=Integer.parseInt(data[2]);
            if (valid==0) return data[12].isEmpty() && data[13].isEmpty() && data[14].isEmpty();
            float min=Float.parseFloat(data[12]), max=Float.parseFloat(data[13]);
            int changes=Integer.parseInt(data[14]);
            return min<=max && !Float.isInfinite(min) && !Float.isInfinite(max) && changes>=0 && changes<valid;
        } catch (NumberFormatException invalid) { return false; }
    }
    private long first=-1, last=-1, maxGap, maxAge, totalAge;
    private int rounds, expired, chargeZero, chargeOutOfRange;

    void add(long now, long at, Frame frame, Status accel, Status braking, Status angle, Status range,
             Status parkStatus, float parkRaw, Status battery, float batteryRaw, int ageLimit) {
        if (at<=last || at>now) return;
        if (now-at>=ageLimit) { expired++; return; }
        if (last>=0) maxGap=Math.max(maxGap,at-last);
        if (first < 0) first = at;
        totalAge += now - at;
        last=at; maxAge=Math.max(maxAge,now-at); rounds++;
        float kmh=frame.get(SPEED);
        fields[0].add(at,Status.VALUE,PerformanceTelemetry.isSpeedSample(kmh) ? kmh : Float.NaN);
        fields[1].add(at,accel,frame.get(PEDAL_INPUT));
        fields[2].add(at,braking,frame.get(BRAKE_INPUT));
        fields[3].add(at,angle,frame.get(STEERING_ANGLE));
        // Zero on the display comes from independent Park, not a valid selector range.
        float selected=frame.get(GEAR_SELECTOR);
        fields[4].add(at,range,selected>0 && selected<=3 ? selected : Float.NaN);
        fields[5].add(at,parkStatus,parkRaw==0 || parkRaw==1 ? parkRaw : Float.NaN);
        fields[6].add(at,battery,frame.get(BATTERY_CHARGE));
        // Report categories only. Never promote a sentinel to a gauge or a voltage.
        if (battery == Status.VALUE && Float.isNaN(frame.get(BATTERY_CHARGE))) {
            if (batteryRaw == 0) chargeZero++;
            else if (batteryRaw < 0 || batteryRaw > 100) chargeOutOfRange++;
        }
    }
    private static String mean(long sum, int count) {
        return count <= 0 ? "" : Long.toString((sum + count / 2) / count);
    }
    String summary() {
        return "hscan_read_rows=" + fields.length + "\nhscan_rounds=" + rounds + "\nhscan_expired=" + expired
                + "\nhscan_charge_zero=" + chargeZero + "\nhscan_charge_out_of_range=" + chargeOutOfRange
                + "\nhscan_mean_round_gap_ms=" + mean(last-first, rounds-1)
                + "\nhscan_mean_delivery_age_ms=" + mean(totalAge, rounds)
                + "\nhscan_max_delivery_age_ms=" + (rounds==0 ? "" : Long.toString(maxAge))
                + "\nhscan_max_round_gap_ms=" + (rounds<2 ? "" : Long.toString(maxGap)) + "\n";
    }
    void appendTo(StringBuilder out) {
        out.append("# Delivered factory rounds, not sensor updates. Selector range excludes the separate Park flag.\n")
                .append("# Pedal/brake raw; charge percent, not volts. Getter outcomes include cached errors and skipped reads.\n")
                .append(HEADER);
        for (Field field : fields) field.appendTo(out);
    }
}

package one.ndash;

import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.current;
import static one.ndash.RecoveryTest.*;
import one.ndash.ConfirmedDctSelector.Receipt;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Mixed-speed-poll and RPM receipt order on the actual receiver and estimator. */
final class ManualGearEstimateOrderTest {
    private static final String EMPTY = PerformanceTelemetry.UNAVAILABLE;
    private static long base;

    private static void fresh() {
        begin();
        feed.setManualGearEnabled(true);
        base = ms;
    }
    private static void clock(long elapsed) {
        require(base + elapsed >= ms, "replay clock must be monotonic");
        ms = base + elapsed;
    }
    private static void rpm(long elapsed, int engineRpm) {
        clock(elapsed);
        int word = engineRpm * 4;
        current.onPowerTorqueTurboBoostReceived(new byte[]{0,(byte)(word >>> 8),(byte)word,0,0,0,0,0});
    }
    private static void speed(long observed, long delivered, float kmh, float rawRange) {
        clock(delivered);
        float ordinary = FactoryChannel.SELECTOR.displayValue(rawRange);
        Frame frame = Frame.fromValues(new Metric[]{Metric.SPEED,Metric.GEAR_SELECTOR}, new float[]{kmh,ordinary});
        reports.factoryObservation.begin(base + observed, frame);
        feed.manualGearPoll(ms,base + observed,kmh,rawRange,Float.NaN);
        feed.updateDctPreview(ms,-1,ordinary);
    }
    private static void pair(long elapsed, int kmh) {
        rpm(elapsed,65 * kmh);
        speed(elapsed,elapsed,kmh,Float.NaN);
    }
    private static void secondGear() {
        for (int i = 0; i < 4; i++) pair(20 + i * 240,28 + i);
        require("2?".equals(feed.manualGear(ms)),"clean stock second-gear control");
    }
    private static void selector(long elapsed, int range, int target, boolean confirmed) {
        clock(elapsed);
        byte[] packet = new byte[41];
        packet[19] = (byte)range;
        packet[13] = packet[14] = (byte)target;
        packet[38] = 8;
        packet[39] = (byte)(confirmed ? 1 : 0);
        current.onNAddInfoReceived(packet);
    }
    private static void dctWithoutDrive() {
        fresh();
        for (int i = 0; i < 4; i++) {
            selector(10 + i * 240,12,3,false);
            pair(20 + i * 240,28 + i);
        }
        require("2?".equals(feed.manualGear(ms)),"41 bytes without existing DCT confirmation must not suppress estimate");
        fresh();
        feed.setManualGearEnabled(false);
        selector(10,12,3,true);
        feed.setManualGearEnabled(true);
        for (int i = 0; i < 4; i++) pair(20 + i * 240,28 + i);
        Receipt noOwner = new Receipt();
        require(feed.displaySelector(ms,Float.NaN,false,noOwner) == Readout.UNAVAILABLE
                && feed.dctPreview(ms,Float.NaN,noOwner) == Sample.OFF && !feed.automaticDetected(),
                "withhold DCT display and automatic-action evidence without prior D");
        require(feed.manualGear(ms) == null,"confirmed DCT paddle receipt must veto estimate, even before opt-in and without Drive");
        selector(750,5,0,true); selector(760,12,3,true);
        require(feed.dctPreview(ms,Float.NaN,noOwner) == Sample.D3 && feed.manualGear(ms) == null,
                "ordinary DCT qualification remains intact");
    }
    private static void rangeFence() {
        fresh(); secondGear();
        rpm(750,2080);
        speed(760,760,32,7);
        require(EMPTY.equals(feed.manualGear(ms)),"Reverse clears before redraw");
        speed(875,875,32,Float.NaN); // Has only RPM from before Reverse was delivered.
        pair(1100,33); pair(1325,34); pair(1550,35);
        require(EMPTY.equals(feed.manualGear(ms)),"cached pre-veto RPM must not count with three post-veto receipts");
        pair(1775,36);
        require("2?".equals(feed.manualGear(ms)),"four new agreeing pairs restore estimate");
    }
    private static void contradictLatestSpeed() {
        fresh(); secondGear();
        speed(868,871,31.2f,Float.NaN);
        require("2?".equals(feed.manualGear(ms)),"new compatible speed may reuse RPM without counting as a pair");
        rpm(891,3600); // 23 ms from the last speed, 151 ms from the last accepted pair.
        require(EMPTY.equals(feed.manualGear(ms)),"new contradictory RPM must use the most recent delivered speed");
        rpm(963,2080); speed(996,999,32,Float.NaN);
        require(EMPTY.equals(feed.manualGear(ms)),"returning RPM cannot hide the between-poll contradiction");
    }
    private static void asyncControl() {
        fresh();
        for (int i = 0; i < 8; i++) {
            int kmh = 36 + i, at = 20 + 128 * i;
            rpm(at,65 * kmh);
            speed(at + 19,at + 41,kmh,Float.NaN);
            speed(at + 83,at + 91,kmh,Float.NaN);
            require((i < 6 ? EMPTY : "2?").equals(feed.manualGear(ms)),"span and distinct pairs with asynchronous inputs: " + i);
        }
        long lastRpm = base + 20 + 7 * 128;
        require("2?".equals(feed.manualGear(lastRpm + 499)) && EMPTY.equals(feed.manualGear(lastRpm + 500)),
                "duplicate RPM cannot renew original paired deadline");
    }
    public static void main(String[] args) {
        android.os.Build.PRODUCT = "synthetic-unlisted";
        android.os.Build.VERSION.INCREMENTAL = "synthetic-unlisted";
        try {
            if (args.length == 0 || "async".equals(args[0])) asyncControl();
            if (args.length == 0 || "dct".equals(args[0])) dctWithoutDrive();
            if (args.length == 0 || "range".equals(args[0])) rangeFence();
            if (args.length == 0 || "rpm".equals(args[0])) contradictLatestSpeed();
        } finally {
            feed.setManualGearEnabled(false); feed.stop(); android.os.Handler.drain();
        }
        System.out.println("PASS: 6MT asynchronous estimate, independent DCT veto, range fence, and between-poll contradiction");
    }
}

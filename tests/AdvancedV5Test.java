package one.ndash;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import one.ndash.FactoryGetter.Status;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

public final class AdvancedV5Test {
    private static final String PRODUCT = "wp_daudioplus_cn7npe_ca", BUILD = "eng.vmadmin.20260507.105519";
    private static final Frame EMPTY = PerformanceTelemetry.vehicleUnavailable();
    private static final Frame MOVING = Frame.fromValues(new Metric[]{Metric.SPEED}, new float[]{45});
    private static final Frame RPM = Frame.fromValues(new Metric[]{Metric.RPM}, new float[]{1350});

    private static void has(String report, String line) {
        require(report.contains("\n" + line + "\n"), "expected report line: " + line);
    }
    private static String[] row(String text, String table, String first) {
        String prefix = table + "," + first + ",";
        for (String line : text.split("\n")) if (line.startsWith(prefix)) return line.split(",", -1);
        throw new AssertionError("missing " + prefix);
    }
    private static void selector(String text, int at, String reason, String label) {
        String[] row = row(text, "selector_check", String.valueOf(at));
        require(row.length == 13 && row[11].equals(reason) && row[12].equals(label), Arrays.toString(row));
    }
    private static byte[] gear(int selector, int target, int alternate, int type, int confirmation) {
        byte[] result = new byte[41];
        result[19] = (byte) selector; result[14] = (byte) target; result[13] = (byte) alternate;
        result[38] = (byte) type; result[39] = (byte) confirmation;
        return result;
    }
    private static void poll(AdvancedLog log, long at) {
        log.poll(at, MOVING, at - 1, 3, Float.NaN);
    }
    private static void verifySelector() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
        a.poll(10, EMPTY, -1, Float.NaN, Float.NaN, null, null, null, "NO_SERVICE");
        a.gear(200, gear(5, 4, 4, 8, 1));
        a.gear(250, gear(12, 3, 3, 8, 1)); poll(a, 260);
        a.gear(500, gear(12, 2, 3, 8, 1)); poll(a, 510);
        a.gear(750, gear(12, 2, 2, 8, 1)); poll(a, 760);
        a.gear(1000, gear(12, 9, 9, 8, 1)); poll(a, 1010);
        a.gear(1250, gear(12, 2, 2, 8, 0)); poll(a, 1260);
        a.gear(1500, gear(12, 1, 1, 8, 1)); poll(a, 1510);
        a.gear(1750, gear(8, 1, 1, 8, 1)); poll(a, 1760);
        a.gear(2000, gear(5, 1, 1, 8, 1)); poll(a, 2010);
        a.gear(2261, gear(12, 1, 1, 8, 1)); poll(a, 2260); // callback wins lock before poll
        a.poll(2510, EMPTY, 2509, 0, 1); // contradictory independent Park
        poll(a, 2761); // exact cutoff is stale
        a.gear(3000, new byte[19]); poll(a, 3011);
        a.gear(3250, gear(234, 1, 1, 8, 1)); poll(a, 3261);
        a.listener(3400, "MANUAL", false);
        a.gear(3390, gear(5, 1, 1, 8, 1)); // late, pre-reconnect callback cannot recreate context
        a.gear(3450, gear(12, 1, 1, 8, 1)); poll(a, 3511);
        a.gear(3690, gear(5, 1, 1, 8, 1)); a.gear(3720, gear(12, 1, 1, 8, 1));
        Frame reverse = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{1});
        a.poll(3761, reverse, 3760, 1, Float.NaN);
        feedback.stop(4000, GearFeedback.End.USER);
        String s = feedback.text();
        require(s.startsWith("NDash Advanced Log v9\n"), "V8 retains V5 evidence");
        require(AdvancedLog.complete(s) && !AdvancedLog.complete(s.replace("# selector_check,", "# lost,")), "V5 requires selector diagnostics");
        require(!AdvancedLog.complete(s.replace("# end advanced v9", "# end advanced v4")), "mixed footer");
        has(s, "paddle_candidate_rows=2");
        selector(s, 10, "NO_RECEIPT", "");
        require(row(s,"selector_check","10")[2].equals("NO_SERVICE"), "reason source unavailable is retained");
        selector(s, 260, "PADDLE_CANDIDATE", "D3"); selector(s, 510, "TARGET_CONFLICT", "");
        selector(s, 760, "PADDLE_CANDIDATE", "D2"); selector(s, 1010, "TARGET_OUT_OF_RANGE", "");
        selector(s, 1260, "GEAR_TYPE_UNCONFIRMED", ""); selector(s, 1510, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(s, 1760, "M_TARGET", ""); selector(s, 2010, "RANGE_CODE", "");
        selector(s, 2260, "FUTURE_RECEIPT", ""); selector(s, 2510, "PARK_CONFLICT", "");
        selector(s, 2761, "STALE_RECEIPT", ""); selector(s, 3011, "UNSUPPORTED_SHAPE", "");
        selector(s, 3261, "UNKNOWN_CODE", ""); selector(s, 3511, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(s, 3761, "RANGE_CONFLICT", "");
        require(row(s,"selector_check","260")[10].isEmpty(), "candidate must never be passed off as a displayed label");
        feedback.discard();
        AdvancedLog foreign = AdvancedLogTest.start(feedback, "another_firmware", 0);
        foreign.gear(100, gear(5, 4, 4, 8, 1)); foreign.gear(150, gear(12, 3, 3, 8, 1)); poll(foreign, 200);
        feedback.stop(300, GearFeedback.End.USER);
        selector(feedback.text(), 200, "UNVALIDATED_LAYOUT", "");
        String[] check = row(feedback.text(), "selector_check", "200");
        for (int i=5; i<=9; i++) require(check[i].isEmpty(), "unsupported firmware may not leak fields");
    }
    private static void thermal(AdvancedLog a, long time, int oil, int coolant) {
        a.temperature(time, PerformanceTelemetry.nModeTemperatures(new byte[]{(byte) oil,(byte) coolant}));
    }
    private static void verifyConflictingRangeRetiresDriveContext() {
        for (int range = 0; range <= 2; range++) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
            a.gear(100, gear(5, 4, 4, 8, 1)); a.gear(200, gear(12, 3, 3, 8, 1));
            Frame contrary = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{range});
            float park = range == 0 ? 1 : Float.NaN;
            a.poll(250, contrary, 249, range, park);
            a.gear(650, gear(12, 3, 3, 8, 1));
            a.poll(750, contrary, 249, range, park); // contradiction is now stale, but it invalidated the earlier D
            a.gear(800, gear(5, 3, 3, 8, 1)); a.gear(950, gear(12, 2, 2, 8, 1)); poll(a, 1000);
            feedback.stop(1200, GearFeedback.End.USER);
            selector(feedback.text(), 250, range == 0 ? "PARK_CONFLICT" : "RANGE_CONFLICT", "");
            selector(feedback.text(), 750, "PADDLE_CONTEXT_UNCONFIRMED", "");
            selector(feedback.text(), 1000, "PADDLE_CANDIDATE", "D2");
        }
    }
    private static void round(AdvancedLog log, long now, long at, float speed, float range, Status selector,
                              Status park, float parkRaw) {
        Frame frame = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{speed, range});
        log.factoryRound(now, at, frame, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN,
                selector, park, parkRaw, Status.NOT_SEEN, Float.NaN);
    }

    private static void verifyRoundGuards() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
        byte[] drive = gear(5, 1, 1, 8, 1), paddle = gear(12, 3, 3, 8, 1);
        a.gear(600, drive); a.gear(650, paddle);
        round(a, 700, 200, 0, 1, Status.VALUE, Status.SKIPPED, Float.NaN); // expired at delivery
        round(a, 700, 701, 0, 2, Status.VALUE, Status.SKIPPED, Float.NaN); // future
        round(a, 700, 680, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN);
        round(a, 701, 679, 0, 1, Status.VALUE, Status.SKIPPED, Float.NaN); // older than latest round
        round(a, 702, 702, 0, 2, Status.DENIED, Status.SKIPPED, Float.NaN);
        round(a, 703, 703, 0, 0, Status.VALUE, Status.SKIPPED, 1);
        round(a, 704, 704, 0, 0, Status.VALUE, Status.VALUE, 0);
        round(a, 705, 705, Float.NaN, 0, Status.VALUE, Status.VALUE, 1);
        round(a, 706, 706, 0.6f, 0, Status.VALUE, Status.VALUE, 1);
        round(a, 707, 707, 0, Float.NaN, Status.NO_VALUE, Status.VALUE, 1);
        a.listener(750, "TEMP_GAP", true);
        a.gear(1149, paddle); poll(a, 1150); // 499 ms since last good packet
        round(a, 1200, 1200, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN);
        a.listener(1250, "TEMP_GAP", true);
        a.gear(1649, paddle); poll(a, 1650); // Matching HSCAN D cannot move the 500 ms deadline.
        a.gear(1700, drive); a.gear(1750, paddle);
        round(a, 1800, 1740, 0.5f, 0, Status.NO_VALUE, Status.VALUE, 1); // Park delivered after D3
        a.gear(1799, drive); // A late pre-conflict Drive cannot restore context.
        a.gear(1850, paddle); poll(a, 1900);
        a.gear(2000, drive); a.gear(2050, paddle);
        round(a, 2100, 2090, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN);
        round(a, 2100, 2090, 0, 2, Status.VALUE, Status.SKIPPED, Float.NaN); // Tied observation, later delivery
        poll(a, 2150);
        feedback.stop(2200, GearFeedback.End.USER);
        String report = feedback.text();
        selector(report, 1150, "PADDLE_CANDIDATE", "D3");
        selector(report, 1650, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(report, 1900, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(report, 2150, "PADDLE_CONTEXT_UNCONFIRMED", "");
        has(report, "hscan_expired=1"); has(report, "selector_check_rows=4");
    }

    private static void verifyOpposedDrive() {
        for (int range = 0; range <= 2; range++) for (boolean renew : new boolean[]{false, true}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            Status park = range == 0 ? Status.VALUE : Status.SKIPPED;
            float rawPark = range == 0 ? 1 : Float.NaN;
            Frame contrary = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, range});
            round(log, 100, 100, 0, range, Status.VALUE, park, rawPark);
            log.gear(110, gear(5, 3, 3, 8, 1)); log.gear(120, gear(12, 4, 4, 8, 1));
            log.poll(150, contrary, 100, range, rawPark);
            if (renew) log.listener(200, "TEMP_GAP", true);
            round(log, 250, 250, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN);
            if (renew) log.gear(260, gear(12, 2, 2, 8, 1));
            Frame drive = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, 3});
            log.poll(400, drive, 250, 3, Float.NaN);
            log.gear(410, gear(5, 1, 1, 8, 1)); log.gear(410, gear(12, 1, 1, 8, 1));
            log.poll(650, drive, 250, 3, Float.NaN);
            feedback.stop(660, GearFeedback.End.USER);
            String report = feedback.text();
            selector(report, 150, range == 0 ? "PARK_CONFLICT" : "RANGE_CONFLICT", "");
            selector(report, 400, "PADDLE_CONTEXT_UNCONFIRMED", "");
            selector(report, 650, "PADDLE_CANDIDATE", "D1");
            has(report, "selector_check,400,NOT_REPORTED," + (renew ? "140,41,12,2,2" : "280,41,12,4,4")
                    + ",8,1,,PADDLE_CONTEXT_UNCONFIRMED,");
            has(report, "gear_callbacks=" + (renew ? 5 : 4));
            has(report, "paddle_candidate_rows=1"); has(report, "display_rows=0");
        }
    }

    private static void verifyUnsampledOpposition() {
        for (int range = 0; range <= 2; range++) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            Frame contrary = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, range});
            log.poll(10, EMPTY, -1, Float.NaN, Float.NaN);
            log.poll(100, contrary, 100, range, range == 0 ? 1 : Float.NaN); // Not due for another row.
            log.gear(110, gear(5, 3, 3, 8, 1)); log.gear(120, gear(12, 4, 4, 8, 1));
            log.poll(260, EMPTY, -1, Float.NaN, Float.NaN);
            log.poll(265, contrary, 265, range, range == 0 ? 1 : Float.NaN);
            log.poll(270, EMPTY, -1, Float.NaN, Float.NaN); // Release without a row, too.
            log.gear(270, gear(5, 1, 1, 8, 1)); log.gear(270, gear(12, 1, 1, 8, 1));
            log.poll(510, EMPTY, -1, Float.NaN, Float.NaN);
            feedback.stop(520, GearFeedback.End.USER);
            selector(feedback.text(), 260, "PADDLE_CONTEXT_UNCONFIRMED", "");
            selector(feedback.text(), 510, "PADDLE_CANDIDATE", "D1");
            has(feedback.text(), "selector_check_rows=3");
        }
    }

    private static void verifyOppositionDeadline() {
        for (int range = 0; range <= 2; range++) for (int driveAt : new int[]{599, 600}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            round(log, 350, 100, 0, range, Status.VALUE, range == 0 ? Status.VALUE : Status.SKIPPED,
                    range == 0 ? 1 : Float.NaN);
            round(log, 360, 99, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN); // Older, not a release.
            round(log, 360, 361, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN); // Future.
            log.gear(driveAt, gear(5, 1, 1, 8, 1));
            log.gear(601, gear(12, 2, 2, 8, 1)); // Always after expiry; the preceding Drive matters.
            log.poll(610, EMPTY, -1, Float.NaN, Float.NaN);
            round(log, 650, 650, 0, range, Status.VALUE, range == 0 ? Status.VALUE : Status.SKIPPED,
                    range == 0 ? 1 : Float.NaN);
            round(log, 650, 650, 0, Float.NaN, Status.NO_VALUE, Status.SKIPPED, Float.NaN);
            log.gear(650, gear(5, 1, 1, 8, 1)); log.gear(650, gear(12, 3, 3, 8, 1));
            log.poll(860, EMPTY, -1, Float.NaN, Float.NaN);
            feedback.stop(900, GearFeedback.End.USER);
            selector(feedback.text(), 610, driveAt == 600 ? "PADDLE_CANDIDATE" : "PADDLE_CONTEXT_UNCONFIRMED",
                    driveAt == 600 ? "D2" : "");
            selector(feedback.text(), 860, "PADDLE_CANDIDATE", "D3");
        }
    }

    private static void verifyVisiblePaddle() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
        DctSelectorPreview preview = new DctSelectorPreview();
        ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        byte[] drive = gear(5, 4, 4, 8, 1), paddle = gear(12, 3, 3, 8, 1);
        preview.accept(drive, 10, preview.parkSnapshot(), 10); log.gear(10, drive);
        preview.accept(paddle, 20, preview.parkSnapshot(), 20); log.gear(20, paddle);
        log.display(21, ConfirmedDctSelector.Readout.UNAVAILABLE, preview.sample(21, 3, receipt), -1, main, receipt);
        poll(log, 25);
        Frame neutral = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{2});
        log.poll(275, neutral, 275, 2, Float.NaN);
        feedback.stop(300, GearFeedback.End.USER);
        String report = feedback.text();
        selector(report, 25, "PADDLE_CANDIDATE", "D3");
        require(row(report, "selector_check", "25")[10].equals("D3"), "matched V9 displayed target");
        selector(report, 275, "RANGE_CONFLICT", "");
        require(row(report, "selector_check", "275")[10].isEmpty(), "V9 displayed paddle despite a conflicting poll");
        has(report, "display_rows=1");
    }

    private static void verifyPaddleRenewal() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
        thermal(a, 50, 100, 100);
        a.gear(60, gear(5, 4, 4, 8, 1));
        a.gear(100, gear(12, 3, 3, 8, 1)); poll(a, 110);
        a.listener(300, "TEMP_GAP", true);
        a.gear(290, gear(12, 2, 2, 8, 1)); // Not evidence on the replacement listener.
        poll(a, 360);
        thermal(a, 400, 100, 100);
        a.gear(599, gear(12, 2, 2, 8, 1)); poll(a, 610);
        a.listener(700, "TEMP_GAP", true);
        a.gear(1099, gear(12, 1, 1, 8, 1)); poll(a, 1110); // Exactly 500 ms after the last receipt.
        a.gear(1200, gear(5, 1, 1, 8, 1));
        a.listener(1250, "TEMP_GAP", true);
        a.gear(1300, gear(12, 1, 1, 8, 1)); poll(a, 1360);
        a.listener(1400, "TEMP_GAP", true);
        a.listener(1500, "TEMP_GAP", true);
        a.gear(1600, gear(12, 2, 2, 8, 1)); poll(a, 1610);
        a.gear(1700, gear(5, 2, 2, 8, 1));
        a.listener(1750, "FIRST_TEMP", true);
        a.gear(1800, gear(12, 3, 3, 8, 1)); poll(a, 1860);
        feedback.stop(1900, GearFeedback.End.USER);
        String s = feedback.text();
        selector(s, 110, "PADDLE_CANDIDATE", "D3");
        selector(s, 360, "NO_RECEIPT", "");
        selector(s, 610, "PADDLE_CANDIDATE", "D2");
        selector(s, 1110, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(s, 1360, "PADDLE_CANDIDATE", "D1");
        selector(s, 1610, "PADDLE_CONTEXT_UNCONFIRMED", "");
        selector(s, 1860, "PADDLE_CONTEXT_UNCONFIRMED", "");
        has(s, "paddle_candidate_rows=3"); has(s, "display_rows=0");
        has(s, "thermal_delta,valid_pair_baseline,2"); has(s, "thermal_delta,unchanged,0");
    }

    private static void supersededPairAtRenewal() {
        for (boolean agree : new boolean[]{false, true}) for (boolean newDrive : new boolean[]{false, true}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            log.gear(10, gear(5, 1, 1, 8, 1));
            log.gear(100, gear(12, 3, 3, 8, 1));
            long queued = log.gearGeneration();
            round(log, 260, 240, 0, 3, Status.VALUE, Status.SKIPPED, Float.NaN);
            log.gear(250, gear(12, 3, agree ? 3 : 2, 8, 1), true, queued, false);
            if (newDrive) log.gear(300, gear(5, 2, 2, 8, 1));
            log.listener(400, "TEMP_GAP", true);
            log.gear(599, gear(12, 2, 2, 8, 1));
            poll(log, 610);
            feedback.stop(620, GearFeedback.End.USER);
            String report = feedback.text();
            has(report, "shift,250,12,3," + (agree ? 3 : 2) + ",8,1");
            boolean eligible = agree || newDrive;
            selector(report, 610, eligible ? "PADDLE_CANDIDATE" : "PADDLE_CONTEXT_UNCONFIRMED", eligible ? "D2" : "");
        }
    }

    private static void laterInterruptionWithEarlierStamp() {
        for (int code : new int[]{0, 6, 7, 8, 255}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            log.gear(200, gear(5, 1, 1, 8, 1));
            log.gear(201, gear(12, 3, 3, 8, 1));
            // Later by receiver entry, but the preceding callback sampled its clock last.
            log.gear(200, gear(code, 4, 4, 8, 1), true, DctSelectorPreview.Veto.SUPERSEDED, true);
            poll(log, 210);
            log.gear(220, gear(12, 6, 6, 8, 1)); poll(log, 460);
            log.gear(470, gear(5, 1, 1, 8, 1)); log.gear(480, gear(12, 2, 2, 8, 1)); poll(log, 710);
            feedback.stop(720, GearFeedback.End.USER);
            String report = feedback.text();
            has(report, "gear_callbacks=5");
            require(!report.contains("\nshift,200," + code + ","), "older timestamp must not rewind raw rows");
            has(report, "selector_check,210,NOT_REPORTED,9,41,12,3,3,8,1,,PADDLE_CONTEXT_UNCONFIRMED,");
            selector(report, 460, "PADDLE_CONTEXT_UNCONFIRMED", "");
            selector(report, 710, "PADDLE_CANDIDATE", "D2");
        }
    }

    private static void verifyManualReconnectKeepsThermalHistory() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
        thermal(a,100,100,100);
        a.listener(5000,"MANUAL",false);
        a.power(16099,RPM,new byte[8]); a.gear(16099,new byte[19]); poll(a,16100);
        feedback.stop(16300,GearFeedback.End.USER);
        String s = feedback.text();
        has(s,"thermal_silent_10s_with_rpm_and_gear=1");
        has(s,"thermal_unseen_with_rpm=0");
        has(s,"thermal_invalid_recent_with_rpm=0");
        has(s,"health,16100,UNSEEN,UNSEEN,,,1,1,16000,1,,");
    }
    private static void verifyThermal() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(feedback, PRODUCT, 0);
        thermal(a,100,100,100); thermal(a,200,100,100); thermal(a,300,101,100);
        thermal(a,400,101,101); thermal(a,500,102,102); thermal(a,600,255,102);
        thermal(a,700,102,102); thermal(a,800,102,102);
        a.power(10798, RPM, new byte[8]); a.gear(10798, new byte[19]); poll(a,10799);
        a.power(11030, RPM, new byte[8]); a.gear(11030, new byte[19]); poll(a,11050);
        a.listener(11100,"MANUAL",false); thermal(a,11101,102,102);
        feedback.stop(11200,GearFeedback.End.USER);
        String s = feedback.text();
        has(s,"thermal_delta,valid_pair_baseline,3"); has(s,"thermal_delta,unchanged,2");
        has(s,"thermal_delta,oil_only,1"); has(s,"thermal_delta,coolant_only,1"); has(s,"thermal_delta,both,1");
        has(s,"thermal_silent_10s_with_rpm_and_gear=1");
    }
    public static final class FakeHscan {
        static { if (System.nanoTime() != Long.MIN_VALUE) throw new AssertionError("must not initialize"); }
        public long getEngineRunningTime() { throw new AssertionError("must not read value"); }
        public int getDistanceEmptyInfo(byte arg) { throw new AssertionError("wrong arity"); }
        public float getFuelLevel() { throw new AssertionError("wrong result"); }
        public double get10sFuelEconomy(byte arg) { throw new AssertionError("must not read value"); }
        public double getCurrentFuelEconomy(int arg) { throw new AssertionError("wrong declaration"); }
        public int getVin() { throw new AssertionError("privacy"); }
    }
    private static void verifyInventoryAndStorage() throws Exception {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog a = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                PRODUCT, BUILD, 10, "one.ndash", 36);
        require(a != null,"begin capture");
        a.inventory("", CaptureCandidates.scan(FakeHscan.class.getClassLoader(), FakeHscan.class.getName(), "missing.BCM"), 11);
        feedback.stop(12,GearFeedback.End.USER);
        String current = feedback.text();
        has(current, "app_package=one.ndash"); has(current, "app_build=36");
        has(current,"candidate,engine_running_time,HSCAN,getEngineRunningTime,():long,declared,not_invoked");
        has(current,"candidate,range_to_empty,HSCAN,getDistanceEmptyInfo,():int,signature_mismatch,not_invoked");
        has(current,"candidate,fuel_level,HSCAN,getFuelLevel,():int,signature_mismatch,not_invoked");
        has(current,"candidate,fuel_economy_10s,HSCAN,get10sFuelEconomy,(byte):double,declared,not_invoked");
        has(current,"candidate,fuel_economy_current,HSCAN,getCurrentFuelEconomy,(byte):float,signature_mismatch,not_invoked");
        has(current,"candidate,oil_status,HSCAN,getEngineOilStatus,():byte,not_declared,not_invoked");
        has(current,"candidate,key_fob_battery_status,BCM,getFOBBatteryStatusInfo,():int,interface_not_visible,not_invoked");
        require(!current.contains("getVin") && !AdvancedLog.complete(current.replace("# candidate,", "# missing,")),"private fields and required table");
        feedback.discard(); AdvancedLogTest.start(feedback, "other", 20); feedback.stop(30,GearFeedback.End.USER);
        has(feedback.text(),"candidate,range_to_empty,HSCAN,getDistanceEmptyInfo,():int,not_checked,not_invoked");

        List<String> versions = new ArrayList<>(); versions.add(current);
        String v8 = AdvancedV8Test.v8(current);
        versions.add(v8);
        require(AdvancedLog.isV8(v8) && !AdvancedLog.isV9(v8) && AdvancedLog.complete(v8)
                && AdvancedLog.summary(v8).contains("V8"), "V8 open and review");
        String v7 = AdvancedV8Test.v7(current);
        versions.add(v7);
        require(AdvancedLog.complete(v7) && AdvancedLog.summary(v7).contains("V7"), "V7 open and review");
        String v6 = v7.replace("Log v7", "Log v6").replace("end advanced v7", "end advanced v6")
                .replaceAll("(?m)^(?:# )?(?:discovery|hscan_read),.*\\n", "")
                .replaceAll("(?m)^(?:discovery_[a-zA-Z_.0-9]+|hscan_(?:read_rows|rounds|expired|max_delivery_age_ms|max_round_gap_ms)|observed_channels|no_samples|fuel_rail_pressure|rail_pressure_sampled)=.*\\n", "");
        versions.add(v6);
        require(AdvancedLog.complete(v6) && AdvancedLog.summary(v6).contains("V6"),"V6 open and review");
        require(!AdvancedLog.complete(v6.replace("# mode,", "\n# extra\nindexed_poll,123,extra\n# mode,")),
                "separated extra row must still be rejected by V6");
        String v5 = v6.replace("Log v6", "Log v5").replace("end advanced v6", "end advanced v5")
                .replaceAll("(?m)^(?:# )?(?:gear_detail|manual_b4|indexed_poll),.*\\n", "");
        versions.add(v5);
        String v4 = v5.replace("Log v5", "Log v4").replace("end advanced v5", "end advanced v4")
                .replaceAll("(?m)^(?:# )?(?:selector_check|thermal_delta|candidate),.*\\n", "");
        versions.add(v4);
        String v3 = v4.replace("Log v4", "Log v3").replace("end advanced v4", "end advanced v3")
                .replaceAll("(?m)^(?:# )?(?:capability|signal|cadence|shape|health|getter),.*\\n", "");
        versions.add(v3);
        versions.add(AdvancedLog.V2_HEADER + "# mode,elapsed_ms,raw,decoded\n" + AdvancedLog.COLUMNS + "\n# end advanced v2\n");
        versions.add(AdvancedLog.V1_HEADER + AdvancedLog.V1_COLUMNS + "\n# end advanced v1\n");
        require(!AdvancedLog.complete(v5.replace("Log v5", "Log v4").replace("end advanced v5", "end advanced v4")),"no V5-as-V4");
        require(!AdvancedLog.complete(v6.replace("Log v6", "Log v5").replace("end advanced v6", "end advanced v5")),"no V6-as-V5");
        Path temp = Files.createTempDirectory(java.nio.file.Paths.get("build").toRealPath(), "ndash-v5-storage");
        Path usb = Files.createDirectory(temp.resolve("usb0")), table = temp.resolve("mounts");
        Files.write(table, ("119 15 0:50 / " + usb.toString().replace(" ", "\\040")
                + " rw,nosuid,nodev - vfat /dev/block/vold/8:2 rw\n").getBytes(StandardCharsets.UTF_8));
        GearUsbExport export = new GearUsbExport(temp.toFile(), table.toFile(), "one.ndash");
        GearReportStore store = new GearReportStore(temp.toFile());
        try {
            int version = 9;
            for (String report : versions) {
                byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
                store.save(report);
                require(report.equals(store.load()), "prior report round trip");
                require(Arrays.equals(bytes, Files.readAllBytes(temp.resolve("volunteer-gear-report.txt"))), "exact old bytes");
                GearFeedback.Preview preview = new GearFeedback.Preview(store.load());
                StringBuilder reviewed = new StringBuilder();
                for (int page = 0; page < preview.size(); page++) reviewed.append(preview.page(page));
                require(report.contentEquals(reviewed), "exact review V" + version);
                String name = export.saveAdvanced(store.load(), () -> null, () -> {});
                String prefix = "NDash-advanced-" + (version >= 6 ? "v" + version + "-" : "");
                require(name.startsWith(prefix) && Character.isDigit(name.charAt(prefix.length()))
                        && Arrays.equals(bytes, Files.readAllBytes(usb.resolve(name))), "exact export and prefix V" + version);
                Files.delete(usb.resolve(name));
                if (version < 9) {
                    require(!AdvancedLog.complete(report.replace("# poll,", "# comparison_window,extra\n# poll,")),
                            "comparison header in legacy V" + version);
                    require(!AdvancedLog.complete(report.replace("# poll,", "comparison_motion,moving,0\n# poll,")),
                            "comparison data in legacy V" + version);
                }
                version--;
                String next = report.equals(current) ? v4 : current;
                try { store.save(next); throw new AssertionError("must not overwrite"); }
                catch (java.io.IOException expected) { require(store.load().equals(report), "the old report remains"); }
                store.discard();
            }
        } finally {
            try (java.nio.file.DirectoryStream<Path> files = Files.newDirectoryStream(usb)) {
                for (Path file : files) Files.delete(file);
            }
            Files.delete(usb); Files.delete(table);
            Files.deleteIfExists(temp.resolve("volunteer-gear-report.part"));
            Files.deleteIfExists(temp.resolve("volunteer-gear-report.txt")); Files.deleteIfExists(temp);
        }
    }
    private static void latestOrderedEvidence() {
        for (int code : new int[]{5, 12}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            log.gear(100, gear(5, 1, 1, 8, 1));
            log.gear(201, gear(12, 2, 2, 8, 1));
            log.gear(200, gear(code, 4, 4, 8, 1), true, DctSelectorPreview.Veto.NONE, false);
            log.gear(199, gear(8, 7, 7, 8, 1)); // A timestamp-only client still cannot roll back.
            poll(log, 210);
            log.gear(700, gear(12, 6, 6, 8, 1)); poll(log, 710);
            feedback.stop(720, GearFeedback.End.USER);
            String report = feedback.text();
            selector(report, 210, code == 5 ? "RANGE_CODE" : "PADDLE_CANDIDATE", code == 5 ? "" : "D4");
            selector(report, 710, "PADDLE_CONTEXT_UNCONFIRMED", "");
            require(row(report, "poll", "210")[22].equals("10") && row(report, "indexed_poll", "210")[3].equals("10")
                    && row(report, "selector_check", "210")[3].equals("10"), "all sample ages use the winning receipt");
            require(!report.contains("\nshift,200,") && !report.contains("\nshift,199,")
                    && GearReportStore.complete(report), "historical rows are still monotonic");
        }
        System.out.println("PASS: latest ordinal owns V9 decision and sample age without rewinding history");
    }

    private static void receiptBoundaries() {
        CaptureEvidence direct = new CaptureEvidence(true);
        direct.gear(5, 41, 5, 1, 1, 8, 1, DctSelectorPreview.Veto.NONE, false);
        direct.gear(4, 41, 6, 1, 1, 8, 1, DctSelectorPreview.Veto.NONE, false);
        direct.gear(6, 41, 12, 3, 3, 8, 1, DctSelectorPreview.Veto.NONE, false);
        direct.poll(10, false, Float.NaN, null, "LIVE", false, -1, false);
        require(direct.counts().contains("paddle_candidate_rows=1\n"), "timestamp-only classification must not rewind");
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 100);
        log.gear(101, gear(5, 1, 1, 8, 1));
        log.gear(100, gear(8, 2, 2, 8, 1), true, DctSelectorPreview.Veto.NONE, true);
        log.gear(102, gear(12, 6, 6, 8, 1)); poll(log, 103);
        feedback.stop(110, GearFeedback.End.USER);
        selector(feedback.text(), 3, "PADDLE_CONTEXT_UNCONFIRMED", "");
        require(!feedback.text().contains("\nshift,0,"), "a break tied to consent is a refusal only");
        System.out.println("PASS: timestamp-only order and refusal without disclosure on consent tick");
    }

    private static void expiredReturnAtConsent() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 100);
        DctSelectorPreview preview = new DctSelectorPreview();
        byte[] drive = gear(5, 1, 1, 8, 1), later = gear(5, 4, 4, 8, 1);
        preview.receive(drive, 150, preview.parkSnapshot(), 150, false, log.receiptOwner);
        log.gear(150, drive);
        // The newest entry sampled on the consent tick. Only its refusal may reach this capture.
        DctSelectorPreview.Decision decision = preview.receive(later, 100, preview.parkSnapshot(), 600, false, log.receiptOwner);
        log.gear(100, later, true, decision.veto, false);
        log.gear(601, gear(12, 6, 6, 8, 1)); poll(log, 602);
        feedback.stop(603, GearFeedback.End.USER);
        has(feedback.text(), "gear_callbacks=2");
        require(!feedback.text().contains("\nshift,0,"), "expired consent-tick receipt was exported");
        selector(feedback.text(), 502, "PADDLE_CONTEXT_UNCONFIRMED", "");
    }

    private static void pairedInFlight() {
        for (boolean callback : new boolean[]{true, false}) for (boolean change : new boolean[]{true, false}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
            Frame drive = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{3});
            ConfirmedDctSelector.Receipt auto = new ConfirmedDctSelector.Receipt();
            log.poll(120, drive, 120, 5, Float.NaN);
            if (callback) {
                DctSelectorPreview p = new DctSelectorPreview();
                p.accept(gear(5, 1, 1, 8, 1), 120, p.parkSnapshot(), 120);
                require(p.sample(120, 3, auto) == DctSelectorPreview.Sample.DRIVE, "folded D");
                p.accept(gear(change ? 8 : 5, 3, 3, 8, 1), 120, p.parkSnapshot(), 120);
            }
            log.display(120, ConfirmedDctSelector.Readout.DRIVE, DctSelectorPreview.Sample.OFF,
                    120, new ConfirmedDctSelector.Receipt(), auto);
            if (!callback) log.poll(120, change ? Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{2}) : drive,
                    120, change ? 6 : 5, Float.NaN);
            log.poll(370, MOVING, 370, 0, Float.NaN);
            feedback.stop(380, GearFeedback.End.USER);
            has(feedback.text(), "display_rows=" + (change ? 0 : 1));
            require(row(feedback.text(), "selector_check", "370")[10].equals(change ? "" : "D"), "paired display veto");
        }
        System.out.println("PASS: folded and paired-only displays honor same-tick contradictions");
    }

    private static void repeatedSample() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(feedback, PRODUCT, 0);
        Frame drive = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{3});
        log.gear(100, gear(5, 1, 1, 8, 1));
        log.poll(120, drive, 120, 5, Float.NaN);
        long generation = log.gearGeneration();
        log.poll(130, drive, 120, 5, Float.NaN); // Same observation; not a new delivery.
        log.gear(125, gear(12, 4, 4, 8, 1), true, generation, false);
        poll(log, 370);
        log.gear(124, gear(8, 3, 3, 8, 1), true, log.gearGeneration(), true);
        log.gear(380, gear(12, 5, 5, 8, 1));
        poll(log, 620);
        feedback.stop(630, GearFeedback.End.USER);
        selector(feedback.text(), 370, "PADDLE_CANDIDATE", "D4");
        selector(feedback.text(), 620, "PADDLE_CONTEXT_UNCONFIRMED", "");
        require(!feedback.text().contains("\nshift,124,"), "no rewind after a delayed interruption");
        System.out.println("PASS: re-sampling one observation cannot supersede a queued receipt");
    }

    private static void replacedBeforeSample() {
        for (boolean previewOnly : new boolean[]{true, false}) for (boolean change : new boolean[]{true, false}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, previewOnly ? "other" : PRODUCT, 0);
            ConfirmedDctSelector selector = new ConfirmedDctSelector(!previewOnly);
            DctSelectorPreview preview = new DctSelectorPreview();
            ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt(), auto = new ConfirmedDctSelector.Receipt();
            byte[] mask = new byte[16]; Arrays.fill(mask, 12, 16, (byte) 1);
            selector.acceptProfile(1, mask, 1);
            byte[] m = gear(8, 3, 3, 8, 1), next = change ? gear(6, 0, 0, 8, 1) : m;
            selector.accept(m, 10); preview.accept(m, 10, preview.parkSnapshot(), 10); log.gear(10, m);
            log.display(11, selector.dashboardReadout(11, Float.NaN, false, false, main),
                    previewOnly ? preview.sample(11, Float.NaN, auto) : DctSelectorPreview.Sample.OFF, -1, main, auto);
            selector.accept(next, 12); preview.accept(next, 12, preview.parkSnapshot(), 12); log.gear(12, next);
            selector.accept(m, 13); preview.accept(m, 13, preview.parkSnapshot(), 13); log.gear(13, m);
            poll(log, 20); feedback.stop(21, GearFeedback.End.USER);
            String text = feedback.text();
            String[] p = row(text, "poll", "20");
            require(p[p.length - 4].equals(change ? "" : "M3") && row(text, "selector_check", "20")[10].equals(p[p.length - 4]),
                    "fresh receipts do not restore an interrupted presentation before redraw");
        }
        System.out.println("PASS: intervening selector callbacks retire old display evidence without re-presenting it");
    }

    private static void retireBetweenRows() {
        for (boolean matched : new boolean[]{true, false}) for (int code : new int[]{8, 5, 7, 6, 12, 0})
                for (int range : new int[]{1, 2, 0, 3}) for (boolean sample : new boolean[]{false, true}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, matched ? PRODUCT : "other", 0);
            DctSelectorPreview preview = new DctSelectorPreview();
            ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt(), auto = new ConfirmedDctSelector.Receipt();
            if (code == 0) preview.updatePark(90);
            if (code == 12) {
                byte[] drive = gear(5, 1, 1, 8, 1);
                preview.accept(drive, 90, preview.parkSnapshot(), 90); log.gear(90, drive);
            }
            byte[] packet = gear(code, 3, 3, 8, 1);
            preview.accept(packet, 100, preview.parkSnapshot(), 100); log.gear(100, packet);
            DctSelectorPreview.Sample shown = preview.sample(101, Float.NaN, auto);
            require(shown != DctSelectorPreview.Sample.UNAVAILABLE && shown != DctSelectorPreview.Sample.OFF, "visible control");
            log.display(101, ConfirmedDctSelector.Readout.UNAVAILABLE, shown, -1, main, auto);
            int matching = code == 0 ? 0 : code == 6 ? 2 : code == 7 ? 1 : 3;
            float parked = range == 0 ? 1 : Float.NaN;
            Frame frame = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, range});
            if (sample) log.poll(110, frame, 110, range, parked);
            else round(log, 110, 110, 0, range, Status.VALUE, range == 0 ? Status.VALUE : Status.SKIPPED, parked);
            // No new presentation. A missing round can hide a conflict; Park can even return.
            if (code == 0) log.poll(370, Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, 0}), 370, 0, 1);
            else log.poll(370, MOVING, 370, 0, Float.NaN);
            feedback.stop(380, GearFeedback.End.USER);
            String text = feedback.text(), expected = range == matching ? shown.label : "";
            for (String at : sample ? new String[]{"110", "370"} : new String[]{"370"}) {
                String[] p = row(text, "poll", at);
                require(p[p.length - 4].equals(expected) && row(text, "selector_check", at)[10].equals(expected),
                        "display retirement: " + shown + " vs " + range + " at " + at + " got " + p[p.length - 4]);
                if (expected.isEmpty()) for (int i = p.length - 5; i < p.length; i++) require(p[i].isEmpty(), "orphan display field");
            }
        }
        System.out.println("PASS: paired V9 display retirement between rows, matching controls and no redraw");
    }

    public static void main(String[] args) throws Exception {
        expiredReturnAtConsent();
        latestOrderedEvidence();
        receiptBoundaries();
        pairedInFlight();
        repeatedSample();
        replacedBeforeSample();
        retireBetweenRows();
        laterInterruptionWithEarlierStamp();
        verifySelector(); verifyConflictingRangeRetiresDriveContext(); verifyPaddleRenewal(); verifyVisiblePaddle();
        verifyRoundGuards(); supersededPairAtRenewal();
        verifyUnsampledOpposition(); verifyOpposedDrive(); verifyOppositionDeadline();
        verifyThermal(); verifyManualReconnectKeepsThermalHistory(); verifyInventoryAndStorage();
        System.out.println("PASS: V5 selector decisions, V9 paddle handoff and display isolation, thermal overlap, exact metadata and byte-exact V1–V9 storage.");
    }
}

package one.ndash;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.PerformanceTelemetry.Metric.SPEED;
import static one.ndash.NDashSettingsTest.require;

/** Real capture/reader with synthetic receipts only. No vehicle or vendor service. */
public final class AdvancedV9Test {
    private static AdvancedLog begin(GearFeedback recorder) {
        return recorder.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "other", "test", 100, "one.ndash", 49);
    }

    private static void reject(String report, String from, String to) {
        require(report.contains(from), "missing control: " + from);
        String changed = report.replace(from, to);
        require(!AdvancedLog.complete(changed) && !GearReportStore.complete(changed), "accepted mutation: " + to);
    }

    private static void version() {
        GearFeedback recorder = new GearFeedback();
        begin(recorder);
        recorder.stop(101, GearFeedback.End.BACKGROUND);
        String text = recorder.text();
        require(text.startsWith("NDash Advanced Log v9\napp_version=0.4.12\napp_package=one.ndash\napp_build=49\n")
                && text.endsWith("# end advanced v9\n"), "V9 0.4.12 build 49 markers");
        require(AdvancedLog.isV9(text) && !AdvancedLog.isV8(text) && GearReportStore.complete(text)
                && AdvancedLog.summary(text).contains("V9") && AdvancedLog.summary(text).contains("Deep discovery"),
                "current schema is not V8, but keeps V8 metadata");
        require(text.contains("\ntester_calibration=unknown\n") && !text.contains("uncalibrated")
                && !text.contains("scale unverified"), "no gauge notices in new reports; preserve tester metadata");
        reject(text, "end advanced v9", "end advanced v8");
        reject(text, "Log v9", "Log v8");
    }

    private static Frame speed(float value) {
        return Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED}, new float[]{value});
    }

    private static void power(AdvancedLog log, long at, byte[] packet) {
        log.power(at, PerformanceTelemetry.nModePower(packet), packet);
    }

    private static void has(String text, String row) {
        require(text.contains("\n" + row + "\n"), "missing row: " + row);
    }

    private static void motion() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        Frame moving = speed(42);
        byte[] running = {0,31,64,0,0,90,0,0};
        power(log, 100, running);
        log.poll(101, moving, 100, 0, 1); // tied with consent: unknown, no power
        power(log, 300, new byte[8]);
        log.poll(351, speed(0), 351, 0, 0); // real zeros, no Park inference
        log.poll(352, moving, 352, 0, 0); // throttled
        log.poll(601, speed(0.5f), 601, 0, 0); // fresh repeat, not a second callback
        power(log, 800, running);
        log.poll(851, moving, 352, 0, 1); // 499 ms and a contradictory flag
        running[5] = -1; running[6] = -1;
        power(log, 1099, running);
        log.poll(1101, moving, 1100, 0, 0); // valid RPM, no boost
        log.poll(1351, moving, 851, 0, 0); // speed expired, RPM still fresh
        log.poll(1601, moving, 1602, 0, 0); // future speed, expired power
        log.poll(1851, speed(401), 1851, 0, 1); // never classify invalid speed as stopped
        power(log, 2100, new byte[7]);
        log.poll(2101, moving, 2101, 0, 0); // received, but unusable
        log.seal();
        log.poll(2351, moving, 2351, 0, 0);
        recorder.stop(2352, GearFeedback.End.BACKGROUND);
        String text = recorder.text();
        String header = "# comparison_motion,motion,polls,rpm_valid,rpm_zero,rpm_missing,boost_valid,boost_zero,boost_missing";
        has(text, header);
        has(text, "comparison_motion,stopped,2,2,2,0,2,2,0");
        has(text, "comparison_motion,moving,3,2,0,1,1,0,2");
        has(text, "comparison_motion,unknown,4,1,0,3,0,0,4");
        require(GearReportStore.complete(text) && AdvancedLog.summary(text).contains("Moving: 3")
                && AdvancedLog.summary(text).contains("Unknown speed: 4"), "fresh motion review");
        reject(text, header, header + ",raw");
        reject(text, header, header + "\n" + header);
        reject(text, "# mode,", header + "\n# mode,");
        reject(text, "comparison_motion,moving,", "comparison_motion,stopped,");
        reject(text, "moving,3,2,0,1,1,0,2", "moving,3,2,0,1,2,0,1");
        reject(text, "stopped,2,2,2", "stopped,2,2,1");
        reject(text, "\nrpm_rows=5\n", "\nrpm_rows=4\n");
        reject(text, "\nboost_rows=3\n", "\nboost_rows=4\n");
        reject(text, "poll,751,499,420,", "poll,751,500,420,");
        reject(text, "poll,751,499,420,", "poll,751,499,0,");
        reject(text, "Log v9", "Log v8");
        for (int v = 1; v <= 8; v++) {
            String relabel = text.replace("Log v9", "Log v" + v).replace("end advanced v9", "end advanced v" + v);
            require(!GearReportStore.complete(relabel), "V9 relabelled as v" + v);
        }
    }

    private static void motionThresholdReview() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        log.poll(601, speed(0.5f), 601, 0, 0);
        recorder.stop(602, GearFeedback.End.USER);
        String text = recorder.text(), overview = AdvancedLog.summary(text);
        has(text, "comparison_motion,stopped,1,0,0,1,0,0,1");
        has(text, "moving_selector_zero=1");
        String legacy = AdvancedV8Test.v8(text);
        require(GearReportStore.complete(legacy) && AdvancedLog.summary(legacy).contains("Zero selector while moving: 1")
                && !AdvancedLog.summary(legacy).contains("0.5 km/h"), "V8 keeps its original review");
        String movement = "recorded speed > 0.5 km/h (rounded to tenths)";
        String selector = "Zero selector at raw speed > 0 km/h (distinct fresh polls): ";
        require(overview.contains(movement) && overview.contains("No movement observed above this threshold")
                && overview.contains("Stopped: 1") && !overview.contains("10 s windows with movement"),
                "V9 must qualify stopped samples at the recorded 0.5 km/h boundary");
        require(overview.contains(selector + "1") && !overview.contains("Zero selector while moving"),
                "V9 must distinguish the positive raw speed count from movement");

        recorder.discard();
        log = begin(recorder);
        Frame slow = speed(0.04f); // positive before rounding, recorded as zero
        log.poll(601, slow, 601, 0, 0);
        log.poll(851, slow, 601, 0, 0); // fresh repeat counts only for motion
        log.poll(1101, slow, 601, 0, 0); // expired
        log.poll(1351, speed(0.54f), 1351, 0, 0);
        log.poll(1601, speed(0.56f), 1601, 0, 0);
        log.poll(1851, speed(0), 1851, 0, 0);
        recorder.stop(1852, GearFeedback.End.USER);
        text = recorder.text();
        overview = AdvancedLog.summary(text);
        has(text, "moving_selector_zero=3");
        require(GearReportStore.complete(text) && overview.contains(movement) && overview.contains(selector + "3")
                && overview.contains("Moving: 1") && overview.contains("Stopped: 4") && overview.contains("Unknown speed: 1"),
                "motion includes fresh repeats, while the raw count excludes repeated, expired and zero speeds");
    }

    private static void windows() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        byte[] packet = new byte[41];
        packet[20] = 92; packet[21] = 97;
        log.gear(100, new byte[41]); // not a comparison baseline
        log.gear(200, packet);
        log.gear(201, packet);
        packet[20]++;
        log.gear(201, packet); // tied millisecond, reused array
        log.gear(199, new byte[41]); // out of order
        log.gear(250, new byte[19]);
        packet[21]++;
        log.gear(260, packet); // intervening shape breaks pair
        power(log, 301, new byte[7]);
        power(log, 302, new byte[8]);
        power(log, 303, new byte[]{0,-1,0,0,0,0,0,0});
        log.poll(400, speed(0), 400, 0, 1);
        log.temperature(401, PerformanceTelemetry.vehicleUnavailable());
        log.chassis(402, PerformanceTelemetry.vehicleUnavailable());
        log.mode(9999, 0);
        packet[21]++;
        log.gear(10100, packet); // compare with prior 41, count in later window
        packet[21]++; packet[20]++;
        log.gear(10101, packet);
        log.gear(10102, null);
        power(log, 10100, new byte[]{0,31,64,0,0,90,0,0});
        log.poll(10100, speed(48), 10100, 0, 0);
        log.temperature(10101, PerformanceTelemetry.nModeTemperatures(new byte[]{100,100}));
        log.gear(60100, new byte[41]); // gap, no invented receipts
        recorder.stop(60110, GearFeedback.End.USER);
        String text = recorder.text();
        has(text, "# comparison_window,start_ms,stopped_polls,moving_polls,unknown_polls,power_callbacks,rpm_valid,rpm_zero,boost_valid,boost_zero,temperature_callbacks,temperature_valid,gear_callbacks,gear_41,gear41_pairs,gear41_changes,pos20_changes,pos21_changes,chassis_callbacks,mode_events");
        String first = "comparison_window,0,1,0,0,3,1,1,1,1,1,0,5,4,2,1,1,0,1,1";
        String next = "comparison_window,10000,0,1,0,1,1,0,1,0,1,1,3,2,2,2,1,2,0,0";
        has(text, first); has(text, next);
        has(text, "comparison_window,20000,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0");
        require(text.split("\ncomparison_window,", -1).length == 8, "fixed 10 second windows, including quiet gaps");
        require(GearReportStore.complete(text) && text.contains("\nraw_candidates=not_matched\n")
                && !text.contains("\nshift,") && !text.substring(text.indexOf("# Passive comparison:")).contains("92,97"),
                "no raw positions or interpretation on other software");
        reject(text, first, next);
        reject(text, first + "\n", "");
        reject(text, first, first + "\n" + first);
        reject(text, first, first + ",0");
        reject(text, first, first.replace("0,1,0,0,3", "0,0,1,0,3"));
        reject(text, next, next.replace("10000,", "10001,"));
        reject(text, next, next.replace("1,1,3,2,2,2,1,2", "1,1,3,2,2,2,1,1"));
        reject(text, next, next.replace("0,1,0,1,1,0,1", "0,1,0,1,1,0,2"));
        reject(text, "gear41_changes=3", "gear41_changes=2");
        reject(text, "gear41_pairs=4", "gear41_pairs=5");
        reject(text, "gear41_change_trace=101:100000", "gear41_change_trace=101:200000");
        reject(text, "VARYING,20|21", "VARYING,20|22");
        reject(text, "gear_41=7", "gear_41=8");
        reject(text, "# comparison_window,", "# comparison_unknown,");
    }

    private static void movingReview() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        Frame moving = speed(30);
        log.gear(200, new byte[41]);
        log.poll(300, speed(0), 300, 0, 1);
        log.poll(600, moving, 600, 0, 0);
        log.poll(900, moving, 900, 0, 0);
        log.listener(5000, "SILENT", true);
        log.gear(6000, new byte[41]); // same window as the first receipt
        log.poll(10100, speed(0), 10100, 0, 1);
        log.gear(10101, new byte[41]);
        log.poll(20100, moving, 19600, 0, 0); // expired speed
        log.gear(20101, new byte[41]);
        log.listener(25000, "SILENT", true);
        log.poll(30100, moving, 30100, 0, 0);
        log.gear(35000, new byte[19]);
        log.poll(40100, moving, 40100, 0, 0);
        recorder.stop(40200, GearFeedback.End.USER);
        String text = recorder.text(), overview = AdvancedLog.summary(text);
        require(GearReportStore.complete(text), "complete mixed-window capture");
        require(overview.contains("10 s windows with movement: 3  ·  Power in 0  ·  N Add Info in 2"),
                "count moving windows once, including any N Add Info size, not stopped or unknown alone");
        require(overview.contains("Before → after first auto attempt: power messages 0 → 0")
                && overview.contains("N Add Info 1 → 4"), "all receipts split at the first attempt, not the last");
        require(overview.contains("N Add Info arrived") && overview.contains("no power input for RPM/boost"),
                "no power input despite N Add Info before and after the attempt");
    }

    private static String noAutoReview(byte[] packet, float firstSpeed, float lastSpeed) {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        if (packet != null) power(log, 200, packet);
        log.poll(300, speed(firstSpeed), 300, 0, 0);
        log.gear(10100, new byte[19]);
        log.poll(10200, speed(lastSpeed), 10200, 0, 0);
        recorder.stop(10300, GearFeedback.End.USER);
        String text = recorder.text(), overview = AdvancedLog.summary(text);
        require(GearReportStore.complete(text) && overview.contains("No automatic listener attempt")
                && !overview.contains("N Add Info 0 → 1"), "no attempt means no split");
        return overview;
    }

    private static void powerReview() {
        String stopped = noAutoReview(null, 0, 0);
        require(stopped.contains("N Add Info arrived") && !stopped.contains("10 s windows with movement"),
                "non-41 receipt without power or movement");
        String invalid = noAutoReview(new byte[7], 30, 30);
        require(invalid.contains("10 s windows with movement: 2  ·  Power in 1  ·  N Add Info in 1")
                && invalid.contains("Wrong size: 1") && !invalid.contains("N Add Info arrived"), "bad power is not silence");
        String zero = noAutoReview(new byte[8], 0, 30);
        require(zero.contains("10 s windows with movement: 1  ·  Power in 0  ·  N Add Info in 1")
                && zero.contains("Valid boost: 1 (1 zero)") && !zero.contains("N Add Info arrived"),
                "valid zero while stopped rules out whole-log silence");
    }

    private static void renewal() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        log.initialListener(FeedRecovery.State.REGISTERED, 2);
        log.listener(100,"SILENT",true); // consent tick
        power(log, 101, new byte[7]);
        power(log, 151, new byte[8]);
        log.gear(201, new byte[41]);
        log.listener(202,"MANUAL",false);
        log.listener(203,"REGISTERED",false);
        log.temperature(204, PerformanceTelemetry.vehicleUnavailable());
        log.listener(10100,"SILENT",true);
        log.listener(10100,"REGISTERED",false);
        power(log, 10100, new byte[]{0,31,64,0,0,90,0,0});
        log.temperature(10100, PerformanceTelemetry.nModeTemperatures(new byte[]{100,100}));
        log.listener(30100,"TEMP_GAP",true);
        log.listener(30101,"DETACH_FAILED",false);
        log.mode(30102, 3);
        log.gear(30103, new byte[41]);
        log.seal();
        log.listener(30104,"CONNECT",true);
        recorder.stop(30105, GearFeedback.End.USER);
        String text = recorder.text();
        String before = "comparison_listener,BEFORE_AUTO,10000,2,1,1,1,1,1,0,1,1,0,0,0,0,0,0";
        String after = "comparison_listener,AFTER_AUTO,10000,1,1,0,1,0,1,1,1,1,1,0,0,0,0,1";
        has(text, before); has(text, after);
        require(GearReportStore.complete(text) && AdvancedLog.summary(text).contains("first auto attempt")
                && AdvancedLog.summary(text).contains("No fresh speed"), "manual/registration are not auto retries or proof of recovery");
        reject(text, "auto_retries=2", "auto_retries=1");
        reject(text, "10000:SILENT", "10000:REGISTERED");
        reject(text, before, after);
        reject(text, after, after + "\n" + after);
        reject(text, "AFTER_AUTO,10000,1,1", "AFTER_AUTO,10000,1,0");
        reject(text, "BEFORE_AUTO,10000,2,1,1", "BEFORE_AUTO,10000,2,1,0");
        reject(text, "BEFORE_AUTO,10000", "BEFORE_AUTO,10001");
        reject(text, "# comparison_listener,", "# comparison,extra,");
        recorder.discard();
        log = begin(recorder);
        log.listener(200,"MANUAL",false);
        log.listener(201,"REGISTERED",false);
        log.poll(301,speed(0),301,0,1);
        recorder.stop(310,GearFeedback.End.USER);
        text = recorder.text();
        has(text, "comparison_listener,NO_AUTO,,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0");
        String overview = AdvancedLog.summary(text);
        require(GearReportStore.complete(text) && overview.contains("No movement observed") && overview.contains("No power messages")
                && overview.contains("No automatic listener attempt") && !overview.contains("AFTER_AUTO"), "stopped-only silent review");
        require(!overview.contains("10 s windows with movement") && !overview.contains("N Add Info 0 → 0"),
                "no moving windows or invented split when stopped without an attempt");
        require(!overview.contains("N Add Info arrived"), "neither feed sent messages");
        reject(text, "NO_AUTO,,", "AFTER_AUTO,,");
        reject(text, "NO_AUTO,,", "NO_AUTO,0,");
        reject(text, "auto_retries=0", "auto_retries=1");
        recorder.discard();
        log = begin(recorder);
        log.listener(150, "CONNECT", true);
        log.listener(160, "REGISTERED", false);
        power(log, 170, new byte[8]);
        recorder.stop(200, GearFeedback.End.USER);
        text = recorder.text();
        require(GearReportStore.complete(text), "same-window first power after retry");
        String swapped = text.replace("BEFORE_AUTO,50,0,0,0,0,0,", "BEFORE_AUTO,50,1,1,1,1,1,")
                .replace("AFTER_AUTO,50,1,1,1,1,1,", "AFTER_AUTO,50,0,0,0,0,0,");
        require(!text.equals(swapped) && !GearReportStore.complete(swapped), "first power receipt after retry cannot appear before");
        reject(text, "60:REGISTERED", "60:UNKNOWN_STATUS");
    }

    private static void stress() throws Exception {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = recorder.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "wp_daudioplus_cn7npe_ca", "eng.vmadmin.20260507.105519", 0, "one.ndash", 48);
        StringBuilder methods = new StringBuilder();
        for (int i = 0; i < 1200; i++) methods.append("public int getEngineRpmComparisonChannel_")
                .append(i).append("() { throw new AssertionError(); }");
        StringBuilder fields = new StringBuilder();
        for (int i = 0; i < 850; i++) fields.append("public static final int CAN_GET_SPEED_").append(i).append("=1;");
        ClassLoader loader = DeepInventoryTest.fixtures(SignalInventory.HSCAN_INTERFACE, methods.toString(),
                "com.hkmc.telematics.hscan.tm_interface.TM_HSCANAdapter$CAN_SIGNAL_TYPE", fields.toString());
        VehicleDiscovery discovery = new VehicleDiscovery();
        String names = SignalInventory.collect(loader, discovery), deep = DeepInventory.collect(loader);
        require(deep.length() > 30000 && discovery.rows().length() > 45000, "stress both discovery budgets: " + deep.length() + "/" + discovery.rows().length() + " " + discovery.summary());
        log.inventory(names, CaptureCandidates.scan(loader), discovery, deep, 1);
        Frame empty = PerformanceTelemetry.vehicleUnavailable();
        for (int size = 0; size <= 65; size++) {
            byte[] data = new byte[size];
            for (int n = 0; n < 2; n++) {
                Arrays.fill(data, (byte) n);
                log.gear(1, data);
                power(log, 1, data);
                log.temperature(1, empty, size, data);
                log.chassis(1, empty, size, data);
            }
        }
        Frame frame = Frame.fromValues(new Metric[]{SPEED, Metric.RPM, Metric.BOOST, Metric.OIL_TEMP, Metric.COOLANT_TEMP,
                Metric.G_LONGITUDINAL, Metric.G_LATERAL, Metric.PEDAL_INPUT, Metric.BRAKE_INPUT, Metric.STEERING_ANGLE,
                Metric.BATTERY_CHARGE, Metric.GEAR_SELECTOR},
                new float[]{111, 9456, 32.558f, 105.25f, 110.5f, -1.234f, -1.234f, 254, 127, -1080, 90, 3});
        byte[] gear = new byte[41], power = new byte[8], temp = new byte[2], chassis = new byte[7];
        Arrays.fill(gear, (byte) 255);
        FactoryGetter.Status ok = FactoryGetter.Status.VALUE;
        for (int n = 0; n < 60000; n++) {
            int at = n * 10 + 1;
            if (at == 300001) log.listener(at, "TEMP_GAP", true);
            gear[4]++; gear[20]++; gear[21]++;
            log.gear(at, gear);
            log.power(at, frame, power);
            log.temperature(at, frame, 2, temp);
            log.chassis(at, frame, 7, chassis);
            log.factoryRound(at, at, frame, ok, ok, ok, ok, ok, 0, ok, 90);
            if (n % 25 == 0) log.poll(at, frame, at, 5, 0, ok, ok, ok, "LIVE");
            if (n % 5 == 4) log.mode(at, 13, 255, false);
        }
        recorder.stop(600000, GearFeedback.End.TIME_LIMIT);
        String text = recorder.text();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        has(text, "rows=2400"); has(text, "mode_events=12000"); has(text, "hscan_rounds=60000");
        has(text, "gear41_pairs=60000"); has(text, "gear41_changes=60000"); has(text, "gear41_trace_omitted=59872");
        has(text, "comparison_motion,moving,2400,2400,0,0,2400,0,0");
        has(text, "comparison_window,590000,0,40,0,1000,1000,0,1000,0,1000,1000,1000,1000,1000,1000,1000,1000,1000,200");
        require(log.full() && text.split("\ncomparison_window,", -1).length == 61 && text.contains(deep)
                && text.contains(discovery.rows()) && !text.contains("\ndetail_rows_omitted=0\n")
                && !text.contains("\ngear_detail_omitted=0\n") && bytes.length <= 2 * 1024 * 1024
                && GearReportStore.complete(text), "combined V9 stress and storage bounds: " + bytes.length);
        require(AdvancedLog.summary(text).contains("10 s windows with movement: 60  ·  Power in 60  ·  N Add Info in 60"),
                "count each window through the capture limit");
        Path root = Files.createTempDirectory(Paths.get("build").toRealPath(), "advanced-v9-");
        GearReportStore store = new GearReportStore(root.toFile());
        try {
            store.save(text);
            require(Arrays.equals(bytes,new GearReportStore(root.toFile()).load().getBytes(StandardCharsets.UTF_8)),
                    "full V9 byte-exact reopen");
        } finally {
            store.discard(); Files.delete(root);
        }
        System.out.println("V9 stress: " + bytes.length + " bytes including " + deep.length() + " deep and "
                + discovery.rows().length() + " discovery bytes; 60 windows, 2400 polls, 12000 modes, 60000 pairs.");
    }

    private static void boundaries() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = begin(recorder);
        log.listener(10100, "SILENT", true);
        log.listener(10101, "DETACH_FAILED", false);
        // A surviving listener can deliver a callback stamped before the worker acquired its lock.
        power(log, 10099, new byte[8]);
        byte[] packet = new byte[41];
        log.gear(10099, packet);
        packet[20]++;
        log.gear(10100, packet);
        power(log, 10100, new byte[]{0,20,0,0,0,0,0,0});
        log.powerNs(10100000001L, PerformanceTelemetry.nModePower(new byte[8]), new byte[8], false, 10101);
        log.poll(10100, speed(40), 10100, 0, 0);
        recorder.stop(10101, GearFeedback.End.USER);
        String text = recorder.text();
        has(text, "comparison_listener,BEFORE_AUTO,10000,1,1,1,1,1,0,0,1,1,0,0,0,0,0,0");
        has(text, "comparison_listener,AFTER_AUTO,10000,1,1,0,1,1,0,0,1,1,1,1,1,0,0,0");
        require(GearReportStore.complete(text), "out-of-order delivery must not invalidate the whole report");
        recorder.discard();
        log = begin(recorder);
        for (int i = 0; i < 180; i++) log.listener(200 + i, "REGISTERED", false);
        log.listener(500, "SILENT", true); // earlier bounded event trail is full
        power(log, 600099, new byte[8]);
        log.poll(600099, speed(36), 600099, 0, 0);
        log.gear(600100, packet); power(log, 600100, new byte[7]);
        log.listener(600100, "TEMP_GAP", true);
        log.poll(600100, speed(0), 600100, 0, 1);
        recorder.stop(600101, GearFeedback.End.TIME_LIMIT);
        text = recorder.text();
        has(text,"power_callbacks=1"); has(text,"gear_callbacks=0"); has(text,"auto_retries=1");
        has(text,"comparison_motion,moving,1,1,1,0,1,1,0");
        require(GearReportStore.complete(text) && text.contains("comparison_listener,AFTER_AUTO,400,1,1,1,")
                && !text.contains(":SILENT"), "capture deadline and omission-independent boundary");
        recorder.discard();
        log = begin(recorder);
        power(log,10100,new byte[]{0,20,0,0,0,0,0,0});
        recorder.stop(10099,GearFeedback.End.USER); // stop stamp overtaken before seal
        text = recorder.text();
        require(GearReportStore.complete(text) && text.contains("AFTER_STAMP")
                && text.contains("comparison_window,10000,"), "last receipt after stop stamp still has its own window");
        reject(text, ",1,1,0,1,1,0,0,0,0,0,0,0,0,0,0\n", ",1,1,1,1,1,0,0,0,0,0,0,0,0,0,0\n");
    }

    public static void main(String[] args) throws Exception {
        version();
        motion();
        motionThresholdReview();
        windows();
        movingReview();
        powerReview();
        renewal();
        boundaries();
        stress();
        System.out.println("PASS: V9 passive comparisons and schema isolation");
    }
}

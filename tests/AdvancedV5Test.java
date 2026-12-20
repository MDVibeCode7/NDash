package one.ndash;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
        require(s.startsWith("NDash Advanced Log v7\n"), "V7 retains V5 evidence");
        require(AdvancedLog.complete(s) && !AdvancedLog.complete(s.replace("# selector_check,", "# lost,")), "V5 requires selector diagnostics");
        require(!AdvancedLog.complete(s.replace("# end advanced v7", "# end advanced v4")), "mixed footer");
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
        String v6 = current.replace("Log v7", "Log v6").replace("end advanced v7", "end advanced v6")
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
        Path temp = Files.createTempDirectory("ndash-v5-storage");
        GearReportStore store = new GearReportStore(temp.toFile());
        try {
            for (String report : versions) {
                byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
                store.save(report);
                require(report.equals(store.load()), "prior report round trip");
                require(Arrays.equals(bytes, Files.readAllBytes(temp.resolve("volunteer-gear-report.txt"))), "exact old bytes");
                String next = report.equals(current) ? v4 : current;
                try { store.save(next); throw new AssertionError("must not overwrite"); }
                catch (java.io.IOException expected) { require(store.load().equals(report), "the old report remains"); }
                store.discard();
            }
        } finally {
            Files.deleteIfExists(temp.resolve("volunteer-gear-report.part"));
            Files.deleteIfExists(temp.resolve("volunteer-gear-report.txt")); Files.deleteIfExists(temp);
        }
    }
    public static void main(String[] args) throws Exception {
        verifySelector(); verifyConflictingRangeRetiresDriveContext();
        verifyThermal(); verifyManualReconnectKeepsThermalHistory(); verifyInventoryAndStorage();
        System.out.println("PASS: V5 selector decisions, no display change, thermal overlap, exact metadata and byte-exact V1–V7 storage.");
    }
}

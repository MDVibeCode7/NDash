package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

public class AdvancedV4Test {
    static void has(String report, String row) {
        require(report.contains("\n" + row + "\n"), row);
    }
    public static class Scout {
        static { if (System.nanoTime() != 0) throw new AssertionError("initialized"); }
        public int getTpmsPress(int n) { throw new AssertionError(); }
        public int getGearStatusInfo() { throw new AssertionError(); }
        public byte getDriveMode() { throw new AssertionError(); }
        public long getEngineType() { throw new AssertionError(); }
        public void onGearStatusInfoChanged(int m) { throw new AssertionError(); }
        public int getVinGear() { throw new AssertionError(); }
        public int getGearPositionAndWrite() { throw new AssertionError(); }
        public int getFuelDispLvl() { throw new AssertionError(); }
    }
    private static String inspect(String api) {
        return SignalInventory.inspect(Scout.class.getClassLoader(),Scout.class.getName(),null,api);
    }
    private static void scout() {
        String h = inspect("HSCAN"), b = inspect("BCM"), l = inspect("BCMListener");
        require(h.contains("getTpmsPress(args:1):int") && h.contains("getEngineType():long")
                && h.contains("getFuelDispLvl():int") && !h.contains("Vin") && !h.contains("AndWrite")
                && !h.contains("getGearStatusInfo():"),"qualified TPMS, engine, fuel declarations");
        require(b.contains("getGearStatusInfo():int") && b.contains("getDriveMode():byte")
                && !b.contains("getTpmsPress(args:") && l.contains("onGearStatusInfoChanged(args:1):void"),"alternative declarations");
    }
    private static void delayedHealthTick() {
        Frame empty = PerformanceTelemetry.vehicleUnavailable();
        Frame valid = PerformanceTelemetry.nModeTemperatures(new byte[]{100,100});
        for (String source : new String[]{"thermal", "power", "gear", "chassis", "mode"}) {
            GearFeedback feedback = new GearFeedback();
            AdvancedLog log = AdvancedLogTest.start(feedback, "other", 0);
            log.temperature(100,valid);
            log.poll(200,empty,-1,0,0);
            // The poll clock was sampled before this callback won the log lock.
            switch (source) {
                case "thermal": log.temperature(1201,valid); break;
                case "power": log.power(1201,empty,new byte[8]); break;
                case "gear": log.gear(1201,new byte[19]); break;
                case "chassis": log.chassis(1201,empty); break;
                case "mode": log.mode(1201,1); break;
            }
            log.poll(1200,empty,1199,0,0);
            log.poll(1450,empty,1449,0,0);
            log.poll(1701,empty,-1,0,0);
            feedback.stop(1800,GearFeedback.End.USER);
            String report = feedback.text();
            require(!report.contains("\nhealth,1200,"), source + " overtook poll; defer health instead of reporting a gap");
            has(report,"health_rows=2"); has(report,"rows=4");
            require(report.contains("\nhealth,1450,LIVE,LIVE,"), source + " deferred snapshot is still due");
            if (source.equals("thermal")) {
                has(report,"health,1450,LIVE,LIVE,249,249,1,,249,,,");
                String[] rows = report.split("\npoll,");
                int age = java.util.Arrays.asList(AdvancedLog.COLUMNS.split(",")).indexOf("temperature_age_ms") - 1;
                require(rows[2].split(",",-1)[age].isEmpty() && rows[3].split(",",-1)[age].equals("249")
                        && rows[4].split(",",-1)[age].isEmpty(), "poll excludes future and 500ms-old thermal samples");
            }
        }
    }
    private static void lateManualReceipt() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(feedback,"other",0);
        Frame valid = PerformanceTelemetry.nModeTemperatures(new byte[]{100,100});
        log.temperature(100,valid);
        log.listener(200,"MANUAL",false);
        log.temperature(199,valid);
        log.poll(210,PerformanceTelemetry.vehicleUnavailable(),-1,0,0);
        feedback.stop(220,GearFeedback.End.USER);
        String report = feedback.text();
        require(report.contains("\nhealth,210,UNSEEN,UNSEEN,,,"),"late pre-MANUAL receipt resurrected V4 replay");
        has(report,"temp_returns=0"); has(report,"thermal_both=1");
    }
    public static void main(String[] args) throws Exception {
        lateManualReceipt();
        delayedHealthTick();
        scout();
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other", 1000);
        Frame empty = PerformanceTelemetry.vehicleUnavailable();
        Frame moving = Frame.fromValues(new Metric[]{Metric.SPEED,Metric.BATTERY_CHARGE}, new float[]{45,87});
        a.temperature(1000,empty); // same tick as consent
        a.temperature(1010,PerformanceTelemetry.nModeTemperatures(new byte[]{100,100}));
        a.temperature(1110,PerformanceTelemetry.nModeTemperatures(new byte[]{-1,100}));
        a.temperature(1111,empty);
        a.temperature(1100,empty); // out of order
        g.pollAdvanced(1200,moving,1120,0,Float.NaN,FactoryGetter.Status.VALUE,
                FactoryGetter.Status.SKIPPED, FactoryGetter.Status.DENIED);
        a.poll(1450,moving,1120,0,Float.NaN); // repeated receipt
        a.poll(1700,empty,1120,0,1); // stale
        a.gear(1800,new byte[19]); a.gear(1801,new byte[41]); a.gear(1802,new byte[5]);
        a.mode(1850,3); a.mode(1880,0);
        a.poll(12000,empty,-1,0,1);
        a.seal(); a.temperature(13000,empty);
        g.stop(21000,GearFeedback.End.USER);
        String s=g.text();
        require(s.startsWith("NDash Advanced Log v9\n") && s.endsWith("# end advanced v9\n"),"active schema retains V4 sections");
        require(AdvancedLog.complete(s) && AdvancedLog.summary(s).contains("V9"),"versioned review");
        has(s,"getter,park,SKIPPED,1"); has(s,"getter,selector,VALUE,1");
        has(s,"getter,charge,DENIED,1"); has(s,"hscan_not_fresh=2");
        has(s,"temperature_callbacks=3"); has(s,"thermal_both=1"); has(s,"thermal_coolant_only=1");
        has(s,"thermal_oil_only=0"); has(s,"thermal_neither=1");
        has(s,"signal,oil_c,1,10,10,,19990,19990,35.0,35.0,0");
        has(s,"signal,coolant_c,2,10,110,100,19890,19890,27.0,27.0,0");
        has(s,"signal,rpm,0,,,,,20000,,,");
        has(s,"signal,speed_kmh,1,120,120,,19880,19880,45.0,45.0,0");
        has(s,"moving_selector_zero=1"); has(s,"gear_19=1"); has(s,"gear_41=1"); has(s,"mode_unknown=1");
        has(s,"gear_other=1"); has(s,"raw_candidates=not_matched");
        require(!s.contains("\nshift,") && s.contains("\nhealth,11000,HELD,HELD,"),"no raw decode and no stale promotion");
        require(!AdvancedLog.complete(s.replace("# signal,", "# missing,")),"missing signal table");
        require(!AdvancedLog.complete(s.replace("# health,", "# missing,")),"missing health table");
        require(!AdvancedLog.complete(s.replace("end advanced v9", "end advanced v3")),"mixed V9 footer");
        String old="NDash Advanced Log v3\n"+AdvancedTrace.SHIFT+"# engine,elapsed_ms,rpm,boost_est_psi_x1000,power_page,power_b3_raw,output_b0_raw,reference_code_raw\n"
                +"# thermal,elapsed_ms,oil_c_x100,coolant_c_x100\n# mode,elapsed_ms,raw,decoded\nmode,1,3,UNKNOWN\n"+AdvancedLog.COLUMNS+"\n# end advanced v3\n";
        require(AdvancedLog.complete(old) && AdvancedLog.summary(old).contains("V3") && AdvancedLog.history(old).contains("Code 3"),"V3 reopens");
        require(!AdvancedLog.complete(old.replace("Log v3","Log v4")),"old report is not V4");
        System.out.println("PASS: V4 coverage, independent gaps, zero selector, version isolation and legacy V3");
    }
}

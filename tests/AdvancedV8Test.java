package one.ndash;

/** Exercise the real writer and reader together: no OEM classes or service. */
public final class AdvancedV8Test {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    private static void invalid(String report, String original, String replacement) {
        check(report.contains(original), "missing test control: " + original);
        check(!GearReportStore.complete(report.replace(original, replacement)), "accepted " + replacement);
        if (AdvancedLog.isV9(report)) {
            invalid(v8(report), original.replace("advanced v9", "advanced v8"), replacement.replace("advanced v9", "advanced v8"));
        }
    }
    // V9 appends its own section. Run the prior parser controls against both versions.
    static String v8(String current) {
        int trailer = current.indexOf("\n# Passive comparison:");
        check(trailer > 0 && AdvancedLog.isV9(current) && GearReportStore.complete(current), "V9 trailer");
        return current.substring(0, trailer + 1).replace("Log v9", "Log v8")
                .replace("app_version=0.4.12\n", "app_version=0.4.7\n") + "# end advanced v8\n";
    }
    // Strip only the V8 trailer for older format controls. Signed predecessor bytes are tested separately.
    static String v7(String current) {
        if (AdvancedLog.isV9(current)) current = v8(current);
        int trailer = current.indexOf("\n# Deep signal discovery:");
        check(trailer > 0, "V8 trailer");
        return current.substring(0, trailer+1).replace("Log v8", "Log v7") + "# end advanced v7\n";
    }
    private static void version() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLogTest.start(recorder, "other", 10);
        recorder.stop(30, GearFeedback.End.USER);
        String report = v8(recorder.text());
        check(report.startsWith("NDash Advanced Log v8\napp_version=0.4.7\n")
                && report.endsWith("# end advanced v8\n") && GearReportStore.complete(report), "private V8 report");
        check(AdvancedLog.summary(report).contains("V8"), "review identifies V8");
        check(AdvancedLog.summary(report).contains("No power messages received during this log"), "no callback, not zero");
        check(report.contains("\n# Deep signal discovery: public metadata only; no new reads or subscriptions.\ndeep_")
                && AdvancedLog.summary(report).contains("Deep discovery"), "separate deep discovery block and review");
        invalid(report,"end advanced v8", "end advanced v7");
        invalid(report,"# Deep signal discovery:", "# unavailable:");
        invalid(report,"# packet_change,", "deep_extra=1\n# packet_change,");
        invalid(report,"# mode,", "# deep_stray,channel\n# mode,");
        String legacy = v7(report);
        check(GearReportStore.complete(legacy) && !AdvancedLog.summary(legacy).contains("Deep discovery"), "legacy report stays legacy");
        invalid(legacy, "# mode,", "deep_guess=RPM\n# mode,");
        invalid(report,"Log v8", "Log v7");
    }
    private static void packetVariation() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(recorder, "other", 100);
        byte[] p = new byte[7]; // rejected by the existing decoder, still a useful passive diagnostic
        log.power(100, PerformanceTelemetry.nModePower(p), p);
        p[1] = 37;
        log.power(110, PerformanceTelemetry.nModePower(p), p);
        p[3] = 99;
        log.power(120, PerformanceTelemetry.nModePower(null), null);
        log.power(130, PerformanceTelemetry.nModePower(p), p);
        log.power(129, PerformanceTelemetry.nModePower(p), new byte[7]);
        p[6] = -1;
        log.power(140, PerformanceTelemetry.nModePower(p), p);
        log.gear(111, new byte[41]);
        log.gear(112, new byte[65]);
        log.gear(113, new byte[41]);
        log.gear(114, new byte[64]);
        byte[] last = new byte[64]; last[63] = 1;
        log.gear(115, last);
        log.seal();
        log.gear(116, new byte[64]);
        recorder.stop(300, GearFeedback.End.USER);
        String text = recorder.text();
        check(text.contains("\npacket_change,power,7,3,3,VARYING,3|6\n"), "same shape only, reuse, consent and ordering");
        check(text.contains("\npacket_change,power,unknown,1,0,UNAVAILABLE,\n")
                && text.contains("\npacket_change,gear,41,2,2,CONSTANT,\n")
                && text.contains("\npacket_change,gear,64,2,2,VARYING,63\n")
                && text.contains("\npacket_change,gear,65+,1,0,UNAVAILABLE,\n"), "bounded comparisons with no raw payload");
        check(text.contains("\npower_shape_other=4\n") && text.contains("\nraw_candidates=not_matched\n")
                && GearReportStore.complete(text), "evidence without promoting invalid packets");
        check(AdvancedLog.summary(text).contains("Wrong size: 4") && AdvancedLog.summary(text).contains("Invalid RPM: 0"), "explain paired rejection");
        invalid(text,"3,VARYING,3|6", "3,VARYING,3|7");
        invalid(text,"3,VARYING,3|6", "3,VARYING,6|3");
        invalid(text,"3,VARYING,3|6", "3,CONSTANT,3|6");
        invalid(text,"packet_change,gear,41,2,2", "packet_change,gear,41,3,3");
        invalid(text,"# packet_change,", "# absent,");
        invalid(text,"# end advanced v9", "\n# note\npacket_change,gear,41,2,2,CONSTANT,\n# end advanced v9");
        invalid(text,"power_callbacks=4", "power_callbacks=2");
    }

    private static void delivery() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(recorder, "other", 100);
        byte[] p = new byte[8];
        p[1] = 12;
        PerformanceTelemetry.Frame frame = PerformanceTelemetry.nModePower(p);
        log.power(120, frame, p);
        log.power(320, frame, p);
        p[1] = 13; p[5] = -1; p[6] = -1;
        log.power(520, PerformanceTelemetry.nModePower(p), p);
        log.power(530, PerformanceTelemetry.vehicleUnavailable(), new byte[5]);
        FactoryGetter.Status ok = FactoryGetter.Status.VALUE;
        for (long t : new long[]{100,200,200,300,400}) {
            PerformanceTelemetry.Frame speed = PerformanceTelemetry.Frame.fromValues(
                    new PerformanceTelemetry.Metric[]{PerformanceTelemetry.Metric.SPEED}, new float[]{0});
            log.factoryRound(t, t, speed, ok, FactoryGetter.Status.DENIED, ok, ok, ok, 1, ok, 0);
        }
        recorder.stop(950, GearFeedback.End.USER);
        String text = recorder.text();
        check(text.contains("\nactivity,power,rpm,4,3,1,20,420,500,VARYING,430,RECENT\n"), "valid receipt cadence, not poll rate");
        check(text.contains("\nactivity,power,boost_est_psi,4,2,0,20,220,500,CONSTANT,630,STALE\n"), "valid zero then stale");
        check(text.contains("\nactivity,hscan,speed_kmh,3,3,0,100,300,1000,CONSTANT,550,STALE\n"), "distinct delivered HSCAN rounds");
        check(text.contains("\nactivity,hscan,brake,3,0,,,,,NO_VALID,,NONE\n"), "denied is not zero");
        check(text.contains("\nactivity,thermal,oil_c,0,0,,,,,NO_INPUT,,NONE\n"), "no callback");
        check(text.contains("\nactivity,power,callback,4,4,,20,430,732,RECEIVED,420,RECENT\n"), "accepted packet cadence");
        check(GearReportStore.complete(text), "complete activity");
        check(AdvancedLog.summary(text).contains("RPM: varying") && AdvancedLog.summary(text).contains("Boost: constant"), "parked overview");
        check(AdvancedLog.summary(text).contains("Pressure unavailable: 1") && AdvancedLog.summary(text).contains("Out of range: 0"), "separate pressure failure");
        invalid(text, "3,1,20,420,500,VARYING", "3,1,20,420,600,VARYING");
        invalid(text, "2,0,20,220,500,CONSTANT", "2,0,20,220,500,VARYING");
        invalid(text, "CONSTANT,630,STALE", "CONSTANT,630,RECENT");
        invalid(text, "activity,hscan,speed_kmh,3,3", "activity,hscan,speed_kmh,2,2");
        invalid(text, "activity,power,rpm,", "activity,power,boost_est_psi,");
        invalid(text, "# activity,", "# activity,extra,");
        invalid(text, "boost_zero=2", "boost_zero=1");
        invalid(text, "power_shape_other=1", "power_shape_other=0");
        invalid(text, "power_invalid_rpm=0", "power_invalid_rpm=1");
        invalid(text, "# shape,source,bytes,count\n", "# shape,source,bytes,count\n# note\n");
        check(!AdvancedLog.complete(text.replaceAll("(?m)^(hscan_(mean_|charge_)|listener_session_attempts_at_snapshot=).*\\n", "")),
                "legacy timing exception is V7-only");
    }

    private static void limits() {
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(recorder,"other",500);
        for (int length=0; length<=65; length++) {
            byte[] input = new byte[length];
            for (int repetition=0; repetition<2; repetition++) {
                long time = 505 + length;
                java.util.Arrays.fill(input, (byte)repetition);
                PerformanceTelemetry.Frame blank = PerformanceTelemetry.vehicleUnavailable();
                log.power(time,PerformanceTelemetry.nModePower(input),input);
                log.gear(time,input);
                log.temperature(time,blank,length,input);
                log.chassis(time,blank,length,input);
            }
        }
        recorder.stop(1070,GearFeedback.End.BACKGROUND);
        String report = recorder.text();
        check(GearReportStore.complete(report) && report.length() < 100000, "bounded full shape inventory, high bit and tied timestamps");
        check(report.contains("\npacket_change,thermal,64,2,2,VARYING,0|1|2|")
                && report.contains("\npacket_change,chassis,0,2,0,UNAVAILABLE,\n"), "independent packet lengths");
        invalid(report, "power_invalid_rpm=0\n", "power_invalid_rpm=1\n");
        invalid(report, "packet_change,power,8,2,2,VARYING,0|1|2|3|4|5|6|7", "packet_change,power,8,2,1,SINGLE,");
        invalid(report, "packet_change,gear,41,2,2,VARYING,", "packet_change,gear,41,2,2,VARYING,-1|");
        invalid(report, "# activity,", "# activity,extra\n# activity,");
        recorder.discard();
        log = AdvancedLogTest.start(recorder,"other",500);
        for (int t=0;t<2;t++) log.power(520,PerformanceTelemetry.nModePower(new byte[8]),new byte[8]);
        recorder.stop(1020,GearFeedback.End.USER);
        check(GearReportStore.complete(recorder.text()) && recorder.text().contains(
                "activity,power,rpm,2,2,0,20,20,,CONSTANT,500,STALE\n"), "no rate for a tie; expiry at exactly 500 ms");
    }

    private static void inventoryScope() {
        GearFeedback recorder = new GearFeedback();
        ClassLoader loader = AdvancedV8Test.class.getClassLoader();
        String block = DeepInventory.collect(loader);
        check(DeepInventory.valid(block) && !block.equals(DeepInventory.pending()), "no service is distinct from pending");
        AdvancedLog first = AdvancedLogTest.start(recorder,"other",100);
        first.seal();
        first.inventory("",null,null,block,110);
        recorder.stop(120,GearFeedback.End.BACKGROUND);
        check(GearReportStore.complete(recorder.text()) && recorder.text().contains(DeepInventory.pending()),"sealed result ignored");
        recorder.discard();
        AdvancedLog second = AdvancedLogTest.start(recorder,"other",200);
        first.inventory("",null,null,block,211);
        second.inventory("",null,null,block,200+AdvancedLog.LIMIT_MS);
        second.inventory("",null,null,block,230);
        second.inventory("",null,null,DeepInventory.pending(),240);
        recorder.stop(270,GearFeedback.End.USER);
        String report = recorder.text();
        check(GearReportStore.complete(report) && report.contains(AdvancedLog.DEEP+block) &&
                AdvancedLog.summary(report).contains(DeepInventory.summary(block)), "first timely scan only");
        invalid(report,block,"");
        invalid(report,block,block+block);
        invalid(report,"# end advanced v9","# deep_wrong,other\n# end advanced v9");
        check(!GearReportStore.complete(report.replace("Log v9", "Log v7").replace("advanced v9", "advanced v7")),"no V9 relabel");
        report = v8(report);
        check(!GearReportStore.complete(report.replace("Log v8", "Log v7").replace("advanced v8", "advanced v7")),"no V8 relabel");
    }

    public static void main(String[] args) {
        inventoryScope();
        limits();
        delivery();
        packetVariation();
        version();
        System.out.println("PASS: V8 recording and schema isolation");
    }
}

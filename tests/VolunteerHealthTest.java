package one.ndash;

import static one.ndash.NDashSettingsTest.require;

/** Synthetic callbacks exercise the report. No vehicle captures are test resources. */
final class VolunteerHealthTest {
    private static void field(String text, String name, String expected) {
        String key = "\n" + name + "=";
        require(text.contains(key + expected + "\n") && text.indexOf(key) == text.lastIndexOf(key), name + " expected " + expected);
    }
    private static void power(AdvancedLog a, int t, byte[] p) {
        a.power(t, PerformanceTelemetry.nModePower(p), p);
    }
    public static void main(String[] args) {
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other", 100);
        byte[] p = {0,31,64,0,0,0,0,0};
        power(a,100,p); power(a,101,null); power(a,103,new byte[7]);
        power(a,110,p); p[5] = -1; p[6] = -16; power(a,112,p);
        p[6] = 0; power(a,114,p); p[5] = 90; power(a,120,p); power(a,117,p);
        p[1] = -1; power(a,121,p); a.seal(); power(a,122,p);
        g.stop(123,GearFeedback.End.USER);
        String s = g.text();
        field(s,"power_callbacks","7"); field(s,"power_shape_other","2");
        field(s,"power_invalid_rpm","1"); field(s,"boost_unavailable_code","1");
        field(s,"boost_rejected_range","1"); field(s,"boost_zero","1"); field(s,"boost_positive","1");
        field(s,"boost_max_interval_ms","10"); field(s,"power_b3_distinct","");
        require(AdvancedLog.summary(s).contains("Boost: 1 positive"),"review shows usable boost counts");
        require(AdvancedLog.complete(s),"valid advanced report");
        g.discard(); a = AdvancedLogTest.start(g,"other",500);
        power(a,600500,p); g.stop(600501,GearFeedback.End.USER);
        field(g.text(),"power_callbacks","0"); field(g.text(),"boost_max_interval_ms","");
        require(AdvancedLog.summary(g.text()).contains("No power callbacks"),"no power is not zero boost");
        g.discard(); a = AdvancedLogTest.start(g,"other",100);
        byte[] gear = new byte[41];
        a.gear(100,gear); a.gear(110,gear); a.gear(112,gear);
        gear[0]=73; gear[40]=-12; a.gear(121,gear); gear[19]=12;
        a.gear(118,gear); a.gear(130,null); a.gear(135,gear);
        gear[0]=74; a.gear(140,gear); a.gear(141,new byte[42]); a.gear(150,gear);
        g.stop(155,GearFeedback.End.USER); s=g.text();
        field(s,"gear_callbacks","8"); field(s,"gear_shape_other","2");
        field(s,"gear41_pairs","3"); field(s,"gear41_changes","2");
        field(s,"gear41_max_interval_ms","14");
        field(s,"gear41_change_trace","21:10000000001;40:1");
        field(s,"gear41_trace_omitted","0"); field(s,"selector12_callbacks","");
        field(s,"raw_candidates","not_matched");
        require(!s.contains("\nshift,") && !s.contains("73,244"),"no guessed or raw values in the trace");
        g.discard(); a = AdvancedLogTest.start(g,"other",500);
        for(int i=1;i<=6000;i++) {gear[2]++; a.gear(500+i*99,gear);}
        g.stop(600500,GearFeedback.End.USER); s=g.text();
        field(s,"gear41_changes","5999"); field(s,"gear41_trace_omitted","5871");
        require(AdvancedLog.complete(s),"complete report after gear callback flood");
        int traceStart = s.indexOf("\ngear41_change_trace=") + "\ngear41_change_trace=".length();
        String trace = s.substring(traceStart, s.indexOf('\n', traceStart));
        require(trace.split(";", -1).length == 128 && trace.length() <= 128 * 20, "bounded change metadata");
        // A burst adds only the capped trace and aggregate counters relative to the same quiet capture.
        g.discard(); a = AdvancedLogTest.start(g,"other",500);
        a.gear(599,gear); g.stop(600500,GearFeedback.End.USER);
        long detailRows = java.util.Arrays.stream(s.split("\n")).filter(line -> line.startsWith("gear_detail,")).count();
        require(detailRows >= 500 && detailRows <= 600, "only bounded heartbeat rows for unchanged lengths");
        require(s.replaceAll("(?m)^gear_detail,.*\\n", "").length() <= g.text().length() + 128 * 20 + 768,
                "burst does not grow compatibility sections beyond the prior cap");
        g.discard(); a = AdvancedLogTest.start(g,"other",800);
        a.gear(801,gear); g.stop(810,GearFeedback.End.USER);
        field(g.text(),"gear41_changes",""); field(g.text(),"gear41_max_interval_ms","");
        g.discard(); a = AdvancedLogTest.start(g,"other",100);
        java.util.Map<PerformanceTelemetry.FactoryChannel,Float> channels = new java.util.HashMap<>();
        channels.put(PerformanceTelemetry.FactoryChannel.PEDAL,0f);
        channels.put(PerformanceTelemetry.FactoryChannel.STEERING,20f);
        channels.put(PerformanceTelemetry.FactoryChannel.BATTERY,0f);
        PerformanceTelemetry.Frame frame = PerformanceTelemetry.factoryReadings(0,channels,1);
        a.poll(130,frame,100,0,1); // same tick as consent
        a.poll(380,frame,380,0,1);
        a.poll(381,frame,381,0,1); // not another poll row
        a.poll(630,frame,380,0,1); // eligible repeat
        a.poll(880,frame,380,0,1); // stale
        g.stop(900,GearFeedback.End.USER); s=g.text();
        field(s,"rows","4"); field(s,"speed_rows","2"); field(s,"pedal_rows","2");
        field(s,"steering_rows","2"); field(s,"brake_rows","0"); field(s,"charge_rows","0");
        field(s,"park_flag_rows","2"); field(s,"boost_rows","0"); field(s,"oil_rows","0");
        System.out.println("PASS: V3 compatibility counters and receipt windows.");
    }
}

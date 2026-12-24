package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

final class AdvancedV3Test {
    private static final String MODEL = "wp_daudioplus_cn7npe_ca";
    private static final Frame EMPTY = PerformanceTelemetry.vehicleUnavailable();
    public static void main(String[] args) throws Exception {
        transitions();
        reportBound();
        signals();
        timing();
        System.out.println("PASS: Advanced V3 evidence and legacy review.");
    }
    private static void timing() {
        GearFeedback g=new GearFeedback();
        AdvancedLog a=AdvancedLogTest.start(g,MODEL,1000);
        Frame f=Frame.fromValues(new Metric[]{Metric.RPM,Metric.BOOST}, new float[]{2200, 1.5f});
        byte[] p={55,0,0,75,3,0,5,64};
        a.power(1000,f,p); a.power(1001,f,p); p[3]=78; p[4]=0; a.power(1010,f,p);
        a.power(1011,f,new byte[7]); a.power(1002,f,p);
        a.temperature(1000,f); a.temperature(1020,PerformanceTelemetry.nModeTemperatures(new byte[]{100,(byte)255}));
        a.temperature(1220,PerformanceTelemetry.nModeTemperatures(new byte[]{(byte)255,100}));
        a.temperature(16020,PerformanceTelemetry.nModeTemperatures(new byte[]{110,110}));
        a.temperature(17021,EMPTY); a.poll(17521,EMPTY,-1,0,0);
        g.stop(17522,GearFeedback.End.USER);
        String s=g.text();
        require(s.contains("\nengine,1,2200,1500,3,75,55,21\nengine,10,2200,1500,0,78,55,\n")
                && s.contains("\nengine_rows=2\n"), "short engine peak and page-specific reference");
        require(s.contains("\nthermal,20,3500,\nthermal,220,,2700\nthermal,15020,4250,3450\nthermal,16021,,\n")
                && s.contains("\noil_max_interval_ms=15000\n") && s.contains("\ncoolant_max_interval_ms=14800\n"), "independent oil/coolant intervals");
        require(!AdvancedLog.complete(s.replace("# thermal,", "# wrong,")), "missing table");
        g.discard(); AdvancedLog other=AdvancedLogTest.start(g,"other",20000);
        other.power(20001,f,p); other.temperature(20002,f); g.stop(20005,GearFeedback.End.USER);
        require(g.text().contains("\nengine,1,2200,1500,,,,\n") && g.text().contains("\noil_max_interval_ms=\n"), "unknown build: normal readings only");
    }

    public static final class Declarations {
        public int getFuelLevel() { throw new AssertionError(); }
        public float getFuelLevel(byte ignored) { throw new AssertionError(); }
        public int getEngineRunningTime(int arg) { throw new AssertionError(); }
        public String getEngineOilStatus() { throw new AssertionError(); }
        public double getCurrentFuelEconomy() { throw new AssertionError(); }
        public int getBatSoc_M() { throw new AssertionError(); }
        public int getSocStatus() { throw new AssertionError(); }
        public int getBatSocSegment() { throw new AssertionError(); }
        public long getPhoneNumber() { throw new AssertionError(); }
    }
    private static void signals() {
        SignalInventory.EngineNames names = new SignalInventory.EngineNames();
        SignalInventory.inspect(Declarations.class.getClassLoader(),Declarations.class.getName(),names,"HSCAN");
        String s=SignalInventory.inspect(Declarations.class.getClassLoader(),Declarations.class.getName(),null,"HSCAN");
        require(s.contains(";declarations:") && s.contains("getFuelLevel():int") && s.contains("getFuelLevel(args:1):float")
                && s.contains("getEngineRunningTime(args:1):int") && s.contains("getEngineOilStatus():other")
                && !s.contains("Phone") && !s.contains("BatSoc_M():"), "declarations only on selected existing interfaces");
        String bcm=SignalInventory.inspect(Declarations.class.getClassLoader(),Declarations.class.getName(),null,"BCM");
        require(bcm.contains("getSocStatus():int"), "BCM body bus charge declaration not listed");
        require(bcm.contains("getBatSoc_M():int") && bcm.contains("getBatSocSegment():int") && !bcm.contains("getFuelLevel():"),"alternate charge declarations");
        require(names.result(5).contains("getFuelLevel():int") && names.result(6).contains("():double")
                && names.result(7).contains("args:1") && names.result(8).contains("other"), "check lists shapes not values");
    }

    private static void reportBound() throws Exception {
        GearFeedback g=new GearFeedback();
        AdvancedLog a=AdvancedLogTest.start(g,MODEL,0);
        a.gear(100,new byte[40]); g.stop(200,GearFeedback.End.USER);
        require(g.text().contains("\nselector12_callbacks=\n"), "no eligible DCT packets is unknown, not zero");
        g.discard(); a=AdvancedLogTest.start(g,MODEL,0);
        Frame f=Frame.fromValues(new Metric[]{Metric.RPM,Metric.BOOST,Metric.OIL_TEMP,Metric.COOLANT_TEMP}, new float[]{10000,45.123f,-34.75f,130.5f});
        byte[] p=new byte[41]; java.util.Arrays.fill(p,(byte)255);p[19]=12;
        byte[] power=new byte[8]; java.util.Arrays.fill(power,(byte)255);
        for (int at=1;at<600000;at+=10) {
            a.power(at,f,power); a.gear(at,p); a.temperature(at,f);
            if (at%250==1) g.pollAdvanced(at,f,at,0,1);
        }
        for (int i=0;i<AdvancedLog.MODE_LIMIT;i++) a.mode(580000+i,13);
        g.stop(600000,GearFeedback.End.USER);
        String s=g.text();
        int rows=0;
        for (String name : new String[]{"shift", "engine", "thermal"}) {
            int n=s.split("\n"+name+",",-1).length-1;
            require(s.contains("\n"+name+"_rows="+n+"\n"), "detail rows reconcile"); rows+=n;
        }
        require(s.contains("\nselector12_callbacks=60000\n") && s.contains("\nselector12_first_ms=1\n") && s.contains("\nrows=2400\n")
                && rows<180000 && s.contains("\ndetail_rows_omitted="+(180000-rows)+"\n") && s.contains("\nmode_events=12000\n"),"cap preserves aggregates, full polls and mode rows");
        require(s.length()<2097152 && AdvancedLog.complete(s), "fits private store");
        System.out.println("V3 stress size: "+s.getBytes("UTF-8").length+" bytes; detail rows: "+rows);
    }

    private static void transitions() {
        GearFeedback g = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(g, MODEL, 1000);
        byte[] p = new byte[41]; p[38]=8; p[39]=1; p[13]=p[14]=3; p[19]=5;
        log.gear(1000,p); log.gear(1010,p); p[19]=12; log.gear(1100,p);
        p[13]=2; log.gear(1101,p); p[14]=2; log.gear(1110,p);
        p[39]=0; log.gear(1120,p); log.gear(1090,p);
        p[19]=5; p[39]=1; log.gear(1130,p); log.gear(1140,new byte[40]);
        log.poll(1300,EMPTY,-1,0,0); g.stop(1301,GearFeedback.End.USER);
        String s=g.text();
        require(s.contains("\nshift,100,12,3,3,8,1\nshift,101,12,3,2,8,1\nshift,110,12,2,2,8,1\nshift,120,12,2,2,8,0\nshift,130,5,2,2,8,1\n"), "sub-poll selector transitions and both DCT flags missing");
        require(s.contains("\nshift_rows=6\n") && s.contains("\nselector12_callbacks=4\n") && !s.contains(",M2,"), "unknown isn't a display label");
        require(s.startsWith("NDash Advanced Log v9\n") && AdvancedLog.complete(s) && AdvancedLog.summary(s).contains("Code 12: 4"),"v3 summary");
        String old="NDash Advanced Log v2\n# mode,elapsed_ms,raw,decoded\nmode,3,6,N\n"+AdvancedLog.COLUMNS+"\n# end advanced v2\n";
        require(AdvancedLog.complete(old) && AdvancedLog.history(old).contains("Code 6") && !AdvancedLog.complete(old.replace("Log v2","Log v3")),"exact V2 recovery");
        require(!AdvancedLog.complete(s.replace("end advanced v9", "end advanced v2")),"mixed footer");
        g.discard(); AdvancedLog foreign=AdvancedLogTest.start(g,"other",2000);
        p[19]=12; foreign.gear(2010,p); foreign.poll(2012,EMPTY,-1,0,0);
        g.stop(2020,GearFeedback.End.USER);
        require(!g.text().contains("\nshift,") && g.text().contains("\nselector12_callbacks=\n"),"no raw offsets or false negative on unknown build");
    }
}

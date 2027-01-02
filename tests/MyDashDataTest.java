package one.ndash;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.MyDashLayout.Gauge.*;

public final class MyDashDataTest {
    private static void check(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private static void near(float a, float b) { check(Math.abs(a-b)<.001f, a+" != "+b); }
    private static void missing(float v) { check(Float.isNaN(v), "Expected unavailable, got " + v); }
    private static final Frame NONE = PerformanceTelemetry.vehicleUnavailable();
    private static Frame sample(float speed, float rpm, float boost, float lat, float longitudinal) {
        return Frame.fromValues(new Metric[]{Metric.SPEED, Metric.RPM, Metric.BOOST, Metric.G_LATERAL, Metric.G_LONGITUDINAL},
                new float[]{speed,rpm,boost,lat,longitudinal});
    }
    private static void qualifierBeforeFold() throws Exception {
        // The Android caller must not erase agreement before the graph-capable views see it.
        String activity = new String(Files.readAllBytes(java.nio.file.Paths.get(
                "ndash/src/main/java/one/ndash/NDashActivity.java")), java.nio.charset.StandardCharsets.UTF_8);
        int sample = activity.indexOf("engine.dctPreview(now, legacy, previewReceipt)");
        int fold = activity.indexOf("selector.label.equals(preview.label)", sample);
        for (String page : new String[]{"live", "track"}) {
            String call = page + ".previewSelector(preview);";
            int route = activity.indexOf(call, sample);
            check(sample >= 0 && route > sample && route < fold && route == activity.lastIndexOf(call),
                    page + " lost DCT qualification before graph agreement");
        }
        MyDashData data = new MyDashData(new DashboardUnits());
        for (Sample preview : new Sample[]{Sample.PARK, Sample.REVERSE, Sample.NEUTRAL, Sample.DRIVE, Sample.M3}) {
            Readout main = preview.readout;
            data.update(NONE, TemperatureSamples.EMPTY, 100, MyDashData.displayedSelector(main, Sample.OFF));
            check(preview.readout.dctCaption().equals(data.title(DCT)), "same qualifier before and after fold: " + preview);
        }
        System.out.println("PASS: Street and Track get DCT qualification before the My Dash and log fold");
    }

    public static void main(String[] args) throws Exception {
        qualifierBeforeFold();
        automaticSelector();
        recordedSelector();
        recordedPaddles();
        DashboardUnits units = new DashboardUnits();
        MyDashData data = new MyDashData(units);
        missing(data.value(SPEED)); missing(data.high(BOOST)); missing(data.low(LAT_G));
        Frame a = sample(120,5000,12,-.6f,.8f);
        data.update(a,TemperatureSamples.EMPTY,1000,Readout.M3);
        near(data.value(COMBINED_G),1); near(data.value(DCT),6);
        check("M3".equals(data.number(DCT,data.value(DCT))) && "DCT target".equals(data.title(DCT)),"target semantics");
        data.update(sample(0,920,0,-.2f,-.1f),TemperatureSamples.EMPTY,1010,Readout.DRIVE);
        near(data.value(SPEED),0); near(data.high(SPEED),120); near(data.low(BOOST),0); near(data.high(BOOST),12);
        near(data.low(LAT_G),-.6f); near(data.high(LAT_G),-.2f); near(data.high(COMBINED_G),1);
        missing(data.value(LAT_G)); missing(data.value(LONG_G)); missing(data.value(COMBINED_G));
        near(data.pagePeaks.high(Metric.G_LATERAL),-.2f);
        data.update(sample(.01f,920,0,0,0),TemperatureSamples.EMPTY,1011,Readout.DRIVE);
        near(data.value(LAT_G),0); near(data.value(LONG_G),0); near(data.value(COMBINED_G),0);
        check("DCT selector".equals(data.title(DCT)) && "D".equals(data.number(DCT,data.value(DCT))),"selector caption");
        missing(data.high(DCT)); missing(data.low(DCT));
        data.update(NONE,TemperatureSamples.EMPTY,1160,Readout.UNAVAILABLE);
        missing(data.value(SPEED)); missing(data.value(RPM)); missing(data.value(COMBINED_G));missing(data.value(DCT));
        check("—".equals(data.number(DCT,data.value(DCT))),"missing DCT"); near(data.high(RPM),5000);
        long rev = data.revision(); units.set(Metric.SPEED,"MPH");
        data.update(NONE,TemperatureSamples.EMPTY,1170,Readout.UNAVAILABLE);
        check("75".equals(data.number(SPEED,data.high(SPEED))) && "mph".equals(data.unit(SPEED)) && data.revision()>rev,"peak in selected units");
        data.clearPeaks(); missing(data.high(SPEED)); missing(data.low(BOOST));
        Frame partial = Frame.fromValues(new Metric[]{Metric.G_LONGITUDINAL,Metric.RPM},new float[]{.5f,2000});
        data.update(partial,TemperatureSamples.EMPTY,1200,Readout.UNAVAILABLE);
        missing(data.value(COMBINED_G)); missing(data.high(COMBINED_G)); near(data.high(RPM),2000);
        Frame temps = Frame.fromValues(new Metric[]{Metric.OIL_TEMP,Metric.COOLANT_TEMP},new float[]{100,90});
        TemperatureSamples live = TemperatureSamples.EMPTY.accept(temps,1300);
        data.update(temps,live,1300,Readout.UNAVAILABLE); near(data.value(TEMP_DELTA),10);
        units.set(Metric.OIL_TEMP,"FAHRENHEIT"); data.update(temps,live,1350,Readout.UNAVAILABLE);
        check("18".equals(data.number(TEMP_DELTA,10)) && "°F".equals(data.unit(TEMP_DELTA)),"temperature difference excludes 32-degree offset");
        data.clearPeaks(); data.update(NONE,live,11300,Readout.UNAVAILABLE);
        near(data.value(OIL),100); check(data.held(OIL),"held must be marked"); missing(data.value(TEMP_DELTA));
        missing(data.high(TEMP_DELTA)); missing(data.high(OIL)); missing(data.history(OIL,data.count()-1));
        data.update(NONE,live,31300,Readout.UNAVAILABLE);missing(data.value(OIL));check(!data.held(OIL),"hold expired");
        data.disconnect(); check(data.count()==0,"no trace across reconnection");
        for (int i=0;i<55;i++) data.update(sample(i,1000,0,.3f,.4f),TemperatureSamples.EMPTY,32000+i*125,Readout.UNAVAILABLE);
        check(data.count()==48,"bounded trace"); near(data.history(SPEED,0),7); near(data.history(SPEED,47),54); near(data.history(COMBINED_G,4),.5f);
        data.update(NONE,TemperatureSamples.EMPTY,39000,Readout.UNAVAILABLE);
        missing(data.history(SPEED,data.count()-1)); missing(data.history(SPEED,-1));
        data.update(a,TemperatureSamples.EMPTY,60000,Readout.UNAVAILABLE);
        check(data.count()==1,"no connecting long gaps");near(data.history(SPEED,0),120);
        runs(data);
        System.out.println("PASS: My Dash automatic DCT display and V9 evidence, independent fresh/held/peak units, signed axes, derived and saved results, bounded history");
    }

    private static void automaticSelector() {
        MyDashData data = new MyDashData(new DashboardUnits());
        long now = 100;
        for (Sample preview : Sample.values()) {
            for (Readout main : Readout.values()) {
                Readout shown = MyDashData.displayedSelector(main, preview);
                data.update(NONE, TemperatureSamples.EMPTY, now++, shown);
                String expected = preview == Sample.OFF ? main.label : preview.label;
                String label = data.number(DCT, data.value(DCT));
                check(expected.equals(label), main + " with " + preview + ": expected " + expected + ", got " + label);
                boolean target = expected.matches("[MD][1-8]");
                check(shown.targetGear == target, "target semantics " + label);
                check((target ? "DCT target" : "DCT selector").equals(data.title(DCT)), "caption " + label);
                if ("—".equals(expected)) missing(data.value(DCT));
            }
        }
        missing(data.low(DCT)); missing(data.high(DCT)); missing(data.history(DCT, 0));
        check(!NONE.hasReadings(), "selector became a graph measurement");

        DctSelectorPreview automatic = new DctSelectorPreview();
        byte[] packet = new byte[41];
        packet[19] = 5; packet[38] = 8; packet[39] = 1;
        automatic.accept(packet, 200, automatic.parkSnapshot(), 200);
        check(MyDashData.displayedSelector(Readout.UNAVAILABLE, automatic.sample(201, Float.NaN)) == Readout.DRIVE,
                "automatic-only Drive");
        check(MyDashData.displayedSelector(Readout.REVERSE, automatic.sample(202, 1)) == Readout.UNAVAILABLE,
                "conflict must mask the legacy range");
        packet[19] = 8; packet[13] = packet[14] = 3;
        automatic.accept(packet, 210, automatic.parkSnapshot(), 210);
        check(MyDashData.displayedSelector(Readout.DRIVE, automatic.sample(211, 3)) == Readout.M3,
                "fresh target over legacy Drive");
        check(MyDashData.displayedSelector(Readout.DRIVE, automatic.sample(710, 3)) == Readout.UNAVAILABLE,
                "expired target must not fall through to Drive");
    }

    private static void recordedSelector() {
        GearFeedback feedback = new GearFeedback();
        check(feedback.advancedScope() == null, "no implicit capture");
        AdvancedLog log = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "other", "other", 100);
        MyDashData data = new MyDashData(new DashboardUnits());
        ConfirmedDctSelector main = new ConfirmedDctSelector(false);
        ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
        DctSelectorPreview automatic = new DctSelectorPreview();
        byte[] packet = new byte[41];
        packet[19] = 8; packet[38] = 8; packet[39] = 1; packet[13] = packet[14] = 3;
        automatic.accept(packet, 200, automatic.parkSnapshot(), 200);
        log.gear(200, packet);
        Frame drive = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{3});
        float legacy = drive.get(Metric.GEAR_SELECTOR);
        Readout selector = main.dashboardReadout(210, legacy, true, false, mainReceipt);
        Sample preview = automatic.sample(210, legacy, previewReceipt);
        data.update(drive, TemperatureSamples.EMPTY, 210, MyDashData.displayedSelector(selector, preview));
        String label = data.number(DCT, data.value(DCT));
        check(selector == Readout.DRIVE && "M3".equals(label), "M3 must win over legacy D");
        near(drive.get(Metric.GEAR_SELECTOR), 3); // Graphs and drive logs retain the original measurement.
        log.display(210, selector, preview, 205, mainReceipt, previewReceipt);
        log.poll(220, drive, 205, legacy, 0);
        log.poll(700, drive, 695, legacy, 0); // Render and legacy D still fresh, automatic receipt just expired.
        feedback.stop(710, GearFeedback.End.USER);
        String report = feedback.text();
        String[] rows = report.split("\npoll,");
        check(AdvancedLog.isV9(report) && AdvancedLog.complete(report) && rows.length == 3, "V9 report");
        check(rows[1].split("\n")[0].endsWith(",10," + label + ",M,3,automatic"), "record the displayed target, not D");
        check(rows[2].split("\n")[0].endsWith(",,,,,"), "legacy D renewed the expired target");
        check(report.contains("# display_* = sampled Street/Track or configured My Dash"), "V9 caption omits My Dash");
    }

    private static void recordedPaddles() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "other", "other", 0);
        ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        DctSelectorPreview auto = new DctSelectorPreview();
        MyDashData data = new MyDashData(new DashboardUnits());
        Frame drive = Frame.fromValues(new Metric[]{Metric.GEAR_SELECTOR}, new float[]{3});
        byte[] packet = new byte[41];
        packet[19] = 5; packet[38] = 8; packet[39] = 1;
        auto.accept(packet, 10, auto.parkSnapshot(), 10);
        log.gear(10, packet);
        packet[19] = 12;
        for (int gear = 1; gear <= 8; gear++) {
            long at = gear * 250L;
            packet[13] = packet[14] = (byte) gear;
            auto.accept(packet, at, auto.parkSnapshot(), at);
            log.gear(at, packet);
            Sample preview = auto.sample(at + 5, 3, receipt);
            data.update(drive, TemperatureSamples.EMPTY, at + 5, MyDashData.displayedSelector(Readout.DRIVE, preview));
            check(("D" + gear).equals(data.number(DCT, data.value(DCT))) && "DCT target".equals(data.title(DCT)),
                    "My Dash paddle target " + gear);
            log.display(at + 5, Readout.DRIVE, preview, at, main, receipt);
            log.poll(at + 10, drive, at, 3, 0);
        }
        log.hideDisplay();
        log.poll(2260, drive, 2250, 3, 0); // Hidden, though the last target is fresh.
        log.display(2499, Readout.DRIVE, auto.sample(2499, 3, receipt), 2499, main, receipt);
        log.poll(2510, drive, 2509, 3, 0); // A redraw and a fresh legacy D cannot renew the target.
        feedback.stop(2520, GearFeedback.End.USER);
        String report = feedback.text();
        String[] polls = report.split("\npoll,"), checks = report.split("\nselector_check,");
        check(AdvancedLog.complete(report) && polls.length == 11 && checks.length == polls.length,
                "V9 paired paddle observations");
        for (int i = 1; i < polls.length; i++) {
            String row = polls[i].split("\n", 2)[0];
            String[] evidence = checks[i].split("\n", 2)[0].split(",", -1);
            String expected = i <= 8 ? ",5,D" + i + ",D," + i + ",automatic" : ",,,,,";
            check(row.endsWith(expected), "expected " + expected + " in " + row);
            check(evidence[9].equals(i <= 8 ? "D" + i : ""), "same eligible label in both tables");
            for (int k = 4; k <= 8; k++) check(evidence[k].isEmpty(), "unmatched layout leaked a raw offset");
        }
        check(!report.contains("\nshift,") && report.contains("\ndisplay_rows=8\n"), "display is not raw evidence");
        near(drive.get(Metric.GEAR_SELECTOR), 3);
        missing(data.high(DCT)); missing(data.history(DCT, 0));
    }

    private static void runs(MyDashData data) throws Exception {
        File dir = Files.createTempDirectory("mdash-results").toFile();
        try {
            String[] names = {"101-KMH_100-5460","102-KMH_100-6200","103-MPH_60-5240","104-MILE_8-8743-s1890-e8743-v1250",
                    "105-MILE_4-13920-s2110-e8940-v1660","106-MILE_4-14000-s2200-e9000-v1640"};
            for (String name : names) save(dir,name);
            List<RunHistory.Entry> entries = RunHistory.list(dir);
            check(entries.size()==names.length,"actual run index");data.runs(entries);data.clearPeaks(); data.disconnect();
            check("5.46".equals(data.number(BEST_100,data.value(BEST_100))),"best time at hundredth precision");
            near(data.value(LAST_100),6.2f);near(data.value(BEST_100),5.46f);near(data.value(LAST_60),5.24f);near(data.value(BEST_60),5.24f);
            near(data.value(LAST_60FT),2.2f);near(data.value(LAST_EIGHTH),8.743f);near(data.value(LAST_QUARTER),14);near(data.value(BEST_QUARTER),13.92f);
            near(data.value(FINISH_QUARTER),164);missing(data.high(BEST_100));
            check("mph".equals(data.unit(FINISH_QUARTER))&&"s".equals(data.unit(LAST_QUARTER)),"finish units");
            save(dir,"107-MILE_4-14100"); data.runs(RunHistory.list(dir)); near(data.value(LAST_QUARTER),14.1f);
            missing(data.value(FINISH_QUARTER)); missing(data.value(LAST_60FT));
            data.runs(Collections.<RunHistory.Entry>emptyList()); missing(data.value(LAST_100));missing(data.value(BEST_QUARTER));
        } finally {
            for (File f : dir.listFiles()) Files.delete(f.toPath());
            Files.delete(dir.toPath());
        }
    }
    private static void save(File directory, String fields) throws Exception {
        try(FileOutputStream out = new FileOutputStream(new File(directory,"NDash-run-"+fields+"-0123456789abcdef0123456789abcdef.csv"))) { out.write(1); }
    }
}
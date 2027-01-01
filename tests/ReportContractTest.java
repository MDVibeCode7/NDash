package one.ndash;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/** Drives the real released logger before testing the V10 writer and review slot. */
public final class ReportContractTest {
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static String base() {
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "wp_daudioplus_jsn_ca", "fixture.v9", 1000,
                "one.ndash", 1, GearFeedback.Transmission.UNSPECIFIED,
                new UnifiedEvidence.Device("wp_daudioplus", "wp_daudioplus_jsn_ca", "4.4.2", 19));
        require(log != null, "the V9 logger must actually start");
        log.poll(1250, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        feedback.stop(2100, GearFeedback.End.USER);
        String text = feedback.text();
        require(AdvancedLog.complete(text), "real V9 writer positive control must validate");
        require(text.contains("\nrows=1\n") && text.contains("gear_evidence=length_only"), "real V9 evidence missing");
        return text;
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        require(dir.isDirectory(), "owned scratch directory missing");
        String legacy = base();
        Class<?> extension, report;
        try {
            extension = Class.forName("one.ndash.ListenerEvidence");
            report = Class.forName("one.ndash.DiagReport");
        } catch (ClassNotFoundException absent) {
            throw new AssertionError("V10 writer absent: V9 is not a V10 diagnostic report", absent);
        }
        Constructor<?> factory = extension.getDeclaredConstructor(long.class);
        factory.setAccessible(true);
        Object e = factory.newInstance(1000L);
        Class<?> feed = Class.forName("one.ndash.ListenerEvidence$Feed");
        Class<?> state = Class.forName("one.ndash.ListenerEvidence$State");
        Method mark = extension.getDeclaredMethod("state", feed, state); mark.setAccessible(true);
        Method receive = extension.getDeclaredMethod("receive", feed, String.class, long.class, Integer.class, Integer.class); receive.setAccessible(true);
        Method seal = extension.getDeclaredMethod("seal", long.class); seal.setAccessible(true);
        Object bcm = constant(feed, "BCM"), cluster = constant(feed, "CLUSTER");
        mark.invoke(e, bcm, constant(state, "LISTENING"));
        mark.invoke(e, cluster, constant(state, "DISCOVERED_ONLY"));
        mark.invoke(e, constant(feed, "MICOM"), constant(state, "DENIED"));
        receive.invoke(e, bcm, "onGearStatusInfoChanged", 1000L, 555, 556); // tied to consent: reject
        receive.invoke(e, bcm, "onGearStatusInfoChanged", 1810L, 4, 2);
        receive.invoke(e, bcm, "onDriveModeChanged", 1700L, 3, null); // overtaken receive: sort by local time
        receive.invoke(e, bcm, "onSpeedChanged", 1800L, null, null); // known telemetry metadata
        receive.invoke(e, bcm, "onContactsChanged", 1900L, 123, 456); // irrelevant callback: no names or payload
        Object extra = seal.invoke(e, 2100L);
        receive.invoke(e, bcm, "onGearStatusInfoChanged", 2080L, 777, 778); // queued across stop: reject
        Method finish = report.getDeclaredMethod("finish", String.class, extra.getClass(), String.class); finish.setAccessible(true);
        Method complete = report.getDeclaredMethod("complete", String.class); complete.setAccessible(true);
        Method v9Core = report.getDeclaredMethod("v9Core", String.class); v9Core.setAccessible(true);
        String v10 = (String) finish.invoke(null, legacy, extra, "feature_discovery");
        require(v10.startsWith("NDash Advanced Log v10\n") && v10.endsWith("# end advanced v10\n"), "V10 needs an independent version marker");
        require(legacy.equals(v9Core.invoke(null, v10)), "V10 must preserve every byte of the V9 core");
        require((Boolean) complete.invoke(null, v10), "complete V10 rejected");
        require(AdvancedLog.isV10(v10) && !AdvancedLog.isV9(v10) && AdvancedLog.isUnified(v10)
                && AdvancedLog.hasHistory(v10) && AdvancedLog.complete(v10), "regular V10 review routing");
        String summary = AdvancedLog.summary(v10);
        require(summary.contains("V10") && summary.contains("Look for new signals") && summary.contains("3 listener events")
                && summary.contains("Deep discovery") && summary.contains("Zero selector at raw speed > 0"),
                "V10 review must keep V9 comparison and show the captured purpose and listener counts");
        require(AdvancedLog.isV9(legacy) && !AdvancedLog.isV10(legacy) && AdvancedLog.complete(legacy)
                && AdvancedLog.summary(legacy).contains("V9"), "older review remains V9");
        require(v10.contains("diagnostic_purpose=feature_discovery\n"), "chosen purpose missing");
        require(v10.contains("diag_feed,bcm,RECEIVING") && v10.contains("diag_feed,cluster,DISCOVERED_ONLY") && v10.contains("diag_feed,micom,DENIED"), "feed outcomes must stay distinct");
        require(v10.contains("diag_event,bcm,810,onGearStatusInfoChanged,4,2\n"), "both unlabeled gear arguments must be present");
        require(v10.contains("diag_event,bcm,800,onSpeedChanged,,\n"), "unknown payload should be metadata only");
        require(v10.indexOf("diag_event,bcm,700,onDriveModeChanged") < v10.indexOf("diag_event,bcm,810,"), "events must use elapsed receipt time");
        require(!v10.contains("onContactsChanged") && !v10.contains(",555,556") && !v10.contains(",777,778"), "privacy or consent boundary crossed");
        String end = "# end advanced v10\n";
        for (String bad : new String[] {legacy, v10.substring(0,v10.length()-end.length()),
                legacy.replace("Log v9", "Log v10").replace("end advanced v9", "end advanced v10"),
                v10.replace("app_package=one.ndash", "app_package=other.app"),
                v10.replace("capture_rule=independent_park", "capture_rule=manual_stopped"),
                v10.replace("capture_rule=", "capture_rule=manual_stopped\ncapture_rule="),
                v10.replace("capture_rule=", "diagnostic_purpose=issue\ncapture_rule="),
                v10.replace(end, "\ndiag_event,bcm,850,onGearStatusInfoChanged,3,4\n" + end),
                v10.replace("diag_event,bcm,810,", "diag_event,bcm,999999,"),
                v10.replace("800,onSpeedChanged,,", "800,onSpeedChanged,2,3"),
                v10.replace("810,onGearStatusInfoChanged,4,2", "810,onGearStatusInfoChanged,4,"),
                v10.replace("diag_feed,cluster,DISCOVERED_ONLY", "diag_feed,cluster,LISTENING"),
                v10.replace("# diag_event,", "# unknown,"), v10.replace("\nrows=1\n", "\nrows=4122\n")}) {
            require(!(Boolean) complete.invoke(null, bad), "partial, inconsistent or relabeled report accepted");
        }
        GearReportStore store = new GearReportStore(dir);
        require(store.load() == null, "test directory must begin empty");
        store.save(v10);
        require(v10.equals(new GearReportStore(dir).load()), "V10 must survive reopen byte-for-byte");
        String different = v10.replace("feature_discovery\n", "issue\n");
        try { store.save(different); throw new AssertionError("new report unexpectedly replaced saved report"); }
        catch (IOException expected) { require(v10.equals(store.load()), "cannot damage the previous report"); }
        store.discard(); require(store.load() == null, "explicit discard failed");

        Object stress = factory.newInstance(1000L);
        mark.invoke(stress, bcm, constant(state, "LISTENING"));
        for (int i = 0; i < 1400; i++) receive.invoke(stress, bcm, "onSpeedChanged", 1010L + i / 2, null, null);
        receive.invoke(stress, bcm, "onGearStatusInfoChanged", 1800L, 2, 5);
        receive.invoke(stress, bcm, "onBatteryPreconditioning", 1900L, null, null);
        String bounded = (String) finish.invoke(null, legacy, seal.invoke(stress, 2100L), "issue");
        require((Boolean) complete.invoke(null, bounded) && bounded.contains("diag_event,bcm,800,onGearStatusInfoChanged,2,5"), "metadata cap starved gear evidence");
        require(bounded.contains("diag_event,bcm,900,onBatteryPreconditioning,,"), "an early chatty callback hid the first receipt of a late signal");
        Object disconnected = factory.newInstance(1000L);
        mark.invoke(disconnected, bcm, constant(state, "LISTENING"));
        receive.invoke(disconnected,bcm,"onGearStatusInfoChanged",1600L,3,4);
        mark.invoke(disconnected,bcm,constant(state,"UNAVAILABLE"));
        String lost = (String) finish.invoke(null,legacy,seal.invoke(disconnected,2100L),"issue");
        require((Boolean) complete.invoke(null,lost) && lost.contains("diag_feed,bcm,UNAVAILABLE,1,0"), "feed loss must not ruin prior receipts");
        require(bounded.getBytes(StandardCharsets.UTF_8).length < v10.length()+65536, "diagnostic extension unbounded");
        require(bounded.contains("diag_event_omitted="), "missing omission count");
        System.out.println("PASS V10 exact V9 core, real report store, consent and capture bounds, parser and privacy controls");
    }

    private static Object constant(Class<?> type, String name) {
        for (Object e : type.getEnumConstants()) if (e.toString().toUpperCase(Locale.ROOT).equals(name)) return e;
        throw new AssertionError("missing enum value " + name);
    }
}

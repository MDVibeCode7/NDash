package one.ndash;

import java.lang.reflect.Method;
import one.ndash.PerformanceTelemetry.Frame;
import static one.ndash.NDashSettingsTest.require;

/** Regular capture lifecycle: the extension must be attached at consent, not at manual export. */
public final class AdvancedV10Test {
    private static final VehicleProfile DESCRIPTION = new VehicleProfile("2021", "Hyundai", "Veloster N", "manual", "2.0T");
    private static final UnifiedEvidence.Device DEVICE = new UnifiedEvidence.Device("fixture", "fixture_local", "4.4.2", 19);

    private static AdvancedLog start(GearFeedback session, GearFeedback.Transmission choice,
                                     DiagReport.Purpose purpose, VehicleProfile vehicle) throws Exception {
        Method begin;
        try {
            begin = GearFeedback.class.getDeclaredMethod("startAdvanced", OctaneEvidence.Phase.class,
                    OctaneEvidence.DriveModeNote.class, OctaneEvidence.CalibrationNote.class, String.class,
                    String.class, long.class, String.class, int.class, GearFeedback.Transmission.class,
                    UnifiedEvidence.Device.class, DiagReport.Purpose.class, VehicleProfile.class);
        } catch (NoSuchMethodException missing) {
            throw new AssertionError("Regular recorder cannot bind V10 purpose and vehicle to the consented capture", missing);
        }
        return (AdvancedLog)begin.invoke(session, OctaneEvidence.Phase.BEFORE_REFUEL, OctaneEvidence.DriveModeNote.N,
                OctaneEvidence.CalibrationNote.TUNED, "other", "fixture", 100L, "one.ndash", 77, choice, DEVICE, purpose, vehicle);
    }

    private static void populate(AdvancedLog log) {
        Frame frame = PerformanceTelemetry.vehicleUnavailable();
        log.mode(108, 1, 3, false);
        log.gear(119, new byte[41]);
        log.poll(370, frame, -1, Float.NaN, Float.NaN);
    }

    public static void main(String[] args) throws Exception {
        GearFeedback session = new GearFeedback();
        GearFeedback.Transmission auto = GearFeedback.Transmission.DCT, manual = GearFeedback.Transmission.MANUAL;
        AdvancedLog before = session.startAdvanced(OctaneEvidence.Phase.BEFORE_REFUEL, OctaneEvidence.DriveModeNote.N,
                OctaneEvidence.CalibrationNote.TUNED, "other", "fixture", 100, "one.ndash", 77, auto, DEVICE);
        populate(before);
        session.stop(420, GearFeedback.End.BACKGROUND);
        String legacy = session.text();
        require(AdvancedLog.isV9(legacy) && GearReportStore.complete(legacy), "V9 control failed");
        session.discard();
        DiagReport.Purpose issue = DiagReport.Purpose.ISSUE;
        AdvancedLog capture = start(session, auto, DiagReport.Purpose.DISCOVERY, DESCRIPTION);
        require(capture != null && capture == session.advancedScope() && !capture.manual(), "profile must not select the manual path");
        require(start(session, manual, issue, VehicleProfile.EMPTY) == null, "second capture while active");
        populate(capture);
        capture.seal();
        capture.gear(400, new byte[41]);
        session.stop(420, GearFeedback.End.BACKGROUND);
        String report = session.text();
        require(AdvancedLog.isV10(report) && GearReportStore.complete(report) && legacy.equals(DiagReport.v9Core(report)),
                "V10 background stop lost the exact V9 core");
        require(report.contains("\napp_package=one.ndash\napp_build=77\n") && report.contains("\nstop=background\n")
                && report.contains("\nrefuel_context=before_refuel\ntester_drive_mode=n\ntester_calibration=tuned\n")
                && report.contains("\ngear_evidence=length_only\n") && report.contains("\ndiagnostic_purpose=feature_discovery\n")
                && report.contains(DESCRIPTION.reportBlock()) && !AdvancedLog.manualReport(report)
                && AdvancedLog.history(report).equals(AdvancedLog.history(legacy)), "notes, raw guard, rule, identity or history changed");
        require(start(session, manual, issue, VehicleProfile.EMPTY) == null && session.text() == report, "unreviewed report replaced");
        session.discard();
        session.restore(legacy);
        require(start(session, manual, issue, VehicleProfile.EMPTY) == null && session.text() == legacy, "legacy slot overwritten");
        session.discard();
        require(start(session, auto, null, DESCRIPTION) == null && start(session, auto, issue, null) == null
                && !session.active(), "missing V10 options must not fall back to V9");
        VehicleProfile dct = new VehicleProfile("", "", "", "dct", "");
        require(start(session, manual, issue, dct).manual(), "independent clutch-pedal consent");
        session.pollAdvanced(100 + AdvancedLog.LIMIT_MS, PerformanceTelemetry.vehicleUnavailable(), -1, 0, 0);
        String limit = session.text();
        require(!session.active() && session.advancedScope() == null && DiagReport.complete(limit) && AdvancedLog.manualReport(limit)
                && limit.contains("\nstop=time_limit\n") && limit.contains("\ndiagnostic_purpose=issue\n") && limit.contains(dct.reportBlock())
                && !limit.contains("Veloster N"), "manual time-limit output, stopped gate or stale owner details");
        session.discard();
        AdvancedLog full = start(session, auto, issue, VehicleProfile.EMPTY);
        for (int i = 0; i < AdvancedLog.MODE_LIMIT; ++i) full.mode(101 + i, 5, 1, false);
        session.tick(102 + AdvancedLog.MODE_LIMIT);
        require(!session.active() && DiagReport.complete(session.text()) && session.text().contains("\nstop=row_limit\n")
                && !session.text().contains("owner_vehicle_"), "row-limit capture not sealed, profile leaked or V9 fallback");
        System.out.println("PASS V10 consent, exact V9 core and notes, single slot, independent manual rule, row/time/background stops");
    }
}

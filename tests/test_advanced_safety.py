"""Port of the V10 safety contract to regular NDash's existing action gates and private report slot."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
java = root / 'ndash/src/main/java/one/ndash'
activity = (java / 'NDashActivity.java').read_text()
share = (java / 'LookSharePanel.java').read_text()


def member(text, signature):
    assert text.count(signature) == 1, signature
    at = text.index(signature)
    end = text.index('\n', at)
    if not text[at:end].endswith('}'):
        end = text.index('\n    }', at) + 6
    return text[at:end]


# Use actual Activity decisions and the worker lease. Only the window, queue and inputs are stand-ins.
gates = '\n'.join(member(activity, '    private ' + signature + '(') for signature in (
    'boolean gearControlsAllowed', 'boolean manualTestControlsAllowed', 'long currentManualStoppedAt',
    'boolean freshAdvancedPark', 'boolean requireAdvancedPark', 'boolean requireAdvancedSafety',
    'boolean canStartAdvanced', 'static boolean manualReport', 'boolean reportControlsAllowed',
    'void updateAdvancedPark', 'void updateAdvancedStopped', 'void revokeAdvancedSafety', 'long safetyGeneration',
    'FactoryTelemetryFeed.SelectorBatteryDetails v10Round', 'boolean updateV10Safety', 'void revokeV10Safety',
    'boolean v10AutomaticDetected', 'void checkV10Transmission',
    'boolean v10Stopped', 'GearUsbExport.SaveGuard reportGuard', 'boolean advancedReview',
    'void openGearReview', 'void leaveAdvancedReview', 'void storeFinishedGearReport',
    'long factoryParkObservedAt', 'long dctParkFromCurrentPoll', 'void onEngineUpdate',
    'boolean canDiscardGearReport', 'void confirmDiscardGearReport'))
poll = member(activity, '    private void onFactoryReading(')
classification = poll[poll.index('        long parkObservedAt ='):poll.index('        // Publish the lease change')]
renew = poll[poll.index('        boolean samePark = continuousPark'):poll.index('        // Reuse the delivered round')]
capture_round = poll[poll.index('        if (capture != null && capture.survey != null)'):poll.index('        // A second poll can restore Park')]
assert poll.index('updateV10Safety(now)') < poll.index('checkV10Transmission();') < poll.index('gearFeedback.factoryObservation.begin(')
assert poll.index('gearFeedback.factoryObservation.begin(') < poll.index('AdvancedLog capture = gearFeedback.advancedScope();')
lease = member(share, '    static final class UsbRequest implements')
for boundary in ('void onPause()', 'if (page == Page.GEAR_REVIEW && next != Page.GEAR_REVIEW)'):
    assert 'revokeAdvancedSafety();' in activity.split(boundary, 1)[1].split('\n    }', 1)[0]

harness = r"""package one.ndash;
import java.io.File;
import java.io.IOException;
import android.os.SystemClock;
import static android.os.SystemClock.ms;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

public final class SafetyContractTest {
    static class LookSharePanel {
""" + lease + r"""
    }
    static class FactoryTelemetryFeed {
        enum Status { LIVE, WAITING }
        static class SelectorBatteryDetails {
            long observedAt; Frame frame;
            FactoryGetter.Sample park, battery = FactoryGetter.Sample.only(FactoryGetter.Status.NOT_SEEN), selector = battery;
            FactoryGetter.Status pedal = FactoryGetter.Status.NOT_SEEN, brake = pedal, steering = pedal;
        }
        final SelectorBatteryDetails details = new SelectorBatteryDetails();
        SelectorBatteryDetails selectorBatteryDetails(long now) { return details; }
    }
    final FactoryTelemetryFeed car = new FactoryTelemetryFeed();
    static class Engine {
        boolean detected;
        boolean automaticDetected() { return detected; }
    }
    final Engine engine = new Engine();
    boolean automaticSeen;
    FactoryTelemetryFeed.Status carStatus = FactoryTelemetryFeed.Status.LIVE;
    Frame hscan = PerformanceTelemetry.vehicleUnavailable();
    long factorySpeedAt = -1, gearSpeedAt = -1, parkGeneration, stoppedGeneration, lastManualStoppedAt = -1;
    long v10At = -1, v10Generation, lastLabParkAt = -1;
    boolean v10Park, v10Automatic, reviewManual;
    LookSharePanel.UsbRequest v10Review;
    SupportAttachments attachments;
    int gearPreviewPage;
    boolean foreground = true, documentBusy, gearLastMoving, gearWriting, gearLoading, gearStored, advancedUsbManual;
    LookSharePanel.UsbRequest advancedUsb;
    enum Page { ADVANCED, GEAR_REVIEW, DASH, CHANGES }
    Page changesBack = Page.DASH;
    // The extracted callback also handles the unrelated update notice. Never simulate its authorization.
    boolean changeLogsAllowed(long now) { throw new AssertionError("Unexpected Change Logs in Advanced"); }
    Page page = Page.ADVANCED, gearReviewBack = Page.ADVANCED;
    GearFeedback gearFeedback = new GearFeedback();
    GearReportStore gearStore;
    String gearStoreError = "", gearNotice;
    GearFeedback.Preview gearPreview;
    void toast(String message) {} void showGearNotice(String notice) {} void refreshGearTools() {}
    void requestRefresh() {}
    ListenerEvidence.State hscanState(FactoryTelemetryFeed.Status status) { return ListenerEvidence.State.LISTENING; }
    boolean isDestroyed() { return false; }
    void move(Page target) { page = target; }
    SafetyContractTest dialog, ui = this, REPORT_FILES = this;
    Runnable pending;
    void execute(Runnable work) { check(pending == null, "overlap"); pending = work; }
    void post(Runnable work) { work.run(); }
    SafetyContractTest dialogBuilder() { return this; }
    SafetyContractTest setTitle(String value) { return this; }
    SafetyContractTest setMessage(String value) { return this; }
    interface Tap { void handle(SafetyContractTest window, int which); }
    Tap positive;
    SafetyContractTest setPositiveButton(String label, Tap tap) { positive = tap; return this; }
    SafetyContractTest setNegativeButton(String label, Tap tap) { return this; }
    void showDialog(SafetyContractTest window) { dialog = window; }
    boolean isShowing() { return true; }
    static void check(boolean ok, String detail) { if (!ok) throw new AssertionError(detail); }
""" + gates + r"""
    private int park;
    public int getPark() { return park; }
    private void sample(long now, float speed, boolean parked) {
        sample(now, speed, parked, 0, true);
    }
    private void sample(long now, float speed, boolean parked, float range, boolean paired) {
        ms = factorySpeedAt = now;
        park = parked ? 1 : 0;
        car.details.observedAt = now;
        car.details.park = FactoryGetter.bindInt(getClass(), "getPark").read(this, now);
        hscan = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{speed, range});
        car.details.frame = paired ? hscan : PerformanceTelemetry.vehicleUnavailable();
""" + classification + r"""
        updateV10Safety(now);
""" + renew + r"""
        gearSpeedAt = now;
        gearLastMoving = speed > 0.5f;
        lastLabParkAt = gearLastMoving ? -1 : parkedThisPollAt;
        AdvancedLog capture = gearFeedback.advancedScope();
        if (capture != null) {
            long speedObservedAt = factorySpeedAt;
            Frame readings = hscan;
            FactoryTelemetryFeed.Status status = carStatus;
            FactoryTelemetryFeed.SelectorBatteryDetails d = car.details;
""" + capture_round + r"""
    }
    private void exactZero(boolean manual) {
        sample(1000, 0, !manual);
        long consent = safetyGeneration(manual), dashboard = stoppedGeneration;
        sample(1050, .01f, !manual);
        check(!canStartAdvanced(manual, ms), "fractional motion offered V10 consent");
        check(!gearLastMoving && dashboard == stoppedGeneration && currentManualStoppedAt(ms) == ms,
                "V10 changed the dashboard stopped-speed policy");
        if (!manual) check(freshAdvancedPark(ms), "V10 changed legacy Park tolerance");
        sample(1100, 0, !manual);
        check(canStartAdvanced(manual, ms) && consent != safetyGeneration(manual), "fractional motion hidden by renewal");
        consent = safetyGeneration(manual);
        sample(1150, 0, !manual, 0, false);
        check(!canStartAdvanced(manual, ms), "unpaired frame accepted");
        sample(1200, 0, !manual);
        check(consent != safetyGeneration(manual), "unpaired frame hidden by renewal");
        check(canStartAdvanced(manual, ms), "new paired data must allow a new prompt");
        car.details.observedAt--;
        check(!canStartAdvanced(manual, ms), "same frame with a different observation time accepted");
    }
    private void opposition(String source) {
        sample(1000, 0, false, Float.NaN, true);
        check(canStartAdvanced(true, ms), "no automatic evidence yet");
        if (source.equals("detected")) engine.detected = true;
        if (source.equals("prior")) automaticSeen = true;
        if (source.equals("drive")) sample(1050, 0, false, 3, true);
        if (source.equals("rawPark")) sample(1050, 0, true, Float.NaN, true);
        check(!canStartAdvanced(true, ms) && !canStartAdvanced(false, ms), source + " authorized a capture");
        engine.detected = false;
        sample(1100, 0, false, Float.NaN, true);
        check(!canStartAdvanced(true, ms), source + " veto was forgotten");
        sample(1150, 0, true);
        check(!canStartAdvanced(true, ms) && canStartAdvanced(false, ms), "Park is not a manual stop");
    }
    private void closeManualCapture(File slot, boolean fromListener) throws IOException {
        gearStore = new GearReportStore(slot);
        sample(1000, 0, false, Float.NaN, true);
        check(canStartAdvanced(true, ms), "6MT setup");
        AdvancedLog capture = gearFeedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "fixture", "fixture", ms, "one.ndash", 1,
                GearFeedback.Transmission.MANUAL, UnifiedEvidence.Device.UNKNOWN, DiagReport.Purpose.ISSUE, VehicleProfile.EMPTY);
        sample(1100, 45, false, Float.NaN, true);
        check(gearFeedback.active() && !requireAdvancedSafety(true, ms, true), "moving must record, but not authorize Stop");
        if (fromListener) { ms = 1200; engine.detected = true; onEngineUpdate(); }
        else sample(1200, 46, false, 3, true);
        check(!gearFeedback.active() && gearWriting && pending != null, "opposition did not end and queue private save");
        pending.run();
        String report = gearStore.load();
        check(gearStored && DiagReport.complete(report) && report.equals(gearFeedback.text()), "private copy after opposition");
        check(report.contains("\nhscan_rounds=1\n") && report.contains("\ndiag_feed,hscan,RECEIVING,1,0\n"),
                "conflicting poll reached the log or survey");
        capture.survey.hscan(ListenerEvidence.State.LISTENING, 1300);
        check(capture.survey.evidence.retained() == 1, "receipt accepted after seal");
        gearStore.discard();
    }
    private void legacyReview(File slot, boolean manual) throws IOException {
        gearStore = new GearReportStore(slot);
        engine.detected = true;
        gearFeedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "fixture", "fixture", 1000, "one.ndash", 1,
                manual ? GearFeedback.Transmission.MANUAL : GearFeedback.Transmission.DCT, UnifiedEvidence.Device.UNKNOWN);
        sample(1100, .01f, !manual);
        check(gearFeedback.active(), "V10 veto stopped a V9 capture");
        gearFeedback.stop(ms, GearFeedback.End.USER);
        String report = gearFeedback.text();
        check(AdvancedLog.isV9(report) && reportControlsAllowed(report), "legacy threshold changed");
        gearStore.save(report);
        openGearReview(report);
        check(page == Page.GEAR_REVIEW && v10Review == null, "V9 review must use legacy rules");
        confirmDiscardGearReport();
        positive.handle(dialog, 1);
        sample(1500, .01f, !manual); ms = 1800;
        pending.run();
        check(gearStore.load() == null && gearFeedback.text() == null, "legacy lease stopped renewing");
    }
    private void run(File slot, boolean manual, String interruption) throws IOException {
        gearStore = new GearReportStore(slot);
        check(!canStartAdvanced(false, 1000), "no Park on startup");
        sample(1000, 0, false);
        check(!canStartAdvanced(false, ms) && canStartAdvanced(true, ms), "zero speed alone is not Park");
        sample(1100, 0, !manual);
        check(canStartAdvanced(manual, 1599) && !canStartAdvanced(manual, 1600), "500 ms expiry");
        long consent = safetyGeneration(manual);
        sample(1600, 0, !manual);
        check(consent != safetyGeneration(manual), "late renewal recovered stale consent");
        consent = safetyGeneration(manual);
        sample(1650, 5, false); sample(1700, 0, !manual);
        check(consent != safetyGeneration(manual), "motion between frames did not retire consent");
        foreground = false;
        check(!canStartAdvanced(manual, ms), "background start");
        foreground = true;
        gearFeedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "fixture", "fixture", 1000, "one.ndash", 1,
                manual ? GearFeedback.Transmission.MANUAL : GearFeedback.Transmission.UNSPECIFIED,
                UnifiedEvidence.Device.UNKNOWN, DiagReport.Purpose.ISSUE, VehicleProfile.EMPTY);
        gearFeedback.stop(ms, GearFeedback.End.USER);
        String report = gearFeedback.text();
        check(DiagReport.complete(report) && manualReport(report) == manual && reportControlsAllowed(report), "review rule");
        gearStore.save(report);
        openGearReview(report);
        check(page == Page.GEAR_REVIEW && v10Review != null, "V10 review lease missing");
        confirmDiscardGearReport();
        positive.handle(dialog, 1);
        check(documentBusy && pending != null, "real discard not queued");
        if (interruption.equals("motion")) { sample(1750, 8, false); sample(1800, 0, !manual); }
        if (interruption.equals("creep")) { sample(1750, .01f, !manual); sample(1800, 0, !manual); }
        if (interruption.equals("drive")) { sample(1750, 0, false, 3, true); sample(1800, 0, false); }
        if (interruption.equals("detected")) engine.detected = true;
        if (interruption.equals("pause")) { foreground = false; revokeAdvancedSafety(); }
        if (interruption.equals("depart")) { page = Page.ADVANCED; revokeAdvancedSafety(); }
        if (interruption.equals("expiry")) ms = 2200;
        if (interruption.equals("renew")) { sample(2100, 0, !manual); ms = 2450; }
        pending.run();
        check(!documentBusy, "worker completion missing");
        if (interruption.equals("renew")) check(gearStore.load() == null && gearFeedback.text() == null, "fresh renewal refused");
        else check(report.equals(gearStore.load()) && report.equals(gearFeedback.text()), "queued discard ignored " + interruption);
        gearStore.discard();
    }
    public static void main(String[] args) throws Exception {
        for (boolean manual : new boolean[]{false, true})
            for (String action : new String[]{"renew", "motion", "pause", "depart", "expiry"})
                new SafetyContractTest().run(new File(args[0]), manual, action);
        for (boolean manual : new boolean[]{false, true}) {
            new SafetyContractTest().exactZero(manual);
            new SafetyContractTest().run(new File(args[0]), manual, "creep");
            new SafetyContractTest().legacyReview(new File(args[0]), manual);
        }
        for (boolean listener : new boolean[]{false, true}) new SafetyContractTest().closeManualCapture(new File(args[0]), listener);
        for (String source : new String[]{"detected", "prior", "drive", "rawPark"}) new SafetyContractTest().opposition(source);
        for (String action : new String[]{"drive", "detected"}) new SafetyContractTest().run(new File(args[0]), true, action);
        System.out.println("PASS V10 regular Park and manual gates, time boundary, consent renewal, revoked queued discard");
        System.out.println("PASS V10 fractional motion, paired evidence, automatic veto and private seal; V9 renewal unchanged");
    }
}
"""

jdk = Path(os.environ['JAVA_HOME']) / 'bin' if os.environ.get('JAVA_HOME') else Path('')
(root / 'build').mkdir(exist_ok=True)
with tempfile.TemporaryDirectory(dir=root / 'build') as work:
    source = Path(work) / 'SafetyContractTest.java'
    source.write_text(harness)
    subprocess.run([str(jdk / 'javac'), '--release', '8', '-encoding', 'UTF-8', '-d', work, '-sourcepath',
                    'tests/receiver:ndash/src/main/java', str(source)], cwd=root, check=True)
    subprocess.run([str(jdk / 'java'), '-cp', work, 'one.ndash.SafetyContractTest', work], cwd=root, check=True)

package one.ndash;

import android.content.Context;
import android.os.Handler;
import com.hkmc.micom.NModeListener;
import one.ndash.ConfirmedDctSelector.Receipt;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.ListenerEvidence.Feed;
import one.ndash.ListenerEvidence.State;
import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.*;

/** The dashboard's existing listener, not a second or diagnostic-only registration. */
public final class AdvancedV10ReceiverTest {
    private static final GearFeedback feedback = new GearFeedback();
    private static final FactoryNModeFeed engine = new FactoryNModeFeed(new Context(), new Handler(), () -> {}, feedback);
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); }

    static final class Counter implements DiagSurvey.Subscription {
        int opens, closes;
        public void start(ClassLoader loader) { opens++; }
        public void close() { closes++; }
    }

    private static AdvancedLog consent(Counter subscription) {
        AdvancedLog log = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "other", "fixture", ms, "one.ndash", 77,
                GearFeedback.Transmission.UNSPECIFIED, UnifiedEvidence.Device.UNKNOWN, DiagReport.Purpose.ISSUE, VehicleProfile.EMPTY);
        check(log != null, "V10 not started");
        engine.noteListener(log);
        ClassLoader loader = AdvancedV10ReceiverTest.class.getClassLoader();
        log.survey.open(loader, subscription);
        log.survey.open(loader, subscription);
        check(subscription.opens == 1, "duplicate optional registration");
        log.survey.declarations(loader);
        return log;
    }

    private static byte[] selector(int code, int target) {
        byte[] packet = new byte[41];
        packet[19] = (byte)code; packet[13] = packet[14] = (byte)target;
        packet[38] = 8; packet[39] = 1;
        return packet;
    }

    public static void main(String[] args) throws Exception {
        ms = 1000;
        engine.start(); Handler.drain();
        NModeListener listener = current;
        check(calls == 1 && listener != null, "live listener positive control");
        listener.onOilCoolantTemperature(new byte[2]);
        Counter test = new Counter();
        ms = 1010;
        AdvancedLog log = consent(test);
        ListenerEvidence evidence = log.survey.evidence;
        check(current == listener && calls == 1, "starting capture replaced the dashboard listener");
        listener.onNAddInfoReceived(selector(5, 1));
        check(evidence.retained() == 0, "consent tick must be excluded");
        ms = 1020; listener.onNAddInfoReceived(selector(5, 1));
        check(evidence.status(Feed.N_MODE) == State.RECEIVING && evidence.retained() == 1,
                "existing N Mode callback missing from V10 passive evidence");
        ms = 1120; listener.onNAddInfoReceived(selector(12, 3));
        Receipt receipt = new Receipt();
        Sample shown = engine.dctPreview(ms, 3, receipt);
        check(shown == Sample.D3, "live DCT paddle not preserved");
        log.display(ms, Readout.DRIVE, shown, ms, new Receipt(), receipt);
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), ms, 3, 0);
        ms++; listener.onOilCoolantTemperature(new byte[2]);
        ms++; listener.onPowerTorqueTurboBoostReceived(new byte[8]);
        ms++; listener.onGForceDataReceived(new byte[7]);
        ms++; listener.onIndividualDriveModeChanged(null);
        String[] extra = {"onSpeedTempUnitTempReceived", "onNModeZeroSpeedChanged", "onNewMyDriveModeReceived"};
        for (String name : extra) {
            ms++;
            NModeListener.class.getMethod(name, byte[].class).invoke(listener, new byte[]{88, 89, 90});
        }
        log.survey.hscan(State.LISTENING, 1010);
        log.survey.hscan(State.LISTENING, 1110);
        int before = evidence.retained();
        check(before == 10, "all allowed receipts, no duplicate/tied observations: " + before);
        ms++; engine.restart(null, true); Handler.drain();
        check(current != listener && current != null && calls == 2, "ordinary manual reconnect only");
        ms++; listener.onOilCoolantTemperature(null);
        check(evidence.retained() == before, "retired listener entered survey");
        current.onOilCoolantTemperature(null);
        check(evidence.retained() == before + 1, "replacement listener lost survey");
        log.seal();
        ms++; current.onNAddInfoReceived(selector(5, 4));
        log.survey.hscan(State.DENIED, ms);
        check(evidence.retained() == before + 1 && test.closes == 1, "pause seal accepted late metadata or left BCM active");
        feedback.stop(ms, GearFeedback.End.BACKGROUND);
        String report = feedback.text();
        check(DiagReport.complete(report) && report.contains("\ndisplay_rows=1\n") && report.contains(",D3,D,3,automatic\n")
                && report.contains("\ngear_evidence=length_only\n"), "V10 DCT display or raw isolation");
        check(report.contains("\ndiag_event,hscan,100,factoryRound,,\n") && report.contains("\ndiag_feed,hscan,RECEIVING,1,0\n")
                && report.contains("\ndiag_feed,n_mode,RECEIVING,10,0\n") && report.contains("\ndiag_feed,cluster,UNAVAILABLE,0,0\n")
                && report.contains("\ndiag_feed,micom,UNAVAILABLE,0,0\n"), "unavailable declarations and actual receipts");
        for (String name : extra) check(report.contains("," + name + ",,\n"), "metadata only: " + name);
        log.survey.open(AdvancedV10ReceiverTest.class.getClassLoader(), test);
        check(test.opens == 1 && test.closes == 1, "sealed capture reopened or closed twice");
        feedback.discard();
        for (boolean discard : new boolean[]{false, true}) {
            Counter next = new Counter();
            ms++; AdvancedLog active = consent(next);
            check(active.survey.evidence.retained() == 0 && calls == 2, "capture history leaked or listener duplicated");
            if (discard) feedback.discard();
            else {
                ms += AdvancedLog.LIMIT_MS;
                feedback.tick(ms);
                check(DiagReport.complete(feedback.text()) && feedback.text().contains("\ndiag_feed,n_mode,LISTENING,0,0\n"),
                        "time limit with a silent listener");
                feedback.discard();
            }
            check(next.closes == 1 && current != null, "cleanup must release only the survey");
        }
        denied = true;
        engine.restart(null, true); Handler.drain();
        check(current == null, "denial fixture");
        ms++; consent(new Counter());
        feedback.stop(++ms, GearFeedback.End.USER);
        check(DiagReport.complete(feedback.text()) && feedback.text().contains("\ndiag_feed,n_mode,DENIED,0,0\n"), "denied is not silent");
        engine.close(); Handler.drain();
        System.out.println("PASS V10 shared N Mode listener, metadata, HSCAN, retained DCT display, reconnect, denial and stop cleanup");
    }
}

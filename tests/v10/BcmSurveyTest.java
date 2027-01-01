package one.ndash;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ServiceManager;
import android.os.SystemClock;
import com.hkmc.bcm.IBCMListener;
import com.hkmc.bcm.IBCMService;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import one.ndash.ListenerEvidence.Feed;
import one.ndash.ListenerEvidence.State;
import static com.hkmc.bcm.IBCMListener.Stub.*;

/** Isolated synthetic Binder declarations, never on the app or the battery-test classpath. */
public final class BcmSurveyTest {
    private static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
    public static final class Body extends Binder implements IBCMService {
        int calls, releases;
        final String scenario;
        final CountDownLatch entered = new CountDownLatch(1), proceed = new CountDownLatch(1);
        IBCMListener listener;
        IBinder token;
        Body(String scenario) {
            this.scenario = scenario;
            attachInterface(this, scenario.equals("wrong") ? "fixture.unrelated" : "com.hkmc.bcm.IBCMService");
        }
        public IBinder asBinder() { return this; }
        public void registerBCMListener(IBCMListener receiver, IBinder owner) {
            ++calls;
            if (scenario.equals("denied")) throw new SecurityException();
            listener = receiver;
            token = owner;
            entered.countDown();
            if (scenario.equals("pending")) {
                try { check(proceed.await(3, TimeUnit.SECONDS), "registration not released"); }
                catch (InterruptedException e) { throw new AssertionError(e); }
            }
        }
        public void unregisterBCMListener(IBCMListener receiver, IBinder owner) {
            check(receiver == listener && owner == token, "cleanup changed identity");
            ++releases;
            if (scenario.equals("uncertain")) throw new IllegalStateException();
        }
    }
    private static DiagSurvey.Subscription receiver(Class<?> type, ListenerEvidence e) throws Exception {
        return (DiagSurvey.Subscription)type.getDeclaredConstructor(ListenerEvidence.class).newInstance(e);
    }
    public static void main(String[] args) throws Exception {
        Class<?> type;
        try { type = Class.forName("one.ndash.BcmSurvey"); }
        catch (ClassNotFoundException missing) { throw new AssertionError("No consent-bound passive BCM listener", missing); }
        Field pool = type.getDeclaredField("WORKER"); pool.setAccessible(true);
        ThreadPoolExecutor worker = (ThreadPoolExecutor)pool.get(null);
        String scenario = args[0];
        Body service = new Body(scenario);
        if (!scenario.equals("absent")) ServiceManager.bcm = service;
        GearFeedback feedback = new GearFeedback();
        AdvancedLog log = feedback.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "fixture", "fixture", 1000, "one.ndash", 77,
                GearFeedback.Transmission.UNSPECIFIED, UnifiedEvidence.Device.UNKNOWN, DiagReport.Purpose.ISSUE, VehicleProfile.EMPTY);
        ListenerEvidence evidence = log.survey.evidence;
        ClassLoader loader = type.getClassLoader();
        DiagSurvey.Subscription subscription = receiver(type, evidence);
        boolean linked = scenario.equals("open") || scenario.equals("pending") || scenario.equals("uncertain");
        try {
            check(ServiceManager.checks == 0, "binding before consent");
            log.survey.open(loader, subscription);
            if (linked) {
                check(service.entered.await(3, TimeUnit.SECONDS), "typed listener not registered: " + evidence.status(Feed.BCM));
                Binder callback = (Binder)service.listener.asBinder();
                SystemClock.ms = 1100;
                Parcel unknown = new Parcel(88, 89), metadata = new Parcel(101), shortGear = new Parcel(17);
                callback.deliver(TRANSACTION_onContactsChanged, unknown);
                callback.deliver(TRANSACTION_onSpeedChanged, metadata);
                callback.deliver(TRANSACTION_onGearStatusInfoChanged, shortGear);
                check(unknown.reads == 0 && metadata.reads == 0 && shortGear.reads == 0, "read unapproved payload");
                callback.deliver(TRANSACTION_onGearStatusInfoChanged, new Parcel(4, -2));
                callback.deliver(TRANSACTION_onDriveModeChanged, new Parcel(7));
                log.seal();
                callback.deliver(TRANSACTION_onGearStatusInfoChanged, new Parcel(555, 556));
                service.proceed.countDown();
            }
            worker.shutdown();
            check(worker.awaitTermination(3, TimeUnit.SECONDS), "survey worker did not detach");
            feedback.stop(1400, GearFeedback.End.BACKGROUND);
            String report = feedback.text();
            check(DiagReport.complete(report) && ServiceManager.checks == 1, "bad report or duplicate service checks");
            if (linked) {
                check(service.calls == 1 && service.releases == 1 && report.contains("\ndiag_feed,bcm,RECEIVING,3,0\n")
                        && report.contains("\ndiag_event,bcm,100,onGearStatusInfoChanged,4,-2\n")
                        && report.contains("\ndiag_event,bcm,100,onDriveModeChanged,7,\n")
                        && report.contains("\ndiag_event,bcm,100,onSpeedChanged,,\n") && !report.contains("onContactsChanged")
                        && !report.contains(",555,556"), "BCM evidence, timing or teardown");
                if (scenario.equals("uncertain")) {
                    ListenerEvidence retry = new ListenerEvidence(1700);
                    receiver(type, retry).start(loader);
                    check(retry.status(Feed.BCM) == State.FAILED && service.calls == 1, "uncertain teardown allowed a retry");
                }
            } else {
                State outcome = scenario.equals("denied") ? State.DENIED : scenario.equals("wrong") ? State.INCOMPATIBLE : State.UNAVAILABLE;
                check(evidence.status(Feed.BCM) == outcome && service.calls == (outcome == State.DENIED ? 1 : 0)
                        && service.releases == 0 && evidence.retained() == 0, "unexpected access after " + scenario);
            }
        } finally { log.seal(); service.proceed.countDown(); worker.shutdownNow(); }
        System.out.println("PASS passive BCM lifecycle: " + scenario);
    }
}

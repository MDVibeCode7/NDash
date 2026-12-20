package one.ndash;

import android.content.Context;
import android.os.Handler;
import com.hkmc.micom.NModeListener;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.*;
import static one.ndash.PerformanceTelemetry.Metric.*;
import static one.ndash.SignalHealth.State.*;

/** Replay the real listener and worker on a controlled monotonic clock. */
public class RecoveryTest {
    static final GearFeedback reports = new GearFeedback();
    static final class Radio extends Context {
        boolean absent;
        int pauseOnLookup;
        @Override public ClassLoader getClassLoader() {
            if (pauseOnLookup > 0 && --pauseOnLookup == 0) pauseEntry();
            return absent ? null : super.getClassLoader();
        }
    }
    static final Radio radio = new Radio();
    static final FactoryNModeFeed feed = new FactoryNModeFeed(radio, new Handler(), () -> {}, reports);
    static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static void begin() {
        feed.stop(); Handler.drain(); calls = 0; ms += 1000;
        feed.start(); Handler.drain();
    }
    static void rpm() { current.onPowerTorqueTurboBoostReceived(new byte[]{0,20,0,0,0,0,0,0}); }
    static void temp() { current.onOilCoolantTemperature(new byte[]{(byte)160,(byte)180}); }
    static void tick(long dt, boolean power, boolean moving) {
        ms += dt;
        if (power) rpm();
        feed.maintain(ms, moving ? ms : -1);
        Handler.drain();
    }
    static void motionAfterDelay(long age, long delay, int expectedCalls) {
        begin(); ms += 10000;
        long observed = ms - age;
        feed.maintain(ms, observed);
        ms += delay; Handler.drain();
        require(calls == expectedCalls, "motion age " + age + " + worker delay " + delay + ": calls=" + calls);
    }
    static void pauseEntry() {
        feed.suspendRecovery();
        AdvancedLog token = reports.advancedScope();
        if (token != null) token.seal();
    }
    static void awaitBlocked(Thread worker) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (worker.getState()!=Thread.State.BLOCKED && System.nanoTime()<deadline) Thread.yield();
        require(worker.getState()==Thread.State.BLOCKED,"worker reached listener event");
    }
    static void pauseRaces() throws Exception {
        begin(); NModeListener old = current;
        ms += 10000; rpm(); feed.maintain(ms,-1); pauseEntry(); Handler.drain();
        tick(20000,true,false);
        require(calls==1 && current==old,"queued refresh ran between pause entry and teardown");
        feed.pause(); Handler.drain(); require(current==null,"pause still tears down");

        calls=0; feed.start(); pauseEntry(); Handler.drain();
        require(calls==0,"initial worker registered after pause entry");
        radio.pauseOnLookup=2; begin();
        require(calls==0 && radio.pauseOnLookup==0,"suspended during listener construction");
        begin(); failures=1; radio.pauseOnLookup=3; tick(10000,true,false);
        require(calls==2 && current==null && radio.pauseOnLookup==0,"suspended during fallback construction");

        begin(); old=current;
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN,"test","test",ms);
        ms += 10000; rpm(); feed.maintain(ms,-1);
        FutureTask<Void> work = new FutureTask<>(Handler::drain,null);
        Thread worker = new Thread(work);
        synchronized (log) {
            // Refresh holds Session and is waiting for the log. Pause must not need either lock.
            worker.start();
            awaitBlocked(worker);
            FutureTask<Void> pause = new FutureTask<>(RecoveryTest::pauseEntry,null);
            new Thread(pause).start();
            pause.get(3,TimeUnit.SECONDS);
        }
        work.get(3,TimeUnit.SECONDS);
        require(calls==1 && current==old,"suspended worker must not unregister or replace listener");
        reports.stop(ms,GearFeedback.End.BACKGROUND); reports.discard();
        feed.pause(); Handler.drain(); begin(); tick(10000,true,false);
        require(calls==2 && current!=null,"new foreground session can recover");
    }
    static void manualBoundary() throws Exception {
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN,"test","test",ms);
        ms+=10; feed.restart(null,false); Handler.drain(); // Resume, not a manual event.
        ms+=90; temp(); rpm(); NModeListener old=current;
        ms+=100;
        FutureTask<Void> restart = new FutureTask<>(() -> feed.restart(null,true),null);
        synchronized (log) {
            Thread handoff = new Thread(restart); handoff.start(); awaitBlocked(handoff);
            // At the marker, the old listener must already be inert, even in the same millisecond.
            old.onOilCoolantTemperature(new byte[]{100,100});
        }
        restart.get(3,TimeUnit.SECONDS); Handler.drain();
        require(current!=null && current!=old,"replacement opened");
        log.poll(ms,PerformanceTelemetry.vehicleUnavailable(),-1,0,0);
        log.temperature(ms-1,PerformanceTelemetry.nModeTemperatures(new byte[]{100,100}));
        ms+=250; log.poll(ms,PerformanceTelemetry.vehicleUnavailable(),-1,0,0);
        ms+=250; temp(); log.poll(ms,PerformanceTelemetry.vehicleUnavailable(),-1,0,0);
        reports.stop(ms+1,GearFeedback.End.USER);
        String report=reports.text(); reports.discard();
        require(!report.contains("\nthermal,200,"),"old listener still active at MANUAL");
        require(!report.contains("\nthermal,199,"),"late pre-MANUAL receipt accepted");
        require(report.contains("\nmanual_reconnects=1\n") && report.contains("\ntemperature_callbacks=2\n")
                && report.contains("200:MANUAL;200:REGISTERED;700:TEMP_RETURN"),"only a new sample signals return");
        int age = java.util.Arrays.asList(AdvancedLog.COLUMNS.split(",")).indexOf("temperature_age_ms") - 1;
        String[] rows=report.split("\npoll,");
        for (int i=1;i<=2;i++) {
            String[] row=rows[i].split(",",-1);
            require(row[age].isEmpty() && row[age+1].isEmpty() && row[age+2].isEmpty(),"pre-MANUAL temperature leaked into poll");
        }
        require(rows[3].split(",",-1)[age].equals("0"),"new temperature reaches poll");
        require(report.contains("\nhealth,200,UNSEEN,UNSEEN,,,"),"manual clears V4 thermal replay");
    }
    static void homeTemperatures() {
        begin(); temp(); rpm();
        final long at = ms;
        NModeListener previous = current;
        DriveModeLink.Last mode = feed.pause();
        Handler.drain();
        require(current == null && feed.temperatureSamples() == TemperatureSamples.EMPTY, "Home stops listening");
        ms += 2000;
        feed.restart(mode, false);
        TemperatureSamples shown = feed.temperatureSamples();
        require(shown.oil.state(ms) == HELD && shown.oil.display(ms) == 80
                && shown.coolant.state(ms) == HELD && shown.coolant.display(ms) == 87,
                "quick Home should show LAST before worker: oil=" + shown.oil.state(ms) + ", coolant=" + shown.coolant.state(ms));
        Handler.drain();
        require(calls == 2 && current != previous, "resume subscribes immediately");
        previous.onOilCoolantTemperature(new byte[]{100,100});
        require(feed.temperatureSamples().oil.seenAt == at && feed.temperatureSamples().coolant.seenAt == at,
                "retired callbacks cannot renew either value");
        require(Float.isNaN(feed.readings(ms).get(OIL_TEMP)) && Float.isNaN(feed.readings(ms).get(COOLANT_TEMP))
                && Float.isNaN(feed.readings(ms).get(RPM)), "display fallback is not a live frame");
        tick(10000,true,false);
        require(calls == 3 && feed.temperatureSamples().oil.state(ms) == HELD, "retry despite LAST");
        ms++;
        current.onOilCoolantTemperature(new byte[]{(byte)255,(byte)180});
        shown = feed.temperatureSamples();
        require(shown.coolant.state(ms) == LIVE && shown.oil.state(ms) == HELD && shown.oil.seenAt == at,
                "same-value fresh coolant alone clears its tag");
        mode = feed.pause(); ms = at + 29999; feed.restart(mode,false); Handler.drain();
        shown = feed.temperatureSamples();
        require(shown.coolant.state(ms) == HELD && shown.oil.state(ms) == HELD, "second Home keeps original ages");
        ms++;
        require(Float.isNaN(shown.oil.display(ms)) && shown.coolant.display(ms) == 87, "independent 30s limit");
        temp();
        require(feed.temperatureSamples().oil.state(ms) == LIVE && feed.temperatureSamples().coolant.state(ms) == LIVE,
                "first valid packet overrides both tags");
        mode = feed.pause(); ms += 30000; feed.restart(mode,false); Handler.drain();
        require(Float.isNaN(feed.temperatureSamples().oil.display(ms)) && Float.isNaN(feed.temperatureSamples().coolant.display(ms)),
                "no stale resume after long Home");
        temp(); feed.pause(); ms++; feed.restart(null,true); Handler.drain();
        require(feed.temperatureSamples().oil.state(ms) == UNSEEN, "manual reconnect starts clean");
        temp(); feed.pause(); feed.stop(); ms++; feed.restart(null,false); Handler.drain();
        require(feed.temperatureSamples().coolant.state(ms) == UNSEEN, "stop drops paused readings");
        System.out.println("PASS: Home LAST, immediate subscription, silent retry, split refresh and fixed expiry");
    }
    static void homeSnapshot() {
        begin();
        current.onOilCoolantTemperature(new byte[]{(byte) 133, (byte) 255});
        require(feed.readings(ms).hasColdOil(), "cold live control");
        DriveModeLink.Last last = feed.pause();
        ms += 500;
        feed.restart(last, false);
        Handler.drain();
        ShiftPattern pattern = new ShiftPattern(6000, 0);
        FactoryNModeFeed.DashboardFrame held = feed.dashboard(false, pattern);
        require(!held.readings.hasReadings() && !held.readings.hasColdOil(), "no fresh evidence or cold oil reminder on resume");
        require(feed.feeds().snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 0, "held oil is not a receipt");
        ms++;
        temp();  // Callback arrives between the frame read and the view update.
        require(feed.feeds().snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 1, "first fresh temperature receipt");
        TemperatureSamples snapshot = held.temperatures;
        require(snapshot.oil.state(held.at) == HELD && snapshot.oil.display(held.at) == 59.75f
                && snapshot.coolant.state(held.at) == UNSEEN, "late packet must not blank or rewrite pending draw");
        require(feed.dashboard(false, pattern).readings.get(OIL_TEMP) == 80, "next draw has new sample");
    }

    static void homeDuringTeardown() {
        begin(); temp();
        final long last = ms;
        FeedHealth before = feed.feeds();
        require(before.snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 1, "valid receipt before pause");
        pauseEntry(); ms += 45;
        current.onOilCoolantTemperature(new byte[]{(byte) 164, (byte) 184});
        DriveModeLink.Last mode = feed.pause(); ms += 1000; feed.restart(mode, false); Handler.drain();
        TemperatureSamples t = feed.temperatureSamples();
        require(t.oil.seenAt == last && t.coolant.seenAt == last && t.oil.display(ms) == 80 && t.coolant.display(ms) == 87
                && t.oil.state(ms) == HELD && t.coolant.state(ms) == HELD && before.snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 1,
                "post-foreground packet changed LAST: oil=" + t.oil.display(ms) + " coolant=" + t.coolant.display(ms)
                + " timestamp shift=" + (t.oil.seenAt - last) + " count=" + before.snapshot(FeedHealth.Feed.TEMPERATURE, ms).count);
        require(feed.feeds().snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 0, "LAST is not a receipt");
        ms++; temp();
        require(feed.feeds().snapshot(FeedHealth.Feed.TEMPERATURE, ms).count == 1, "new-session control");
    }

    static void homeV6Boundary() {
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, "test", "test", ms);
        ms += 10; temp();
        long first = ms;
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, 0, 0);
        log.seal(); feed.suspendRecovery(); // V6 pause order, before listener teardown.
        ms += 45;
        current.onOilCoolantTemperature(new byte[]{(byte)164, (byte)184});
        reports.stop(ms, GearFeedback.End.BACKGROUND);
        String old = reports.text(); reports.discard();
        require(AdvancedLog.isUnified(old) && AdvancedLog.complete(old)
                && old.contains("\ntemperature_callbacks=1\n") && old.contains("\nstop=background\n"),
                "sealed V6 report must contain only the foreground receipt");
        require(feed.temperatureSamples().oil.seenAt == first, "post-seal receipt changed the paused sample");
        DriveModeLink.Last mode = feed.pause();
        ms += 1000; feed.restart(mode, false); Handler.drain();
        require(feed.temperatureSamples().oil.state(ms) == HELD && feed.temperatureSamples().oil.display(ms) == 80,
                "only the pre-pause value should be displayed as LAST");
        require(reports.advancedScope() == null, "Home must not resume recording");
        log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, "test", "test", ms);
        ms++; // Consent excludes receipts in the same millisecond as arming.
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, 0, 0);
        ms += 250; temp();
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, 0, 0);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        require(AdvancedLog.complete(report) && report.contains("\ntemperature_callbacks=1\n")
                && report.contains("\nthermal_rows=1\n") && report.contains("\nthermal,251,")
                && report.contains("\nhealth,1,UNSEEN,UNSEEN,") && report.contains("\ntemp_returns=0\n"),
                "no held value in V6 detail, callback counts, health or listener evidence");
        int age = java.util.Arrays.asList(AdvancedLog.COLUMNS.split(",")).indexOf("temperature_age_ms");
        String[] rows = report.split("\n(?=poll,)");
        String[] held = rows[1].split("\n", 2)[0].split(",", -1);
        String[] live = rows[2].split("\n", 2)[0].split(",", -1);
        require(age > 0 && held[age].isEmpty() && held[age + 1].isEmpty() && held[age + 2].isEmpty()
                && live[age].equals("0") && !live[age + 1].isEmpty() && !live[age + 2].isEmpty(),
                "only new receipts belong in V6 poll fields");
        System.out.println("PASS: V6 foreground seal, LAST exclusion and new-session positive control");
    }

    public static void main(String[] args) throws Exception {
        homeV6Boundary();
        homeDuringTeardown();
        homeTemperatures();
        homeSnapshot();
        manualBoundary();
        pauseRaces();
        motionAfterDelay(499, 2, 1);
        motionAfterDelay(499, 1, 1);
        motionAfterDelay(498, 1, 2);
        motionAfterDelay(500, 0, 1);
        motionAfterDelay(-1, 0, 1);
        begin(); temp(); NModeListener retired = current;
        feed.pause(); Handler.drain(); begin();
        retired.onOilCoolantTemperature(new byte[]{100,100});
        tick(9999,true,false); require(calls==1,"wait for first packet");
        NModeListener first = current;
        tick(1,true,false); require(calls==2 && current!=first,"missing first temperatures after resume");
        require(feed.readings(ms).get(RPM)==1280,"no reset of live RPM");
        first.onOilCoolantTemperature(new byte[]{100,100});
        require(feed.temperatureSamples().oil.state(ms)==UNSEEN,"ignore retired listener");
        tick(19999,true,false); require(calls==2,"backoff");
        tick(1,true,false); tick(40000,true,false); tick(80000,true,false);
        require(calls==4,"bound unsuccessful recovery");
        temp(); require(feed.readings(ms).get(OIL_TEMP)==80,"natural recovery after budget");
        begin(); temp(); tick(10000,true,false);
        require(calls==2 && feed.temperatureSamples().oil.state(ms)==HELD,"gap retries without losing LAST");
        require(Float.isNaN(feed.readings(ms).get(OIL_TEMP)),"held value stays out of recordings");
        tick(20000,true,false); require(feed.temperatureSamples().coolant.state(ms)==STALE,"no lease extension");
        temp(); require(feed.readings(ms).get(COOLANT_TEMP)==87,"live on return");
        begin(); temp();
        for (int i=0;i<90;i++) {
            ms+=1000; current.onOilCoolantTemperature(new byte[]{(byte)255,(byte)180}); tick(0,true,false);
        }
        require(calls==1 && feed.temperatureSamples().oil.state(ms)==STALE && feed.temperatureSamples().coolant.state(ms)==LIVE,
                "partial stream: keep working channel, don't resubscribe for a bad value");
        begin(); tick(60000,false,false); require(calls==1,"no evidence, no loop");
        tick(1,false,true); tick(60000,false,true); require(calls==2,"quiet moving profile gets just one probe");
        begin(); temp(); rpm(); tick(10001,false,true); require(calls==2,"stalled shared stream");
        begin(); ms+=10000; rpm(); feed.maintain(ms,-1); feed.maintain(ms,-1); temp(); Handler.drain();
        require(calls==1,"recheck before renewal");
        ms+=10000; rpm(); feed.maintain(ms,-1); feed.pause(); Handler.drain();
        require(calls==1 && current==null,"pause cancels queued renewal");
        failures=1; begin(); tick(10000,false,false); require(current!=null && calls==2,"transient registration failure");
        denied=true; begin(); tick(90000,false,true); require(current==null && calls==1,"do not retry permission denial");
        String denial = feed.selectorStatus(ms);
        denied=false; radio.absent=true; begin(); tick(90000,false,true);
        String missing = feed.selectorStatus(ms);
        require(current==null && calls==0 && denial.contains("access denied") && missing.contains("interface unavailable"),
                "terminal selector statuses: " + denial + " / " + missing);
        radio.absent=false; denied=true; failDetach=true; begin(); tick(90000,false,true);
        require(calls==1 && current==null,"no retry after denied registration and failed cleanup");
        String failedCleanup = feed.selectorStatus(ms);
        require(failedCleanup.startsWith("Factory gear data unavailable"),"failed cleanup without listener: " + failedCleanup);
        denied=false; failDetach=false; begin();
        NModeListener retained = current;
        failDetach=true; tick(10000,true,false); tick(60000,true,false);
        require(calls==1 && current==retained && feed.readings(ms).get(RPM)==1280,"no duplicate on failed unregister");
        require(!feed.selectorStatus(ms).startsWith("Factory gear data unavailable"),"failed unregister kept listener active");
        failDetach=false; begin(); failures=1;
        NModeListener replaced = current;
        tick(10000,true,false);
        replaced.onOilCoolantTemperature(new byte[]{80,80});
        require(feed.temperatureSamples().oil.state(ms)==UNSEEN,"retired listener cannot publish after fallback");
        require(current!=null && feed.readings(ms).get(RPM)==1280,"restore on failed refresh");
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "test", "test", ms);
        require(log != null,"arm advanced");
        tick(10000,true,false);
        tick(1,true,false); temp();
        current.onGForceDataReceived(new byte[7]);
        current.onNAddInfoReceived(new byte[41]);
        current.onIndividualDriveModeChanged(null);
        com.hkmc.micom.DriveMode m = new com.hkmc.micom.DriveMode();
        current.onIndividualDriveModeChanged(m);
        m.mIsValid=1; m.mDeviceOnStatus=new byte[16]; m.mCurrentDrviceMode=1;
        current.onIndividualDriveModeChanged(m);
        reports.stop(ms+1,GearFeedback.End.USER);
        String report=reports.text();
        require(report.contains("\nauto_retries=1\n") && report.contains("10000:FIRST_TEMP")
                && report.contains("10001:TEMP_RETURN") && report.contains("\ntemperature_callbacks=1\n"),
                "recovery trail and original capture survive renewal");
        require(report.contains("\nmode_events=1\n") && report.contains("\nmode_rejected_profiles=2\n")
                && report.contains("\nshape,thermal,2,1\n") && report.contains("\nshape,chassis,7,1\n")
                && report.contains("\nshape,gear,41,1\n") && report.contains("\ncapability,rpm,constant\n"),
                "distinguish invalid mode profiles from accepted events; count shapes without raw values");
        reports.discard();
        begin(); temp();
        for (int i=0; i<5; i++) { tick(10000,true,false); temp(); }
        require(calls == 6, "five retries already used");
        log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "test", "test", ms);
        feed.noteListener(log);
        tick(12000,true,false); temp();
        reports.stop(ms+1,GearFeedback.End.USER);
        report=reports.text();
        require(report.contains("\nlistener_session_attempts_at_snapshot=5\n") && report.contains("\nauto_retries=0\n")
                && report.contains("\ntemp_returns=0\n") && calls==6 && AdvancedLog.complete(report),
                "separate pre-existing retry usage from capture attempts and unsolicited returns");
        reports.discard();
        feed.close(); Handler.drain(); require(current==null,"cleanup");
        System.out.println("PASS: receiver cold start, silence, backoff, partial data, retirement, cancel, errors and no stale promotion");
    }
}

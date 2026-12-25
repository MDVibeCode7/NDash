package one.ndash;

import android.content.Context;
import android.os.Handler;
import com.hkmc.micom.NModeListener;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.ConfirmedDctSelector.Receipt;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.FactoryGetter.Status;
import one.ndash.PerformanceTelemetry.Frame;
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

    // Both unmatched-software fixtures use the real receiver. No V9-specific access path is available.
    static void passiveComparison() {
        PerformanceTelemetry.Frame stopped = PerformanceTelemetry.Frame.fromValues(
                new PerformanceTelemetry.Metric[]{SPEED}, new float[]{0});
        PerformanceTelemetry.Frame moving = PerformanceTelemetry.Frame.fromValues(
                new PerformanceTelemetry.Metric[]{SPEED}, new float[]{37});
        for (boolean returns : new boolean[]{false, true}) {
            begin();
            NModeListener first = current;
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, "unmatched", "test", ms, "one.ndash", 42);
            feed.noteListener(log);
            if (returns) rpm(); // consent tick on the positive control only; silent fixture has no previous RPM
            byte[] packet = new byte[41];
            ms++; current.onNAddInfoReceived(packet);
            log.poll(ms, stopped, ms, 0, 1);
            ms += 500; packet[20]++; current.onNAddInfoReceived(packet);
            log.poll(ms, moving, ms, 0, 0);
            tick(9499, false, true);
            require(calls == 2 && current != first, "one existing automatic renewal");
            ms++; first.onPowerTorqueTurboBoostReceived(new byte[8]);
            first.onNAddInfoReceived(new byte[41]); // retired listener is not a comparison source
            packet[21]++; current.onNAddInfoReceived(packet);
            if (returns) current.onPowerTorqueTurboBoostReceived(new byte[]{0,31,64,0,0,90,0,0});
            log.poll(ms, moving, ms, 0, 0);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String s = reports.text(), overview = AdvancedLog.summary(s);
            require(AdvancedLog.isV9(s) && GearReportStore.complete(s) && s.contains("\nraw_candidates=not_matched\n")
                    && s.contains("\ngear_callbacks=3\n") && s.contains("\nactivity,gear,callback,3,3,")
                    && s.contains("10000:SILENT;10000:REGISTERED")
                    && s.contains("\ncomparison_listener,BEFORE_AUTO,10000,0,0,0,0,0,0,0,2,2,1,1,1,0,0,0\n")
                    && overview.contains("position 20 / 21 changes: 1 / 1 in 2 pairs"), "non-power activity survived renewal");
            if (returns) {
                require(s.contains("\ncomparison_listener,AFTER_AUTO,10000,1,1,0,1,0,0,0,1,1,1,1,0,1,0,0\n")
                        && s.contains("\ncomparison_motion,moving,2,1,0,1,1,0,1\n") && feed.readings(ms).get(BOOST) > 0
                        && overview.contains("power messages 0 → 1"), "valid power after the marker, no causal claim");
            } else {
                require(s.contains("\ncomparison_listener,AFTER_AUTO,10000,0,0,0,0,0,0,0,1,1,1,1,0,1,0,0\n")
                        && s.contains("\ncomparison_motion,moving,2,0,0,2,0,0,2\n") && Float.isNaN(feed.readings(ms).get(RPM))
                        && overview.contains("No power messages") && overview.contains("power messages 0 → 0"),
                        "registered and moving with other callbacks, no power before or after");
            }
            reports.discard();
        }
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, "unmatched", "test", ms, "one.ndash", 42);
        feed.noteListener(log);
        ms++; current.onPowerTorqueTurboBoostReceived(new byte[7]);
        require(feed.status(feed.readings(ms), ms).equals("N Mode  ·  Boost unavailable (7-byte packet)"),
                "bad packet still reports size and missing boost");
        ms++; current.onPowerTorqueTurboBoostReceived(new byte[]{0,-1,0,0,0,0,0,0});
        ms++; current.onPowerTorqueTurboBoostReceived(new byte[]{0,20,0,0,0,-1,-1,0});
        require(feed.status(feed.readings(ms), ms).equals("N Mode  ·  Awaiting boost"), "unavailable pressure stays distinct");
        log.poll(ms, stopped, ms, 0, 1);
        ms += 250; rpm(); temp();
        require(feed.status(feed.readings(ms), ms).equals("N Mode  ·  Boost live"), "live zero has a plain feed status");
        log.poll(ms, stopped, ms, 0, 1);
        ms += 250; current.onPowerTorqueTurboBoostReceived(new byte[]{0,31,64,0,0,90,0,0});
        require(feed.status(feed.readings(ms), ms).equals("N Mode  ·  Boost live"), "live pressure has a plain feed status");
        log.poll(ms, moving, ms, 0, 0);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String s = reports.text(), overview = AdvancedLog.summary(s);
        require(calls == 1 && GearReportStore.complete(s) && s.contains("\ncomparison_motion,moving,1,1,0,0,1,0,0\n")
                && s.contains("\ncomparison_motion,stopped,2,2,0,0,1,1,1\n") && overview.contains("Wrong size: 1")
                && overview.contains("Invalid RPM: 1") && overview.contains("Pressure unavailable: 1")
                && overview.contains("Power messages: 5") && overview.contains("Valid RPM: 3")
                && overview.contains("Valid boost: 2"), "control: accepted totals vs messages, zero vs unavailable");
        reports.discard();
        System.out.println("PASS: V9 listener silent, returned and invalid/zero/positive power controls; no extra registrations");
    }

    private static byte[] selector(int code, int target) {
        byte[] packet = new byte[41];
        packet[19] = (byte) code; packet[13] = packet[14] = (byte) target;
        packet[38] = 8; packet[39] = 1;
        return packet;
    }

    private static final String PRODUCT = "wp_daudioplus_cn7npe_ca", BUILD = "eng.vmadmin.20260507.105519";

    private static Object session() throws Exception {
        java.lang.reflect.Field field = FactoryNModeFeed.class.getDeclaredField("session");
        field.setAccessible(true);
        return field.get(feed);
    }

    private static FutureTask<Void> queueSelector(byte[] packet) {
        NModeListener source = current;
        FutureTask<Void> pending = new FutureTask<>(() -> source.onNAddInfoReceived(packet), null);
        Thread worker = new Thread(pending);
        worker.start(); awaitBlocked(worker);
        return pending;
    }

    private static void selectorArrivalOrder() throws Exception {
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        PerformanceTelemetry.Frame empty = PerformanceTelemetry.vehicleUnavailable();
        for (boolean priorDrive : new boolean[]{false, true}) {
            begin();
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, ms);
            ms += 100;
            if (priorDrive) { current.onNAddInfoReceived(selector(5, 1)); ms += 100; }
            FutureTask<Void> earlier;
            synchronized (session()) {
                earlier = queueSelector(selector(12, 2));
                current.onNAddInfoReceived(selector(5, 3)); // Both clocks tie; the later callback wins Session.
                require(feed.dctPreview(ms, 3, receipt) == Sample.DRIVE, "ordinary Drive before release");
            }
            earlier.get(3, TimeUnit.SECONDS);
            Sample shown = feed.dctPreview(ms, 3, receipt);
            log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, shown, -1, new ConfirmedDctSelector.Receipt(), receipt);
            log.poll(ms, empty, -1, Float.NaN, Float.NaN);
            // Genuinely subsequent callbacks in the very same tick must still advance both paths.
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, 3, receipt) == Sample.D2, "ordered same-tick D2");
            current.onNAddInfoReceived(selector(12, 3));
            Sample next = feed.dctPreview(ms, 3, receipt);
            require(next == Sample.D3, "ordered same-tick D3");
            log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, next, -1, new ConfirmedDctSelector.Receipt(), receipt);
            ms += 250; log.poll(ms, empty, -1, Float.NaN, Float.NaN);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String report = reports.text(); reports.discard();
            String[] checks = report.split("\nselector_check,");
            String first = checks[1].split("\n", 2)[0];
            require(shown == Sample.DRIVE && first.endsWith(",0,41,5,3,3,8,1,D,RANGE_CODE,"),
                    "overtaken paddle (prior Drive=" + priorDrive + "): live=" + shown + ", V9=" + first);
            require(checks.length == 3 && checks[2].split("\n", 2)[0].endsWith(",250,41,12,3,3,8,1,D3,PADDLE_CANDIDATE,D3")
                    && report.contains("\ngear_callbacks=" + (priorDrive ? 4 : 3) + "\n"), "ordered callbacks retained");
        }
        System.out.println("PASS: tied selector arrivals with and without prior Drive, ordered same-tick D2/D3, live + matched V9");
    }

    private enum Renewal { NONE, BEFORE_QUEUE, WHILE_QUEUED }

    private static void overtakenSelector(byte[] packet, boolean compatible, boolean blocked, int delay,
                                          Renewal renewal) throws Exception {
        begin(); long start = ms;
        NModeListener original = current;
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, start);
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        ms++; temp();
        ms = start + 9680; current.onNAddInfoReceived(selector(5, 1));
        ms = start + 9700; current.onNAddInfoReceived(selector(12, 3));
        require(feed.dctPreview(ms, Float.NaN, receipt) == Sample.D3, "original D3");
        if (renewal == Renewal.BEFORE_QUEUE) tick(301, true, false);
        ms += 10;
        FutureTask<Void> pending = null;
        Sample before;
        synchronized (session()) {
            if (blocked) pending = queueSelector(packet);
            else current.onNAddInfoReceived(packet);
            if (renewal == Renewal.WHILE_QUEUED) tick(start + 10001 - ms, true, false);
            if (renewal != Renewal.NONE) {
                require(current != original && calls == 2, "replacement listener");
                original.onNAddInfoReceived(selector(7, 0)); // Retired sources cannot interrupt a good run.
            }
            ms += delay;
            current.onNAddInfoReceived(selector(12, 2));
            before = feed.dctPreview(ms, Float.NaN, receipt);
        }
        if (pending != null) pending.get(3, TimeUnit.SECONDS);
        Sample after = feed.dctPreview(ms, Float.NaN, receipt);
        log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, after, -1, new ConfirmedDctSelector.Receipt(), receipt);
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        String row = report.split("\nselector_check,")[1].split("\n", 2)[0];
        require(AdvancedLog.complete(report) && report.contains("\ngear_callbacks=" + (blocked ? 3 : 4) + "\n")
                && (renewal == Renewal.NONE || report.contains("10001:TEMP_GAP;10001:REGISTERED")), "receipt accounting");
        String suffix = compatible ? "D2,PADDLE_CANDIDATE,D2" : ",PADDLE_CONTEXT_UNCONFIRMED,";
        require(before == (compatible ? Sample.D2 : Sample.UNAVAILABLE) && after == before
                && row.endsWith(",0,41,12,2,2,8,1," + suffix), "intervening code=" + ConfirmedDctSelector.primaryCode(packet)
                + " blocked=" + blocked + " delay=" + delay + " renewal=" + renewal + " live=" + before + "/" + after + " V9=" + row);
    }

    private static void multipleOvertakes() throws Exception {
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, ms);
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        ms++; current.onNAddInfoReceived(selector(5, 1));
        current.onNAddInfoReceived(selector(12, 3));
        FutureTask<Void> first, second, third;
        synchronized (session()) {
            first = queueSelector(selector(5, 1));
            second = queueSelector(selector(6, 0));
            third = queueSelector(selector(12, 4));
            current.onNAddInfoReceived(selector(12, 2));
            current.onNAddInfoReceived(selector(12, 1));
            require(feed.dctPreview(ms, 3, receipt) == Sample.UNAVAILABLE, "lost intervening Neutral");
            log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            current.onNAddInfoReceived(selector(5, 1));
            current.onNAddInfoReceived(selector(12, 5));
        }
        first.get(3, TimeUnit.SECONDS); second.get(3, TimeUnit.SECONDS); third.get(3, TimeUnit.SECONDS);
        require(feed.dctPreview(ms, 3, receipt) == Sample.D5, "overtaken events rewrote new Drive");
        ms += 250; log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        require(report.contains("\nselector_check,1,NOT_REPORTED,0,41,12,1,1,8,1,,PADDLE_CONTEXT_UNCONFIRMED,\n")
                && report.contains("\nselector_check,251,NOT_REPORTED,250,41,12,5,5,8,1,,PADDLE_CANDIDATE,D5\n")
                && report.contains("\ngear_callbacks=6\n"), "multiple overtakes in V9");
    }

    private static void selectorInterruptions() throws Exception {
        for (int delay : new int[]{0, 1}) for (Renewal renewal : Renewal.values()) {
            for (int code : new int[]{5, 6, 7, 8}) for (boolean blocked : new boolean[]{false, true}) {
                overtakenSelector(selector(code, 4), code == 5, blocked, delay, renewal);
            }
        }
        byte[] wrongType = selector(5, 1), unconfirmed = selector(12, 4);
        wrongType[38] = 7; unconfirmed[39] = 0;
        for (byte[] stop : new byte[][]{null, new byte[19], new byte[42], wrongType, unconfirmed,
                selector(0, 0), selector(255, 0)}) {
            overtakenSelector(stop, false, true, 0, Renewal.NONE);
            overtakenSelector(stop, false, true, 0, Renewal.WHILE_QUEUED);
        }
        overtakenSelector(selector(12, 4), true, true, 0, Renewal.NONE);
        byte[] disagreement = selector(12, 4); disagreement[13] = 2;
        overtakenSelector(disagreement, true, true, 0, Renewal.NONE);
        overtakenSelector(disagreement, false, true, 0, Renewal.WHILE_QUEUED);
        multipleOvertakes();
        System.out.println("PASS: live + V9 interruption order, tied/+1 ms, before/during/after TEMP_GAP and multiple overtakes");
    }

    private static void queuedDrive() throws Exception {
        for (int code : new int[]{6, 7}) {
            begin();
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, ms);
            ms++;
            FutureTask<Void> pending;
            synchronized (session()) {
                pending = queueSelector(selector(5, 1));
                current.onNAddInfoReceived(selector(code, 0));
            }
            pending.get(3, TimeUnit.SECONDS);
            ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
            require(feed.dctPreview(ms, Float.NaN, receipt) == (code == 6 ? Sample.NEUTRAL : Sample.REVERSE),
                    "queued Drive replaced newer code " + code);
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, 3, receipt) == Sample.UNAVAILABLE, "queued Drive enabled a paddle");
            log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String report = reports.text(); reports.discard();
            require(report.contains("\nselector_check,1,NOT_REPORTED,0,41,12,2,2,8,1,,PADDLE_CONTEXT_UNCONFIRMED,\n")
                    && report.contains("\ngear_callbacks=2\n"), "queued Drive enabled a V9 candidate");
        }
    }

    private static void delayedManualSelector() throws Exception {
        begin();
        reports.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, "wp_daudioplus_cn7npe_us", BUILD, ms, "one.ndash", 43,
                GearFeedback.Transmission.MANUAL, UnifiedEvidence.Device.UNKNOWN);
        byte[] early = selector(12, 2), late = selector(5, 3);
        early[4] = 76; late[4] = 77;
        current.onNAddInfoReceived(early); // consent tick
        FutureTask<Void> pending;
        synchronized (session()) {
            ms += 10; pending = queueSelector(early);
            ms++; current.onNAddInfoReceived(late);
        }
        pending.get(3, TimeUnit.SECONDS);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        require(report.contains("\nmanual_b4,10,41,76\nmanual_b4,11,41,77\n") && report.contains("\nmanual_b4_samples=2\n")
                && report.contains("\ngear_callbacks=1\n") && !report.contains("\nshift,"), "late 6MT evidence and consent");
    }

    private static void paddleRenewal() {
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        for (int gap : new int[]{499, 500}) {
            begin(); temp();
            NModeListener retired = current;
            ms += 9400; current.onNAddInfoReceived(selector(5, 5));
            ms += 400; current.onNAddInfoReceived(selector(12, 4));
            require(feed.dctPreview(ms, 3, receipt) == Sample.D4 && receipt.forLabel("D4") == ms, "pre-renewal D4");
            tick(200, true, false);
            require(current != retired && calls == 2 && feed.temperatureSamples().oil.state(ms) == HELD,
                    "real TEMP_GAP renewal");
            retired.onNAddInfoReceived(selector(12, 8));
            Sample after = feed.dctPreview(ms, 3, receipt);
            require(after == Sample.UNAVAILABLE && receipt.forLabel("D4") < 0, "TEMP_GAP retained " + after);
            ms += gap - 200;
            current.onNAddInfoReceived(selector(12, 3));
            Sample resumed = feed.dctPreview(ms, 3, receipt);
            require(resumed == (gap == 499 ? Sample.D3 : Sample.UNAVAILABLE), "original gap " + gap + ": " + resumed);
            if (gap == 499) require(receipt.forLabel("D3") == ms, "use replacement listener's receipt");
            feed.restart(null, true); Handler.drain();
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, 3, receipt) == Sample.OFF, "manual reconnect must require new D");
        }
        for (boolean power : new boolean[]{false, true}) {
            begin(); ms += 9800;
            current.onNAddInfoReceived(selector(5, 3));
            current.onNAddInfoReceived(selector(12, 3));
            tick(200, power, true); // SILENT or FIRST_TEMP, not TEMP_GAP.
            require(calls == 2 && feed.dctPreview(ms, 3, receipt) == Sample.UNAVAILABLE, "other renewal retained target");
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, 3, receipt) == Sample.UNAVAILABLE, "other renewal carried Drive context");
            current.onNAddInfoReceived(selector(5, 2));
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, 3, receipt) == Sample.D2, "fresh Drive restores qualification");
        }
        System.out.println("PASS: paddle renewal, original 499/500 ms gap, retired listener, non-thermal and manual reset");
    }

    private static void queuedPaddle() throws Exception {
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, ms);
        ms++;
        NModeListener source = current;
        source.onNAddInfoReceived(selector(5, 3));
        source.onNAddInfoReceived(selector(12, 3));
        long original = ms;
        FutureTask<Void> pending;
        synchronized (session()) {
            ms += 100;
            pending = queueSelector(selector(12, 2));
            deliverRange(log, 3);
            feed.retireDctPreviewConflict(Float.NaN); // Both polls before the queued callback acquires Session.
        }
        pending.get(3, TimeUnit.SECONDS);
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        require(feed.dctPreview(ms, 3, receipt) == Sample.D3 && receipt.forLabel("D3") == original,
                "matching poll must supersede the queued target without renewing the old one");
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        ms = original + 500;
        require(feed.dctPreview(ms, 3, receipt) == Sample.UNAVAILABLE, "queued target extended expiry");
        source.onNAddInfoReceived(selector(12, 1));
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        require(report.contains("\nselector_check,101,NOT_REPORTED,0,41,12,2,2,8,1,,PADDLE_CONTEXT_UNCONFIRMED,\n")
                && report.contains("\nselector_check,501,NOT_REPORTED,0,41,12,1,1,8,1,,PADDLE_CONTEXT_UNCONFIRMED,\n"),
                "queued raw target neither qualifies nor extends Drive context");
    }

    private static Frame deliverRange(AdvancedLog log, int range) {
        Frame frame = Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED, GEAR_SELECTOR}, new float[]{0, range});
        log.factoryRound(ms, ms, frame, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN, Status.VALUE,
                range == 0 ? Status.VALUE : Status.SKIPPED, range == 0 ? 1 : Float.NaN, Status.NOT_SEEN, Float.NaN);
        feed.updateDctPreviewPark(range == 0 ? ms : -1);
        feed.retireDctPreviewConflict(range);
        return frame;
    }

    private static void betweenPolls(int range, boolean newDrive, boolean matched) {
        begin(); long start = ms;
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, matched ? PRODUCT : "unmatched", BUILD, start);
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        ms++; temp();
        ms = start + 9750; current.onNAddInfoReceived(selector(5, 3));
        ms = start + 9870; current.onNAddInfoReceived(selector(12, 3));
        ms = start + 9876; Frame drive = deliverRange(log, 3);
        require(feed.dctPreview(ms, 3, receipt) == Sample.D3, "pre-conflict D3");
        log.poll(ms, drive, ms, 3, Float.NaN);
        ms = start + 9950; Frame intervening = deliverRange(log, range);
        ms = start + 10001; rpm(); feed.maintain(ms, -1);
        log.poll(ms, intervening, start + 9950, range, range == 0 ? 1 : Float.NaN); // Too soon for a row.
        Handler.drain();
        ms = start + 10030; drive = deliverRange(log, 3);
        if (newDrive) { ms = start + 10040; current.onNAddInfoReceived(selector(5, 2)); }
        ms = start + 10050; current.onNAddInfoReceived(selector(12, 2));
        ms = start + 10060; Sample shown = feed.dctPreview(ms, 3, receipt);
        log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, shown, -1, new ConfirmedDctSelector.Receipt(), receipt);
        ms = start + 10126; log.poll(ms, drive, start + 10030, 3, Float.NaN);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        String[] checks = report.split("\nselector_check,");
        require(calls == 2 && report.contains("10001:TEMP_GAP;10001:REGISTERED") && report.contains("\nhscan_rounds=3\n")
                && checks.length == 3 && report.contains("\nrows=2\n") && checks[1].startsWith("9876,NOT_REPORTED,6,41,")
                && AdvancedLog.complete(report), "one retry, three delivered rounds, two sampled polls");
        String row = checks[2].split("\n", 2)[0];
        boolean qualified = range == 3 || newDrive;
        String expected = !matched ? ",,,,,D2,UNVALIDATED_LAYOUT," : "12,2,2,8,1,"
                + (qualified ? "D2,PADDLE_CANDIDATE,D2" : ",PADDLE_CONTEXT_UNCONFIRMED,");
        require(shown == (qualified ? Sample.D2 : Sample.UNAVAILABLE) && row.equals("10126,NOT_REPORTED,76,41," + expected),
                "between polls: range=" + range + " newDrive=" + newDrive + " live=" + shown + " V9=" + row);
        require(matched || (report.contains("\nraw_candidates=not_matched\n") && !report.contains("\nshift,")),
                "automatic display cannot widen diagnostics");
    }

    private static void deliveredConflict() throws Exception {
        betweenPolls(3, false, true);
        betweenPolls(3, false, false);
        for (int range = 0; range <= 2; range++) {
            betweenPolls(range, false, true);
            betweenPolls(range, true, true);

            begin();
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, ms);
            ms++; current.onNAddInfoReceived(selector(5, 4));
            ms++; FutureTask<Void> pending;
            synchronized (session()) {
                pending = queueSelector(selector(5, 3));
                deliverRange(log, range);
                feed.updateDctPreviewPark(-1);
                feed.retireDctPreviewConflict(Float.NaN);
            }
            pending.get(3, TimeUnit.SECONDS);
            ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
            current.onNAddInfoReceived(selector(12, 3));
            require(feed.dctPreview(ms, Float.NaN, receipt) == Sample.UNAVAILABLE, "queued Drive survived range " + range);
            log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            current.onNAddInfoReceived(selector(5, 2)); // Same tick, but genuinely after the conflict.
            current.onNAddInfoReceived(selector(12, 2));
            require(feed.dctPreview(ms, Float.NaN, receipt) == Sample.D2, "new Drive after range " + range);
            ms += 250; log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String report = reports.text(); reports.discard();
            require(report.contains("\nselector_check,2,NOT_REPORTED,0,41,12,3,3,8,1,,PADDLE_CONTEXT_UNCONFIRMED,\n")
                    && report.contains("\nselector_check,252,NOT_REPORTED,250,41,12,2,2,8,1,,PADDLE_CANDIDATE,D2\n"),
                    "V9 must distinguish queued vs new same-tick Drive after range " + range);
        }
        System.out.println("PASS: between-poll P/R/N before TEMP_GAP, queued vs new same-tick Drive, matched + unmatched V9");
    }

    private static void queuedDriveAtExpiry() throws Exception {
        for (int range = 0; range <= 2; range++) for (int age : new int[]{499, 500}) {
            begin(); long start = ms;
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, start);
            ms++; current.onNAddInfoReceived(selector(5, 1));
            ms++; deliverRange(log, range);
            FutureTask<Void> pending;
            synchronized (session()) {
                ms += age; pending = queueSelector(selector(5, 2));
                ms = start + 502; // The contrary observation has expired by processing time.
                feed.updateDctPreviewPark(-1); feed.retireDctPreviewConflict(Float.NaN);
                log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            }
            pending.get(3, TimeUnit.SECONDS);
            current.onNAddInfoReceived(selector(12, 2));
            Sample shown = feed.dctPreview(ms, Float.NaN, new ConfirmedDctSelector.Receipt());
            ms += 250; log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String report = reports.text(); reports.discard();
            String row = report.split("\nselector_check,")[2].split("\n", 2)[0];
            require(shown == (age == 500 ? Sample.D2 : Sample.UNAVAILABLE)
                    && row.endsWith(age == 500 ? ",,PADDLE_CANDIDATE,D2" : ",,PADDLE_CONTEXT_UNCONFIRMED,"),
                    "queued Drive age=" + age + " range=" + range + " live=" + shown + " V9=" + row);
        }
    }

    private static void opposedBetweenDraws() {
        for (int range = 0; range <= 2; range++) for (boolean renew : new boolean[]{false, true}) {
            begin(); long start = ms;
            AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                    OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, start);
            ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
            ms++; temp();
            ms = start + 9700; current.onNAddInfoReceived(selector(5, 3));
            current.onNAddInfoReceived(selector(12, 3));
            require(feed.dctPreview(ms, 3, receipt) == Sample.D3, "qualified before opposing round");
            ms = start + 9800; deliverRange(log, range);
            ms++; current.onNAddInfoReceived(selector(5, 3));
            ms++; current.onNAddInfoReceived(selector(12, 4));
            if (renew) tick(start + 10001 - ms, true, false);
            // No frame or diagnostic tick observed the opposed D4. HSCAN D cannot validate it.
            ms = start + 10030; Frame drive = deliverRange(log, 3);
            current.onNAddInfoReceived(selector(12, 2));
            Sample after = feed.dctPreview(ms, 3, receipt);
            log.poll(ms, drive, ms, 3, Float.NaN);
            current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 1));
            Sample fresh = feed.dctPreview(ms, 3, receipt);
            log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, fresh, -1, new ConfirmedDctSelector.Receipt(), receipt);
            ms += 250; log.poll(ms, drive, start + 10030, 3, Float.NaN);
            reports.stop(ms + 1, GearFeedback.End.USER);
            String report = reports.text(); reports.discard();
            String row = report.split("\nselector_check,")[1].split("\n", 2)[0];
            require(after == Sample.UNAVAILABLE && row.equals("10030,NOT_REPORTED,0,41,12,2,2,8,1,,PADDLE_CONTEXT_UNCONFIRMED,"),
                    "unseen opposition=" + range + " renew=" + renew + " live=" + after + " V9=" + row);
            require(fresh == Sample.D1 && report.contains("\nselector_check,10280,NOT_REPORTED,250,41,12,1,1,8,1,D1,PADDLE_CANDIDATE,D1\n")
                    && report.contains("\ngear_callbacks=7\n") && calls == (renew ? 2 : 1), "fresh Drive after unseen opposition");
        }
        System.out.println("PASS: P/R/N oppose new Drive between frames and log ticks, with and without renewal");
    }

    private static void paddleReportRenewal() {
        begin();
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, "unmatched", "test", ms);
        ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        PerformanceTelemetry.Frame empty = PerformanceTelemetry.vehicleUnavailable();
        ms++; temp();
        ms += 9800; current.onNAddInfoReceived(selector(5, 4));
        ms += 200; current.onNAddInfoReceived(selector(12, 3));
        Sample shown = feed.dctPreview(ms, 3, receipt);
        require(shown == Sample.D3, "paddle before replacement");
        log.display(ms, ConfirmedDctSelector.Readout.DRIVE, shown, ms, main, receipt);
        tick(0, true, false);
        log.poll(ms, empty, ms, 3, 0); // No redraw yet. Never report the pre-retry receipt.
        log.display(ms, ConfirmedDctSelector.Readout.DRIVE, shown, ms, main, receipt); // In-flight old frame.
        current.onNAddInfoReceived(selector(12, 3)); // Even same tick and number must await a new presentation.
        ms += 250; log.poll(ms, empty, ms, 3, 0);
        current.onNAddInfoReceived(selector(12, 2));
        log.display(ms, ConfirmedDctSelector.Readout.DRIVE, feed.dctPreview(ms, 3, receipt), ms, main, receipt);
        ms += 250; log.poll(ms, empty, ms, 3, 0);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        String[] rows = report.split("\npoll,");
        require(calls == 2 && rows.length == 4 && report.contains("10001:TEMP_GAP;10001:REGISTERED"), "one TEMP_GAP");
        for (int i = 1; i <= 2; i++) require(rows[i].split("\n", 2)[0].endsWith(",,,,,"),
                "V9 revived pre-renewal paddle on poll " + i);
        require(rows[3].split("\n", 2)[0].endsWith(",250,D2,D,2,automatic") && report.contains("\ndisplay_rows=1\n"),
                "newly rendered paddle reaches V9");
    }

    private static AdvancedLog capture(boolean matched) {
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, matched ? PRODUCT : "other", BUILD, ms);
        require(log != null, "armed");
        feed.noteListener(log);
        return log;
    }

    private static String finishSelector(AdvancedLog log, Sample expected, String status) {
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        Sample shown = feed.dctPreview(ms, Float.NaN, receipt);
        require(shown == expected, "live: expected " + expected + " but got " + shown);
        if (log == null) {
            require(!reports.active(), "no capture");
            return "";
        }
        log.display(ms, ConfirmedDctSelector.Readout.UNAVAILABLE, shown, -1, new ConfirmedDctSelector.Receipt(), receipt);
        log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        reports.stop(ms + 1, GearFeedback.End.USER);
        String report = reports.text(); reports.discard();
        require(AdvancedLog.complete(report) && GearReportStore.complete(report), "complete V9");
        String[] rows = report.split("\nselector_check,");
        String row = rows[rows.length - 1].split("\n", 2)[0];
        String label = expected == Sample.UNAVAILABLE ? "" : expected.label;
        require(row.endsWith("," + label + "," + status), "V9: expected " + status + " but got " + row);
        return report;
    }

    private static void consentBoundary() {
        for (int park : new int[]{-1, 0, 1}) for (boolean rescue : new boolean[]{false, true}) {
            begin();
            feed.updateDctPreviewPark(ms);
            current.onNAddInfoReceived(selector(0, 0));
            ms += 150;
            AdvancedLog log = capture(true);
            if (park <= 0) { // Late delivery, observed just before or tied with consent.
                long at = ms + park;
                ms += 5;
                Frame p = Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED, GEAR_SELECTOR}, new float[]{0, 0});
                log.factoryRound(ms, at, p, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN, Status.VALUE,
                        Status.VALUE, 1, Status.NOT_SEEN, Float.NaN);
                feed.updateDctPreviewPark(at);
            }
            ms += 10; current.onNAddInfoReceived(selector(5, 3)); current.onNAddInfoReceived(selector(12, 4));
            require(feed.dctPreview(ms, 0, new ConfirmedDctSelector.Receipt()) == Sample.UNAVAILABLE, "Park veto");
            ms += 100; deliverRange(log, 3);
            if (rescue) { current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 2)); }
            String report = finishSelector(log, rescue ? Sample.D2 : Sample.UNAVAILABLE,
                    rescue ? "PADDLE_CANDIDATE,D2" : "PADDLE_CONTEXT_UNCONFIRMED,");
            require(report.contains("\nhscan_rounds=1\n") && report.contains("\ngear_callbacks=" + (rescue ? 4 : 2) + "\n"),
                    "arming data must not be recorded");
        }
        for (int offset : new int[]{-1, 0}) {
            begin();
            if (offset < 0) { current.onNAddInfoReceived(selector(5, 1)); ms++; }
            AdvancedLog log = capture(true);
            if (offset == 0) current.onNAddInfoReceived(selector(5, 1));
            ms++; current.onNAddInfoReceived(selector(12, 4));
            String report = finishSelector(log, Sample.D4, "PADDLE_CONTEXT_UNCONFIRMED,");
            require(report.contains("\ngear_callbacks=1\n") && !report.contains("\nshift,0,"), "post-consent Drive required");
        }
    }

    private static void delayedRange() {
        for (int range : new int[]{1, 2}) for (boolean matched : new boolean[]{false, true}) {
            begin();
            AdvancedLog log = capture(matched);
            ms += 100; long at = ms;
            Frame frame = Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED, GEAR_SELECTOR}, new float[]{0, range});
            ms += 1200;
            log.factoryRound(ms, at, frame, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN, Status.VALUE,
                    Status.SKIPPED, Float.NaN, Status.NOT_SEEN, Float.NaN);
            feed.updateDctPreviewPark(-1);
            feed.retireDctPreviewConflict(range);
            ms = at + 1500; current.onNAddInfoReceived(selector(5, 1));
            ms++; current.onNAddInfoReceived(selector(12, 2));
            String report = finishSelector(log, Sample.D2, matched ? "PADDLE_CANDIDATE,D2" : "UNVALIDATED_LAYOUT,");
            require(report.contains("\nhscan_expired=1\n") && (matched || !report.contains("\nshift,")), "expired round/raw gate");
        }
    }

    private static void factoryDelivery(AdvancedLog log, long at, int range) {
        Frame f = Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED, GEAR_SELECTOR}, new float[]{0, range});
        reports.factoryObservation.begin(at, f);
        if (log != null) log.recordFactoryRound(ms, at, f, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN,
                Status.VALUE, range == 0 ? Status.VALUE : Status.SKIPPED, range == 0 ? 1 : Float.NaN, Status.NOT_SEEN, Float.NaN);
        feed.updateDctPreview(ms, range == 0 ? at : -1, range);
    }

    private static void timestampedRange() {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            for (boolean matched : new boolean[]{false, true}) for (boolean record : new boolean[]{false, true})
                    for (int range : new int[]{1, 2}) for (int age : new int[]{499, 500, 1500}) {
                android.os.Build.PRODUCT = matched ? PRODUCT : "other";
                android.os.Build.VERSION.INCREMENTAL = BUILD;
                begin();
                AdvancedLog log = record ? capture(matched) : null;
                ms++; current.onNAddInfoReceived(selector(5, 1));
                ms++; long observed = ms;
                ms += age == 1500 ? 1200 : 250;
                factoryDelivery(log, observed, range);
                ms = observed + age; current.onNAddInfoReceived(selector(5, 2));
                ms++; current.onNAddInfoReceived(selector(12, 2));
                if (age < 1500) {
                    require(feed.dctPreview(ms, range, new ConfirmedDctSelector.Receipt()) == Sample.UNAVAILABLE,
                            "still visible legacy conflict");
                    ms++; factoryDelivery(log, ms, 3);
                }
                String result = !matched ? "UNVALIDATED_LAYOUT," : age < 500 ? "PADDLE_CONTEXT_UNCONFIRMED," : "PADDLE_CANDIDATE,D2";
                String report = finishSelector(log, age < 500 ? Sample.UNAVAILABLE : Sample.D2, result);
                require(matched || !report.contains("\nshift,"), "unmatched raw gate");
            }
        } finally {
            android.os.Build.PRODUCT = product;
            android.os.Build.VERSION.INCREMENTAL = build;
        }
    }

    private static void lateOpposition() {
        for (int range = 0; range <= 2; range++) for (boolean anotherPaddle : new boolean[]{false, true}) {
            begin();
            long start = ms;
            AdvancedLog log = capture(true);
            ms++; current.onNAddInfoReceived(selector(5, 3)); current.onNAddInfoReceived(selector(12, 3));
            ms++; factoryDelivery(log, start, range); // Published after D3, observed on the consent tick.
            ms++; factoryDelivery(log, ms, 3);
            if (anotherPaddle) current.onNAddInfoReceived(selector(12, 2));
            String s = finishSelector(log, Sample.UNAVAILABLE, "PADDLE_CONTEXT_UNCONFIRMED,");
            require(s.contains("\nhscan_rounds=1\n"), "a refusal must not disclose the excluded observation");
        }
    }

    private static void splitDelivery() {
        for (int range : new int[]{1, 2}) for (int age : new int[]{499, 500}) {
            begin();
            AdvancedLog log = capture(true);
            ms++; current.onNAddInfoReceived(selector(5, 1));
            ms++; long at = ms;
            Frame f = Frame.fromValues(new PerformanceTelemetry.Metric[]{SPEED, GEAR_SELECTOR}, new float[]{0, range});
            ms += 100;
            log.factoryRound(ms, at, f, Status.NOT_SEEN, Status.NOT_SEEN, Status.NOT_SEEN,
                    Status.VALUE, Status.SKIPPED, Float.NaN, Status.NOT_SEEN, Float.NaN);
            ms++; feed.updateDctPreviewPark(-1);
            ms++; feed.retireDctPreviewConflict(range); // A clock tick isn't a new observation.
            ms = at + age; current.onNAddInfoReceived(selector(5, 2));
            ms++; current.onNAddInfoReceived(selector(12, 2));
            ms++; deliverRange(log, 3);
            finishSelector(log, age < 500 ? Sample.UNAVAILABLE : Sample.D2,
                    age < 500 ? "PADDLE_CONTEXT_UNCONFIRMED," : "PADDLE_CANDIDATE,D2");
        }
    }

    private static void directConflict() {
        for (boolean further : new boolean[]{false, true}) {
            begin();
            AdvancedLog log = capture(true);
            ms++; current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 2));
            ms++;
            require(feed.dctPreview(ms, 2, new ConfirmedDctSelector.Receipt()) == Sample.UNAVAILABLE,
                    "first contrary reading supplied at presentation");
            ms++; deliverRange(log, 3);
            if (further) current.onNAddInfoReceived(selector(12, 1));
            finishSelector(log, Sample.UNAVAILABLE, "PADDLE_CONTEXT_UNCONFIRMED,");
        }
    }

    private static void supersededSequence() throws Exception {
        for (boolean bad : new boolean[]{false, true}) {
            begin(); long start = ms;
            AdvancedLog log = capture(true);
            ms++; temp();
            ms = start + 9700; current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 3));
            byte[] first = selector(12, 3);
            if (bad) first[13] = 2;
            FutureTask<Void> earlier, later;
            synchronized (session()) {
                ms += 50; earlier = queueSelector(first);
                ms++; later = queueSelector(selector(12, 3));
                ms++; deliverRange(log, 3); // Both superseded, regardless of which acquires Session first.
            }
            earlier.get(3, TimeUnit.SECONDS); later.get(3, TimeUnit.SECONDS);
            tick(start + 10001 - ms, true, false);
            ms++; current.onNAddInfoReceived(selector(12, 2));
            finishSelector(log, bad ? Sample.UNAVAILABLE : Sample.D2,
                    bad ? "PADDLE_CONTEXT_UNCONFIRMED," : "PADDLE_CANDIDATE,D2");
        }
    }

    private static void missingRound() {
        for (int range = 0; range <= 2; range++) for (boolean restart : new boolean[]{false, true})
                for (boolean early : new boolean[]{false, true}) {
            begin();
            AdvancedLog log = capture(true);
            ms += 100; Frame prior = deliverRange(log, range);
            log.poll(ms, prior, ms, range, range == 0 ? 1 : Float.NaN);
            ms += 50;
            if (restart) { feed.restart(null, true); Handler.drain(); }
            feed.updateDctPreviewPark(-1); // Failed read, not a successful round with a timestamp.
            if (early) log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            ms++; current.onNAddInfoReceived(selector(5, 2)); current.onNAddInfoReceived(selector(12, 2));
            if (!early) log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
            ms += 200;
            String report = finishSelector(log, Sample.D2, "PADDLE_CANDIDATE,D2");
            require(report.contains("\nrows=2\n") && report.contains("\nhscan_rounds=1\n"), "unchanged sampling cadence");
        }
    }

    private static void supersededDisagreement() throws Exception {
        for (boolean retry : new boolean[]{false, true}) for (boolean rebase : new boolean[]{false, true}) {
            begin(); long start = ms;
            AdvancedLog log = capture(true);
            ms++; temp();
            ms = start + 9650; current.onNAddInfoReceived(selector(5, 1));
            ms = start + 9700; current.onNAddInfoReceived(selector(12, 3));
            byte[] bad = selector(12, 3); bad[13] = 2;
            FutureTask<Void> pending;
            synchronized (session()) {
                ms = start + 9860; pending = queueSelector(bad);
                ms += 10; deliverRange(log, 3);
            }
            pending.get(3, TimeUnit.SECONDS);
            if (rebase) { ms += 10; current.onNAddInfoReceived(selector(5, 1)); }
            if (retry) tick(start + 10001 - ms, true, false);
            ms = start + 10199; current.onNAddInfoReceived(selector(12, 2));
            boolean eligible = !retry || rebase;
            String s = finishSelector(log, eligible ? Sample.D2 : Sample.UNAVAILABLE,
                    eligible ? "PADDLE_CANDIDATE,D2" : "PADDLE_CONTEXT_UNCONFIRMED,");
            require(s.contains("\nshift,9860,12,3,2,8,1\n") && s.contains("10001:TEMP_GAP;10001:REGISTERED") == retry,
                    "actual superseded receipt and renewal");
        }
    }

    private static Frame movingRange(AdvancedLog log, int raw) {
        Frame f = PerformanceTelemetry.factoryReadings(12,
                java.util.Collections.singletonMap(PerformanceTelemetry.FactoryChannel.SELECTOR, (float) raw), Float.NaN);
        float range = f.get(GEAR_SELECTOR);
        require(raw == 0 ? Float.isNaN(range) : range == (raw == 7 ? 1 : raw == 6 ? 2 : 3), "moving raw " + raw);
        reports.factoryObservation.begin(ms, f);
        if (log != null) log.recordFactoryRound(ms, ms, f, Status.SKIPPED, Status.SKIPPED, Status.SKIPPED,
                Status.VALUE, Status.SKIPPED, Float.NaN, Status.SKIPPED, Float.NaN);
        feed.updateDctPreview(ms, -1, range);
        return f;
    }

    private static void checkPresentation(AdvancedLog log, Frame f, long at, ConfirmedDctSelector.Readout expected) {
        float range = f.get(GEAR_SELECTOR);
        ConfirmedDctSelector.Receipt main = new ConfirmedDctSelector.Receipt(), auto = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Readout base = feed.displaySelector(ms, range, false, main);
        Sample preview = feed.dctPreview(ms, range, auto);
        if (base != ConfirmedDctSelector.Readout.UNAVAILABLE && base.label.equals(preview.label)) preview = Sample.OFF;
        ConfirmedDctSelector.Readout shown = MyDashData.displayedSelector(base, preview);
        require(shown == expected, "range=" + range + " expected " + expected + " but dashboard showed " + shown);
        if (log != null) log.display(ms, base, preview, ConfirmedDctSelector.Readout.position(range) == base ? at : -1, main, auto);
    }

    private static void opposedLabels() {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            for (boolean matched : new boolean[]{false, true}) for (boolean record : new boolean[]{false, true})
                    for (int raw : new int[]{6, 7}) for (boolean draw : new boolean[]{false, true})
                    for (boolean first : new boolean[]{false, true}) {
                android.os.Build.PRODUCT = matched ? PRODUCT : "other";
                android.os.Build.VERSION.INCREMENTAL = BUILD;
                begin();
                AdvancedLog log = record ? capture(matched) : null;
                if (!first) {
                    ms++; Frame drive = movingRange(log, 5);
                    current.onNAddInfoReceived(selector(5, 1));
                    checkPresentation(log, drive, ms, ConfirmedDctSelector.Readout.DRIVE);
                }
                ms += 125; long at = ms; Frame contrary = movingRange(log, raw);
                ms += 15; current.onNAddInfoReceived(selector(first ? 5 : 8, 3));
                if (draw) checkPresentation(log, contrary, at, ConfirmedDctSelector.Readout.UNAVAILABLE);
                if (first) {
                    ms++; current.onNAddInfoReceived(selector(12, 3));
                    checkPresentation(log, contrary, at, ConfirmedDctSelector.Readout.UNAVAILABLE);
                }
                ms += 120; Frame released = movingRange(log, first ? 5 : 0);
                checkPresentation(log, released, ms, ConfirmedDctSelector.Readout.UNAVAILABLE);
                if (record) reports.pollAdvanced(ms, released, ms, first ? 5 : 0, Float.NaN);
                ms++; current.onNAddInfoReceived(selector(first ? 5 : 8, 4));
                checkPresentation(log, released, ms - 1, first ? ConfirmedDctSelector.Readout.DRIVE : ConfirmedDctSelector.Readout.M4);
                if (!record) continue;
                ms += 250; reports.pollAdvanced(ms, released, ms - 251, first ? 5 : 0, Float.NaN);
                reports.stop(ms + 1, GearFeedback.End.USER);
                String text = reports.text(); reports.discard();
                String[] p = text.split("\npoll,"), s = text.split("\nselector_check,");
                String label = first ? "D" : "M4";
                require(GearReportStore.complete(text) && p.length == 3 && s.length == 3
                        && p[1].split("\n", 2)[0].endsWith(",,,,,") && s[1].split(",", -1)[9].isEmpty()
                        && p[2].split("\n", 2)[0].contains("," + label + ",") && s[2].split(",", -1)[9].equals(label),
                        "paired V9 display fields blank until a new compatible callback");
            }
        } finally {
            android.os.Build.PRODUCT = product;
            android.os.Build.VERSION.INCREMENTAL = build;
        }
    }

    private static Object selectorEntry() throws Exception {
        Class<?> listener = current.getClass();
        while (!listener.getSimpleName().equals("ReadListener")) listener = listener.getSuperclass();
        java.lang.reflect.Field field = listener.getDeclaredField("selectorOrder");
        field.setAccessible(true);
        return field.get(current);
    }

    private static void selectorOwner() throws Exception {
        for (boolean entry : new boolean[]{true, false}) for (boolean previous : new boolean[]{false, true})
                for (boolean advanced : new boolean[]{true, false}) {
            begin();
            if (previous) {
                if (advanced) capture(true);
                else require(reports.start(GearFeedback.Transmission.DCT, PRODUCT, BUILD, ms), "first gear capture");
            }
            FutureTask<Void> pending;
            AdvancedLog log = null;
            synchronized (entry ? selectorEntry() : session()) {
                ms++; pending = queueSelector(selector(5, 4));
                if (previous) { reports.stop(ms, GearFeedback.End.USER); reports.discard(); }
                ms++;
                if (advanced) log = capture(true);
                else require(reports.start(GearFeedback.Transmission.DCT, PRODUCT, BUILD, ms), "gear capture");
                ms++;
            }
            pending.get(3, TimeUnit.SECONDS);
            Frame empty = PerformanceTelemetry.vehicleUnavailable();
            checkPresentation(log, empty, -1, ConfirmedDctSelector.Readout.DRIVE); // Live is independent of consent.
            if (advanced) reports.pollAdvanced(ms, empty, -1, Float.NaN, Float.NaN);
            ms++; current.onNAddInfoReceived(selector(12, 6));
            ms += 249;
            if (advanced) {
                String report = finishSelector(log, Sample.D6, "PADDLE_CONTEXT_UNCONFIRMED,");
                require(report.contains("\ngear_callbacks=1\n") && report.contains("\nshift,2,12,6,6,8,1\n")
                        && !report.contains(",5,4,4,8,1\n") && report.contains("\ndisplay_rows=1\n")
                        && report.contains("\nselector_check,1,NOT_REPORTED,,,,,,,,,NO_RECEIPT,\n"),
                        "queued Drive disclosed to a later capture");
            } else {
                reports.stop(ms, GearFeedback.End.USER);
                String report = reports.text(); reports.discard();
                require(report.contains("\npackets=1\n") && report.contains("\ngear,2,41,12,"),
                        "queued packet transferred to legacy capture");
            }
        }
    }

    private static void selectorEntryAge() throws Exception {
        for (boolean entry : new boolean[]{true, false}) for (int gap : new int[]{499, 500})
                for (boolean reverse : new boolean[]{false, true}) {
            begin(); long start = ms;
            AdvancedLog log = capture(true);
            ms += 100; factoryDelivery(log, ms, reverse ? 1 : 3);
            ms = start + (reverse ? 100 + gap : 200);
            long at = ms;
            FutureTask<Void> drive;
            synchronized (entry ? selectorEntry() : session()) {
                drive = queueSelector(selector(5, 2));
                ms++; // Cross one tick before processing, not before receipt.
            }
            drive.get(3, TimeUnit.SECONDS);
            if (reverse) { ms++; factoryDelivery(log, ms, 3); ms++; }
            else ms = at + gap;
            current.onNAddInfoReceived(selector(12, 6));
            boolean eligible = reverse ? gap == 500 : gap == 499;
            String text = finishSelector(log, eligible ? Sample.D6 : Sample.UNAVAILABLE,
                    eligible ? "PADDLE_CANDIDATE,D6" : "PADDLE_CONTEXT_UNCONFIRMED,");
            require(text.contains("\nshift," + (at - start) + ",5,2,2,8,1\n"), "Drive re-aged by contention");
        }
    }

    private static void displayOwnership() throws Exception {
        for (boolean previous : new boolean[]{false, true}) {
            begin();
            if (previous) capture(true);
            ms++; long armAt = ms;
            AdvancedLog log;
            FutureTask<Void> pending;
            synchronized (session()) {
                ms++; pending = queueSelector(selector(8, 3));
                if (previous) { reports.stop(ms, GearFeedback.End.USER); reports.discard(); }
                // The arming timestamp precedes publication of the new consumer. An
                // apparently recent M3 still belongs only to its original scope.
                log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                        OctaneEvidence.CalibrationNote.UNKNOWN, PRODUCT, BUILD, armAt);
                require(log != null, "start delayed capture");
            }
            pending.get(3, TimeUnit.SECONDS);
            Frame missing = PerformanceTelemetry.vehicleUnavailable();
            checkPresentation(log, missing, -1, ConfirmedDctSelector.Readout.M3);
            reports.pollAdvanced(ms, missing, -1, Float.NaN, Float.NaN);
            ms += 250; current.onNAddInfoReceived(selector(8, 4));
            String report = finishSelector(log, Sample.M4, "M_TARGET,");
            require(report.contains("\ngear_callbacks=1\n") && report.contains("\ndisplay_rows=1\n")
                    && !report.contains(",M3,"), "prior scope's visible M3 appeared in the new report");
        }
    }

    private static void selectorEntryOrder() throws Exception {
        for (boolean retry : new boolean[]{false, true}) for (boolean rescue : new boolean[]{false, true})
                for (int code : new int[]{0, 6, 7, 8, 12, 255}) {
            begin(); long start = ms;
            AdvancedLog log = capture(true);
            ms++; temp();
            ms = start + 9700; current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 3));
            NModeListener original = current;
            byte[] pending = selector(code, 2);
            boolean returnToDrive = code == 12 && !retry;
            if (code == 12 && retry) pending[13] = 3; // A disagreement cannot cross a handoff.
            Sample expected = returnToDrive ? Sample.DRIVE : rescue ? Sample.D6 : Sample.UNAVAILABLE;
            FutureTask<Void> earlier;
            ms += 100;
            synchronized (selectorEntry()) {
                earlier = queueSelector(pending);
                if (returnToDrive || rescue) current.onNAddInfoReceived(selector(5, 4));
                if (retry) tick(start + 10001 - ms, true, false);
                if (!returnToDrive) current.onNAddInfoReceived(selector(12, 6));
                require(feed.dctPreview(ms, Float.NaN, new ConfirmedDctSelector.Receipt()) == expected,
                        "entry evidence lost before release: " + code + " retry=" + retry + " rescue=" + rescue);
            }
            earlier.get(3, TimeUnit.SECONDS);
            String report = finishSelector(log, expected, returnToDrive ? "RANGE_CODE,"
                    : rescue ? "PADDLE_CANDIDATE,D6" : "PADDLE_CONTEXT_UNCONFIRMED,");
            require((current != original) == retry && report.contains("10001:TEMP_GAP;10001:REGISTERED") == retry
                    && report.contains("\ngear_callbacks=" + (rescue && !returnToDrive ? 4 : 3) + "\n"),
                    "retired or overtaken callback replaced the winner");
        }
    }

    private static void retiredSelectorDelivery() throws Exception {
        for (boolean retained : new boolean[]{false, true}) {
            begin(); long start = ms;
            AdvancedLog log = capture(true);
            NModeListener old = current;
            ms++; temp();
            ms = start + 9700; current.onNAddInfoReceived(selector(5, 1));
            FutureTask<Void> pending;
            synchronized (session()) {
                try {
                    failDetach = retained;
                    tick(start + 10001 - ms, true, false);
                } finally { failDetach = false; }
                require((current == old) == retained, "registration after renewal");
                FutureTask<Void> callback = new FutureTask<>(() -> old.onNAddInfoReceived(selector(7, 0)), null);
                Thread worker = new Thread(callback); worker.start(); awaitBlocked(worker);
                pending = callback;
                current.onNAddInfoReceived(selector(12, 2));
            }
            pending.get(3, TimeUnit.SECONDS);
            finishSelector(log, retained ? Sample.UNAVAILABLE : Sample.D2,
                    retained ? "PADDLE_CONTEXT_UNCONFIRMED," : "PADDLE_CANDIDATE,D2");
        }
    }

    private static void expandedOwnership() throws Exception {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            android.os.Build.PRODUCT = PRODUCT; android.os.Build.VERSION.INCREMENTAL = BUILD;
            for (boolean tied : new boolean[]{false, true}) {
                begin();
                current.onNAddInfoReceived(selector(0, 0)); feed.observePark(ms);
                FutureTask<Void> pending;
                ms++;
                synchronized (selectorEntry()) {
                    if (tied) require(reports.start(GearFeedback.Transmission.DCT, PRODUCT, BUILD, ms, true), "expanded");
                    pending = queueSelector(selector(8, 3));
                    if (!tied) require(reports.start(GearFeedback.Transmission.DCT, PRODUCT, BUILD, ms - 1, true), "late publication");
                    ms++;
                }
                pending.get(3, TimeUnit.SECONDS);
                Frame f = PerformanceTelemetry.vehicleUnavailable();
                checkPresentation(null, f, -1, ConfirmedDctSelector.Readout.M3);
                feed.sampleFeedback(ms, Float.NaN, Float.NaN, 12, f, Float.NaN, false);
                ms += 250; current.onNAddInfoReceived(selector(8, 4));
                feed.sampleFeedback(ms, Float.NaN, Float.NaN, 12, f, Float.NaN, false);
                reports.stop(ms + 1, GearFeedback.End.USER);
                String text = reports.text(); reports.discard();
                String[] rows = text.split("\npoll,");
                require(rows.length == 3 && text.contains("\npackets=1\n") && !text.contains(",M3\n")
                        && rows[1].split("\n", 2)[0].endsWith(",,CONFIRMED_PARK,")
                        && rows[2].startsWith((tied ? "251" : "252") + ",") && rows[2].contains(",0,CONFIRMED_PARK,M4\n"),
                        "old callback age or label crossed into expanded diagnostics: " + rows[1]);
            }
        } finally {
            android.os.Build.PRODUCT = product; android.os.Build.VERSION.INCREMENTAL = build;
        }
    }

    private static void invertedSelectorClocks() throws Exception {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            android.os.Build.PRODUCT = PRODUCT;
            android.os.Build.VERSION.INCREMENTAL = BUILD;
            for (int next : new int[]{5, 8, 12}) for (boolean retry : new boolean[]{false, true})
                    for (int gap : new int[]{499, 500}) {
                begin(); long start = ms;
                AdvancedLog log = capture(true);
                ms++; temp();
                current.onNAddInfoReceived(selector(0, 0));
                factoryDelivery(log, ms, 0); feed.observePark(ms);
                ms = start + 9400; movingRange(log, 5);
                ms += 100; current.onNAddInfoReceived(selector(5, 1));
                ms += 50; current.onNAddInfoReceived(selector(12, 3));
                checkPresentation(log, PerformanceTelemetry.vehicleUnavailable(), -1, ConfirmedDctSelector.Readout.D3);
                // Replay the samples of two overlapping callbacks in entry order. The first
                // yielded before reading its clock, the second immediately after reading it.
                long secondAt = start + 9650;
                ms = secondAt + 1; current.onNAddInfoReceived(selector(next == 8 ? 8 : 12, 2));
                byte[] later = selector(next == 12 ? 12 : 5, 4);
                if (next == 12) later[13] = 3;
                FutureTask<Void> second;
                synchronized (session()) {
                    ms = secondAt; second = queueSelector(later); ms = secondAt + 1;
                }
                second.get(3, TimeUnit.SECONDS);
                ms = secondAt + 20;
                ConfirmedDctSelector.Readout expected = next == 12 ? ConfirmedDctSelector.Readout.UNAVAILABLE
                        : ConfirmedDctSelector.Readout.DRIVE;
                ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
                require(feed.displaySelector(ms, Float.NaN, false, receipt) == expected,
                        "main ignored later entry with earlier stamp");
                if (next != 12) require(receipt.forLabel("D") == secondAt, "original Drive stamp");
                checkPresentation(log, PerformanceTelemetry.vehicleUnavailable(), -1, expected);
                log.poll(ms, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
                if (retry) tick(start + 10001 - ms, true, false);
                ms = secondAt + gap; current.onNAddInfoReceived(selector(12, 6));
                boolean valid = gap == 499 && (next != 12 || !retry);
                String text = finishSelector(log, valid ? Sample.D6 : Sample.UNAVAILABLE,
                        valid ? "PADDLE_CANDIDATE,D6" : "PADDLE_CONTEXT_UNCONFIRMED,");
                String row = text.split("\nselector_check,")[1].split("\n")[0];
                require(row.endsWith(next == 12 ? ",20,41,12,4,3,8,1,,TARGET_CONFLICT,"
                        : ",20,41,5,4,4,8,1,D,RANGE_CODE,"), "latest receipt and original age: " + row);
                require(!text.contains("\nshift,9650,") && text.contains("10001:TEMP_GAP;") == retry,
                        "no backward shift rows; real retry only");
            }
        } finally {
            android.os.Build.PRODUCT = product;
            android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: inverted selector clocks, original expiry, disagreement and Drive recovery across retry");
    }

    private enum ReturnFence { NONE, MATCHING_POLL, NEWER_ENTRY }

    private static void driveReturn(int first, int lag, int age, boolean inFlight, boolean retry,
                                    ReturnFence fence) throws Exception {
        begin(); long start = ms, driveAt = start + 9500;
        AdvancedLog log = capture(true);
        ms++; temp(); current.onNAddInfoReceived(selector(0, 0));
        factoryDelivery(log, ms, 0); feed.observePark(ms);
        ms = start + 9300; movingRange(log, 5);
        ms += 40; current.onNAddInfoReceived(selector(5, 1));
        ms += 50; current.onNAddInfoReceived(selector(12, 3));
        checkPresentation(log, movingRange(log, 0), ms, Readout.D3);

        // As in invertedSelectorClocks, replay the two receipt stamps in listener order.
        // A sampled time last. B owns the return, but waits on Session before publication.
        ms = driveAt + lag; current.onNAddInfoReceived(selector(first, 2));
        FutureTask<Void> pending;
        Receipt main = new Receipt(), auto = new Receipt();
        Readout base; Sample prior, presented;
        long frameAt = driveAt + 490;
        Frame moving;
        synchronized (session()) {
            ms = driveAt; pending = queueSelector(selector(5, 4));
            ms = driveAt + 350;
            if (fence == ReturnFence.MATCHING_POLL) movingRange(log, 5);
            if (fence == ReturnFence.NEWER_ENTRY) {
                current.onNAddInfoReceived(selector(5, 1)); current.onNAddInfoReceived(selector(12, 8));
            }
            ms = frameAt; moving = movingRange(log, 0);
            base = feed.displaySelector(ms, Float.NaN, false, main);
            prior = feed.dctPreview(ms, Float.NaN, auto);
            require(prior == (fence == ReturnFence.NEWER_ENTRY ? Sample.D8 : first == 8 ? Sample.M2 : Sample.D2)
                    && base == (prior == Sample.M2 ? Readout.M2 : Readout.UNAVAILABLE), "prior main/automatic target");
            presented = prior.readout == base ? Sample.OFF : prior;
            if (!inFlight) log.display(frameAt, base, presented, -1, main, auto);
            ms = driveAt + age;
        }
        pending.get(3, TimeUnit.SECONDS);
        if (inFlight) log.display(frameAt, base, presented, -1, main, auto);
        reports.pollAdvanced(ms, moving, frameAt, 0, Float.NaN); // No redraw since B.
        Readout afterMain = feed.displaySelector(ms, Float.NaN, false, new Receipt());
        Sample after = feed.dctPreview(ms, Float.NaN, new Receipt());
        if (retry) tick(start + 10001 - ms, true, false);
        if (retry || age >= 500) ms++;
        current.onNAddInfoReceived(selector(12, 6));
        Sample next = feed.dctPreview(ms, Float.NaN, auto);
        log.display(ms, Readout.UNAVAILABLE, next, -1, new Receipt(), auto);
        ms += 250; reports.pollAdvanced(ms, moving, frameAt, 0, Float.NaN);
        ms += 250; current.onNAddInfoReceived(selector(5, 2)); current.onNAddInfoReceived(selector(12, 7));
        String text = finishSelector(log, Sample.D7, "PADDLE_CANDIDATE,D7");
        String[] p = text.split("\npoll,"), s = text.split("\nselector_check,");
        require(p.length == 4 && s.length == 4 && !text.contains("\nshift,9500,")
                && text.contains("10001:TEMP_GAP;10001:REGISTERED") == retry, "receipt chronology and renewal");
        boolean kept = fence != ReturnFence.NONE, eligible = kept || (age == 499 && !retry);
        Sample expected = kept ? prior : age == 499 ? Sample.DRIVE : Sample.UNAVAILABLE;
        String oldRow = s[1].split("\n", 2)[0], nextRow = s[2].split("\n", 2)[0];
        require(after == expected && afterMain == (expected == Sample.DRIVE ? Readout.DRIVE : Readout.UNAVAILABLE)
                && next == (eligible ? Sample.D6 : Sample.UNAVAILABLE)
                && oldRow.endsWith(kept ? "," + prior.label + ",PADDLE_CANDIDATE," + prior.label
                        : age == 499 ? ",,RANGE_CODE," : ",,STALE_RECEIPT,")
                && p[1].split("\n", 2)[0].endsWith(kept ? "," + prior.label + ",D," + prior.label.charAt(1) + ",automatic" : ",,,,,")
                && nextRow.endsWith(eligible ? ",D6,PADDLE_CANDIDATE,D6" : ",,PADDLE_CONTEXT_UNCONFIRMED,")
                && p[2].split("\n", 2)[0].endsWith(eligible ? ",D6,D,6,automatic" : ",,,,,"),
                "Drive age=" + age + " lag=" + lag + " fence=" + fence + " retry=" + retry + " inFlight=" + inFlight
                        + " expected=" + expected + " main/auto=" + afterMain + "/" + after + " next=" + next
                        + " V9=" + oldRow + " -> " + nextRow);
    }

    private static void expiredDriveReturns() throws Exception {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            android.os.Build.PRODUCT = PRODUCT; android.os.Build.VERSION.INCREMENTAL = BUILD;
            for (boolean retry : new boolean[]{false, true}) for (boolean inFlight : new boolean[]{false, true}) {
                for (ReturnFence fence : new ReturnFence[]{ReturnFence.MATCHING_POLL, ReturnFence.NEWER_ENTRY})
                    driveReturn(12, 50, 500, inFlight, retry, fence);
                for (int first : new int[]{12, 8}) for (int age : new int[]{499, 500, 501})
                    driveReturn(first, 50, age, inFlight, retry, ReturnFence.NONE);
                driveReturn(12, 1, 500, inFlight, retry, ReturnFence.NONE);
            }
        } finally {
            android.os.Build.PRODUCT = product; android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: expired Drive retires the previous target, paired V9 and handoff, not a newer reading");
    }

    private static void firstAutomaticAfterFallback() {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            for (boolean matched : new boolean[]{false, true}) for (int code : new int[]{5, 8, 6}) {
                android.os.Build.PRODUCT = matched ? PRODUCT : "other";
                android.os.Build.VERSION.INCREMENTAL = BUILD;
                begin();
                AdvancedLog log = capture(matched);
                ms++; Frame drive = movingRange(log, 5);
                checkPresentation(log, drive, ms, ConfirmedDctSelector.Readout.DRIVE);
                ms++; current.onNAddInfoReceived(selector(code, 3));
                ms++; current.onNAddInfoReceived(selector(5, 1)); // Not another presentation.
                ms++; Frame missing = movingRange(log, 0);
                reports.pollAdvanced(ms, missing, ms, 0, Float.NaN);
                ms++; checkPresentation(log, missing, ms - 1, ConfirmedDctSelector.Readout.DRIVE);
                ms += 250; reports.pollAdvanced(ms, missing, ms - 251, 0, Float.NaN);
                reports.stop(ms + 1, GearFeedback.End.USER);
                String report = reports.text(); reports.discard();
                String[] p = report.split("\npoll,"), s = report.split("\nselector_check,");
                require(p.length == 3 && s.length == 3 && p[1].split("\n", 2)[0].endsWith(code == 5 ? ",D,D,,main" : ",,,,,")
                        && s[1].split(",", -1)[9].equals(code == 5 ? "D" : "") && s[2].split(",", -1)[9].equals("D"),
                        "paired-only presentation survived a first conflicting callback " + code);
            }
        } finally {
            android.os.Build.PRODUCT = product;
            android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: first automatic decision can veto but cannot refresh a paired-only presentation");
    }

    private static void opposedMainFallback() throws Exception {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            android.os.Build.PRODUCT = PRODUCT;
            android.os.Build.VERSION.INCREMENTAL = BUILD;
            for (int raw : new int[]{0, 6, 7}) for (int code : new int[]{5, 8})
                    for (boolean queued : new boolean[]{true, false}) for (boolean releaseFirst : new boolean[]{false, true}) {
                begin(); ms++;
                current.onNAddInfoReceived(selector(0, 0));
                factoryDelivery(null, ms, 0); feed.observePark(ms);
                ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
                require(feed.selectorDetection() == ConfirmedDctSelector.Detection.CONFIRMED_PARK
                        && feed.dctPreview(ms, 0, receipt) == Sample.OFF, "main-only independent Park");
                ms += 125; movingRange(null, 0);
                ms += 125; FutureTask<Void> pending = null;
                synchronized (session()) {
                    if (queued) pending = queueSelector(selector(code, 3));
                    else current.onNAddInfoReceived(selector(code, 3));
                    if (raw == 0) factoryDelivery(null, ms, 0);
                    else movingRange(null, raw);
                    if (releaseFirst) movingRange(null, 0);
                }
                if (pending != null) pending.get(3, TimeUnit.SECONDS);
                ms += 125; Frame missing = movingRange(null, 0);
                require(feed.displaySelector(ms, Float.NaN, false, receipt) == ConfirmedDctSelector.Readout.UNAVAILABLE,
                        "opposed main survived range=" + raw + " code=" + code + " queued=" + queued);
                checkPresentation(null, missing, ms, ConfirmedDctSelector.Readout.UNAVAILABLE);
                current.onNAddInfoReceived(selector(code, 4));
                checkPresentation(null, missing, ms, code == 5 ? ConfirmedDctSelector.Readout.DRIVE : ConfirmedDctSelector.Readout.M4);
            }
        } finally {
            android.os.Build.PRODUCT = product;
            android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: main-only queued and delivered ranges cannot return after opposition and moving zero");
    }

    private static byte[] manualCode(int gear) {
        byte[] p = new byte[41];
        p[4] = (byte) gear;
        p[13] = p[14] = 7; p[18] = 3; // unrelated targets and shift advice
        return p;
    }

    private static void clearManualPoll() { feed.manualGearPoll(ms, ms, 35, 0, Float.NaN); }

    private static void manualPacket(int code) {
        ms += 100;
        clearManualPoll();
        current.onNAddInfoReceived(manualCode(code));
    }

    private static void manualGearPreview() throws Exception {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            for (String[] profile : new String[][]{{"wp_daudioplus_cn7npe_us", BUILD},
                    {"wp_daudioplus_cn7npe_us", "eng.vmadmin.20260903.174430"}, {PRODUCT, BUILD}}) {
                android.os.Build.PRODUCT = profile[0]; android.os.Build.VERSION.INCREMENTAL = profile[1];
                begin();
                manualPacket(3); manualPacket(3);
                require(feed.manualGear(ms) == null && !reports.active(), "off by default");
                feed.setManualGearEnabled(true);
                for (int n = 1; n <= 6; n++) {
                    manualPacket(n);
                    require("—".equals(feed.manualGear(ms)), "wait for second packet, no previous digit");
                    current.onNAddInfoReceived(manualCode(n));
                    require("—".equals(feed.manualGear(ms)), "same tick is not confirmation");
                    manualPacket(n);
                    require((n + "?").equals(feed.manualGear(ms)), "real callback, no RPM or log: " + n);
                    require(feed.dctPreview(ms, Float.NaN, new Receipt()) == Sample.OFF
                            && feed.displaySelector(ms, Float.NaN, false, new Receipt()) == Readout.UNAVAILABLE,
                            "manual never publishes a selector or target");
                }
                require("6?".equals(feed.manualGear(ms + 499)) && "—".equals(feed.manualGear(ms + 500)), "expiry");
                ms += 500; manualPacket(6);
                require("—".equals(feed.manualGear(ms)), "no reuse across gap");
                for (byte[] bad : new byte[][]{null, new byte[19], new byte[42], manualCode(0), manualCode(7), manualCode(255)}) {
                    manualPacket(2); manualPacket(2); require("2?".equals(feed.manualGear(ms)), "control");
                    current.onNAddInfoReceived(bad);
                    require("—".equals(feed.manualGear(ms)), "invalid packet must clear");
                }
                for (int offset : new int[]{5, 38}) {
                    manualPacket(4); manualPacket(4);
                    byte[] opposed = manualCode(4); opposed[offset] = (byte) (offset == 5 ? 1 : 8);
                    current.onNAddInfoReceived(opposed);
                    require("—".equals(feed.manualGear(ms)), "nonzero companion byte or eight-speed type");
                }
                // Renew each source without the other. Neither may extend the other's expiry.
                manualPacket(4); manualPacket(4);
                ms += 400; clearManualPoll();
                require("4?".equals(feed.manualGear(ms + 99)) && "—".equals(feed.manualGear(ms + 100)), "quiet N Mode");
                manualPacket(4); manualPacket(4);
                ms += 400; current.onNAddInfoReceived(manualCode(4));
                require("4?".equals(feed.manualGear(ms + 99)) && "—".equals(feed.manualGear(ms + 100)), "quiet factory");
                ms += 100;
                for (float range : new float[]{0, 1, 2, 3, 5, 6, 7, Float.NaN}) {
                    manualPacket(4); manualPacket(4);
                    require("4?".equals(feed.manualGear(ms)), "valid before conflict");
                    feed.manualGearPoll(ms, ms, 0, range, range == 0 ? 1 : Float.NaN);
                    clearManualPoll(); manualPacket(4);
                    require("—".equals(feed.manualGear(ms)), "intervening factory conflict " + range);
                }
                manualPacket(4);
                FutureTask<Void> delayed;
                synchronized (session()) {
                    ms++; delayed = queueSelector(manualCode(0));
                    manualPacket(4);
                }
                delayed.get(3, TimeUnit.SECONDS);
                require("—".equals(feed.manualGear(ms)), "skipped ordinal breaks agreement");
                manualPacket(4); require("4?".equals(feed.manualGear(ms)), "late callback cannot overwrite newer data");
                synchronized (session()) {
                    ms++; delayed = queueSelector(manualCode(3));
                    feed.manualGearPoll(ms, ms, 0, 1, Float.NaN); clearManualPoll();
                }
                delayed.get(3, TimeUnit.SECONDS); manualPacket(3);
                require("—".equals(feed.manualGear(ms)), "queue cannot cross an intervening veto");
                if (profile[0].equals(PRODUCT)) {
                    manualPacket(3);
                    com.hkmc.micom.DriveMode mode = new com.hkmc.micom.DriveMode();
                    mode.mIsValid = 1; mode.mDeviceOnStatus = new byte[16];
                    java.util.Arrays.fill(mode.mDeviceOnStatus, 12, 16, (byte) 1);
                    current.onIndividualDriveModeChanged(mode);
                    require(feed.manualGear(ms) == null, "positive automatic profile wins");
                    require(feed.automaticDetected(), "automatic profile vetoes a manual edit choice");
                    mode.mDeviceOnStatus = new byte[16]; current.onIndividualDriveModeChanged(mode);
                    require("—".equals(feed.manualGear(ms)), "profile change must not revive a previous digit");
                    require(feed.automaticDetected(), "a second profile before redraw cannot erase a DCT edit veto");
                    Handler.drain();
                    require(feed.automaticDetected(), "coalesced notification cannot erase a DCT edit veto");
                }
                byte[] dct = selector(8, 5); dct[4] = 3;
                current.onNAddInfoReceived(dct); manualPacket(3); manualPacket(3);
                require(feed.manualGear(ms) == null, "DCT detection stays independent");
                require(feed.automaticDetected(), "M mode is not a clutch-pedal vehicle");
                current.onNAddInfoReceived(dct);
                require(feed.dctPreview(ms, Float.NaN, new Receipt()) == Sample.M5, "original M target");
                NModeListener retired = current; begin(); clearManualPoll();
                retired.onNAddInfoReceived(manualCode(6)); manualPacket(6);
                require("—".equals(feed.manualGear(ms)), "no cross-session evidence");
                manualPacket(6); require("6?".equals(feed.manualGear(ms)), "new session recovers");
                require(!feed.automaticDetected(), "manual gear candidates alone do not identify a DCT");
                feed.setManualGearEnabled(false);
                require(feed.manualGear(ms) == null && !reports.active() && calls == 1, "off, no capture or subscription");
                feed.setManualGearEnabled(true); manualPacket(6);
                require("—".equals(feed.manualGear(ms)), "re-enabling needs a new pair");
                begin(); temp(); retired = current;
                ms += 9600; manualPacket(2); manualPacket(2);
                require("2?".equals(feed.manualGear(ms)), "pre-renewal pair");
                tick(200, true, false);
                require(current != retired && calls == 2 && "—".equals(feed.manualGear(ms)), "discard on automatic renewal");
                clearManualPoll(); retired.onNAddInfoReceived(manualCode(2)); manualPacket(2);
                require("—".equals(feed.manualGear(ms)), "retired listener cannot supply the first code");
                manualPacket(2); require("2?".equals(feed.manualGear(ms)), "replacement listener");
                feed.suspendRecovery(); require(feed.manualGear(ms) == null, "immediate pause");
                feed.setManualGearEnabled(false);
            }
            for (String[] other : new String[][]{{"wp_daudioplus_cn7pe_us", BUILD}, {PRODUCT, "other"},
                    {"wp_daudioplus_cn7npe_us", "other"}}) {
                android.os.Build.PRODUCT = other[0]; android.os.Build.VERSION.INCREMENTAL = other[1];
                begin(); feed.setManualGearEnabled(true); manualPacket(2); manualPacket(2);
                require(feed.manualGearEnabled(), "6MT opt-in must not depend on firmware identity");
                require("—".equals(feed.manualGear(ms)), "tests on other firmware must never interpret byte 4 as a live gear");
            }
        } finally {
            feed.setManualGearEnabled(false); feed.stop(); Handler.drain();
            android.os.Build.PRODUCT = product; android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: 6MT N Mode beta 1–6, no RPM, opt-in, expiry, conflicts, listener order, DCT isolation");
    }

    private static void estimatePoll(float speed, int rpm, float range, float park) {
        ms += 240;
        int word = rpm * 4;
        current.onPowerTorqueTurboBoostReceived(new byte[]{0,(byte)(word >>> 8),(byte)word,0,0,0,0,0});
        feed.manualGearPoll(ms, ms, speed, range, park);
    }

    private static void estimateRun(float kmh, float rpmPerKmh, float range, String expected) {
        for (int i = 0; i < 4; i++) {
            float speed = kmh + i;
            estimatePoll(speed, Math.round(speed * rpmPerKmh), range, Float.NaN);
            require((i == 3 ? expected : "—").equals(feed.manualGear(ms)), "paired gear estimate " + expected + " at " + i);
        }
    }

    private static String estimateReport(boolean enabled) {
        begin(); feed.setManualGearEnabled(enabled);
        AdvancedLog log = reports.startAdvanced(OctaneEvidence.Phase.UNMARKED,
                OctaneEvidence.CalibrationNote.UNKNOWN, "unlisted", "same-inputs", ms, "one.ndash", 49);
        require(log != null, "reports still require their own explicit start");
        for (int i = 0; i < 5; i++) {
            float speed = 40 + i;
            estimatePoll(speed, Math.round(43.7f * speed), Float.NaN, Float.NaN);
            log.poll(ms, PerformanceTelemetry.Frame.fromValues(
                    new PerformanceTelemetry.Metric[]{PerformanceTelemetry.Metric.SPEED}, new float[]{speed}),
                    ms, Float.NaN, Float.NaN);
        }
        require(enabled ? "3?".equals(feed.manualGear(ms)) : feed.manualGear(ms) == null,
                "different live outputs in report comparison controls");
        reports.stop(ms + 1, GearFeedback.End.USER);
        String text = reports.text();
        require(GearReportStore.complete(text) && text.contains("\napp_build=49\n"), "complete V9 output");
        reports.discard();
        return text;
    }

    private static void manualGearEstimate() {
        String product = android.os.Build.PRODUCT, build = android.os.Build.VERSION.INCREMENTAL;
        try {
            android.os.Build.PRODUCT = "another_gen5w";
            android.os.Build.VERSION.INCREMENTAL = "not-a-reference-build";
            float[] bands = {104, 65, 43.7f, 32.9f, 26.5f, 22};
            for (int i = 0; i < bands.length; i++) {
                begin(); feed.setManualGearEnabled(true);
                require(calls == 1 && !reports.active(), "estimate uses the original listener, no recording");
                estimateRun(25 + i * 9, bands[i], i % 2 == 0 ? 0 : Float.NaN, (i + 1) + "?");
                require(((i + 1) + "?").equals(feed.manualGear(ms + 499)) && "—".equals(feed.manualGear(ms + 500)), "expiry uses original receipts");
                require(feed.displaySelector(ms, Float.NaN, false, new Receipt()) == Readout.UNAVAILABLE
                        && feed.dctPreview(ms, Float.NaN, new Receipt()) == Sample.OFF, "estimate is never a factory selector or DCT target");
            }
            begin(); feed.setManualGearEnabled(true);
            estimateRun(28, 65, Float.NaN, "2?");
            current.onPowerTorqueTurboBoostReceived(new byte[0]);
            ms++; current.onPowerTorqueTurboBoostReceived(null);
            require("—".equals(feed.manualGear(ms)), "newer invalid RPM blanks estimate before another speed poll");
            estimateRun(28, 65, Float.NaN, "2?");
            feed.manualGearPoll(ms, ms, 31, 7, Float.NaN);
            estimatePoll(32, 2080, Float.NaN, Float.NaN);
            require("—".equals(feed.manualGear(ms)), "opposing range breaks the run before another draw");
            estimatePoll(32, 2080, Float.NaN, 1);
            estimateRun(28, 120.9f, Float.NaN, "—");
            for (int i = 0; i < 9; i++) estimatePoll(30, 1950, Float.NaN, Float.NaN);
            require("—".equals(feed.manualGear(ms)), "constant RPM/speed coincidence cannot qualify the first digit");
            feed.manualGearPoll(ms, ms, 0, 0, Float.NaN);
            estimateRun(30, 65, 0, "2?");
            estimatePoll(33, 1442, 0, Float.NaN);
            require("—".equals(feed.manualGear(ms)), "new ratio blanks during a shift");
            feed.manualGearPoll(ms, ms, 0, 0, Float.NaN);
            estimateRun(38, 43.7f, 0, "3?");
            feed.suspendRecovery(); require(feed.manualGear(ms) == null, "pause retires estimate immediately");
            begin(); require("—".equals(feed.manualGear(ms)), "no previous estimate across reopen");
            feed.setManualGearEnabled(false);
            require(feed.manualGear(ms) == null && !reports.active(), "estimate stays optional and display-only");

            begin();
            feed.updateDctPreview(ms, ms, Float.NaN); // A fresh stopped round confirmed independent Park.
            feed.updateDctPreview(++ms, -1, Float.NaN); // A later round no longer reports one.
            feed.setManualGearEnabled(true);
            for (int i = 0; i < 5; i++) estimatePoll(30 + i, (30 + i) * 65, Float.NaN, Float.NaN);
            String afterPark = feed.manualGear(ms);
            require(afterPark == null || "—".equals(afterPark),
                    "confirmed factory Park must veto the estimate even after the Park poll expires");
            require(estimateReport(false).equals(estimateReport(true)), "estimate never changes captured V9 bytes for the same inputs");
        } finally {
            feed.setManualGearEnabled(false); feed.stop(); Handler.drain();
            android.os.Build.PRODUCT = product; android.os.Build.VERSION.INCREMENTAL = build;
        }
        System.out.println("PASS: 6MT estimate on unlisted firmware; all six coupled bands, real RPM receipts, expiry and inhibition");
    }

    public static void main(String[] args) throws Exception {
        manualGearPreview();
        manualGearEstimate();
        expiredDriveReturns();
        invertedSelectorClocks();
        opposedMainFallback();
        firstAutomaticAfterFallback();
        expandedOwnership();
        retiredSelectorDelivery();
        selectorEntryOrder();
        displayOwnership();
        selectorOwner();
        selectorEntryAge();
        opposedLabels();
        consentBoundary();
        delayedRange();
        timestampedRange();
        lateOpposition();
        splitDelivery();
        directConflict();
        supersededSequence();
        missingRound();
        supersededDisagreement();
        delayedManualSelector();
        selectorArrivalOrder();
        selectorInterruptions();
        queuedDrive();
        deliveredConflict();
        opposedBetweenDraws();
        queuedDriveAtExpiry();
        queuedPaddle();
        paddleReportRenewal();
        paddleRenewal();
        passiveComparison();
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
        require(GearReportStore.complete(report) && report.contains("\npacket_change,thermal,2,1,1,SINGLE,\n")
                && report.contains("\npacket_change,chassis,7,1,1,SINGLE,\n")
                && report.contains("\npacket_change,gear,41,1,1,SINGLE,\n")
                && report.contains("\npacket_change,power,8,2,2,CONSTANT,\n"), "all four listener paths supply comparison evidence");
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

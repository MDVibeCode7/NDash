"""Exercise the Activity's charge receipt and first drive-log offer with host-side services."""
import os
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
java = root / 'ndash/src/main/java'
fixtures = root / 'tests/receiver'
app = (java / 'one/ndash/NDashActivity.java').read_text(encoding='utf-8')
feed = (java / 'one/ndash/FactoryTelemetryFeed.java').read_text(encoding='utf-8')
status, = re.findall(r'    enum Status \{.*?\n    \}', feed, re.S)
timeout, = re.findall(r'    private static final long TIMEOUT_MS = \d+;', feed)
lease, = re.findall(r'    SelectorBatteryDetails selectorBatteryDetails\(long now\) \{.*?\n    \}', feed, re.S)
observe, = re.findall(r'        if \(status != FactoryTelemetryFeed\.Status\.CHECKING\) \{.*?\n        \}', app, re.S)
frame, = re.findall(r'    private Frame readFrame\(long now\) \{.*?\}', app, re.S)
first, = re.findall(r'^\s*(recorder\.offer\(0, [^;]+;)', app, re.M)

harness = '''package one.ndash;
import android.os.*;
import java.io.File;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import one.ndash.BatteryRecording.FactoryTelemetryFeed.Status;
import one.ndash.PerformanceTelemetry.*;

public final class BatteryRecording {
    static class FactoryTelemetryFeed {
        STATUS
        static class SelectorBatteryDetails { Frame frame; FactoryGetter.Sample battery; long observedAt; }
        final SelectorBatteryDetails details = new SelectorBatteryDetails();
        final SelectorBatteryDetails latestDetails = details;
        TIMEOUT
        LEASE
    }
    static class Engine {
        Frame readings(long now) { return Frame.fromValues(new Metric[]{Metric.RPM}, new float[]{2100}); }
    }
    final Engine engine = new Engine();
    final FactoryTelemetryFeed car = new FactoryTelemetryFeed();
    final BatteryCharge charge = new BatteryCharge(getClass().getClassLoader(), new Handler(), Runnable::run);
    final BatteryChargeTest.Hscan source = new BatteryChargeTest.Hscan();
    final FactoryGetter getter = FactoryGetter.bind(source.getClass(), "getBatSoc", false);
    Frame hscan;
    FRAME
    void poll(Number reply, long now) {
        poll(reply, now, now);
    }
    void poll(Number reply, long at, long now) {
        SystemClock.ms = at;
        source.reply = reply;
        car.details.battery = getter.read(source, at);
        car.details.observedAt = at;
        car.details.frame = PerformanceTelemetry.factoryReadings(25,
                Collections.singletonMap(FactoryChannel.BATTERY, car.details.battery.raw));
        receipt(Status.LIVE, car.details.frame, at, now);
        tick(now);
    }
    void receipt(Status status, Frame readings, long speedObservedAt, long now) {
        hscan = readings;
        SystemClock.ms = now;
        OBSERVE
    }
    void tick(long now) {
        SystemClock.ms = now;
        charge.refresh(now);
        Handler.drain();
    }
    SessionLog.Data record(File dir, long logClock) throws Exception {
        CompletableFuture<Recording.Result> saved = new CompletableFuture<>();
        Recording recorder = new Recording(dir, 1700000000000L, saved::complete);
        try { FIRST } finally { recorder.finish(); }
        Recording.Result result = saved.get(5, TimeUnit.SECONDS);
        if (result.error != null) throw result.error;
        return SessionLog.read(dir, result.entry);
    }
    void failedReceipts(File dir, BatteryChargeTest.Body body, long now) throws Exception {
        StringBuilder failures = new StringBuilder();
        Frame blank = PerformanceTelemetry.vehicleUnavailable();
        for (Status status : new Status[]{Status.TIMED_OUT, Status.READ_FAILED, Status.DENIED, Status.BUSY,
                Status.INCOMPATIBLE, Status.LIVE, Status.WAITING}) {
            body.bus = 65;
            poll(0, now);
            int calls = body.first;
            body.bus = 82;
            SystemClock.ms = now += 1000;
            charge.refresh(now);
            if (readFrame(now).get(Metric.BATTERY_CHARGE) != 65 || body.second != calls + 1)
                throw new AssertionError("missing prior or queued BCM");
            // LIVE: correct time but different frame. WAITING: correct frame but different time.
            if (status == Status.LIVE) receipt(status, blank, car.details.observedAt, now);
            else if (status == Status.WAITING) receipt(status, hscan, now, now);
            else receipt(status, blank, -1, now);
            float prior = readFrame(now).get(Metric.BATTERY_CHARGE);
            Handler.drain();
            float queued = readFrame(now).get(Metric.BATTERY_CHARGE);
            tick(now += 1000);
            if (!Float.isNaN(prior) || !Float.isNaN(queued) || charge.current(now) != null || body.first != calls + 1)
                failures.append(status + " prior=" + prior + " queued=" + queued + " extra calls=" + (body.first - calls - 1) + "; ");
            now += 1000;
        }
        body.bus = 73;
        for (Status status : new Status[]{Status.NO_SERVICE, Status.NO_LIBRARY, Status.WAITING}) {
            car.details.observedAt = now;
            car.details.frame = blank;
            source.reply = null;
            car.details.battery = getter.read(source, now);
            receipt(status, blank, status == Status.WAITING ? now : -1, now);
            tick(now);
            if (readFrame(now).get(Metric.BATTERY_CHARGE) != 73 || charge.current(now).at != now)
                throw new AssertionError("missing recovery on " + status);
            now += 1000;
        }
        car.details.battery = BatteryChargeTest.failedPrimary(new SecurityException());
        car.details.observedAt = now;
        car.details.frame = PerformanceTelemetry.factoryReadings(25, Collections.emptyMap());
        receipt(Status.LIVE, car.details.frame, now, now);
        tick(now);
        SessionLog.Data denied = record(new File(dir, "denied"), now);
        if (denied.size() != 1 || denied.valueAt(0, Metric.SPEED) != 25 || denied.valueAt(0, Metric.RPM) != 2100)
            throw new AssertionError("denied battery lost unrelated channels");
        if (!Float.isNaN(denied.valueAt(0, Metric.BATTERY_CHARGE)))
            failures.append("denied log charge=" + denied.valueAt(0, Metric.BATTERY_CHARGE));
        if (failures.length() != 0) throw new AssertionError(failures.toString());
    }
    void verify(File dir) throws Exception {
        BatteryChargeTest.Body body = new BatteryChargeTest.Body();
        ServiceManager.bcm = body;
        long logClock = 1000;
        poll(0, logClock);
        SessionLog.Data log = record(dir, logClock);
        if (log.size() != 1 || log.timeAt(0) != 0 || log.valueAt(0, Metric.BATTERY_CHARGE) != 65)
            throw new AssertionError("first recorded sample lost BCM charge");
        if (log.valueAt(0, Metric.SPEED) != 25 || log.valueAt(0, Metric.RPM) != 2100)
            throw new AssertionError("recording lost factory or engine readings");
        if (hscan != car.details.frame || !Float.isNaN(hscan.get(Metric.BATTERY_CHARGE)))
            throw new AssertionError("recording changed raw HSCAN evidence");
        if (!Float.isNaN(readFrame(2500).get(Metric.BATTERY_CHARGE)))
            throw new AssertionError("recording retained expired charge");
        poll(Float.NaN, 3000);
        if (charge.current(3000) != null) throw new AssertionError("Activity treated numeric NaN as absent");
        long now = 3000;
        for (Number bad : new Number[]{255, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            for (int age : new int[]{1499, 1500, 1550, -1}) {
                now += 2000;
                poll(bad, now - age, now);
                if ((car.selectorBatteryDetails(now) != null) != (age == 1499))
                    throw new AssertionError("unexpected selector lease: " + age);
                if (body.first != 1 || !Float.isNaN(readFrame(now).get(Metric.BATTERY_CHARGE)))
                    throw new AssertionError("BCM masked " + bad + " at age " + age);
            }
        }
        failedReceipts(dir, body, now + 2000);
        System.out.println("PASS: first recorded charge, merged readings, raw isolation, expiry and invalid HSCAN");
        System.out.println("PASS: failed and unpaired polls retire BCM, legitimate absence recovers, denied log is blank");
    }
    public static void main(String[] args) throws Exception { new BatteryRecording().verify(new File(args[0])); }
}
'''.replace('OBSERVE', observe).replace('FRAME', frame).replace('FIRST', first)
harness = harness.replace('STATUS', status).replace('TIMEOUT', timeout).replace('LEASE', lease)

with tempfile.TemporaryDirectory() as directory:
    probe = Path(directory) / 'BatteryRecording.java'
    probe.write_text(harness, encoding='utf-8')
    subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-d', directory,
                    '-sourcepath', os.pathsep.join(map(str, (fixtures, java))),
                    str(fixtures / 'BatteryChargeTest.java'), str(probe)], check=True)
    subprocess.run(['java', '-cp', directory, 'one.ndash.BatteryRecording', directory], check=True)

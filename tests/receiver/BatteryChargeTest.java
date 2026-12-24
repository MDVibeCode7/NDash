package one.ndash;

import android.os.Handler;
import android.os.IBinder;
import android.os.ServiceManager;
import android.os.SystemClock;
import com.hkmc.bcm.IBCMService;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import static one.ndash.PerformanceTelemetry.Metric.*;

/** Exercise the real name and descriptor checks using only host-side factory stand-ins. */
public final class BatteryChargeTest {
    static final class Body implements IBinder, IBCMService {
        String descriptor = "com.hkmc.bcm.IBCMService";
        int control = -1, bus = 65, first, second, unexpected;
        boolean alive = true, denied;
        Runnable afterFirst = () -> { };
        public boolean isBinderAlive() { return alive; }
        public String getInterfaceDescriptor() { return descriptor; }
        public int getBatSoc_M() {
            first++;
            if (denied) throw new SecurityException();
            afterFirst.run();
            return control;
        }
        public int getSocStatus() { second++; return bus; }
        public int getBatSocSegment() { unexpected++; return 3; }
        public int getSocStatus(int unused) { unexpected++; return 99; }
    }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static Frame raw(float primary) {
        return PerformanceTelemetry.factoryReadings(25, Collections.singletonMap(FactoryChannel.BATTERY, primary));
    }
    private static void firstReading() {
        Body body = new Body();
        ServiceManager.bcm = body;
        long now = SystemClock.ms = 1000;
        Frame hscan = raw(0);
        BatteryCharge charge = new BatteryCharge(Body.class.getClassLoader(), new Handler(), Runnable::run);
        charge.observe(0, now, now);
        charge.refresh(now);
        Handler.drain();
        Frame dashboard = charge.apply(hscan, now);
        check(dashboard.get(BATTERY_CHARGE) == 65, "zero primary and missing control: body bus must supply 65%");
        check(Float.isNaN(hscan.get(BATTERY_CHARGE)), "raw evidence must not acquire a BCM value");
        check(body.first == 1 && body.second == 1 && body.unexpected == 0, "wrong call order or shape");
        check(dashboard.get(SPEED) == 25 && Float.isNaN(dashboard.get(GEAR_SELECTOR)), "charge changed speed or Park");
        check(charge.current(now).at == now && charge.describe(now).contains("BCM status"), "source and age");
    }
    private static BatteryCharge start(Body body) {
        ServiceManager.bcm = body;
        ServiceManager.checks = 0;
        SystemClock.ms = 1000;
        BatteryCharge charge = new BatteryCharge(Body.class.getClassLoader(), new Handler(), Runnable::run);
        charge.observe(Float.NaN, -1, 1000);
        return charge;
    }
    private static void tick(BatteryCharge charge, long at) {
        SystemClock.ms = at;
        charge.refresh(at);
        Handler.drain();
    }
    public static final class Hscan {
        Number reply;
        public Number getBatSoc() { return reply; }
    }
    private static void primaryReplies() {
        Hscan hscan = new Hscan();
        FactoryGetter getter = FactoryGetter.bind(Hscan.class, "getBatSoc", false);
        Body body = new Body();
        ServiceManager.bcm = body;
        BatteryCharge charge = new BatteryCharge(Body.class.getClassLoader(), new Handler(), Runnable::run);
        long now = 1000;
        FactoryGetter.Sample absent = FactoryGetter.bind(Object.class, "getBatSoc", false).read(hscan, now);
        check(absent.status == FactoryGetter.Status.NOT_EXPOSED, "missing getBatSoc");
        charge.observe(absent, now, now);
        tick(charge, now);
        BatteryCharge.Reading reading = charge.current(now);
        check(reading != null && reading.percent == 65 && "BCM status".equals(reading.source), "absent getter must permit BCM");
        for (Number bad : new Number[]{Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Double.NaN}) {
            now += 1000;
            hscan.reply = null;
            FactoryGetter.Sample empty = getter.read(hscan, now);
            check(empty.status == FactoryGetter.Status.NO_VALUE && Float.isNaN(empty.raw), "null diagnostics");
            charge.observe(empty, now, now);
            tick(charge, now);
            reading = charge.current(now);
            check(reading != null && reading.percent == 65 && reading.at == now, "null must permit BCM");

            now += 1000;
            hscan.reply = bad;
            FactoryGetter.Sample corrupt = getter.read(hscan, now);
            check(corrupt.status == FactoryGetter.Status.NO_VALUE && Float.isNaN(corrupt.raw), "nonfinite diagnostics");
            int calls = body.first;
            charge.observe(corrupt, now, now);
            tick(charge, now);
            check(charge.current(now) == null && body.first == calls, "BCM masked numeric getBatSoc: " + bad);
        }
    }
    public static final class DoubleHscan {
        double reply;
        public double getBatSoc() { return reply; }
        public double getAccelPdlVal() { return reply; }
    }
    // A conversion from an unknown Number cannot certify an exact placeholder.
    private static class Opaque extends Number {
        final double approximate;
        Opaque(double approximate) { this.approximate = approximate; }
        public int intValue() { return (int) approximate; }
        public long longValue() { return (long) approximate; }
        public float floatValue() { return (float) approximate; }
        public double doubleValue() { return approximate; }
        public String toString() { throw new AssertionError("do not parse a vendor Number"); }
    }
    private static void acceptedPrimary(FactoryGetter.Sample sample, float expected) {
        Body body = new Body();
        ServiceManager.bcm = body;
        BatteryCharge charge = new BatteryCharge(Body.class.getClassLoader(), new Handler(), Runnable::run);
        charge.observe(sample, 1000, 1000);
        tick(charge, 1000);
        boolean placeholder = expected == 0 || expected == -1;
        Frame frame = raw(sample.raw);
        check(sample.status == FactoryGetter.Status.VALUE && sample.raw == expected, "primary diagnostics: " + expected);
        check(charge.apply(frame, 1000).get(BATTERY_CHARGE) == (placeholder ? 65 : expected)
                && body.first == (placeholder ? 1 : 0), "wrong primary selection: " + expected);
        check(Float.isNaN(frame.get(BATTERY_CHARGE)) == placeholder, "raw primary changed: " + expected);
    }
    private static void rejectedPrimary(FactoryGetter.Sample sample, String label, StringBuilder failures) {
        Body body = new Body();
        BatteryCharge charge = start(body);
        tick(charge, 1000);
        body.bus = 82;
        SystemClock.ms = 2000;
        charge.refresh(2000); // Hold the new BCM reply on the main queue while 65 is still fresh.
        check(body.second == 2 && charge.current(2000).percent == 65, "missing prior or pending BCM");
        SystemClock.ms = 2001;
        Frame frame = raw(sample.raw);
        charge.observe(sample, 2001, 2001);
        float prior = charge.apply(frame, 2001).get(BATTERY_CHARGE);
        Handler.drain();
        float queued = charge.apply(frame, 2001).get(BATTERY_CHARGE);
        tick(charge, 3000);
        if (!Float.isNaN(frame.get(BATTERY_CHARGE)) || !Float.isNaN(prior) || !Float.isNaN(queued)
                || charge.current(3000) != null || body.first != 2 || body.second != 2) {
            failures.append('\n').append(label).append(" factory=").append(frame.get(BATTERY_CHARGE))
                    .append(" prior=").append(prior).append(" queued=").append(queued).append(" calls=").append(body.first);
        }
        body.bus = 73;
        charge.observe(0, 4000, 4000);
        tick(charge, 4000);
        check(charge.current(4000).percent == 73, "fresh zero did not recover: " + label);
    }
    public static final class BrokenHscan {
        Throwable failure;
        public int getBatSoc() throws Throwable { throw failure; }
    }
    static FactoryGetter.Sample failedPrimary(Throwable failure) {
        BrokenHscan source = new BrokenHscan();
        source.failure = failure;
        return FactoryGetter.bind(BrokenHscan.class, "getBatSoc", false).read(source, 2001);
    }
    private static void primaryFailures() {
        StringBuilder failures = new StringBuilder();
        for (Throwable failure : new Throwable[]{new IllegalStateException(), new SecurityException(),
                new NoClassDefFoundError()}) {
            FactoryGetter.Sample sample = failedPrimary(failure);
            FactoryGetter.Status expected = failure instanceof SecurityException
                    ? FactoryGetter.Status.DENIED : FactoryGetter.Status.FAILED;
            String label = failure.getClass().getSimpleName() + " reported as " + sample.status;
            if (sample.status != expected) failures.append('\n').append(label).append(", expected ").append(expected);
            rejectedPrimary(sample, label, failures);
        }
        for (FactoryGetter.Status status : new FactoryGetter.Status[]{FactoryGetter.Status.NOT_SEEN,
                FactoryGetter.Status.SKIPPED, FactoryGetter.Status.UNSUPPORTED_TYPE}) {
            rejectedPrimary(FactoryGetter.Sample.only(status), status.label, failures);
        }
        check(failures.length() == 0, "unsuccessful getter must retire BCM (expected blank, calls=2):" + failures);
    }
    private static void primaryPrecision() {
        Hscan number = new Hscan();
        DoubleHscan primitive = new DoubleHscan();
        FactoryGetter boxed = FactoryGetter.bind(Hscan.class, "getBatSoc", false);
        FactoryGetter doubles = FactoryGetter.bind(DoubleHscan.class, "getBatSoc", false);
        for (Number good : new Number[]{-1d, 0d, -0d, 78.5d, 99.999999d, 100d, Float.MIN_VALUE, -1L, 0,
                BigInteger.ZERO, new BigDecimal("-1.000"), new BigDecimal("0.00"), new BigDecimal("78.5"),
                new BigDecimal("100.00"), new Opaque(78.5)}) {
            number.reply = good;
            acceptedPrimary(boxed.read(number, 1000), good.floatValue());
            if (good instanceof Double) {
                primitive.reply = good.doubleValue();
                acceptedPrimary(doubles.read(primitive, 1000), good.floatValue());
            }
        }
        StringBuilder failures = new StringBuilder();
        for (Number bad : new Number[]{-1.00000001d, -0.99999999d, -1e-50d, 1e-50d, 100.000001d,
                new BigDecimal("-1.00000000000000000001"), new BigDecimal("-0.99999999999999999999"),
                new BigDecimal("1e-500"), new BigDecimal("-1e-500"), new BigDecimal("100.00000000000000000001"),
                new Opaque(-1), new Opaque(0), new Opaque(100.000001),
                new Opaque(0) { public double doubleValue() { throw new UnsupportedOperationException(); } },
                -2, 255, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            number.reply = bad;
            FactoryGetter.Sample sample = boxed.read(number, 2001);
            if (bad instanceof Integer) check(sample.status == FactoryGetter.Status.VALUE && sample.raw == bad.intValue(),
                    "lost out-of-range HSCAN diagnostics: " + bad);
            String label = bad instanceof Opaque ? "opaque " + ((Opaque) bad).approximate : bad.getClass().getSimpleName() + " " + bad;
            rejectedPrimary(sample, "Number: " + label, failures);
            if (bad instanceof Double) {
                primitive.reply = bad.doubleValue();
                rejectedPrimary(doubles.read(primitive, 2001), "double: " + bad, failures);
            }
        }
        primitive.reply = 100.000001d;
        check(FactoryGetter.bind(DoubleHscan.class, "getAccelPdlVal", false).read(primitive, 2001).raw == 100f,
                "battery qualification changed another getter");
        check(failures.length() == 0, "invalid getBatSoc reached factory or BCM (expected blank, calls=2):" + failures);
    }
    private static void lateReceipts() {
        for (long at : new long[]{500, 2001}) {
            Body body = new Body();
            BatteryCharge charge = start(body);
            tick(charge, 1000);
            check(charge.current(1000).percent == 65, "missing service must permit BCM");
            SystemClock.ms = 2000;
            charge.refresh(2000); // A second BCM reply is queued behind the incoming poll.
            charge.observe(Float.NaN, at, 2000);
            check(charge.current(2000) == null, "invalid poll retained previous BCM: " + at);
            Handler.drain();
            check(charge.current(2000) == null, "queued BCM survived invalid poll: " + at);
            charge.observe(0, at, 2000);
            tick(charge, 3000);
            check(body.first == 2 && charge.current(3000) == null, "invalid placeholder authorized BCM: " + at);
            charge.observe(-1, 1501, 3000);
            tick(charge, 3000);
            check(body.first == 3 && charge.current(3000).percent == 65, "fresh placeholder did not recover");
        }
    }
    private static void disconnect() {
        Body body = new Body();
        body.afterFirst = () -> body.alive = false;
        BatteryCharge charge = start(body);
        tick(charge, 1000);
        check(body.second == 0 && charge.current(1000) == null, "dead service must not supply a body bus value");
        Body replacement = new Body();
        ServiceManager.bcm = replacement;
        tick(charge, 2000);
        check(charge.current(2000).percent == 65 && replacement.second == 1, "replacement did not recover");
        replacement.control = 81;
        replacement.afterFirst = () -> replacement.alive = false;
        tick(charge, 3000);
        check(charge.current(3000) == null, "service died before its reply");
    }
    public static final class WrongShape {
        public static int getBatSoc_M() { throw new AssertionError(); }
        public Integer getSocStatus() { throw new AssertionError(); }
        public int getSocStatus(int ignored) { throw new AssertionError(); }
    }
    private static void selection() {
        Body body = new Body();
        body.control = 74;
        BatteryCharge charge = start(body);
        charge.observe(78.5f, 995, 1000);
        tick(charge, 1000);
        check(ServiceManager.checks == 0 && charge.current(1000).percent == 78.5f, "primary priority");
        check(charge.apply(raw(78.5f), 1000).get(BATTERY_CHARGE) == 78.5f, "primary unscaled");
        check(!charge.apply(PerformanceTelemetry.vehicleUnavailable(), 1000).hasReadings(), "must not bypass My Dash poll gate");
        check(charge.current(2494).at == 995 && charge.current(2495) == null, "primary original deadline");
        check(Float.isNaN(charge.apply(raw(78.5f), 2495).get(BATTERY_CHARGE)), "expired primary remained visible");
        charge.observe(255, 2500, 2500);
        tick(charge, 2500);
        check(charge.current(2500) == null && ServiceManager.checks == 0, "do not mask unexpected HSCAN data");
        charge.observe(-1, 2600, 2600);
        tick(charge, 2600);
        check(charge.current(2600).percent == 74 && body.first == 1 && body.second == 0, "control must win");
        charge.observe(0, 3480, 3480);
        tick(charge, 3599);
        check(charge.current(3599).at == 2600 && body.first == 1, "redraw or HSCAN renewed BCM");
        body.control = 0;
        body.bus = 100;
        tick(charge, 3600);
        check(charge.current(3600).percent == 100 && body.second == 1, "bus upper bound");
        body.control = 255;
        body.bus = 1;
        tick(charge, 4600);
        check(charge.current(4600).percent == 1, "bus lower bound");
        long at = 4600;
        for (int bad : new int[]{0, -1, -2, 101, 255, Integer.MAX_VALUE}) {
            body.control = body.bus = bad;
            tick(charge, at += 1000);
            check(charge.current(at) == null && !charge.apply(PerformanceTelemetry.vehicleUnavailable(), at).hasReadings(),
                    "invalid or previous value leaked: " + bad);
        }
        check(body.unexpected == 0, "segment or overload used");
        check(FactoryGetter.bindInt(WrongShape.class, "getBatSoc_M").read(null, at).status == FactoryGetter.Status.UNSUPPORTED_TYPE,
                "reject static");
        check(FactoryGetter.bindInt(WrongShape.class, "getSocStatus").read(null, at).status == FactoryGetter.Status.UNSUPPORTED_TYPE,
                "reject boxed return and overload");
    }
    private static void access() {
        BatteryCharge charge = start(null);
        tick(charge, 1000);
        check(charge.current(1000) == null, "absent binder");
        Body body = new Body();
        body.denied = true;
        ServiceManager.bcm = body;
        tick(charge, 2000);
        tick(charge, 3000);
        check(body.first == 1 && body.second == 2 && charge.current(3000).percent == 65, "denial must be per getter");
        charge = start(body);
        ServiceManager.denied = true;
        tick(charge, 1000);
        tick(charge, 2000);
        check(ServiceManager.checks == 1 && charge.current(2000) == null && charge.describe(2000).contains("denied"), "lookup denial");
        ServiceManager.denied = false;
        body.descriptor = "different.api";
        int binds = IBCMService.Stub.bindings;
        charge = start(body);
        tick(charge, 1000);
        check(IBCMService.Stub.bindings == binds && charge.current(1000) == null, "descriptor must precede asInterface");
    }
    private static void timing() {
        Body body = new Body();
        BatteryCharge charge = start(body);
        charge.refresh(1000);
        SystemClock.ms = 1499;
        Handler.drain();
        check(charge.current(1499).at == 1000 && charge.current(999) == null, "dispatch age/clock reversal");
        check(charge.current(2499).percent == 65 && charge.current(2500) == null, "expiry at 1500");
        SystemClock.ms = 3000;
        charge.refresh(3000);
        SystemClock.ms = 3500;
        Handler.drain();
        check(charge.current(3500) == null, "late UI delivery");
        body.afterFirst = () -> SystemClock.ms += 500;
        tick(charge, 4000);
        check(body.second == 2 && charge.current(4500) == null, "expired first call must not launch another");
        body.afterFirst = () -> { };
        SystemClock.ms = 5000;
        charge.refresh(5000);
        charge.observe(91, 5010, 5010);
        SystemClock.ms = 5010;
        Handler.drain();
        check(charge.current(5010).percent == 91, "late body bus replaced primary");
        charge.observe(0, 5020, 5020);
        check(charge.current(5020) == null, "old fallback resurrected");
        SystemClock.ms = 6000;
        charge.refresh(6000);
        charge.stop();
        Handler.drain();
        check(charge.current(6000) == null, "retired reply");
        java.util.ArrayDeque<Runnable> jobs = new java.util.ArrayDeque<>();
        BatteryCharge blocked = new BatteryCharge(Body.class.getClassLoader(), new Handler(), jobs::add);
        blocked.observe(0, 6000, 6000);
        for (int round = 0; round < 100; round++) tick(blocked, 6000 + 125L * round);
        int calls = body.first;
        check(jobs.size() == 1, "a stuck read queued extra calls");
        jobs.remove().run();
        Handler.drain();
        check(body.first == calls && blocked.current(SystemClock.ms) == null, "stale dispatch executed");
        tick(blocked, 20000);
        blocked.stop();
        jobs.remove().run();
        check(body.first == calls && blocked.current(20000) == null, "retired dispatch executed");
        BatteryCharge busy = new BatteryCharge(Body.class.getClassLoader(), new Handler(), task -> {
            throw new java.util.concurrent.RejectedExecutionException();
        });
        busy.observe(0, 20000, 20000);
        tick(busy, 20000);
        check(busy.current(20000) == null && busy.describe(20000).contains("busy"), "busy worker must fail closed");
    }
    public static void main(String[] args) {
        firstReading();
        primaryReplies();
        primaryPrecision();
        primaryFailures();
        selection();
        access();
        timing();
        lateReceipts();
        disconnect();
        System.out.println("PASS: 12V source selection, raw HSCAN isolation, shapes, access, deadlines, retirement and reconnect.");
    }
}

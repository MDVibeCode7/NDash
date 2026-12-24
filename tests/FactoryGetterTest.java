package one.ndash;

import one.ndash.FactoryGetter.Status;
import static one.ndash.NDashSettingsTest.require;

final class FactoryGetterTest {
    public static void main(String[] args) {
        LocalService source = new LocalService();
        FactoryGetter soc = FactoryGetter.bind(LocalService.class, "getBatSoc", false);
        require(soc.read(source, 100).status == Status.FAILED, "an interrupted 12V read is reported");
        require(soc.read(source, 200).status == Status.FAILED && source.socCalls == 1, "failed reads back off instead of flooding the service");
        require(soc.read(source, 2000).raw == 83 && source.socCalls == 2, "a temporary failure can recover and a boxed number is accepted");
        require(FactoryGetter.bind(LocalService.class, "missing", false).read(source, 300).status == Status.NOT_EXPOSED,
                "missing method is distinguishable from denied or invalid data");
        FactoryGetter denied = FactoryGetter.bind(LocalService.class, "denied", false);
        require(denied.read(source, 300).status == Status.DENIED && denied.read(source, 5000).status == Status.DENIED
                && source.deniedCalls == 1, "do not re-call a denied method during this connection");
        require(FactoryGetter.bind(LocalService.class, "nothing", false).read(source, 500).status == Status.NO_VALUE, "a null reply isn't a measured zero");
        require(FactoryGetter.bind(LocalService.class, "badType", false).read(source, 500).status == Status.UNSUPPORTED_TYPE,
                "never invoke a getter with an unsupported return type");
        require(FactoryGetter.bind(LocalService.class, "getGearPStatus", true).read(source, 500).raw == 1,
                "known Park status supports boolean getters on compatible builds");
        require(FactoryGetter.bind(LocalService.class, "getGearPStatus", false).read(source, 500).status == Status.UNSUPPORTED_TYPE,
                "do not reinterpret a boolean as a battery charge or raw gear value");
        handbrake();
        System.out.println("NDash named factory getter type, denied/missing, and transient failure recovery checks passed.");
    }

    private static void handbrake() {
        Lever lever = new Lever();
        FactoryGetter getter = FactoryGetter.bindHandbrake(Lever.class);
        require(getter.read(lever, 0).raw == 0, "released");
        lever.applied = true;
        require(getter.read(lever, 10).raw == 1, "applied even when EPB stays at zero");
        lever.fault = true;
        require(getter.read(lever, 20).status == Status.FAILED && Float.isNaN(getter.read(lever, 21).raw),
                "do not return a previously applied handbrake after a read failure");
        require(FactoryGetter.bindHandbrake(LocalService.class).read(null, 0).status == Status.NOT_EXPOSED,
                "do not substitute transmission Park when lever is unavailable");
        for (Class<?> type : new Class<?>[]{StaticLever.class, WrongType.class}) {
            require(FactoryGetter.bindHandbrake(type).read(null, 0).status == Status.UNSUPPORTED_TYPE,
                    "only the observed zero-argument instance int getter is valid");
        }
    }

    public static final class StaticLever { public static int getParkingBrakeStatus() { throw new AssertionError(); } }
    public static final class WrongType { public boolean getParkingBrakeStatus() { throw new AssertionError(); } }
    public static final class Lever {
        boolean applied, fault;
        public int getEPBStatus() { return 0; }
        public int getParkingBrakeStatus(int unused) { throw new AssertionError(); }
        public int getParkingBrakeStatus() {
            if (fault) throw new IllegalStateException();
            return applied ? 1 : 0;
        }
    }

    public static final class LocalService {
        int socCalls, deniedCalls;
        public Integer getBatSoc() {
            if (++socCalls == 1) throw new IllegalStateException("fixture battery read not ready");
            return 83;
        }
        public boolean getGearPStatus() { return true; }
        public int denied() { deniedCalls++; throw new SecurityException("fixture permission"); }
        public Double nothing() { return null; }
        public String badType() { throw new AssertionError("must not invoke"); }
    }
}

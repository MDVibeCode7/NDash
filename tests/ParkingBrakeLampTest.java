package one.ndash;

import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;
import static one.ndash.NDashSettingsTest.require;

/** Exercise the actual delivery order without a device or a vendor service. */
public final class ParkingBrakeLampTest {
    public static final class Lever {
        int raw, calls;
        boolean denied;
        public int getParkingBrakeStatus() {
            calls++;
            if (denied) throw new SecurityException();
            return raw;
        }
        public int getEPBStatus() { throw new AssertionError("not the mechanical lever"); }
    }

    private static void deadlineNotifications() {
        Lever lever = new Lever();
        FactoryGetter editor = FactoryGetter.bindHandbrake(Lever.class);
        FactoryGetter.Sample skip = FactoryGetter.Sample.only(FactoryGetter.Status.SKIPPED);
        ArrayDeque<Runnable> work = new ArrayDeque<>(), main = new ArrayDeque<>();
        ArrayDeque<Long> updates = new ArrayDeque<>();
        ParkingBrakeLamp lamp = new ParkingBrakeLamp(work::add, main::add);
        lamp.setListener(() -> updates.add(lamp.deadline()));
        lever.raw = 1;
        lamp.observe(100, skip, Lever.class, lever);
        work.remove().run();
        require(updates.isEmpty(), "worker must not edit the header");
        main.remove().run();
        require(updates.size() == 1 && updates.remove() == 600, "main must publish the original deadline immediately");
        lamp.observe(332, skip, Lever.class, lever);
        work.remove().run();
        main.remove().run();
        require(updates.remove() == 832 && lamp.visible(600) && lamp.visible(831) && !lamp.visible(832)
                        && lamp.deadline() == 832 && updates.isEmpty(),
                "renewal replaces the first deadline without adding queue time");
        lamp.observe(850, skip, Lever.class, lever);
        work.remove().run();
        lamp.clear();
        require(updates.remove() == -1, "session loss clears the header synchronously");
        main.remove().run();
        require(updates.isEmpty() && lamp.deadline() == -1, "retired result cannot notify a new header");

        long at = 1000;
        for (boolean denied : new boolean[]{false, true}) {
            lever.raw = 1;
            lamp.observe(at, editor.read(lever, at), Lever.class, lever);
            require(updates.remove() == at + 500 && work.isEmpty(), "editor sample notifies inline");
            lever.raw = 0;
            lever.denied = denied;
            lamp.observe(at + 50, skip, Lever.class, lever);
            work.remove().run();
            require(updates.isEmpty() && lamp.visible(at + 158), "wait for main delivery");
            main.remove().run();
            require(updates.size() == 1 && updates.remove() == -1 && !lamp.visible(at + 158),
                    "release or denial clears on delivery");
            at += 200;
        }
    }

    public static void main(String[] args) {
        deadlineNotifications();
        Lever lever = new Lever();
        FactoryGetter edit = FactoryGetter.bindHandbrake(Lever.class);
        FactoryGetter.Sample skip = FactoryGetter.Sample.only(FactoryGetter.Status.SKIPPED);
        ArrayDeque<Runnable> work = new ArrayDeque<>(), main = new ArrayDeque<>();
        ParkingBrakeLamp lamp = new ParkingBrakeLamp(work::add, main::add);
        require(!lamp.visible(100), "nothing received");
        lever.raw = 1;
        lamp.observe(100, skip, Lever.class, lever);
        lamp.observe(200, skip, Lever.class, lever);
        require(work.size() == 1 && lever.calls == 0, "no synchronous getter or queued catch-up");
        work.remove().run();
        require(!lamp.visible(200) && lever.calls == 1, "publish on main only");
        main.remove().run();
        require(!lamp.visible(99) && lamp.visible(599) && !lamp.visible(600), "original round owns expiry");
        for (int value : new int[]{0, 2, 255, -1}) {
            lever.raw = 1;
            lamp.observe(700, edit.read(lever, 700), Lever.class, lever);
            require(work.isEmpty() && lamp.visible(700), "reuse the editor's sample");
            lever.raw = value;
            lamp.observe(725, skip, Lever.class, lever);
            work.remove().run();
            main.remove().run();
            require(!lamp.visible(730), "released or unrecognized lever: " + value);
        }
        lever.raw = 1;
        lamp.observe(900, skip, Lever.class, lever);
        work.remove().run();
        lever.raw = 0;
        lamp.observe(901, edit.read(lever, 901), Lever.class, lever);
        main.remove().run();
        require(!lamp.visible(902), "a delayed display read cannot overwrite a release");
        lever.raw = 1;
        lamp.observe(1000, skip, Lever.class, lever);
        work.remove().run();
        lamp.clear();
        main.remove().run();
        require(!lamp.visible(1001), "old session cannot relight the lamp");
        lamp.observe(1002, edit.read(lever, 1002), Lever.class, lever);
        lamp.observe(1003, FactoryGetter.Sample.only(FactoryGetter.Status.DENIED), Lever.class, lever);
        require(!lamp.visible(1003) && work.isEmpty(), "no fallback when denied");
        ParkingBrakeLamp busy = new ParkingBrakeLamp(r -> { throw new RejectedExecutionException(); }, main::add);
        busy.observe(1004, edit.read(lever, 1004), Lever.class, lever);
        busy.observe(1005, skip, Lever.class, lever);
        require(!busy.visible(1005), "busy worker cannot prolong old data");
        System.out.println("PASS: independent parking-brake lamp, freshness, one read, late delivery and loss.");
    }
}

package one.ndash;

public final class RpmTributeTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] unused) {
        coalescedPowerCallbacks();
        validFreshReceiptsOnly();
        focusedDashboardOnly();
        durationAndColor();
        check(RpmTribute.DISPLAY_MS == 1500);
        check(!RadioSnapshot.includes("tribute") && !RadioSnapshot.includes("easterEgg"));
        System.out.println("PASS: 5500 RPM pulse across coalesced callbacks, freshness, focused dashboard, one-shot, explicit re-arm and cancel.");
    }

    private static void durationAndColor() {
        check(RpmTribute.Duration.restore(null) == RpmTribute.Duration.STANDARD);
        check(RpmTribute.Duration.restore("500000") == RpmTribute.Duration.STANDARD);
        check(!RadioSnapshot.includes(RpmTribute.TIME_KEY) && !RadioSnapshot.includes(RpmTribute.PULSE_KEY));
        int[] times = {1000, 1500, 2000, 3000, 5000};
        check(RpmTribute.Duration.values().length == times.length);
        for (RpmTribute.Duration d : RpmTribute.Duration.values()) {
            check(RpmTribute.Duration.restore(d.name()) == d);
            check(d.millis(true) == times[d.ordinal()]);
            check(d.millis(false) == Math.min(times[d.ordinal()], 1500));
        }
        check(RpmTribute.pulseColor(0) == 0xa6ffac18);
        check(RpmTribute.pulseColor(600) == 0xa6ff2c18);
        int before = 172;
        for (int t = 0; t <= 5000; t++) {
            int color = RpmTribute.pulseColor(t);
            int green = (color >>> 8) & 255;
            check((color & 0xffff00ff) == 0xa6ff0018 && green >= 44 && green <= 172);
            check(Math.abs(before - green) <= 1 && color == RpmTribute.pulseColor(t + 1200));
            before = green;
        }
        System.out.println("PASS: five duration choices, moving caps, bounded smooth panel color, no radio restore.");
    }

    private static void coalescedPowerCallbacks() {
        RpmTribute t = new RpmTribute();
        RpmTribute.Receipts power = new RpmTribute.Receipts();
        long tick = 80_000_000L;
        t.toggle(tick);
        t.dashboard(true, tick + 1);
        power.observe(5500, true, tick + 2);
        power.observe(5400, true, tick + 3);
        t.dashboard(true, tick + 4); // Rebuilding a focused dashboard is not a new window.
        check(power.freshAt(tick + 5) == tick + 2);
        check(t.accept(power.freshAt(tick + 5)) && !t.armed());
        power.observe(6400, true, tick + 6);
        check(!t.accept(power.freshAt(tick + 7)));
        t.toggle(tick + 8);
        check(!t.accept(power.freshAt(tick + 9))); // Cannot replay a receipt before re-arming.
        power.observe(5501, true, tick + 10);
        check(t.accept(power.freshAt(tick + 11)));
        t.toggle(tick + 12);
        t.toggle(tick + 13);
        power.observe(6400, true, tick + 14);
        check(!t.accept(power.freshAt(tick + 15)));
    }

    private static void validFreshReceiptsOnly() {
        RpmTribute.Receipts power = new RpmTribute.Receipts();
        power.observe(Float.NaN, true, 101);
        power.observe(10000.25f, true, 102);
        power.observe(5499.75f, true, 110);
        power.observe(6100, false, 105); // Older reference page, not the newest power packet.
        check(power.freshAt(110) == -1);
        power.observe(5500, true, 120);
        check(power.freshAt(119) == -1);
        check(power.freshAt(120) == 120);
        power.observe(10000, true, 130);
        power.observe(5400, true, 140);
        check(power.freshAt(130 + 499_999_999L) == 130);
        check(power.freshAt(130 + 500_000_000L) == -1);
    }

    private static void focusedDashboardOnly() {
        RpmTribute t = new RpmTribute();
        RpmTribute.Receipts power = new RpmTribute.Receipts();
        check(!t.armed() && !t.accept(1));
        t.toggle(80);
        power.observe(5500, true, 81);
        check(t.armed() && !t.accept(power.freshAt(82))); // Still in Settings.
        t.dashboard(true, 83);
        check(!t.accept(power.freshAt(84)));
        power.observe(5500, true, 85);
        t.dashboard(false, 86); // Lost focus before the next draw.
        check(!t.accept(power.freshAt(87)));
        power.observe(6000, true, 88);
        t.dashboard(true, 89);
        check(!t.accept(power.freshAt(90)));
        power.observe(5500, true, 91);
        power = new RpmTribute.Receipts(); // A replacement factory session starts empty.
        check(!t.accept(power.freshAt(92)) && t.armed());
        power.observe(5500, true, 93);
        check(t.accept(power.freshAt(94)));
    }
}

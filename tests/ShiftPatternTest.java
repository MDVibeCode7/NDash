package one.ndash;

import static one.ndash.ShiftPattern.Cue.*;

public final class ShiftPatternTest {
    private static final long T = 10000;

    public static void main(String[] args) {
        approachAndBypass();
        onePulse();
        threePulses();
        hysteresisAndRearm();
        stopOnBadOrStaleInput();
        parkedDemo();
        check(ShiftPattern.Mode.restore(null) == ShiftPattern.Mode.STEADY, "old preferences keep steady amber");
        check(ShiftPattern.Mode.restore("unknown") == ShiftPattern.Mode.STEADY, "invalid preference is steady amber");
        check(ShiftPattern.Mode.restore(ShiftPattern.Mode.THREE.name()) == ShiftPattern.Mode.THREE, "pattern is persisted separately");
        System.out.println("PASS: green/yellow/shift bands, one and three finite pulses, rearm, expiry and parked replay.");
    }

    private static void approachAndBypass() {
        ShiftPattern p = pattern(1);
        expect(NORMAL, p, 4999, 0);
        expect(GREEN, p, 5000, 20);
        expect(GREEN, p, 5499, 40);
        expect(YELLOW, p, 5500, 60);
        expect(RED, p, 6200, 80);
        ShiftPattern other = new ShiftPattern(6750, 1);
        expect(NORMAL, other, 5749, 0);
        expect(GREEN, other, 5750, 50);
        expect(YELLOW, other, 6250, 100);
        expect(RED, other, 6750, 150);
    }

    private static void onePulse() {
        ShiftPattern p = pattern(1);
        expect(RED, p, 6050, 0);
        expect(GAP, p, 6050, 400);
        expect(STEADY_RED, p, 6050, 800);
        expect(STEADY_RED, p, 6050, 10000);
    }

    private static void threePulses() {
        ShiftPattern p = pattern(3);
        ShiftPattern.Cue[] sequence = {RED,GAP,RED,GAP,RED,GAP,STEADY_RED,STEADY_RED};
        for (int i = 0; i < sequence.length; i++) expect(sequence[i], p, 6000, i * 400L);
    }

    private static void hysteresisAndRearm() {
        ShiftPattern p = pattern(3);
        expect(RED, p, 6000, 0);
        expect(GAP, p, 5960, 400);
        expect(RED, p, 6010, 800);
        expect(YELLOW, p, 5849, 850);
        expect(RED, p, 6000, 900);
        expect(NORMAL, p, 1200, 1050);
        expect(RED, p, 6000, 1200);
    }

    private static void stopOnBadOrStaleInput() {
        ShiftPattern p = pattern(3);
        expect(RED, p, 6000, 0);
        check(p.step(true, 6010, T, T + 501) == NORMAL, "expired data clears cue");
        check(p.step(true, 6010, T + 701, T + 700) == NORMAL, "future input is not fresh");
        check(p.step(true, Float.NaN, T + 800, T + 800) == NORMAL, "unavailable RPM");
        check(p.step(true, 10001, T + 900, T + 900) == NORMAL, "invalid RPM");
        expect(RED, p, 6050, 1200);
        check(p.step(false, 6100, T + 1250, T + 1250) == NORMAL, "toggle off clears every phase");
        expect(RED, p, 6050, 1400);
        check(p.step(true, 6050, T - 1, T - 1) == NORMAL, "clock reversal clears the test");
        p.reset();
        expect(RED, p, 6050, 0);
        try { new ShiftPattern(6000, 50); throw new AssertionError("no unbounded repeat option"); }
        catch (IllegalArgumentException expected) { }
    }

    private static void parkedDemo() {
        for (int n : new int[]{1,3}) {
            ShiftPattern p = pattern(n);
            ShiftPattern.Cue[] lead = {NORMAL,GREEN,YELLOW,RED};
            for (int i = 0; i < lead.length; i++) {
                long elapsed = i * 800L;
                expect(lead[i], p, ShiftPattern.previewRpm(6000, elapsed), elapsed);
            }
            expect(STEADY_RED, p, ShiftPattern.previewRpm(6000, 4900), 4900);
            expect(NORMAL, p, ShiftPattern.previewRpm(6000, 5400), 5400);
            check(Float.isNaN(ShiftPattern.previewRpm(6000, ShiftPattern.PREVIEW_MS)), "parked replay has hard end");
        }
    }

    private static ShiftPattern pattern(int pulses) { return new ShiftPattern(6000, pulses); }
    private static void expect(ShiftPattern.Cue cue, ShiftPattern p, float rpm, long dt) {
        check(p.step(true, rpm, T + dt, T + dt) == cue, cue + " at " + rpm + " RPM / " + dt + " ms");
    }
    static void check(boolean condition, String label) { if (!condition) throw new AssertionError(label); }
}

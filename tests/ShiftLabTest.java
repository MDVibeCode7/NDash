package one.ndash;

import one.ndash.ShiftPattern.Cue;

public final class ShiftLabTest {
    private static final String SETTING = "v1,on,5550,6350,STRIP,ONE,DIM,ICE,RED";

    public static void main(String[] args) {
        ShiftLab chosen = ShiftLab.restore(SETTING, null, null);
        need(SETTING.equals(chosen.save()), "50 RPM points and appearance round-trip independently");
        need(!ShiftLab.defaults().enabled && ShiftLab.defaults().shiftRpm == 6000, "safe default remains off");
        ShiftLab migrated = ShiftLab.restore("v1,on,6350,6000,STRIP,ONE,DIM,ICE,RED", "on,6250", "THREE");
        need(migrated.enabled && migrated.readyRpm == 5750 && migrated.shiftRpm == 6250 && migrated.mode == ShiftPattern.Mode.THREE,
                "reject inverted settings and keep prior user's enabled state, shift RPM and pattern");
        ShiftLab raised = chosen.readyAt(ShiftLab.STEPS);
        need(raised.readyRpm == 6150 && raised.shiftRpm == 6350, "raising ready cannot move shift or cross the gap");
        ShiftLab lowered = chosen.shiftAt(0);
        need(lowered.readyRpm == 5550 && lowered.shiftRpm == 5750, "lowering shift cannot move ready or cross the gap");
        need(ShiftLab.rpmAt(-1) == 2500 && ShiftLab.rpmAt(10000) == 8000, "sliders are bounded");
        need(RpmRedline.restore(7200) == 7200 && chosen.shiftRpm == 6350, "redline and cue remain independent");

        ShiftPattern s = new ShiftPattern(chosen);
        need(s.step(true, 5549, 20, 20) == Cue.NORMAL, "below ready means no cue");
        need(s.step(true, 5550, 30, 30) == Cue.YELLOW, "get-ready threshold is inclusive");
        need(s.step(true, 6349, 40, 40) == Cue.YELLOW, "not shift before the chosen shift point");
        need(s.step(true, 6350, 50, 50) == Cue.RED, "shift starts on the configured crossing");
        need(s.step(true, 6350, 450, 450) == Cue.GAP, "single pulse has a dim phase");
        need(s.step(true, 6350, 850, 850) == Cue.STEADY_RED, "single pulse ends in a steady cue");
        need(s.step(true, 6349, 860, 860) == Cue.YELLOW && s.step(true, 6350, 870, 870) == Cue.STEADY_RED,
                "small drop shows READY without rearming the pulse");
        need(s.step(true, 6100, 880, 880) == Cue.YELLOW && s.step(true, 6350, 890, 890) == Cue.RED,
                "crossing the rearm margin permits a new pulse");
        need(s.step(true, 6350, 890, 1391) == Cue.NORMAL, "stale RPM cancels the cue");
        need(s.step(true, 6350, 2000, 1999) == Cue.NORMAL, "future RPM never triggers");
        need(s.step(false, 7000, 2010, 2010) == Cue.NORMAL, "off ignores otherwise valid RPM");

        ShiftPattern steady = new ShiftPattern(ShiftLab.defaults());
        need(steady.step(true, 5500, 20, 20) == Cue.YELLOW, "no-flash mode still shows ready");
        need(steady.step(true, 6000, 30, 30) == Cue.STEADY_RED && steady.step(true, 6100, 450, 450) == Cue.STEADY_RED,
                "no-flash never enters the pulse phases");
        need(ShiftPattern.previewRpm(chosen, 0) < chosen.readyRpm && ShiftPattern.previewRpm(chosen, 650) == chosen.readyRpm
                && ShiftPattern.previewRpm(chosen, 1550) >= chosen.shiftRpm
                && ShiftPattern.previewRpm(chosen, 5300) < chosen.readyRpm
                && Float.isNaN(ShiftPattern.previewRpm(chosen, ShiftPattern.PREVIEW_MS)),
                "replay visits both draft thresholds and ends on schedule");
        System.out.println("PASS: Shift Lab settings, legacy migration, independent bounds, ready/shift, finite pulse, no-flash and freshness.");
    }

    private static void need(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}

package one.ndash;

/** Display redline is user preference, independent of the existing shift cue. */
public final class RpmRedlineTest {
    public static void main(String[] args) {
        require(RpmRedline.DEFAULT_RPM == 6700, "default display marking is 6700, not the old visual 6000");
        require(RpmRedline.restore(7200) == 7200 && RpmRedline.restore(6700) == 6700, "store exact valid user values");
        for (int invalid : new int[]{-1, 0, 6799, 8000, Integer.MAX_VALUE}) {
            require(RpmRedline.restore(invalid) == RpmRedline.DEFAULT_RPM, "recover an invalid preference safely");
        }
        require(RpmRedline.atIndex(0) == 5000 && RpmRedline.atIndex(RpmRedline.STEPS) == 7800,
                "both editor endpoints are selectable");
        for (int i = 0; i <= RpmRedline.STEPS; i++) {
            require(RpmRedline.index(RpmRedline.atIndex(i)) == i, "editor-round trip");
        }
        require(Math.abs(RpmRedline.fraction(6700) - .8375f) < .00001f, "6700 marking on the fixed 8000-RPM scale");
        require(Math.abs(RpmRedline.fraction(7200) - .9f) < .00001f, "7200 marking on the same 8000-RPM scale");
        require(ShiftLight.restore(null).threshold != RpmRedline.DEFAULT_RPM, "separate redline and shift trigger defaults");
        System.out.println("PASS: editable display redline endpoints and exact stock-style/tuned values on the unchanged RPM scale.");
    }
    private static void require(boolean pass, String why) { if (!pass) throw new AssertionError(why); }
}

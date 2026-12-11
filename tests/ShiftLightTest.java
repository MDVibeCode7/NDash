package one.ndash;

import static one.ndash.NDashSettingsTest.require;

final class ShiftLightTest {
    public static void main(String[] args) {
        ShiftLight standard = ShiftLight.restore(null);
        require(!standard.enabled && standard.threshold == 6000, "new installs opt in to the shift light");
        require(!standard.lit(7000, 1000, 1000), "disabled light ignores RPM");
        ShiftLight selected = new ShiftLight(true, 6750);
        ShiftLight restored = ShiftLight.restore(selected.save());
        require(restored.enabled && restored.threshold == 6750, "preference round trip");
        require(restored.lit(6750, 1000, 1000) && !restored.lit(6749.75f, 1000, 1000), "threshold is inclusive with no flicker effects");
        require(!restored.lit(Float.NaN, 1000, 1000) && !restored.lit(Float.POSITIVE_INFINITY, 1000, 1000), "no alert on unknown RPM");
        require(!restored.lit(7000, 1000, 1501) && !restored.lit(7000, 1001, 1000)
                && !restored.lit(7000, -1, 1000), "only light up with a fresh receive timestamp");
        require(restored.lit(7000, 1000, 1500), "age at the freshness boundary is valid");
        for (String invalid : new String[]{"yes,6000", "on,no", "on,0", "on,9000", "on,6701", "on, 6000", "on,6000,x"}) {
            ShiftLight safe = ShiftLight.restore(invalid);
            require(!safe.enabled && safe.threshold == 6000, "malformed preferences fail closed: " + invalid);
        }
        System.out.println("NDash shift light opt-in, preference, threshold and freshness checks passed.");
    }
}

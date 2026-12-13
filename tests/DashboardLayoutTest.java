package one.ndash;

import one.ndash.DashboardLayout.Focus;
import one.ndash.DashboardLayout.Tile;

import static one.ndash.NDashSettingsTest.require;

final class DashboardLayoutTest {
    public static void main(String[] args) {
        DashboardLayout layout = DashboardLayout.restore(null);
        require(layout.tile(0) == Tile.OIL && layout.tile(7) == Tile.TORQUE, "old installs keep the original tile order");
        require("Peak RPM".equals(layout.tile(2).label), "Peak RPM replaces 12V in the default Street layout");
        String prior = "v1,TORQUE,COOLANT,CHARGE,EMPTY,ACCELERATOR,BRAKE,POWER,OIL,FORCE,TIMER";
        DashboardLayout upgraded = DashboardLayout.restore(prior);
        require("Peak RPM".equals(upgraded.tile(2).label) && upgraded.tile(0) == Tile.TORQUE
                && upgraded.tile(3) == Tile.EMPTY && upgraded.focus(true) == Focus.TIMER,
                "upgrade replaces only the prior default charge slot, preserving other choices");
        require(DashboardLayout.restore(prior.replace("CHARGE,EMPTY", "EMPTY,CHARGE")).tile(3) == Tile.CHARGE,
                "do not change a manually moved 12V tile");
        require(DashboardLayout.restore(prior.replace("CHARGE,EMPTY", "CHARGE,CHARGE")).tile(0) == Tile.OIL,
                "reject duplicate legacy charge IDs before applying the migration");
        upgraded.choose(2, Tile.CHARGE);
        require(DashboardLayout.restore(upgraded.save()).tile(2) == Tile.CHARGE,
                "12V remains an explicit choice after the upgrade");
        require(layout.focus(false) == Focus.FORCE && layout.focus(true) == Focus.BOOST, "original focus panels");
        layout.choose(0, Tile.TORQUE);
        require(layout.tile(0) == Tile.TORQUE && layout.tile(7) == Tile.OIL, "selecting a visible tile swaps positions");
        layout.choose(1, Tile.EMPTY);
        layout.choose(2, Tile.EMPTY);
        require(layout.tile(1) == Tile.EMPTY && layout.tile(2) == Tile.EMPTY, "more than one slot can be intentionally empty");
        layout.choose(2, Tile.BOOST);
        require(layout.tile(2) == Tile.BOOST, "slots can surface a different supported reading");
        layout.chooseFocus(true, Focus.FORCE);
        require(layout.focus(true) == Focus.FORCE && layout.focus(false) == Focus.BOOST, "focus panels can be swapped");
        layout.chooseFocus(false, Focus.WARMUP);
        String saved = layout.save();
        require(DashboardLayout.restore(saved).save().equals(saved), "choices survive process restart");
        String defaults = DashboardLayout.restore(null).save();
        require(DashboardLayout.restore(saved.replace("TORQUE", "UNSUPPORTED")).save().equals(defaults), "unknown saved IDs fall back safely");
        require(DashboardLayout.restore(saved.replace("OIL", "TORQUE")).save().equals(defaults), "corrupted duplicates do not drop readings");
        require(DashboardLayout.restore("v1").save().equals(defaults), "truncated prefs restore the standard dash");
        layout.reset();
        require(layout.save().equals(defaults), "reset restores only the layout");
        verifyOctanePreviewIsOptIn(defaults);
        System.out.println("NDash selectable dashboard tiles, swaps, persistence, defaults and opt-in octane preview checks passed.");
    }

    private static void verifyOctanePreviewIsOptIn(String defaults) {
        Tile preview;
        try {
            preview = Tile.valueOf("OCTANE_LEARNING");
        } catch (IllegalArgumentException missing) {
            throw new AssertionError("Octane Learning must be selectable as a Street tile", missing);
        }
        require(preview.metric == null, "an unverified preview must not become a telemetry metric");
        DashboardLayout layout = DashboardLayout.restore(defaults);
        for (int i = 0; i < DashboardLayout.SLOTS; i++) {
            require(layout.tile(i) != preview, "octane preview is never in the default layout");
        }
        layout.choose(0, preview);
        layout = DashboardLayout.restore(layout.save());
        require(layout.tile(0) == preview, "keep an opted-in octane placement across restart");
        layout.choose(1, preview);
        require(layout.tile(0) == Tile.COOLANT && layout.tile(1) == preview, "swap the single opted-in tile");
        layout.choose(1, Tile.EMPTY);
        require(!layout.save().contains(preview.name()), "selecting Empty removes the preview");
        layout.choose(7, preview);
        layout.reset();
        require(layout.save().equals(defaults), "reset removes the preview and restores the original tiles");
    }
}

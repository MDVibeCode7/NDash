package one.ndash;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

/** Placement-only preview. There is no verified native octane-learning feed to bind here. */
final class OctanePreview {
    private static final String NAME = DashboardLayout.Tile.OCTANE_LEARNING.label;
    private static final String REASON = "Source unverified";

    private OctanePreview() {}

    static View tile(DashStyle style, View.OnClickListener open) {
        LinearLayout tile = style.panel(0);
        tile.setPadding(style.dp(8), style.dp(2), style.dp(8), style.dp(2));
        tile.setGravity(Gravity.CENTER_VERTICAL);
        style.action(tile, open);
        tile.setContentDescription(NAME + " unavailable. " + REASON + ". Open details.");
        style.below(tile, style.title(NAME, 14), 0, -2);
        style.below(tile, style.number("—", 20, style.theme.text), 1, -2);
        style.below(tile, style.label(REASON, 12, style.theme.dim), 1, -2);
        return tile;
    }

    static void showStatus(LinearLayout body, DashStyle style) {
        LinearLayout status = style.panel(12);
        style.below(status, style.rule(style.theme.accent), 0, 2);
        style.below(status, style.label("ECU LEARNING STATUS", 15, style.theme.dim), 6, -2);
        style.below(status, style.title("Unavailable", 28), 2, -2);
        style.below(status, style.label("No verified Gen5W signal. This read-only log does not infer ECU state from boost.",
                15, style.theme.dim), 3, -2);
        style.below(body, status, 0, -2);
    }

    static void showGuide(LinearLayout body, DashStyle style) {
        LinearLayout guide = style.panel(12);
        style.below(guide, style.title("HOW TO COLLECT", 16), 0, -2);
        style.below(guide, style.label("1. Start while safely parked. Note the fuel AKI and amount, factory or tuned, and drive mode.",
                15, style.theme.text), 5, -2);
        style.below(guide, style.label("2. Use Normal mode and ordinary, legal driving for a repeatable baseline. Leave NDash visible. "
                + "No pulls or target RPM, gear, or speed. Don't use the screen while moving.", 15, style.theme.text), 5, -2);
        style.below(guide, style.label("3. Once parked, note any RPM or gear you happened to observe. Keep fuel and RPM/gear notes separately. "
                + "Stop, review, and save to USB while parked. Nothing is uploaded.", 15, style.theme.text), 5, -2);
        style.below(body, guide, 8, -2);
    }
}
package one.ndash;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Render confirmed selector positions and distinguish the display-only DCT target. */
final class SelectorReadout extends LinearLayout {
    private final TextView value, caption;
    private final String ordinaryCaption;
    private ConfirmedDctSelector.Readout shown;

    SelectorReadout(Context context, DashStyle style, boolean street, int digits, Runnable graph) {
        super(context);
        setOrientation(VERTICAL);
        int horizontal = style.dp(street ? 10 : 12), vertical = style.dp(street ? 10 : 9);
        setPadding(horizontal, vertical, horizontal, vertical);
        style.action(this, v -> graph.run());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (street) style.below(this, style.rule(style.theme.accent), 0, 1);
        style.below(this, style.label(street ? "GEAR" : "SELECTOR", 15, style.theme.dim), street ? 3 : 0, -2);
        value = new FittedDigits(context, digits, style.theme.accent);
        value.setGravity(street ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        style.fill(this, value);
        ordinaryCaption = street ? "Selector position" : "Position only";
        caption = style.label(ordinaryCaption, street ? 14 : 13, style.theme.dim);
        if (street) caption.setGravity(Gravity.CENTER);
        style.below(this, caption, street ? 0 : 2, -2);
        show(ConfirmedDctSelector.Readout.UNAVAILABLE);
    }

    void show(ConfirmedDctSelector.Readout reading) {
        if (shown == reading) return;
        value.setText(reading.label);
        if (shown == null || shown.targetGear != reading.targetGear) {
            caption.setText(reading.targetGear ? "DCT target" : ordinaryCaption);
        }
        String label = reading == ConfirmedDctSelector.Readout.UNAVAILABLE ? "unavailable" : reading.label;
        setContentDescription("Gear selector " + label + (reading.targetGear ? ". DCT target." : ".") + " Open graph.");
        shown = reading;
    }
}
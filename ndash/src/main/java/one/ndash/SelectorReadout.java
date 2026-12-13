package one.ndash;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Render confirmed selector positions and distinguish the display-only DCT target. */
final class SelectorReadout extends LinearLayout {
    private final TextView value, caption;
    private final String ordinaryCaption;
    private final DashboardPalette theme;
    private ConfirmedDctSelector.Readout shown;
    private DctSelectorPreview.Sample preview = DctSelectorPreview.Sample.OFF, shownPreview;

    SelectorReadout(Context context, DashStyle style, boolean street, int digits, Runnable graph) {
        super(context);
        theme = style.theme;
        setOrientation(VERTICAL);
        int horizontal = style.dp(street ? 10 : 12), vertical = style.dp(street ? 10 : 9);
        setPadding(horizontal, vertical, horizontal, vertical);
        style.action(this, v -> graph.run());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (street) style.below(this, style.rule(style.theme.accent), 0, 1);
        style.below(this, style.label(street ? "GEAR" : "SELECTOR", 15, style.theme.dim), street ? 3 : 0, -2);
        value = new FittedDigits(context, digits, theme.selectorInk(false));
        value.setGravity(street ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        style.fill(this, value);
        ordinaryCaption = street ? "Selector position" : "Position only";
        caption = style.label(ordinaryCaption, street ? 14 : 13, style.theme.dim);
        if (street) caption.setGravity(Gravity.CENTER);
        style.below(this, caption, street ? 0 : 2, -2);
        show(ConfirmedDctSelector.Readout.UNAVAILABLE);
    }

    void preview(DctSelectorPreview.Sample sample) { preview = sample; }

    void show(ConfirmedDctSelector.Readout reading) {
        if (shown == reading && shownPreview == preview) return;
        if (preview != DctSelectorPreview.Sample.OFF) {
            value.setText(preview.label);
            value.setTextColor(theme.dim);
            String qualifier = preview.label.startsWith("M") ? "DCT target" : "DCT selector";
            caption.setText(qualifier);
            String label = preview == DctSelectorPreview.Sample.UNAVAILABLE ? "unavailable" : preview.label;
            setContentDescription(qualifier + " " + label + ".");
            setClickable(false);
            shown = reading;
            shownPreview = preview;
            return;
        }
        boolean available = reading != ConfirmedDctSelector.Readout.UNAVAILABLE;
        value.setText(reading.label);
        int ink = theme.selectorInk(available);
        if (value.getCurrentTextColor() != ink) value.setTextColor(ink);
        if (shown == null || shownPreview != preview || shown.targetGear != reading.targetGear) {
            caption.setText(reading.targetGear ? "DCT target" : ordinaryCaption);
        }
        setClickable(true);
        String label = available ? reading.label : "unavailable";
        setContentDescription("Gear selector " + label + (reading.targetGear ? ". DCT target." : ".") + " Open graph.");
        shown = reading;
        shownPreview = preview;
    }
}
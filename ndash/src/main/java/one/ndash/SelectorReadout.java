// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ordinary selectors and DCT targets take precedence over the opt-in manual experiment. */
final class SelectorReadout extends LinearLayout {
    private final TextView value, caption;
    private final Rect clip = new Rect();
    private final String ordinaryCaption;
    private final DashboardPalette theme;
    private final InstrumentArt surround;
    private boolean paintedByPanel;
    private ConfirmedDctSelector.Readout shown;
    private String shownManual;
    private boolean shownEstimate;
    private DctSelectorPreview.Sample preview = DctSelectorPreview.Sample.OFF, shownPreview;

    SelectorReadout(Context context, DashStyle style, boolean street, int digits, Runnable graph) {
        super(context);
        theme = style.theme;
        setOrientation(VERTICAL);
        boolean fitted = style.useInstrumentPanel();
        surround = style.instruments == InstrumentStyle.CLASSIC ? null : new InstrumentArt(style, null);
        if (surround != null) setWillNotDraw(false);
        int horizontal = style.dp(fitted ? 3 : street ? 10 : 12), vertical = style.dp(fitted ? 3 : street ? 10 : 9);
        setPadding(horizontal, vertical, horizontal, vertical);
        style.action(this, v -> graph.run());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (!fitted) {
            if (street) style.below(this, style.rule(style.theme.accent), 0, 1);
            style.below(this, style.label(street ? "GEAR" : "SELECTOR", 15, style.theme.dim), street ? 3 : 0, -2);
        }
        value = new FittedDigits(context, digits, theme.selectorInk(false));
        value.setGravity(fitted || street ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        style.fill(this, value);
        ordinaryCaption = street ? "Selector position" : "Position only";
        caption = fitted ? new FittedDigits(context, style.compact ? 12 : 14, style.theme.dim)
                : style.label(ordinaryCaption, street ? 14 : 13, style.theme.dim);
        if (fitted) {
            caption.setText(ordinaryCaption);
            caption.setTypeface(DashStyle.TITLE);
            value.setTypeface(InstrumentArt.type(style.instruments));
        }
        if (street || fitted) caption.setGravity(Gravity.CENTER);
        style.below(this, caption, street ? 0 : 2, fitted ? (style.compact ? 15 : 19) : -2);
        show(ConfirmedDctSelector.Readout.UNAVAILABLE, null, false);
    }

    @Override protected void onDraw(android.graphics.Canvas canvas) {
        super.onDraw(canvas);
        if (!paintedByPanel && surround != null) surround.selector(canvas, getWidth(), value.getTop() + value.getBottom());
    }

    // The full themed selector is painted in the panel coordinate space. Preserve the
    // same qualification, graph state and spoken description as the ordinary readout.
    void usePanelArtwork(StudioScene scene) {
        paintedByPanel = true;
        setBackground(null);
        value.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        caption.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        applyTo(scene);
    }

    // Read the completed presentation, not intermediate TextView changes during show().
    void applyTo(StudioScene scene) {
        boolean previewOnly = shown != null && shownPreview != DctSelectorPreview.Sample.OFF
                && (shown == ConfirmedDctSelector.Readout.UNAVAILABLE || shown != shownPreview.readout);
        scene.selector(value.getText().toString(), caption.getText().toString(), previewOnly);
    }

    @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
        if (!paintedByPanel) super.dispatchDraw(canvas);
    }

    boolean valueVisible() {
        if (paintedByPanel) return fullyVisible(this, clip);
        return fullyVisible(value, clip);
    }

    // Compare extents, not origins: the centred single-line Street value scrolls internally.
    static boolean fullyVisible(View view, Rect clip) {
        if (!(view.isAttachedToWindow() && view.isShown() && view.getWindowVisibility() == VISIBLE
                && view.isLaidOut() && view.getWidth() > 0 && view.getHeight() > 0
                && view.getGlobalVisibleRect(clip) && clip.height() == view.getHeight())) return false;

        // A drag or settling slide can round a whole value wider, or a clipped one to full width.
        for (View child = view; child.getParent() instanceof View; child = (View) child.getParent()) {
            float dx = child.getTranslationX();
            if (dx != (int) dx) return translatedVisible(view, clip);
        }
        return clip.width() == view.getWidth();
    }

    private static boolean translatedVisible(View view, Rect clip) {
        int width = view.getWidth(), height = view.getHeight();
        double left = 0, top = 0;
        for (View child = view; child.getParent() instanceof View; ) {
            if (child.getScaleX() != 1 || child.getScaleY() != 1 || child.getRotation() != 0
                    || child.getRotationX() != 0 || child.getRotationY() != 0) return false;
            View parent = (View) child.getParent();
            // Dashboard parents clip to padding. Promote before adding the layout offset so
            // even the next float past a flush edge survives at wide screen coordinates.
            left += (double) child.getTranslationX() + child.getLeft() - parent.getScrollX();
            top += (double) child.getTranslationY() + child.getTop() - parent.getScrollY();
            if (!(left >= parent.getPaddingLeft() && left + width <= parent.getWidth() - parent.getPaddingRight()
                    && top >= parent.getPaddingTop() && top + height <= parent.getHeight() - parent.getPaddingBottom()))
                return false;
            child = parent;
        }
        // KitKat rounds to nearest; newer releases enclose both edges. Keep the platform veto.
        return clip.width() == width || clip.width() == Math.ceil(left + width) - Math.floor(left);
    }

    void preview(DctSelectorPreview.Sample sample) { preview = sample; }

    void show(ConfirmedDctSelector.Readout reading, String manualGear, boolean manualEstimated) {
        if (manualGear != null && reading == ConfirmedDctSelector.Readout.UNAVAILABLE
                && preview == DctSelectorPreview.Sample.OFF) {
            if (manualGear.equals(shownManual) && shownEstimate == manualEstimated) return;
            shownManual = manualGear;
            shownEstimate = manualEstimated;
            shown = null;
            boolean missing = PerformanceTelemetry.UNAVAILABLE.equals(manualGear);
            value.setText(manualGear);
            value.setTextColor(theme.selectorInk(!missing));
            String qualifier = manualEstimated ? "6MT estimate" : "6MT beta";
            caption.setText(qualifier);
            setContentDescription(missing ? qualifier + " unavailable." : qualifier + ", possible gear " + manualGear.charAt(0) + ".");
            setClickable(false); // There is no gear history for an experimental display.
            return;
        }
        shownManual = null;
        if (shown == reading && shownPreview == preview) return;
        boolean available = reading != ConfirmedDctSelector.Readout.UNAVAILABLE;
        boolean agreement = available && preview.readout == reading;
        if (preview != DctSelectorPreview.Sample.OFF && !agreement) {
            value.setText(preview.label);
            value.setTextColor(theme.dim);
            String qualifier = preview.readout.dctCaption();
            caption.setText(qualifier);
            String label = preview == DctSelectorPreview.Sample.UNAVAILABLE ? "unavailable" : preview.label;
            setContentDescription(qualifier + " " + label + ".");
            setClickable(false);
            shown = reading;
            shownPreview = preview;
            return;
        }
        value.setText(reading.label);
        int ink = theme.selectorInk(available);
        if (value.getCurrentTextColor() != ink) value.setTextColor(ink);
        String qualifier = agreement || reading.targetGear ? reading.dctCaption() : null;
        caption.setText(qualifier == null ? ordinaryCaption : qualifier);
        setClickable(true);
        String label = available ? reading.label : "unavailable";
        setContentDescription("Gear selector " + label + (qualifier == null ? "." : ". " + qualifier + ".") + " Open graph.");
        shown = reading;
        shownPreview = preview;
    }
}

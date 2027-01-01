// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** A column of telemetry with explicit units and an optional last-known state. */
final class DashboardReadout extends LinearLayout {
    private final TextView value, last;
    private final ShiftLamp shiftLamp;
    private final Unit unit;
    private final String spokenLabel;
    private final String actionHint;
    private final int ink, dim;
    private float shown = Float.POSITIVE_INFINITY;
    private boolean held;

    DashboardReadout(Context context, DashStyle style, Metric metric, Unit unit, String heading,
                     String spokenOverride, String caption, int digits, Runnable open) {
        super(context);
        setOrientation(VERTICAL);
        this.unit = unit;
        spokenLabel = spokenOverride == null ? metric.label : spokenOverride;
        actionHint = open == null ? "" : " Open graph.";
        ink = metric == Metric.GEAR_SELECTOR ? style.theme.accent : style.theme.text;
        dim = style.theme.dim;
        boolean shortStrip = style.compact && open == null;
        int horizontal = style.dp(shortStrip ? 5 : 12), vertical = style.dp(shortStrip ? 3 : 9);
        setPadding(horizontal, vertical, horizontal, vertical);
        if (open == null) setBackground(style.box(style.theme.panel, style.theme.border));
        else style.action(this, v -> open.run());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout header = style.row();
        if (shortStrip) style.share(header, style.fitted(heading, 13, dim), 1, 0, 16);
        else style.share(header, style.label(heading, 15, dim), 1, 0, -2);
        shiftLamp = metric == Metric.RPM ? new ShiftLamp(context, style) : null;
        if (shiftLamp != null) style.beside(header, shiftLamp, 6);
        if (metric == Metric.OIL_TEMP || metric == Metric.COOLANT_TEMP) {
            last = style.title("LAST", 12);
            last.setTextColor(style.theme.accent);
            last.setVisibility(GONE);
            style.beside(header, last, 4);
        } else last = null;
        style.below(this, header, 0, -2);
        boolean primary = (metric == Metric.SPEED && spokenOverride == null) || metric == Metric.RPM;
        value = primary && !shortStrip
                ? style.number(PerformanceTelemetry.UNAVAILABLE, digits, ink) : new FittedDigits(context, digits, ink);
        value.setGravity(shortStrip ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        value.setEllipsize(TextUtils.TruncateAt.END);
        style.fill(this, value);
        if (caption != null) style.below(this, style.label(caption, 13, dim), 2, -2);
        show(Float.NaN, false);
    }

    void showShift(ShiftPattern.Cue shift) {
        if (shiftLamp != null) shiftLamp.show(shift);
    }

    void show(float sample, boolean lastKnown) {
        if (Float.compare(shown, sample) == 0 && held == lastKnown) return;
        shown = sample;
        if (held != lastKnown) {
            held = lastKnown;
            value.setTextColor(held ? dim : ink);
            if (last != null) last.setVisibility(held ? VISIBLE : GONE);
        }
        String reading = unit.display(sample);
        String displayed = unit.label.isEmpty() ? reading : reading + " " + unit.label;
        if (!TextUtils.equals(value.getText(), displayed)) {
            if (unit.label.isEmpty()) value.setText(displayed);
            else {
                SpannableString inline = new SpannableString(displayed);
                int suffix = reading.length();
                inline.setSpan(new AbsoluteSizeSpan(16, true), suffix, inline.length(), 0);
                inline.setSpan(new ForegroundColorSpan(dim), suffix, inline.length(), 0);
                value.setText(inline);
            }
        }
        String spoken = PerformanceTelemetry.UNAVAILABLE.equals(reading) ? "unavailable"
                : unit.label.isEmpty() ? reading : reading + " " + unit.label;
        setContentDescription(spokenLabel + " " + spoken + "." + (held ? " Last known." : "") + actionHint);
    }
}

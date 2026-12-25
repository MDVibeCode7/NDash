// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** A/B review surface with a common time axis and a cursor that never invents data. */
final class ReviewPlot extends LinearLayout {
    ReviewPlot(Context context, DashStyle style, Metric metric, Unit unit, String first, SessionLog.Data a,
               String second, SessionLog.Data b, long offset, long end, boolean difference) {
        super(context);
        setOrientation(VERTICAL);
        LinearLayout header = style.row();
        TextView cursor = style.label("Tap or drag to inspect", 15, style.theme.dim);
        style.share(header, style.title(metric.label + " · " + unit.label, 19), 1, 0, -2);
        style.beside(header, cursor, 6);
        style.below(this, header, 0, -2);

        LinearLayout readouts = style.row();
        TextView aValue = style.number(unit.displayWithUnit(a.peaks.high(metric)), 24, style.theme.accent);
        readouts.addView(tile(style, first, aValue), new LinearLayout.LayoutParams(0, -1, 1));
        TextView bValue = style.number(b == null ? "—" : unit.displayWithUnit(b.peaks.high(metric)), 24, style.theme.text);
        TextView delta = style.number("—", 24, style.theme.text);
        if (b != null) style.share(readouts, tile(style, second, bValue), 1, 7, -1);
        if (difference) style.share(readouts, tile(style, "NDASH − REFERENCE AT CURSOR", delta), 1, 7, -1);
        style.below(this, readouts, 6, -2);
        SessionGraph.CompareCursor update = (time, left, right) -> {
            aValue.setText(unit.displayWithUnit(left));
            bValue.setText(unit.displayWithUnit(right));
            if (difference) delta.setText(unit.displayWithUnit(left - right));
            cursor.setText(time < 0 ? "Tap or drag to inspect" : "At " + DashTime.precise(time));
        };
        SessionGraph graph = b != null
                ? new SessionGraph(context, style, a, TraceAlignment.shifted(b, offset), metric, unit, 0, end, update)
                : new SessionGraph(context, style, a, metric, unit, 0, end, a.peaks.high(metric), a.peaks.at(metric),
                        (time, value) -> update.show(time, value, Float.NaN));
        graph.setBackground(style.box(style.theme.panel, style.theme.border));
        int height = getResources().getConfiguration().screenHeightDp;
        // Leave room for the time axis and trace key on a 720 px Gen5W panel.
        style.below(this, graph, 7, Math.max(140, Math.min(232, height - (difference ? 303 : 282))));
        if (b != null) style.below(this, style.label(difference
                ? "Solid: NDash · Dashed: reference · Peaks before scrubbing; gaps left blank."
                : "Solid: run A · Dashed: run B · Peaks before scrubbing; gaps left blank.", 14, style.theme.dim), 7, -2);
    }

    private static LinearLayout tile(DashStyle style, String label, TextView value) {
        LinearLayout panel = style.panel(8);
        panel.addView(style.title(label, 16));
        style.below(panel, value, 4, -2);
        return panel;
    }
}

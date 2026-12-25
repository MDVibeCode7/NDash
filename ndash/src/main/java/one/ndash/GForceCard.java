// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Glanceable two-axis acceleration plot and a single touch target for both detail graphs. */
final class GForceCard extends LinearLayout {
    private final ForcePlot plot;
    private final TextView longText, latText;
    private final Unit longUnit, latUnit;
    private float previousLat = Float.POSITIVE_INFINITY;
    private float previousLong = Float.POSITIVE_INFINITY;

    GForceCard(Context context, DashStyle style, DashboardUnits units, OnClickListener graphs) {
        super(context);
        setOrientation(VERTICAL);
        int inset = style.dp(9);
        setPadding(inset, inset, inset, inset);
        style.action(this, graphs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        longUnit = units.get(Metric.G_LONGITUDINAL);
        latUnit = units.get(Metric.G_LATERAL);

        LinearLayout heading = style.row();
        style.share(heading, style.label("G FORCE", 15, style.theme.dim), 1, 0, -2);
        style.beside(heading, style.label("1 g ring  ›", 13, style.theme.dim), 5);
        style.below(this, heading, 0, -2);

        LinearLayout layout = style.row();
        plot = new ForcePlot(context, style);
        style.share(layout, plot, 44, 0, -1);
        LinearLayout axes = style.column();
        axes.setGravity(Gravity.CENTER_VERTICAL);
        longText = axis(axes, style, "Long.", 0);
        style.below(axes, style.rule(style.theme.border), 3, 1);
        latText = axis(axes, style, "Lat.", 3);
        style.share(layout, axes, 56, 7, -1);
        LayoutParams body = new LayoutParams(-1, 0, 1);
        body.topMargin = style.dp(4);
        addView(layout, body);
        update(Float.NaN, Float.NaN);
    }

    private TextView axis(LinearLayout parent, DashStyle style, String title, int gap) {
        LinearLayout row = style.row();
        style.beside(row, style.label(title, 13, style.theme.dim), 0);
        TextView value = new FittedDigits(getContext(), 25, style.theme.text);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        style.share(row, value, 1, 4, -1);
        LayoutParams box = new LayoutParams(-1, 0, 1);
        box.topMargin = style.dp(gap);
        parent.addView(row, box);
        return value;
    }

    void update(float lateral, float longitudinal) {
        if (Float.compare(previousLat, lateral) == 0 && Float.compare(previousLong, longitudinal) == 0) return;
        previousLat = lateral;
        previousLong = longitudinal;
        plot.update(GForceSignal.project(lateral, longitudinal));
        String foreAft = signed(longUnit, longitudinal);
        String leftRight = signed(latUnit, lateral);
        if (!TextUtils.equals(longText.getText(), foreAft)) longText.setText(foreAft);
        if (!TextUtils.equals(latText.getText(), leftRight)) latText.setText(leftRight);
        String description = "G force. Longitudinal " + spoken(foreAft) + ", lateral " + spoken(leftRight) + ". Open graphs.";
        if (!TextUtils.equals(getContentDescription(), description)) setContentDescription(description);
    }

    private static String signed(Unit unit, float value) {
        String number = unit.display(value);
        if (PerformanceTelemetry.UNAVAILABLE.equals(number)) return number;
        if (number.equals("-0.00")) number = "0.00";
        if (number.startsWith("-")) number = "−" + number.substring(1);
        else if (!number.equals("0.00")) number = "+" + number;
        return number + " " + unit.label;
    }

    private static String spoken(String value) {
        return PerformanceTelemetry.UNAVAILABLE.equals(value) ? "unavailable" : value;
    }

    private static final class ForcePlot extends View {
        private final DashStyle style;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private GForceSignal.Dot target;

        ForcePlot(Context context, DashStyle style) {
            super(context);
            this.style = style;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(GForceSignal.Dot point) {
            if (point == null && target == null) return;
            if (point != null && target != null && point.x == target.x && point.y == target.y) return;
            target = point;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() * .5f;
            float cy = getHeight() * .5f;
            float radius = Math.min(cx, cy) - style.dp(7);
            if (radius < style.dp(10)) return;
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(style.dp(1));
            ink.setColor(style.theme.border);
            canvas.drawCircle(cx, cy, radius * .333f, ink);
            canvas.drawCircle(cx, cy, radius * .666f, ink);
            ink.setColor(style.theme.dim);
            canvas.drawCircle(cx, cy, radius, ink);
            ink.setColor(style.theme.border);
            float dash = style.dp(3), step = style.dp(6);
            for (float p = -radius + dash; p < radius; p += step) {
                float end = Math.min(p + dash, radius);
                canvas.drawLine(cx + p, cy, cx + end, cy, ink);
                canvas.drawLine(cx, cy + p, cx, cy + end, ink);
            }
            ink.setColor(style.theme.dim);
            canvas.drawLine(cx - dash, cy, cx + dash, cy, ink);
            canvas.drawLine(cx, cy - dash, cx, cy + dash, ink);
            if (target == null) return;
            float x = cx + target.x * radius;
            float y = cy + target.y * radius;
            ink.setColor(style.theme.accent);
            ink.setStrokeWidth(style.dp(1.5f));
            canvas.drawLine(cx, cy, x, y, ink);
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(style.theme.panel);
            canvas.drawCircle(x, y, style.dp(6), ink);
            ink.setColor(style.theme.accent);
            canvas.drawCircle(x, y, style.dp(4.5f), ink);
        }
    }
}

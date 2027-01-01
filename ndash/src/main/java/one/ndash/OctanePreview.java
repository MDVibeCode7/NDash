// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Optional tile and passive context display. No ECU learning-state input is verified. */
final class OctanePreview {
    private static final String NAME = DashboardLayout.Tile.OCTANE_LEARNING.label;
    private static final String REASON = "Source unverified";
    private static final String DESCRIPTION = NAME + " unavailable. " + REASON + ". Open monitor.";

    private OctanePreview() {}

    // Short instrument cells have room for two fitted lines, not three wrap-content rows.
    static View fittedTile(DashStyle style, View.OnClickListener open) {
        LinearLayout tile = style.column();
        style.action(tile, open);
        tile.setContentDescription(DESCRIPTION);
        tile.setPadding(style.dp(2), 0, style.dp(2), 0);
        style.fill(tile, style.fitted(NAME, 14, style.theme.text));
        style.fill(tile, style.fitted(PerformanceTelemetry.UNAVAILABLE + "  " + REASON, 12, style.theme.dim));
        return tile;
    }

    static View tile(DashStyle style, View.OnClickListener open) {
        LinearLayout tile = style.panel(0);
        tile.setPadding(style.dp(8), style.dp(2), style.dp(8), style.dp(2));
        tile.setGravity(Gravity.CENTER_VERTICAL);
        style.action(tile, open);
        tile.setContentDescription(DESCRIPTION);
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
        style.below(status, style.label("No verified Gen5W learning signal. Estimated boost is not learning progress.",
                15, style.theme.dim), 3, -2);
        style.below(body, status, 0, -2);
    }

    static final class LivePanel {
        private final Reading[] readings;

        LivePanel(LinearLayout body, DashStyle style, DashboardUnits units) {
            LinearLayout panel = style.panel(12);
            style.below(panel, style.title("LIVE CONTEXT", 16), 0, -2);
            style.below(panel, style.label("Read-only samples from the existing head-unit feed.", 14, style.theme.dim), 3, -2);
            LinearLayout row = style.row();
            readings = new Reading[]{
                    new Reading(row, style, units, Metric.SPEED, "SPEED", "HSCAN", 0),
                    new Reading(row, style, units, Metric.RPM, "ENGINE SPEED", "N Mode", 6),
                    new Reading(row, style, units, Metric.BOOST, "BOOST ESTIMATE", null, 6),
                    new Reading(row, style, units, Metric.PEDAL_INPUT, "RAW PEDAL", null, 6)
            };
            style.below(panel, row, 6, -2);
            style.below(body, panel, 6, -2);
        }

        void show(OctaneEvidence.LiveSample sample) {
            for (Reading reading : readings) reading.show(sample);
        }
    }

    private static final class Reading {
        final Metric metric;
        final Unit unit;
        final TextView value, freshness;
        private float last = Float.NaN;

        Reading(LinearLayout row, DashStyle style, DashboardUnits units, Metric metric, String title, String source, int gap) {
            this.metric = metric;
            this.unit = units.get(metric);
            LinearLayout card = style.panel(8);
            value = new FittedDigits(row.getContext(), 25, style.theme.text);
            freshness = style.label("No sample", 13, style.theme.dim);
            style.below(card, style.title(title, 13), 0, -2);
            style.below(card, value, 2, 31);
            if (source != null) style.below(card, style.label(source, 13, style.theme.dim), 1, -2);
            style.below(card, freshness, 2, -2);
            style.share(row, card, 1, gap, -2);
        }

        void show(OctaneEvidence.LiveSample sample) {
            float next = sample.value(metric);
            if (Float.compare(last, next) != 0) {
                last = next;
                String text = unit.displayWithUnit(next);
                if (!TextUtils.equals(value.getText(), text)) value.setText(text);
            }
            String caption = !Float.isNaN(next) ? "Fresh" : sample.expired(metric) ? "Expired" : "No sample";
            if (!TextUtils.equals(freshness.getText(), caption)) freshness.setText(caption);
        }
    }

    static void showStockReference(LinearLayout body, DashStyle style) {
        LinearLayout reference = style.panel(12);
        style.below(reference, style.title("STOCK ECU REFERENCE", 16), 0, -2);
        style.below(reference, style.label("Hyundai documents a boost limit after refueling until the stock ECU identifies premium. "
                + "The tuner reference describes knock adaptation, requested boost and timing correction. NDash cannot verify these live.",
                15, style.theme.text), 5, -2);
        style.below(reference, style.label("Learned knock factor (FAC_AD_KNK) · Unavailable", 15, style.theme.dim), 5, -2);
        style.below(reference, style.label("Requested boost · Unavailable", 15, style.theme.dim), 3, -2);
        style.below(reference, style.label("Ignition / knock correction · Unavailable", 15, style.theme.dim), 3, -2);
        style.below(reference, style.label("Refuel · Tester note only; not detected by NDash", 15, style.theme.dim), 3, -2);
        style.below(body, reference, 8, -2);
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

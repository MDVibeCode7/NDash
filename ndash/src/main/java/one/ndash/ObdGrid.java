// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import one.ndash.ObdProtocol.Pid;
import one.ndash.PerformanceTelemetry.Metric;

/** Native tiles use the same snapshot as the instruments; they never issue their own requests. */
final class ObdGrid {
    private final DashboardUnits units;
    private final LinearLayout grid;
    private final TextView status;
    private final TextView[] values = new TextView[ObdSample.PIDS.length];
    private final LinearLayout[] tiles = new LinearLayout[ObdSample.PIDS.length];
    private final TextView[] labels = new TextView[ObdSample.PIDS.length];
    private int live, dim;
    private long refreshAt;
    private ObdSample prior;

    ObdGrid(LinearLayout body, DashStyle s, DashboardUnits units, TextView status) {
        this.units = units; this.status = status;
        live = s.theme.text; dim = s.theme.dim;
        grid = s.column();
        grid.setVisibility(View.GONE);
        s.below(body, grid, 4, -2);
        int across = s.compact ? 2 : 4;
        LinearLayout row = null;
        for (Pid p : ObdSample.PIDS) {
            int i = p.ordinal();
            if (i % across == 0) { row = s.row(); s.below(grid, row, 5, -2); }
            LinearLayout tile = s.panel(s.compact ? 6 : 9);
            tiles[i] = tile;
            labels[i] = s.label(name(p), s.compact ? 14 : 16, dim);
            s.below(tile, labels[i], 0, -2);
            TextView value = s.number("—", s.compact ? 18 : 22, live);
            values[i] = value;
            s.below(tile, value, 2, -2);
            s.share(row, tile, 1, i % across == 0 ? 0 : 5, -1);
        }
    }

    static boolean displaysUnit(Metric metric) {
        return metric == Metric.SPEED || metric == Metric.RPM || metric == Metric.OIL_TEMP || metric == Metric.COOLANT_TEMP;
    }

    // Repaint a retained connection test without issuing requests or renewing its sample.
    void restyle(DashStyle s, long now) {
        live = s.theme.text;
        dim = s.theme.dim;
        status.setTextColor(live);
        for (int i = 0; i < values.length; i++) {
            tiles[i].setBackground(s.box(s.theme.panel, s.theme.border));
            labels[i].setTextColor(dim);
            values[i].setTextColor(live);
        }
        refreshAt = 0;
        if (prior != null) update(prior, now);
    }

    void clear() { grid.setVisibility(View.GONE); prior = null; refreshAt = 0; }

    void update(ObdSample sample, long now) {
        if (now < refreshAt && prior != null && sample.discovered() && prior.discovered()) return;
        prior = sample;
        refreshAt = now + 200;
        grid.setVisibility(sample.discovered() ? View.VISIBLE : View.GONE);
        int count = sample.liveCount(now);
        String summary = !sample.discovered() ? sample.status : count == 0
                ? "No live values yet · " + sample.supportedCount() + " reported by the car"
                : count + " live  /  " + sample.supportedCount() + " supported  ·  Service 01";
        if (!TextUtils.equals(status.getText(), summary)) status.setText(summary);
        if (!sample.discovered()) return;
        for (Pid p : ObdSample.PIDS) {
            float x = sample.value(p, now);
            TextView view = values[p.ordinal()];
            String text = !sample.supports(p) ? "Not listed" : !sample.checked(p) ? "Waiting…"
                    : Float.isNaN(x) ? "—  No fresh reply" : number(p, x);
            int color = Float.isNaN(x) ? dim : live;
            if (view.getCurrentTextColor() != color) view.setTextColor(color);
            if (!TextUtils.equals(view.getText(), text)) {
                view.setText(text);
                view.setContentDescription(name(p) + ": " + text);
            }
        }
    }

    private static String name(Pid p) {
        switch (p) {
            case SPEED: return "Speed";
            case RPM: return "Engine speed";
            case COOLANT: return "Coolant";
            case OIL: return "Engine oil";
            case MAP: return "Manifold absolute";
            case BARO: return "Barometric pressure";
            case IAT: return "Intake air";
            case LOAD: return "Engine load";
            case THROTTLE: return "Throttle position";
            case STFT1: return "Short fuel trim · B1";
            case LTFT1: return "Long fuel trim · B1";
            case STFT2: return "Short fuel trim · B2";
            case LTFT2: return "Long fuel trim · B2";
            case ADVANCE: return "Ignition advance";
            case VOLTS: return "Control module voltage";
            case RAIL: return "Fuel rail · gauge";
            case MAF: return "Mass airflow";
            case FUEL: return "Fuel level";
            case AMBIENT: return "Ambient air";
            case FUEL_RATE: return "Fuel rate";
            default: throw new AssertionError(p);
        }
    }

    private String number(Pid p, float value) {
        switch (p) {
            case SPEED: return units.get(Metric.SPEED).displayWithUnit(value);
            case RPM: return units.get(Metric.RPM).displayWithUnit(value);
            case OIL: return units.get(Metric.OIL_TEMP).displayWithUnit(value);
            case COOLANT: case IAT: case AMBIENT: return units.get(Metric.COOLANT_TEMP).displayWithUnit(value);
            case MAP: case BARO: case RAIL: return Math.round(value) + " kPa";
            case ADVANCE: return String.format(Locale.US, "%.1f°", value);
            case VOLTS: return String.format(Locale.US, "%.2f V", value);
            case MAF: return String.format(Locale.US, "%.2f g/s", value);
            case FUEL_RATE: return String.format(Locale.US, "%.2f L/h", value);
            default: return String.format(Locale.US, "%.1f %%", value);
        }
    }
}

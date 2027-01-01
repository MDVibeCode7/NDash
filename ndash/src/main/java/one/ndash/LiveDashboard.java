// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import one.ndash.DashboardLayout.Focus;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Classic wide panel or a fitted native instrument panel. */
final class LiveDashboard extends LinearLayout {
    interface Actions {
        void metric(Metric metric);
        void allPeaks();
        void gForceGraphs();
        void openTile(Focus focus);
        void openOctaneLearning();
    }

    private final InstrumentPanel instruments;
    private final DashStyle style;
    private final DashboardUnits units;
    private final Actions actions;
    private final ArrayList<Tile> tiles = new ArrayList<>();
    private final ArrayList<GForceCard> forces = new ArrayList<>();
    private final ArrayList<GaugeViews.MiniTrace> traces = new ArrayList<>();
    private final PerformanceHistory history;
    private final TextView boostPeak;
    private final LinearLayout wideGrid, upperTiles, lowerTiles;
    private final int baseGridHeight, baseUpperHeight, baseLowerHeight;
    private final boolean largeReadouts;

    private final GaugeViews.Arc tach;
    private final GaugeViews.Arc boost;
    private final ShiftLamp shiftLamp;
    private final ShiftAccent shiftAccent;
    private final SelectorReadout selector;
    private View tachAction;
    private View boostAction;
    private float lastRpm = Float.POSITIVE_INFINITY;
    private float lastBoost = Float.POSITIVE_INFINITY;
    private float lastPeak = Float.POSITIVE_INFINITY;

    LiveDashboard(Context context, DashStyle style, DashboardUnits units,
                  PerformanceHistory history, DashboardLayout layout, Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        this.style = style;
        this.units = units;
        this.actions = actions;
        this.history = history;
        if (style.useInstrumentPanel()) {
            instruments = new InstrumentPanel(context, style, units, history, layout, actions);
            selector = instruments.selector;
            addView(instruments, new LayoutParams(-1, -1));
            wideGrid = upperTiles = lowerTiles = null;
            baseUpperHeight = baseLowerHeight = baseGridHeight = 0;
            largeReadouts = false;
            tach = boost = null;
            boostPeak = null;
            shiftAccent = null;
            shiftLamp = null;
            return;
        }
        instruments = null;
        Configuration config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp >= 900;
        boolean low = config.screenHeightDp < 433;
        largeReadouts = !low && config.screenWidthDp >= 1120;
        int clusterHeight = low ? 151 : (wide ? 172 : 192);
        int vitalsHeight = low ? 57 : 66;
        int inputHeight = low ? 78 : 92;
        int forceHeight = low ? 112 : 129;

        tach = new GaugeViews.Arc(context, style, units.get(Metric.RPM), true);
        shiftLamp = new ShiftLamp(context, style, false);
        shiftAccent = new ShiftAccent(context, style);
        boost = layout.focus(true) == Focus.BOOST ? new GaugeViews.Arc(context, style, units.get(Metric.BOOST), false) : null;
        boostPeak = style.label("Peak  —", 15, style.theme.dim);
        boostPeak.setGravity(Gravity.CENTER);

        LinearLayout main = style.column();
        LinearLayout cluster = style.row();
        style.share(cluster, tachometer(), 40, 0, -1);
        selector = new SelectorReadout(context, style, true, low ? 64 : 82, () -> actions.metric(Metric.GEAR_SELECTOR));
        style.share(cluster, selector, 23, 6, -1);
        style.share(cluster, heroNumber(Metric.SPEED, "SPEED", null, low ? 65 : 82, style.theme.text), 37, 6, -1);
        style.below(main, cluster, 0, clusterHeight);

        upperTiles = style.row();
        for (int i = 0; i < 4; i++) style.share(upperTiles, compact(layout.tile(i), false), 1, i == 0 ? 0 : 6, -1);
        style.below(main, upperTiles, 6, vitalsHeight);

        lowerTiles = style.row();
        int inputWeight = wide ? 17 : 1;
        View centre = focus(layout.focus(false), false);
        View featured = focus(layout.focus(true), true);
        for (int i = 4; i < DashboardLayout.SLOTS; i++) {
            if (i == 6 && wide) style.share(lowerTiles, centre, 32, 6, -1);
            style.share(lowerTiles, compact(layout.tile(i), true), inputWeight, i == 4 ? 0 : 6, -1);
        }
        int lowerHeight = wide ? forceHeight : inputHeight;
        style.below(main, lowerTiles, 6, lowerHeight);
        baseUpperHeight = style.dp(vitalsHeight);
        baseLowerHeight = style.dp(lowerHeight);
        baseGridHeight = style.dp(clusterHeight) + baseUpperHeight + baseLowerHeight + 2 * style.dp(6);
        if (wide) {
            wideGrid = style.row();
            style.share(wideGrid, main, 72, 0, -1);
            style.share(wideGrid, featured, 28, 8, -1);
            addView(wideGrid, new LayoutParams(-1, baseGridHeight));
        } else {
            wideGrid = null;
            style.below(this, main, 0, -2);
            if (config.screenWidthDp >= 560) {
                LinearLayout auxiliary = style.row();
                style.share(auxiliary, centre, 1, 0, -1);
                style.share(auxiliary, featured, 1, 6, -1);
                style.below(this, auxiliary, 8, 232);
            } else {
                style.below(this, centre, 8, forceHeight);
                style.below(this, featured, 8, 232);
            }
        }
    }

    /** Give spare viewport height to the smaller rows, without shrinking gauges below their scrollable baseline. */
    void useViewport(int pixels) {
        if (wideGrid == null || pixels <= 0) return;
        int spare = Math.max(0, pixels - baseGridHeight);
        int upperExtra = spare * 3 / 5;
        setHeight(upperTiles, baseUpperHeight + upperExtra);
        setHeight(lowerTiles, baseLowerHeight + spare - upperExtra);
        setHeight(wideGrid, baseGridHeight + spare);
    }

    private static void setHeight(View view, int pixels) {
        ViewGroup.LayoutParams size = view.getLayoutParams();
        if (size.height == pixels) return;
        size.height = pixels;
        view.setLayoutParams(size);
    }

    private LinearLayout tappable(Metric metric, int inset) {
        LinearLayout view = style.panel(inset);
        style.action(view, clicked -> actions.metric(metric));
        view.setContentDescription(metric.label + " unavailable. Open graph.");
        return view;
    }

    private void titleRow(LinearLayout parent, String label, Unit unit) {
        titleRow(parent, label, unit, null);
    }

    private void titleRow(LinearLayout parent, String label, Unit unit, ShiftLamp lamp) {
        LinearLayout row = style.row();
        style.share(row, style.label(label, 15, style.theme.dim), 1, 0, -2);
        if (lamp != null) style.beside(row, lamp, 6);
        if (!unit.label.isEmpty()) style.beside(row, style.label(unit.label, 13, style.theme.dim), 6);
        style.below(parent, row, 3, -2);
    }

    private View tachometer() {
        LinearLayout tile = tappable(Metric.RPM, 10);
        tachAction = tile;
        style.below(tile, style.rule(style.theme.accent), 0, 1);
        titleRow(tile, "ENGINE", units.get(Metric.RPM), shiftLamp);
        style.fill(tile, tach);
        return style.shiftLab != null && style.shiftLab.placement != ShiftLab.Placement.BADGE
                ? shiftAccent.layer(tile, -1) : tile;
    }

    private View heroNumber(Metric metric, String name, String sublabel, float size, int color) {
        LinearLayout tile = tappable(metric, 10);
        style.below(tile, style.rule(style.theme.accent), 0, 1);
        titleRow(tile, name, units.get(metric));
        TextView number = style.number("—", size, color);
        number.setGravity(Gravity.CENTER);
        style.fill(tile, number);
        if (sublabel == null) style.below(tile, style.rule(style.theme.border), 0, 1);
        else {
            TextView caption = style.label(sublabel, 14, style.theme.dim);
            caption.setGravity(Gravity.CENTER);
            style.below(tile, caption, 0, -2);
        }
        tiles.add(new Tile(metric, tile, number, units.get(metric), null, color, style.theme.dim, false));
        return tile;
    }

    private View readout(Metric metric, String label, View trace) {
        return readout(metric, label, trace, false);
    }

    private View readout(Metric metric, String label, View trace, boolean peak) {
        LinearLayout tile = tappable(metric, 8);
        tile.setPadding(style.dp(8), style.dp(6), style.dp(8), style.dp(4));
        Unit unit = units.get(metric);
        TextView title = style.label(label, largeReadouts ? 15 : 14, style.theme.dim);
        TextView held = null;
        if (metric == Metric.OIL_TEMP || metric == Metric.COOLANT_TEMP) {
            LinearLayout top = style.row();
            style.share(top, title, 1, 0, -2);
            held = style.label("LAST", 12, style.theme.accent);
            held.setVisibility(View.GONE);
            style.beside(top, held, 4);
            tile.addView(top);
        } else if (peak && largeReadouts) {
            LinearLayout top = style.row();
            style.share(top, title, 1, 0, -2);
            style.beside(top, style.label("This session", 12, style.theme.dim), 4);
            tile.addView(top);
        } else tile.addView(title);
        LinearLayout reading = style.row();
        reading.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        boolean compact = trace != null;
        int size = largeReadouts ? (compact ? 47 : 48) : (compact ? 32 : 36);
        TextView number = new FittedDigits(getContext(), size, style.theme.text);
        number.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        style.share(reading, number, 1, 0, -1);
        style.beside(reading, style.label(unit.label, largeReadouts ? 14 : 12, style.theme.dim), 6);
        style.fill(tile, reading);
        if (trace != null) style.below(tile, trace, 1, largeReadouts ? 23 : 17);
        tiles.add(new Tile(metric, tile, number, unit, held, style.theme.text, style.theme.dim, peak));
        return tile;
    }

    private View compact(DashboardLayout.Tile item, boolean tall) {
        if (item == DashboardLayout.Tile.EMPTY) return new View(getContext());
        if (item == DashboardLayout.Tile.OCTANE_LEARNING) return OctanePreview.tile(style, v -> actions.openOctaneLearning());
        Metric metric = item.metric;
        if (item == DashboardLayout.Tile.PEAK_RPM) return readout(metric, item.label, null, true);
        View plot = tall && metric == Metric.POWER ? trace(metric, 350) : tall && metric == Metric.TORQUE ? trace(metric, 400) : null;
        return readout(metric, item.label, plot);
    }

    private View trace(Metric metric, float max) {
        GaugeViews.MiniTrace graph = new GaugeViews.MiniTrace(getContext(), style, history, metric, max);
        traces.add(graph);
        return graph;
    }

    private View focus(Focus item, boolean large) {
        if (large && item == Focus.BOOST) return boostPanel();
        View content;
        if (item == Focus.FORCE) {
            GForceCard meter = new GForceCard(getContext(), style, units, view -> actions.gForceGraphs());
            forces.add(meter);
            content = meter;
        } else if (item == Focus.BOOST) {
            content = readout(Metric.BOOST, "TURBO BOOST", trace(Metric.BOOST, PerformanceTelemetry.BOOST_SCALE));
        } else if (item == Focus.WARMUP) {
            LinearLayout row = style.row();
            style.share(row, readout(Metric.OIL_TEMP, "Engine oil", null), 1, 0, -1);
            style.share(row, readout(Metric.COOLANT_TEMP, "Coolant", null), 1, 5, -1);
            LinearLayout column = style.column();
            style.fill(column, row);
            style.below(column, style.button("Warm-up  ›", v -> actions.openTile(item)), 5, 48);
            content = column;
        } else {
            LinearLayout link = style.panel(9);
            link.setGravity(Gravity.CENTER_VERTICAL);
            style.action(link, v -> actions.openTile(item));
            link.addView(style.title(item.label, 19));
            String caption = item == Focus.TIMER ? "0–60 mph / 0–100 km/h  ›"
                    : item == Focus.RUNS ? "Compare acceleration runs  ›" : item == Focus.SIGNALS ? "Check vehicle readings  ›" : "Review saved sessions  ›";
            style.below(link, style.label(caption, 14, style.theme.dim), 5, -2);
            content = link;
        }
        if (!large) return content;
        LinearLayout panel = style.panel(8);
        style.fill(panel, content);
        style.below(panel, style.button("Live peaks  ›", v -> actions.allPeaks()), 7, 48);
        return panel;
    }

    private View boostPanel() {
        LinearLayout panel = style.panel(10);
        style.below(panel, style.rule(style.theme.accent), 0, 1);
        LinearLayout graph = style.column();
        boostAction = graph;
        graph.setFocusable(true);
        graph.setOnClickListener(view -> actions.metric(Metric.BOOST));
        graph.setContentDescription("Turbo boost unavailable. Open graph.");
        titleRow(graph, "TURBO BOOST", units.get(Metric.BOOST));
        style.fill(graph, boost);
        LinearLayout.LayoutParams size = new LayoutParams(-1, 0, 1);
        size.topMargin = style.dp(2);
        panel.addView(graph, size);
        style.below(panel, boostPeak, 0, -2);
        style.below(panel, style.rule(style.theme.border), 10, 1);
        style.below(panel, style.button("Live peaks  ›", view -> actions.allPeaks()), 9, 48);
        return panel;
    }

    boolean selectorVisible() { return selector.valueVisible(); }

    void previewSelector(DctSelectorPreview.Sample preview) { selector.preview(preview); }

    void show(Frame frame, Timeline.Peaks peaks, TemperatureSamples temperatures, long now, ShiftPattern.Cue shift,
              ConfirmedDctSelector.Readout gear, String manualGear, boolean manualEstimated) {
        selector.show(gear, manualGear, manualEstimated);
        if (instruments != null) {
            instruments.show(frame, peaks, temperatures, now, shift);
            return;
        }
        shiftLamp.show(shift);
        shiftAccent.show(shift);
        for (Tile tile : tiles) {
            TemperatureSamples.Reading temp = temperatures.forMetric(tile.metric);
            if (temp == null) tile.update(tile.peak ? peaks.high(tile.metric) : frame.get(tile.metric), false);
            else tile.update(temp.display(now), temp.state(now) == SignalHealth.State.HELD);
        }
        for (GForceCard meter : forces) meter.update(frame.get(Metric.G_LATERAL), frame.get(Metric.G_LONGITUDINAL));
        float rpm = frame.get(Metric.RPM);
        if (Float.compare(lastRpm, rpm) != 0) {
            lastRpm = rpm;
            tach.update(rpm);
            describe(tachAction, Metric.RPM, units.get(Metric.RPM), rpm);
        }
        float value = frame.get(Metric.BOOST);
        if (boost != null && Float.compare(lastBoost, value) != 0) {
            lastBoost = value;
            boost.update(value);
            describe(boostAction, Metric.BOOST, units.get(Metric.BOOST), value);
        }
        float peak = peaks.high(Metric.BOOST);
        if (boost != null && Float.compare(lastPeak, peak) != 0) {
            lastPeak = peak;
            boostPeak.setText("Peak  " + units.get(Metric.BOOST).displayWithUnit(peak));
        }
    }

    void updateTraces(long now) {
        if (instruments != null) instruments.traces(now);
        for (GaugeViews.MiniTrace graph : traces) graph.update(now);
    }

    private static void describe(View view, Metric metric, Unit unit, float value) {
        describe(view, metric.label, unit, value);
    }

    private static void describe(View view, String label, Unit unit, float value) {
        String display = Float.isNaN(value) ? "unavailable" : unit.displayWithUnit(value);
        String description = label + " " + display + ". Open graph.";
        if (!TextUtils.equals(view.getContentDescription(), description)) view.setContentDescription(description);
    }

    private static final class Tile {
        final Metric metric;
        final View card;
        final TextView reading;
        final Unit unit;
        final boolean peak;
        private final TextView heldTag;
        private final int colour, dim;
        private float previous = Float.POSITIVE_INFINITY;
        private boolean heldPreviously;
        Tile(Metric metric, View card, TextView reading, Unit unit, TextView heldTag, int colour, int dim, boolean peak) {
            this.metric = metric;
            this.card = card;
            this.reading = reading;
            this.unit = unit;
            this.heldTag = heldTag;
            this.colour = colour;
            this.dim = dim;
            this.peak = peak;
        }
        void update(float value, boolean held) {
            if (Float.compare(previous, value) == 0 && heldPreviously == held) return;
            previous = value;
            if (heldTag != null && heldPreviously != held) {
                heldTag.setVisibility(held ? View.VISIBLE : View.GONE);
                reading.setTextColor(held ? dim : colour);
            }
            heldPreviously = held;
            String display = unit.display(value);
            if (!TextUtils.equals(reading.getText(), display)) reading.setText(display);
            if (held) card.setContentDescription(metric.label + " " + unit.displayWithUnit(value) + ". Last known. Open graph.");
            else describe(card, peak ? "Peak RPM" : metric.label, unit, value);
        }
    }
}

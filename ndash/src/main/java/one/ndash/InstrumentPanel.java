// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.ArrayList;
import one.ndash.DashboardLayout.Focus;
import one.ndash.DashboardLayout.Tile;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** One native view per touch target. Only the caller reads the car, advances history or updates peaks. */
final class InstrumentPanel extends ViewGroup {
    private final DashStyle style;
    private final DashboardUnits units;
    private final PerformanceHistory history;
    private final LiveDashboard.Actions actions;
    private final int[][] cells;
    private final int gap;
    private final ArrayList<Card> gauges = new ArrayList<>();
    private final ArrayList<Scope> meters = new ArrayList<>();
    private final ShiftAccent accent;
    private final ShiftLamp badge;
    private final Card engine, speed;
    private final StudioScene scene;
    private final int designWidth, designHeight;
    final SelectorReadout selector;
    private long elapsed;

    InstrumentPanel(Context context, DashStyle style, DashboardUnits units, PerformanceHistory history,
                    DashboardLayout home, LiveDashboard.Actions actions) {
        super(context);
        this.style = style;
        this.units = units;
        this.history = history;
        this.actions = actions;
        boolean track = home == null;
        scene = style.instruments.original() ? StudioScene.create(context, style, units, home, history) : null;
        cells = scene != null ? StudioLayout.targets(style.instruments, track) : InstrumentLayout.slots(style.instruments, track);
        designWidth = scene != null ? 1920 : 1000;
        designHeight = scene != null ? 720 : 1000;
        gap = scene != null ? 0 : style.dp(style.compact ? 1.5f : 2.5f);
        // Group descriptions can hide actionable gauge descendants on older TalkBack versions.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout revs = new FrameLayout(context);
        setWillNotDraw(scene == null);
        engine = card(Metric.RPM, "ENGINE", true, false);
        speed = card(Metric.SPEED, "SPEED", true, false);
        revs.addView(engine, new FrameLayout.LayoutParams(-1, -1));
        badge = new ShiftLamp(context, style, false);
        badge.setTextSize(style.compact ? 10 : 12);
        revs.addView(badge, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT));
        accent = new ShiftAccent(context, style);
        addView(style.shiftLab != null && style.shiftLab.placement != ShiftLab.Placement.BADGE
                ? accent.layer(revs, -1) : revs);
        addView(speed);
        selector = new SelectorReadout(context, style, !track, style.compact ? 53 : 90,
                () -> actions.metric(Metric.GEAR_SELECTOR));
        addView(selector);
        addView(focus(track ? Focus.FORCE : home.focus(false)));
        addView(focus(track ? Focus.BOOST : home.focus(true)));
        if (track) {
            addView(card(Metric.OIL_TEMP, "ENGINE OIL", false, false));
            addView(card(Metric.COOLANT_TEMP, "COOLANT", false, false));
            addView(card(Metric.RPM, "PEAK RPM", false, true));
            addView(card(Metric.SPEED, "PEAK SPEED", false, true));
        } else {
            for (int i = 0; i < DashboardLayout.SLOTS; i++) {
                Tile tile = home.tile(i);
                if (tile == Tile.EMPTY) addView(new View(context));
                else if (tile == Tile.OCTANE_LEARNING) addView(OctanePreview.fittedTile(style, v -> actions.openOctaneLearning()));
                else addView(card(tile.metric, tile == Tile.CHARGE ? "12V CHARGE EST." : tile.label,
                        false, tile == Tile.PEAK_RPM));
            }
            addView(link(scene == null ? "Live peaks  ›" : "Peaks  ›", actions::allPeaks));
        }
        if (scene != null) {
            selector.usePanelArtwork(scene);
            engine.shared();
            speed.shared();
            if (scene.forceVisible) getChildAt(InstrumentLayout.CENTRE).setBackground(null);
            if (scene.boostVisible) ((Card) getChildAt(InstrumentLayout.FEATURE)).shared();
            for (int i = 0; i < scene.aux.length; i++) {
                View child = getChildAt(InstrumentLayout.FIRST+i);
                if (!(child instanceof Card)) continue;
                Card card = (Card)child;
                card.shared();
                // Splitline Track puts boost in the footer and peak RPM above the rev value.
                if (track && scene.look == InstrumentStyle.SPLIT && i == 2) continue;
                card.cell = scene.aux[i];
                card.cell.bind(card.metric, card.unit, card.peak);
            }
            if (!track) {
                View peaks = getChildAt(InstrumentLayout.PEAKS);
                peaks.setBackground(null);
                peaks.setContentDescription("Live peaks");
            }
        }
    }

    private View link(String title, Runnable open) {
        FittedDigits text = new FittedDigits(getContext(), style.compact ? 14 : 18, style.theme.accent);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(DashStyle.TITLE);
        text.setText(title);
        style.action(text, v -> open.run());
        return text;
    }

    private View focus(Focus item) {
        if (item == Focus.BOOST) return card(Metric.BOOST, "TURBO BOOST", true, false);
        if (item == Focus.FORCE) {
            Scope scope = new Scope();
            meters.add(scope);
            return scope;
        }
        if (item == Focus.WARMUP) {
            LinearLayout row = style.row();
            style.share(row, card(Metric.OIL_TEMP, "OIL", false, false), 1, 0, -1);
            style.share(row, card(Metric.COOLANT_TEMP, "COOLANT", false, false), 1, 1, -1);
            LinearLayout group = style.column();
            group.addView(row, new LinearLayout.LayoutParams(-1, 0, 2));
            group.addView(link("Warm-up  ›", () -> actions.openTile(item)), new LinearLayout.LayoutParams(-1, 0, 1));
            return group;
        }
        return link(item.label + "  ›", () -> actions.openTile(item));
    }

    private Card card(Metric metric, String label, boolean big, boolean peak) {
        Card card = new Card(metric, label, big, peak);
        gauges.add(card);
        return card;
    }

    void show(Frame frame, Timeline.Peaks peaks, TemperatureSamples temperatures, long now, ShiftPattern.Cue cue) {
        accent.show(cue);
        badge.show(cue);
        for (int i = 0; i < gauges.size(); i++) {
            Card card = gauges.get(i);
            Metric metric = card.metric;
            TemperatureSamples.Reading temp = temperatures.forMetric(metric);
            float raw = temp != null ? temp.display(now) : card.peak ? peaks.high(metric) : frame.get(metric);
            card.update(raw, temp != null && temp.state(now) == SignalHealth.State.HELD,
                    card.big && metric == Metric.BOOST ? peaks.high(metric) : Float.NaN);
        }
        for (int i = 0; i < meters.size(); i++) meters.get(i).update(frame);
        if (scene != null) {
            selector.applyTo(scene);
            scene.update(frame, peaks);
            invalidate();
        }
    }

    void traces(long now) {
        elapsed = now;
        if (scene != null) {
            scene.now = now;
            if (scene.look == InstrumentStyle.PULSE) invalidate();
        }
        for (int i = 0; i < gauges.size(); i++) if (gauges.get(i).trace) gauges.get(i).invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (scene == null) return;
        scene.draw(canvas, getWidth(), getHeight());
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = resolveSize(style.dp(155), hs);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            int[] s = cells[i];
            int width = w * s[2] / designWidth - w * s[0] / designWidth - gap * 2;
            int height = h * s[3] / designHeight - h * s[1] / designHeight - gap * 2;
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, height), MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            int[] s = cells[i];
            int x = getWidth() * s[0] / designWidth + gap, y = getHeight() * s[1] / designHeight + gap;
            View child = getChildAt(i);
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
        }
    }

    private final class Card extends View {
        final Metric metric;
        final Unit unit;
        final String label;
        final boolean big, peak, trace;
        private final InstrumentArt art;
        private final Paint trim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float raw = Float.POSITIVE_INFINITY, highest = Float.NaN;
        private boolean last, shared;
        private StudioScene.Cell cell;
        private String number, title, max;

        Card(Metric m, String label, boolean big, boolean peak) {
            super(InstrumentPanel.this.getContext());
            metric = m;
            this.label = label;
            this.big = big;
            this.peak = peak;
            unit = units.get(metric);
            art = new InstrumentArt(style, metric);
            trace = history != null && ((big && style.instruments == InstrumentStyle.PULSE)
                    || metric == Metric.POWER || metric == Metric.TORQUE);
            style.action(this, v -> actions.metric(metric));
            update(Float.NaN, false, Float.NaN);
        }

        void shared() {
            shared = true;
            setBackground(null);
        }

        void update(float value, boolean held, float boostMax) {
            if (Float.compare(raw, value) == 0 && last == held && Float.compare(highest, boostMax) == 0) return;
            raw = value;
            highest = boostMax;
            last = held;
            title = held ? label + " · LAST" : label;
            number = art.display(unit.display(value));
            max = Float.isNaN(highest) ? "" : "Peak " + unit.displayWithUnit(highest);
            setContentDescription(title + " " + (Float.isNaN(raw) ? "unavailable" : unit.displayWithUnit(value))
                    + (max.isEmpty() ? "" : ". " + max) + ". Open graph.");
            if (cell != null) cell.update(raw, held);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (shared) {
                if (isFocused() || isPressed()) {
                    trim.setColor(style.theme.accent);
                    trim.setStyle(Paint.Style.STROKE);
                    trim.setStrokeWidth(style.dp(3));
                    c.drawRect(0, 0, getWidth(), getHeight(), trim);
                }
                return;
            }
            float w = getWidth(), h = getHeight(), dp = style.dp(10) * .1f;
            if (w < 2 || h < 2) return;
            DashboardPalette p = style.theme;
            boolean pit = style.instruments == InstrumentStyle.PIT;
            float pad = Math.min(7 * dp, w * .052f);
            float head = Math.min((style.compact ? 15 : 19) * dp, h * (big ? .275f : .36f));
            if (pit) {
                trim.setColor(p.accent);
                c.drawRect(0, 0, w, head, trim);
            } else if (style.instruments == InstrumentStyle.ENDURANCE || style.instruments == InstrumentStyle.ATTACK) {
                trim.setColor(p.accent); c.drawRect(0, 0, 2 * dp, h, trim);
            }
            int labelColor = pit ? DashboardPalette.preferredText(p.accent) : p.dim;
            float titleW = w - 2 * pad;
            if (metric == Metric.RPM && big) titleW = Math.max(titleW * .42f, titleW - 59 * dp);
            boolean stack = !max.isEmpty() && w < dp * 158 && h > dp * 65;
            if (!max.isEmpty() && !stack) titleW *= .49f;
            String heading = !max.isEmpty() && !stack && w < dp * 158 ? "BOOST" : title;
            float cy = head * .56f;
            art.text(c, heading, pad + titleW / 2, cy, titleW, head * .92f, labelColor, DashStyle.TITLE);
            if (!max.isEmpty()) {
                float width = stack ? w - 2 * pad : titleW;
                art.text(c, max, w - pad - width / 2, stack ? h - head * .53f : cy, width, head * .88f,
                        stack ? p.dim : labelColor, DashStyle.TITLE);
            }
            float body = h - head * (stack ? 2.1f : 1.1f) - dp;
            if (body < 1) return;
            c.translate(pad, head * 1.1f);
            w -= 2 * pad;
            if (big) {
                art.main(c, w, body, unit, number, raw, Float.NaN, Float.NaN, history, elapsed);
                return;
            }
            if (trace && body > dp * 38) {
                c.save(); c.translate(0, body * .73f);
                art.trace(c, w, body * .24f, history, elapsed, metric == Metric.POWER ? 350 : 400, p.accent);
                c.restore(); body *= .71f;
            }
            boolean below = w < dp * 98 && body >= dp * 27;
            float numberWidth = below ? w : w * .69f;
            art.text(c, number, numberWidth / 2, below ? body * .34f : body / 2, numberWidth,
                    Math.min((below ? .68f : .98f) * body, dp * 58), last ? p.dim : p.text, InstrumentArt.type(style.instruments));
            art.text(c, unit.label, below ? w / 2 : w * .846f, below ? body * .835f : body * .56f,
                    below ? w : w * .30f, Math.min(dp * 17, body * (below ? .33f : .54f)), p.accent, DashStyle.TITLE);
        }
    }

    private final class Scope extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final InstrumentArt art = new InstrumentArt(style, null);
        private final Unit xUnit = units.get(Metric.G_LATERAL), yUnit = units.get(Metric.G_LONGITUDINAL);
        private float x = Float.NaN, y = Float.NaN;
        private GForceSignal.Dot point;
        private String lat = "LAT —", lon = "LONG —";
        Scope() {
            super(InstrumentPanel.this.getContext());
            style.action(this, v -> actions.gForceGraphs());
            setContentDescription("G force unavailable. Open graphs.");
        }
        void update(Frame f) {
            float a = f.get(Metric.G_LATERAL), b = f.get(Metric.G_LONGITUDINAL);
            if (Float.compare(a, x) == 0 && Float.compare(b, y) == 0) return;
            x = a; y = b;
            point = GForceSignal.project(a, b);
            lat = "LAT " + GForceCard.signed(xUnit, a);
            lon = "LONG " + GForceCard.signed(yUnit, b);
            setContentDescription("G force. " + lat + ". " + lon + ". Open graphs.");
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            if (scene != null && scene.forceVisible && this == getChildAt(InstrumentLayout.CENTRE)) return;
            float w = getWidth(), h = getHeight();
            boolean row = w > h * 1.48f;
            float r = Math.min(w * (row ? .22f : .435f), h * (row ? .445f : .295f));
            float cx = row ? w * .245f : w / 2, cy = row ? h / 2 : h * .32f;
            pen.setStyle(Paint.Style.STROKE); pen.setStrokeWidth(style.dp(1)); pen.setColor(style.theme.border);
            for (int i = 1; i <= 3; i++) c.drawCircle(cx, cy, r * i / 3, pen);
            c.drawLine(cx - r, cy, cx + r, cy, pen); c.drawLine(cx, cy - r, cx, cy + r, pen);
            if (point != null) {
                pen.setColor(style.theme.accent); pen.setStyle(Paint.Style.FILL);
                c.drawLine(cx, cy, cx + point.x * r, cy + point.y * r, pen);
                c.drawCircle(cx + point.x * r, cy + point.y * r, style.dp(3), pen);
            }
            float size = Math.min(style.dp(20), h * (row ? .36f : .17f));
            art.text(c, lon, w * (row ? .742f : .5f), h * (row ? .31f : .72f), w * (row ? .50f : .97f), size, style.theme.text, DashStyle.TITLE);
            art.text(c, lat, w * (row ? .742f : .5f), h * (row ? .69f : .90f), w * (row ? .50f : .97f), size, style.theme.text, DashStyle.TITLE);
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.TextView;

import one.ndash.MyDashLayout.Accent;
import one.ndash.MyDashLayout.Digits;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Grid;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Slot;
import one.ndash.MyDashLayout.Tile;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Native, read-only dashboard; the owning page supplies its already-cached telemetry snapshot. */
final class MyDashView extends ViewGroup {
    private static final String ROAD_NOTE = "Illustration only";
    private static final String ROAD_SETUP = "Set steering direction in Settings";
    private static final String ROAD_UNSET = ROAD_NOTE + "  ·  " + ROAD_SETUP;
    private static final String ROAD_MISSING = ROAD_NOTE + "  ·  Angle unavailable";

    // Editor dialogs also show saved faces, without enabling drag or selection gestures.
    enum Surface { LIVE, PREVIEW, EDITOR }

    interface EditTouch {
        void select(int index);
        boolean touch(int index, View tile, MotionEvent event);
    }

    private final DashStyle style;
    private final Surface surface;
    private final DashboardUnits displayUnits;
    private final MyDashData local;
    private final TextView empty;
    private final int gutter, signalInk;
    private final GaugeArt art;
    private final Paint overlay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private final StringBuilder description = new StringBuilder(160);
    private MyDashLayout layout;
    private Grid grid = new Grid(0, 0);
    private MyDashData data;
    // UI overlay only; never a selector sample, a graph point or a saved tile value.
    private String manualGear;
    private boolean manualEstimated;
    private int steeringGraphicDirection;
    private EditTouch edit;
    private int selected = -1;
    private Slot preview;
    private boolean rejected;

    MyDashView(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout) {
        this(context, style, units, layout, Surface.PREVIEW);
    }

    MyDashView(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout, Surface surface) {
        super(context);
        this.style = style;
        this.surface = surface;
        displayUnits = units;
        data = local = new MyDashData(units);
        gutter = style.dp(3);
        signalInk = DashboardPalette.hasSignalContrast(style.theme.accent, style.theme.panel)
                ? style.theme.accent : style.theme.text;
        art = new GaugeArt(style, signalInk);
        setWillNotDraw(false);
        if (useStudio()) {
            if (style.instruments.signature(style.theme)) setBackground(StudioPlate.grid(context, style.instruments));
            else setBackgroundColor(style.theme.background);
        }
        empty = style.label("No gauges yet. Add gauges in My Dash while parked.", 16, style.theme.dim);
        empty.setGravity(Gravity.CENTER);
        empty.setBackground(style.box(style.theme.panel, style.theme.border));
        addView(empty, new LayoutParams(-1, -1));
        setDraft(layout == null ? MyDashLayout.EMPTY : layout, -1);
    }

    void show(Frame snapshot, TemperatureSamples temperatures, long now) {
        local.update(snapshot == null ? PerformanceTelemetry.vehicleUnavailable() : snapshot,
                temperatures == null ? TemperatureSamples.EMPTY : temperatures, now,
                ConfirmedDctSelector.Readout.UNAVAILABLE);
        show(local);
    }

    /** All tiles share this UI-thread snapshot, including while editing the draft. */
    void show(MyDashData data) {
        show(data, null, false);
    }

    void show(MyDashData data, String manual, boolean estimate) {
        boolean replaced = this.data != data;
        this.data = data;
        if (surface != Surface.LIVE || !Float.isNaN(data.value(Gauge.DCT))) manual = null;
        boolean gearChanged = !android.text.TextUtils.equals(manualGear, manual) || manualEstimated != estimate;
        manualGear = manual;
        manualEstimated = estimate;
        for (int i = 1; i < getChildCount(); i++) {
            GaugeTile child = (GaugeTile) getChildAt(i);
            child.show(replaced || (gearChanged && child.tile.gauge == Gauge.DCT));
        }
    }

    // These faces paint their own digits. A title alone doesn't count, but any complete copy does.
    boolean selectorVisible() {
        for (int i = 1; i < getChildCount(); i++) {
            GaugeTile child = (GaugeTile) getChildAt(i);
            if (child.tile.gauge == Gauge.DCT && SelectorReadout.fullyVisible(child, bounds)) return true;
        }
        return false;
    }

    /** Local illustration convention: +1 positive right, -1 positive left, 0 unset. */
    void setSteeringGraphicDirection(int direction) {
        int next = SteeringVisual.directionOrUnset(direction);
        if (steeringGraphicDirection == next) return;
        steeringGraphicDirection = next;
        for (int i = 1; i < getChildCount(); i++) {
            GaugeTile child = (GaugeTile) getChildAt(i);
            if (child.tile.face == Face.STEERING_ROAD) {
                child.describe();
                child.invalidate();
            }
        }
    }

    View faceIcon(Face face) {
        return new View(getContext()) {
            @Override protected void onDraw(Canvas c) {
                float w = Math.min(style.dp(96), getWidth());
                int save = c.save();
                c.translate((getWidth() - w) * .5f, 0);
                art.icon(c, face, w, getHeight());
                c.restoreToCount(save);
            }
        };
    }

    void showHoldHint() {
        empty.setText("No gauges yet. While parked, hold here for 3 seconds to edit.");
    }

    private boolean useStudio() {
        return edit == null && surface != Surface.EDITOR && style.instruments.original();
    }

    void enableEditor(EditTouch edit) {
        if (useStudio()) setBackground(null);
        this.edit = edit;
        // Keep real scroll targets at both sides even when a tile occupies every column.
        setPadding(style.dp(24), 0, style.dp(24), 0);
        empty.setBackground(null);
        empty.setText("Tap + Add Gauge to place your first gauge.");
        setDraft(layout, selected);
    }

    void setDraft(MyDashLayout next, int selection) {
        layout = next;
        empty.setVisibility(layout.size() == 0 ? VISIBLE : GONE);
        while (getChildCount() > layout.size() + 1) removeViewAt(getChildCount() - 1);
        for (int i = 0; i < layout.size(); i++) {
            final int index = i;
            Tile item = layout.tileAt(i);
            GaugeTile child = (GaugeTile) getChildAt(i + 1);
            if (child == null || child.tile.gauge != item.gauge || child.tile.face != item.face) {
                if (child != null) removeViewAt(i + 1);
                child = new GaugeTile(item);
                addView(child, i + 1, new LayoutParams(-1, -1));
            }
            child.tile = item;
            if (edit != null && !child.isClickable()) {
                child.setFocusable(true);
                GaugeTile target = child;
                child.setOnClickListener(v -> {
                    if (v == target && getChildAt(index + 1) == target) edit.select(index);
                });
                child.setOnTouchListener((v, e) -> {
                    if (v != target || getChildAt(index + 1) != target) return true;
                    return edit.touch(index, v, e);
                });
            }
            child.show(true);
        }
        setSelection(selection);
        requestLayout();
    }

    void setSelection(int index) {
        selected = index;
        for (int i = 0; i < layout.size(); i++) getChildAt(i + 1).setSelected(i == index);
        invalidate();
    }

    Grid grid() { return grid; }

    void showPlacement(Slot slot, boolean rejected) {
        preview = slot;
        this.rejected = rejected;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? style.dp(680) : MeasureSpec.getSize(widthSpec);
        int innerWidth = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        // Leave room for the recovery controls in ScrollView's unbounded probe. The
        // weighted live grid then gets the exact remaining height from fillViewport.
        boolean liveProbe = surface == Surface.LIVE && MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED;
        int innerHeight = edit == null && layout.size() == 0 ? style.dp(72)
                : edit == null && style.compact ? style.dp(liveProbe ? 116 : 150)
                : Grid.idealHeight(innerWidth, style.dp(64), style.dp(80));
        int height = resolveSize(innerHeight + getPaddingTop() + getPaddingBottom(), heightSpec);
        setMeasuredDimension(width, height);
        innerHeight = Math.max(0, height - getPaddingTop() - getPaddingBottom());
        grid = new Grid(innerWidth, innerHeight);
        if (layout.size() == 0) measureExactly(empty, innerWidth, innerHeight);
        for (int i = 0; i < layout.size(); i++) {
            slotBounds(layout.tileAt(i).slot, bounds);
            measureExactly(getChildAt(i + 1), bounds.width(), bounds.height());
        }
    }

    private static void measureExactly(View child, int width, int height) {
        child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (layout.size() == 0) {
            empty.layout(getPaddingLeft(), getPaddingTop(), right - left - getPaddingRight(),
                    bottom - top - getPaddingBottom());
        }
        for (int i = 0; i < layout.size(); i++) {
            slotBounds(layout.tileAt(i).slot, bounds);
            getChildAt(i + 1).layout(bounds.left, bounds.top, bounds.right, bounds.bottom);
        }
    }

    private void slotBounds(Slot slot, Rect result) {
        int left = grid.columnEdge(slot.x), right = grid.columnEdge(slot.x + slot.width);
        int top = grid.rowEdge(slot.y), bottom = grid.rowEdge(slot.y + slot.height);
        int gx = Math.min(gutter, (right - left) / 2), gy = Math.min(gutter, (bottom - top) / 2);
        result.set(getPaddingLeft() + left + gx, getPaddingTop() + top + gy,
                getPaddingLeft() + right - gx, getPaddingTop() + bottom - gy);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (edit == null) {
            // Paperwhite rules are in the gutters, outside the per-tile clip.
            if (useStudio() && style.instruments == InstrumentStyle.PAPER) {
                for (int i = 1; i < getChildCount(); i++) {
                    GaugeTile child = (GaugeTile) getChildAt(i);
                    if (child.studio != null) child.studio.rules(canvas, child.getLeft(), child.getTop(),
                            child.getWidth(), child.getHeight(), gutter);
                }
            }
            return;
        }
        overlay.setStyle(Paint.Style.FILL);
        overlay.setColor(style.theme.border);
        overlay.setStrokeWidth(Math.max(1, style.dp(1)));
        int left = getPaddingLeft(), top = getPaddingTop();
        int right = left + grid.columnEdge(MyDashLayout.COLUMNS), bottom = top + grid.rowEdge(MyDashLayout.ROWS);
        for (int x = 0; x <= MyDashLayout.COLUMNS; x++) {
            int edge = left + grid.columnEdge(x);
            canvas.drawLine(edge, top, edge, bottom, overlay);
        }
        for (int y = 0; y <= MyDashLayout.ROWS; y++) {
            int edge = top + grid.rowEdge(y);
            canvas.drawLine(left, edge, right, edge, overlay);
        }
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (preview == null) return;
        slotBounds(preview, bounds);
        int color = rejected ? style.redGuide() : signalInk;
        overlay.setColor(color);
        overlay.setStyle(Paint.Style.FILL);
        overlay.setAlpha(52);
        canvas.drawRect(bounds, overlay);
        overlay.setAlpha(255);
        overlay.setStyle(Paint.Style.STROKE);
        overlay.setStrokeWidth(style.dp(3));
        canvas.drawRect(bounds, overlay);
    }

    private static float finite(float value) { return Float.isInfinite(value) ? Float.NaN : value; }

    private static String withUnit(String number, String unit) {
        return unit.isEmpty() ? number : number + " " + unit;
    }

    private static String spoken(String text) {
        return PerformanceTelemetry.UNAVAILABLE.equals(text) ? "unavailable" : text;
    }

    private final class GaugeTile extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint.FontMetrics font = new Paint.FontMetrics();
        private final RectF shape = new RectF();
        private final Path roadShape;
        private final Meter meter;
        private Tile tile;
        private Face face;
        private MyDashArt design;
        private InstrumentArt instrument;
        private StudioFaces studio;
        private boolean styledFace, styledTrace;
        private boolean classic, held;
        private boolean estimated, lowEstimated, highEstimated, traceEstimated;
        private float raw = Float.NaN, low = Float.NaN, high = Float.NaN;
        private float lateral = Float.NaN, longitudinal = Float.NaN;
        private long revision;
        private String title, name, unit, summary = "", lowText = "", highText = "";
        private String lowCaption = "", highCaption = "";
        private String number = PerformanceTelemetry.UNAVAILABLE, suffix = "", reading = number;

        GaugeTile(Tile tile) {
            super(MyDashView.this.getContext());
            this.tile = tile;
            meter = Meter.forGauge(tile.gauge);
            roadShape = tile.face == Face.STEERING_ROAD ? new Path() : null;
            if (!useStudio()) setBackground(style.box(style.theme.panel, style.theme.border));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            ink.setTextAlign(Paint.Align.CENTER);
        }

        void show(boolean rebind) {
            Gauge gauge = tile.gauge;
            if (rebind) {
                face = tile.effectiveFace();
                // Existing saved canvases retain their original type, padding and instrument geometry.
                // A v1 slot was at least two of six columns wide (four on the new lattice).
                classic = tile.slot.width >= 4 && meter.metric != null && tile.face.ordinal() <= Face.POD.ordinal()
                        && tile.mode == Mode.LIVE && tile.label && tile.digits == Digits.AUTO
                        && tile.accent == Accent.THEME;
                // A style is a rendering choice only. Never replace the face, slot or saved tile.
                // In the editor, draw the real draft so each face change and Undo is visible.
                styledFace = false;
                if (edit == null && style.styledFaces && surface != Surface.EDITOR
                        && (gauge == Gauge.RPM || gauge == Gauge.SPEED || gauge == Gauge.BOOST)
                        && face != Face.TRACE && face != Face.REV_LAMPS) {
                    styledFace = true;
                    if (!useStudio() && instrument == null) instrument = new InstrumentArt(style, meter.metric);
                    classic = false;
                } else instrument = null;
                if (useStudio()) {
                    if (studio == null || studio.tile != tile)
                        studio = new StudioFaces(getContext(), style, tile, face, meter, styledFace);
                } else if (studio != null) {
                    studio = null;
                    setBackground(style.box(style.theme.panel, style.theme.border));
                }
                styledTrace = studio != null && (studio.sidePlot() || styledFace
                        && style.instruments == InstrumentStyle.PULSE && tile.mode != Mode.PEAK);
                if (classic) design = null;
                else {
                    if (design == null) design = new MyDashArt(style, meter);
                    design.configure(tile, face);
                    if (instrument != null) instrument.configure(design.accent, design.scale);
                }
            }
            boolean peak = tile.mode == Mode.PEAK;
            float nextHigh = tile.mode == Mode.LIVE ? Float.NaN : finite(data.high(gauge));
            float nextLow = tile.mode == Mode.RANGE ? finite(data.low(gauge)) : Float.NaN;
            // Never seed or extend extrema here. A held temperature is display-only.
            float sample = peak ? nextHigh : finite(data.value(gauge));
            boolean lastKnown = !peak && !Float.isNaN(sample) && data.held(gauge);
            boolean scope = face == Face.G_TRACE;
            float lat = scope ? finite(data.value(Gauge.LAT_G)) : Float.NaN;
            float lon = scope ? finite(data.value(Gauge.LONG_G)) : Float.NaN;
            boolean axesChanged = Float.compare(lateral, lat) != 0 || Float.compare(longitudinal, lon) != 0;
            boolean historyChanged = false;
            if (scope || face == Face.TRACE || styledTrace) {
                long current = data.revision();
                historyChanged = revision != current;
                revision = current;
            }
            String chosen = data.unit(gauge);
            boolean format = rebind || !chosen.equals(unit);
            boolean mainChanged = format || Float.compare(raw, sample) != 0;
            boolean lowChanged = format || Float.compare(low, nextLow) != 0;
            boolean highChanged = format || Float.compare(high, nextHigh) != 0;
            // Editor tiles and previews have no dashboard source header. A source can change without a digit changing.
            boolean boost = surface == Surface.EDITOR && gauge == Gauge.BOOST;
            boolean nextHighEstimated = boost && tile.mode != Mode.LIVE && data.boostHighEstimated();
            boolean nextLowEstimated = boost && tile.mode == Mode.RANGE && data.boostLowEstimated();
            boolean nextEstimated = peak ? nextHighEstimated : boost && data.boostEstimated();
            boolean nextTraceEstimated = boost && face == Face.TRACE && data.boostTraceHasEstimates();
            boolean titleChanged = rebind || held != lastKnown || estimated != nextEstimated || traceEstimated != nextTraceEstimated;
            boolean summaryChanged = lowChanged || highChanged || lowEstimated != nextLowEstimated || highEstimated != nextHighEstimated;
            if (!mainChanged && !summaryChanged && !titleChanged && !axesChanged) {
                if (historyChanged) invalidate();
                return;
            }
            String peakCaption = nextHighEstimated ? "PEAK est." : "PEAK";
            if (titleChanged || gauge == Gauge.DCT) {
                held = lastKnown;
                estimated = nextEstimated;
                traceEstimated = nextTraceEstimated;
                name = gauge == Gauge.DCT && manualGear != null
                        ? (manualEstimated ? "6MT estimate" : "6MT beta") : data.title(gauge);
                title = tile.label || !gauge.numeric() ? name : "";
                if (!tile.label && (gauge == Gauge.POWER || gauge == Gauge.TORQUE)) title = "Estimate";
                if (peak) title = title.isEmpty() ? peakCaption : peakCaption + " · " + title;
                else if (estimated) title = title.isEmpty() ? "Live est." : title + " est.";
                if (traceEstimated) title = title.isEmpty() ? "Trace incl. est." : title + " · Trace incl. est.";
                if (held) title = title.isEmpty() ? "LAST" : title + " · LAST";
            }
            unit = chosen;
            raw = sample;
            low = nextLow;
            high = nextHigh;
            lateral = lat;
            longitudinal = lon;
            if (mainChanged) {
                number = gauge == Gauge.DCT && manualGear != null ? manualGear : data.number(gauge, raw);
                if (instrument != null) number = instrument.display(number);
                if (face == Face.STEERING_ROAD && raw > 0) number = "+" + number;
                suffix = Float.isNaN(raw) ? "" : unit;
                reading = withUnit(number, suffix);
            }
            if (summaryChanged) {
                lowEstimated = nextLowEstimated;
                highEstimated = nextHighEstimated;
                if (lowChanged && tile.mode == Mode.RANGE) lowText = formatted(low);
                if (highChanged && (tile.mode == Mode.RANGE || tile.mode == Mode.BOTH)) highText = formatted(high);
                if (tile.mode == Mode.RANGE) {
                    lowCaption = (lowEstimated ? "LO est.  " : "LO  ") + lowText;
                    highCaption = (highEstimated ? "HI est.  " : "HI  ") + highText;
                    summary = lowCaption + "   " + highCaption;
                } else summary = tile.mode == Mode.BOTH ? peakCaption + "  " + highText : "";
            }
            if (design != null) {
                if (format) design.scaleLabels(data);
                design.update(number, suffix, raw, low, high);
            }
            if (studio != null) {
                if (format && styledFace) studio.scale(displayUnits.get(meter.metric));
                studio.update(title, summary, number, unit, reading, raw, low, high);
            }
            describe();
            invalidate();
        }

        private String formatted(float sample) {
            return Float.isNaN(sample) ? PerformanceTelemetry.UNAVAILABLE
                    : withUnit(data.number(tile.gauge, sample), unit);
        }

        void describe() {
            description.setLength(0);
            StringBuilder desc = description.append(name).append(", ");
            if (tile.gauge.saved()) desc.append("Saved result ");
            if (tile.mode == Mode.PEAK) desc.append("Peak ");
            if (estimated) desc.append("estimated ");
            boolean manualDigit = tile.gauge == Gauge.DCT && manualGear != null
                    && !PerformanceTelemetry.UNAVAILABLE.equals(manualGear);
            desc.append(Float.isNaN(raw) && !manualDigit ? "unavailable" : reading);
            if (held) desc.append(". Last known");
            if (tile.mode == Mode.RANGE) {
                desc.append(lowEstimated ? ". Low estimate " : ". Low ").append(spoken(lowText));
                desc.append(highEstimated ? ", high estimate " : ", high ").append(spoken(highText));
            }
            if (tile.mode == Mode.BOTH) desc.append(highEstimated ? ". Peak estimate " : ". Peak ").append(spoken(highText));
            if (styledFace) desc.append(". ").append(style.instruments.title).append(" face");
            else {
                desc.append(". ").append(tile.face.label);
                if (face != tile.face) desc.append(": ").append(face.label);
                if (traceEstimated) desc.append(" including estimates");
            }
            if (face == Face.STEERING_ROAD) {
                desc.append(". ").append(ROAD_NOTE);
                if (steeringGraphicDirection == 0) desc.append(". ").append(ROAD_SETUP);
            }
            if (face == Face.G_TRACE) {
                describeAxis(desc, Gauge.LAT_G, lateral);
                describeAxis(desc, Gauge.LONG_G, longitudinal);
            }
            Slot slot = tile.slot;
            if (edit != null) desc.append(". Row ").append(slot.y + 1).append(", column ").append(slot.x + 1);
            setContentDescription(desc.toString());
        }

        private void describeAxis(StringBuilder text, Gauge gauge, float sample) {
            text.append(". ").append(gauge.label).append(' ');
            if (Float.isNaN(sample)) text.append("unavailable");
            else text.append(data.number(gauge, sample)).append(' ').append(data.unit(gauge));
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (isClickable()) info.setClassName(Button.class.getName());
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), cx = w * .5f, pad = style.dp(9);
            if (studio != null && studio.render(canvas, w, h, data)) return;
            if (w <= 2 * pad || h <= 2 * pad) return;
            if (tile.face == Face.STEERING_ROAD) {
                drawSteering(canvas, w, h, pad);
                if (isSelected() || isFocused()) drawSelection(canvas, w, h);
                return;
            }
            if (!classic) pad = Math.min(style.dp(13), w * .047f);
            boolean strip = instrument == null && face == Face.RACE_TACH && design.inlineTach(w - 2 * pad);
            float header = strip ? h * .045f : drawHeader(canvas, w, h, pad);
            float body = h - header - style.dp(5);
            boolean drawn = false;
            if (design != null) {
                int save = canvas.save();
                canvas.translate(pad, header);
                if (instrument != null) {
                    instrument.main(canvas, w - 2 * pad, body, displayUnits.get(meter.metric), number, raw,
                            design.low, design.high, null, 0);
                    drawn = true;
                } else drawn = design.draw(canvas, w - 2 * pad, body, data, title, summary);
                canvas.restoreToCount(save);
            }
            if (!drawn) drawOriginal(canvas, w, h, cx, pad, header);
            if (isSelected() || isFocused()) drawSelection(canvas, w, h);
        }

        private void drawOriginal(Canvas canvas, float w, float h, float cx, float pad, float header) {
            if (face == Face.RETRO) drawDial(canvas, cx, header, w, h, pad);
            else if (face == Face.SWEEP) drawSweep(canvas, cx, header, w, h, pad);
            else if (face != Face.DIGITAL && face != Face.MOTORSPORT && face != Face.SEGMENTS) {
                int save = canvas.save();
                canvas.translate(pad, header);
                art.draw(canvas, face, w - 2 * pad, h - header - style.dp(5),
                        meter.fraction(raw), meter.signed, number, suffix, reading, design);
                canvas.restoreToCount(save);
            } else {
                float bottom = h - style.dp(4);
                if (face == Face.MOTORSPORT || face == Face.SEGMENTS) {
                    float rail = Math.min(style.dp(10), h * .15f);
                    float railBottom = bottom - style.dp(3);
                    if (face == Face.SEGMENTS) drawSegments(canvas, pad, railBottom - rail, w - pad, railBottom);
                    else drawBar(canvas, pad, railBottom - rail, w - pad, railBottom);
                    bottom -= rail + style.dp(5);
                } else {
                    fill(signalInk);
                    canvas.drawRect(pad * .48f, header, pad * .48f + style.dp(2), bottom - style.dp(4), ink);
                }
                text(canvas, reading, cx, (header + bottom) * .5f, w - 2 * pad,
                        Math.min(sp(52), (bottom - header) * .70f), DashStyle.DIGITS, style.theme.text);
            }
        }

        private float drawHeader(Canvas canvas, float w, float h, float pad) {
            if (studio != null) return studio.heading(canvas, w, h);
            float full = w - 2 * pad;
            if (classic) {
                float header = Math.min(style.dp(31), h * .34f);
                text(canvas, title, w * .5f, header * .55f, full,
                        Math.min(sp(17), header * .64f), DashStyle.TITLE, style.theme.dim);
                return header;
            }
            // Stack when a side-by-side pair would shrink the title and summary to fine print.
            float inset = Math.min(style.dp(7), h * .06f);
            boolean pair = !title.isEmpty() && !summary.isEmpty();
            ink.setTypeface(DashStyle.TITLE);
            ink.setTextSize(Math.min(sp(12), h * .14f));
            float left = ink.measureText(title), right = ink.measureText(summary);
            float gap = Math.min(style.dp(8), full * .07f);
            boolean stack = pair && left + right + gap > full;
            boolean split = tile.mode == Mode.RANGE && right > full;
            int rows = (left + right > 0 ? 1 : 0) + (stack ? 1 : 0) + (split ? 1 : 0);
            if (rows == 0) return inset;
            float row = Math.min(sp(21), (h - inset) * .52f / (rows + .75f));
            float y = inset + row * .5f;
            float cut = pair && !stack ? (full - gap) * left / (left + right) : full;
            alignedText(canvas, title, pad, y, cut, row * .76f, DashStyle.TITLE, style.theme.dim, Paint.Align.LEFT);
            if (stack) y += row;
            float space = pair && !stack ? full - cut - gap : full;
            boolean pin = tile.marker && !summary.isEmpty() && !Float.isNaN(high);
            float pinWidth = pin ? Math.min(row * .52f, space * .1f) : 0;
            if (split) {
                alignedText(canvas, lowCaption, stack ? pad + pinWidth : w - pad - pinWidth, y, space - pinWidth,
                        row * .76f, DashStyle.TITLE, design.emphasis, stack ? Paint.Align.LEFT : Paint.Align.RIGHT);
                y += row;
            }
            alignedText(canvas, split ? highCaption : summary, stack ? pad + pinWidth : w - pad - pinWidth, y, space - pinWidth,
                    row * .76f, DashStyle.TITLE, design.emphasis, stack ? Paint.Align.LEFT : Paint.Align.RIGHT);
            if (pin) {
                float x = stack ? pad + pinWidth * .35f : w - pad - pinWidth * .35f;
                fill(design.emphasis);
                canvas.drawCircle(x, y, pinWidth * .27f, ink);
            }
            return inset + row * rows + Math.min(style.dp(3), h * .025f);
        }

        private void drawDial(Canvas canvas, float cx, float header, float w, float h, float pad) {
            float area = h - header;
            float radius = Math.min(w - pad * 2, area - pad) * .5f;
            if (!classic) radius = Math.min(radius, area * .425f);
            if (radius <= 0) return;
            float cy = header + area * .48f;
            float start = 138, travel = 264;
            shape.set(cx - radius, cy - radius, cx + radius, cy + radius);
            stroke(style.theme.track, style.dp(4));
            canvas.drawArc(shape, start, travel, false, ink);
            stroke(style.theme.dim, Math.max(1, style.dp(1)));
            for (int i = 0; i <= 8; i++) tick(canvas, cx, cy, radius, start + travel * i / 8, .86f);
            if (!Float.isNaN(raw)) {
                stroke(classic ? signalInk : design.accent, style.dp(3));
                tick(canvas, cx, cy, radius, start + travel * meter.fraction(raw), .71f);
            }
            if (design != null) design.radialMarks(canvas, cx, cy, radius, start, travel);
            text(canvas, number, cx, cy - radius * .10f, radius * 1.39f,
                    Math.min(sp(42), radius * .61f), DashStyle.DIGITS, style.theme.text);
            text(canvas, suffix, cx, cy + radius * .37f, radius * 1.31f,
                    Math.min(sp(15), radius * .28f), DashStyle.LABEL, style.theme.dim);
        }

        private void drawSweep(Canvas canvas, float cx, float header, float w, float h, float pad) {
            float bottom = h - style.dp(5);
            float cy = header + (bottom - header) * .61f;
            float rx = Math.min(cx - pad - style.dp(5), style.dp(390));
            float ry = cy - header - Math.min(style.dp(13), (cy - header) * .28f);
            if (rx <= 0 || ry <= 0) return;
            float start = 200, travel = 140;
            shape.set(cx - rx, cy - ry, cx + rx, cy + ry);
            int weight = style.dp(6);
            stroke(style.theme.track, weight);
            canvas.drawArc(shape, start, travel, false, ink);
            float origin = meter.signed ? .5f : 0f;
            if (!Float.isNaN(raw)) {
                float level = meter.fraction(raw);
                stroke(classic ? signalInk : design.accent, weight);
                canvas.drawArc(shape, start + travel * Math.min(origin, level), travel * Math.abs(level - origin), false, ink);
            }
            stroke(style.theme.dim, Math.max(1, style.dp(1)));
            for (int i = 0; i <= 4; i++) {
                sweepTick(canvas, cx, cy, rx, ry, start + travel * i / 4, style.dp(6), 0);
            }
            if (!Float.isNaN(raw)) {
                stroke(style.theme.text, Math.max(1, style.dp(2)));
                sweepTick(canvas, cx, cy, rx, ry, start + travel * meter.fraction(raw), style.dp(4), style.dp(4));
            }
            if (design != null) {
                sweepMark(canvas, cx, cy, rx, ry, start + travel * design.low);
                sweepMark(canvas, cx, cy, rx, ry, start + travel * design.high);
            }
            text(canvas, reading, cx, (cy + bottom) * .5f, w - 2 * pad,
                    Math.min(sp(50), (bottom - cy) * .78f), DashStyle.DIGITS, style.theme.text);
        }

        private void sweepMark(Canvas canvas, float cx, float cy, float rx, float ry, float degrees) {
            if (Float.isNaN(degrees)) return;
            double angle = Math.toRadians(degrees);
            float x = (float) Math.cos(angle), y = (float) Math.sin(angle);
            float length = Math.min(style.dp(8), ry * .24f);
            design.mark(canvas, cx + x * (rx - length), cy + y * (ry - length),
                    cx + x * (rx + length), cy + y * (ry + length));
        }

        private void sweepTick(Canvas canvas, float cx, float cy, float rx, float ry, float degrees,
                               float inset, float outset) {
            double angle = Math.toRadians(degrees);
            float x = (float) Math.cos(angle), y = (float) Math.sin(angle);
            canvas.drawLine(cx + x * (rx - inset), cy + y * (ry - inset),
                    cx + x * (rx + outset), cy + y * (ry + outset), ink);
        }

        private void tick(Canvas canvas, float cx, float cy, float radius, float degrees, float inner) {
            double angle = Math.toRadians(degrees);
            float x = (float) Math.cos(angle) * radius, y = (float) Math.sin(angle) * radius;
            canvas.drawLine(cx + x * inner, cy + y * inner, cx + x, cy + y, ink);
        }

        private void drawBar(Canvas canvas, float left, float top, float right, float bottom) {
            fill(style.theme.track);
            canvas.drawRect(left, top, right, bottom, ink);
            float span = right - left;
            float origin = left + span * (meter.signed ? .5f : 0);
            if (!Float.isNaN(raw)) {
                float level = left + span * meter.fraction(raw);
                fill(signalInk);
                canvas.drawRect(Math.min(origin, level), top, Math.max(origin, level), bottom, ink);
                float mark = Math.max(left + 1, Math.min(right - 1, level));
                stroke(style.theme.text, Math.max(1, style.dp(2)));
                canvas.drawLine(mark, top, mark, bottom, ink);
            }
            if (meter.signed) {
                stroke(style.theme.dim, Math.max(1, style.dp(1)));
                canvas.drawLine(origin, top - style.dp(2), origin, top, ink);
            }
        }

        private void drawSegments(Canvas canvas, float left, float top, float right, float bottom) {
            int segments = 12;
            float span = right - left, cell = span / segments;
            float halfGap = Math.min(style.dp(3), cell * .24f) * .5f;
            boolean live = !Float.isNaN(raw);
            float origin = left + span * (meter.signed ? .5f : 0f);
            float level = live ? left + span * meter.fraction(raw) : origin;
            float lo = Math.min(origin, level), hi = Math.max(origin, level);
            for (int i = 0; i < segments; i++) {
                float start = left + cell * i + halfGap, end = left + cell * (i + 1) - halfGap;
                fill(style.theme.track);
                canvas.drawRect(start, top, end, bottom, ink);
                float litStart = Math.max(start, lo), litEnd = Math.min(end, hi);
                if (litStart < litEnd) {
                    fill(signalInk);
                    canvas.drawRect(litStart, top, litEnd, bottom, ink);
                }
            }
            if (meter.signed) {
                stroke(style.theme.dim, Math.max(1, style.dp(1)));
                canvas.drawLine(origin, top - style.dp(2), origin, top, ink);
            }
            if (live) {
                stroke(style.theme.text, Math.max(1, style.dp(2)));
                canvas.drawLine(level, top, level, bottom, ink);
            }
        }

        private void drawSteering(Canvas canvas, float w, float h, float pad) {
            // Base degrees from the supplied frame only. Never hold an earlier direction or infer a path.
            float bend = SteeringVisual.tipOffset(raw, steeringGraphicDirection);
            boolean liveRoad = !Float.isNaN(bend);
            boolean compact = !classic && w < style.dp(165);
            float cx = w * .5f, margin = compact ? w * .05f : Math.max(pad, style.dp(14));
            float header = Math.min(style.dp(37), h * .22f);
            float footer = Math.min(style.dp(24), h * .15f);
            float bottom = h - footer - style.dp(4), top = header + style.dp(3);
            float height = bottom - top;
            if (height <= 0) return;
            float noteSize = Math.min(sp(13), footer * .43f);
            if (compact) {
                float full = w - 2 * margin;
                text(canvas, title, cx, header * .29f, full, header * .36f, DashStyle.TITLE, style.theme.dim);
                text(canvas, reading, cx, header * .77f, full, header * .47f, DashStyle.DIGITS, style.theme.text);
                text(canvas, ROAD_NOTE, cx, h - footer * .80f, full, noteSize, DashStyle.LABEL, style.theme.dim);
                String status = steeringGraphicDirection == 0 ? ROAD_SETUP : liveRoad ? "" : "Angle unavailable";
                text(canvas, status, cx, h - footer * .31f, full, noteSize, DashStyle.LABEL, style.theme.dim);
            } else {
                float titleWidth = cx - margin - style.dp(5);
                alignedText(canvas, title, margin, header * .56f, titleWidth, Math.min(sp(17), header * .55f),
                        DashStyle.TITLE, style.theme.dim, Paint.Align.LEFT);
                alignedText(canvas, reading, w - margin, header * .56f, title.isEmpty() ? 2 * titleWidth : titleWidth,
                        Math.min(sp(28), header * .72f), DashStyle.DIGITS, style.theme.text, Paint.Align.RIGHT);
                String caption = steeringGraphicDirection == 0 ? ROAD_UNSET : liveRoad ? ROAD_NOTE : ROAD_MISSING;
                text(canvas, caption, cx, h - footer * .48f, w - 2 * margin, noteSize, DashStyle.LABEL, style.theme.dim);
            }

            float carHeight = Math.min(height * .49f, w - 2 * margin);
            if (carHeight <= 0) return;
            float carTop = bottom - carHeight;
            float halfField = Math.min(cx - margin, carHeight * .82f);
            if (liveRoad && halfField > 0) drawRoad(canvas, cx, halfField, carTop - style.dp(4), top, bend);
            drawCar(canvas, cx, carTop, carHeight);
        }

        private void drawRoad(Canvas canvas, float cx, float half, float near, float far, float bend) {
            float controlY = (near + far) * .5f;
            // The midpoint control has no steering offset: the curve leaves the car facing straight ahead.
            float nearLeft = cx + half * SteeringVisual.laneX(bend, 0, -1);
            float nearRight = cx + half * SteeringVisual.laneX(bend, 0, 1);
            float farLeft = cx + half * SteeringVisual.laneX(bend, 1, -1);
            float farRight = cx + half * SteeringVisual.laneX(bend, 1, 1);
            float midLeft = cx + half * SteeringVisual.laneX(0, .5f, -1);
            float midRight = cx + half * SteeringVisual.laneX(0, .5f, 1);
            roadShape.reset();
            roadShape.moveTo(nearLeft, near);
            roadShape.quadTo(midLeft, controlY, farLeft, far);
            roadShape.lineTo(farRight, far);
            roadShape.quadTo(midRight, controlY, nearRight, near);
            roadShape.close();
            fill(style.theme.track);
            canvas.drawPath(roadShape, ink);
            roadShape.reset();
            roadShape.moveTo(nearLeft, near);
            roadShape.quadTo(midLeft, controlY, farLeft, far);
            roadShape.moveTo(nearRight, near);
            roadShape.quadTo(midRight, controlY, farRight, far);
            stroke(classic ? signalInk : design.accent, Math.max(1, style.dp(2)));
            canvas.drawPath(roadShape, ink);

            // Crossbars make the bend easier to read; they do not indicate distances or a predicted path.
            stroke(style.theme.dim, Math.max(1, style.dp(1)));
            for (int row = 1; row <= 3; row++) {
                float t = row * .25f, y = near + (far - near) * t;
                float left = cx + half * SteeringVisual.laneX(bend, t, -1) + style.dp(3);
                float right = cx + half * SteeringVisual.laneX(bend, t, 1) - style.dp(3);
                if (right <= left) continue;
                float step = (right - left) / 7f;
                for (int i = 0; i < 7; i++) {
                    canvas.drawLine(left + (i + .14f) * step, y, left + (i + .80f) * step, y, ink);
                }
            }
        }

        /** Original top-down sedan in a 100-unit drawing space. Its pose and ink do not depend on steering. */
        private void drawCar(Canvas canvas, float cx, float top, float height) {
            int save = canvas.save();
            canvas.translate(cx, top);
            canvas.scale(height / 100f, height / 100f);
            fill(style.theme.track);
            shape.set(-36, -2, 36, 103);
            canvas.drawOval(shape, ink);
            fill(style.theme.dim);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 23;
                shape.set(x - 6, 15, x + 6, 34);
                canvas.drawRoundRect(shape, 3, 3, ink);
                shape.set(x - 6, 70, x + 6, 88);
                canvas.drawRoundRect(shape, 3, 3, ink);
                shape.set(side * 28 - 4, 35, side * 28 + 4, 40);
                canvas.drawRoundRect(shape, 2, 2, ink);
            }

            roadShape.reset();
            roadShape.moveTo(-15, 0);
            roadShape.quadTo(0, -2, 15, 0);
            roadShape.quadTo(25, 4, 26, 16);
            roadShape.lineTo(27, 60);
            roadShape.quadTo(27, 84, 23, 93);
            roadShape.quadTo(20, 101, 12, 100);
            roadShape.lineTo(-12, 100);
            roadShape.quadTo(-20, 101, -23, 93);
            roadShape.quadTo(-27, 84, -27, 60);
            roadShape.lineTo(-26, 16);
            roadShape.quadTo(-25, 4, -15, 0);
            roadShape.close();
            fill(style.theme.text);
            canvas.drawPath(roadShape, ink);
            stroke(style.theme.dim, 1.5f);
            canvas.drawPath(roadShape, ink);

            roadShape.reset();
            roadShape.moveTo(-21, 30);
            roadShape.quadTo(0, 22, 21, 30);
            roadShape.lineTo(17, 43);
            roadShape.quadTo(0, 40, -17, 43);
            roadShape.close();
            roadShape.moveTo(-17, 68);
            roadShape.quadTo(0, 72, 17, 68);
            roadShape.lineTo(19, 80);
            roadShape.quadTo(0, 86, -19, 80);
            roadShape.close();
            fill(style.theme.background);
            canvas.drawPath(roadShape, ink);
            shape.set(-13, 48, 13, 62);
            canvas.drawRoundRect(shape, 2, 2, ink);
            stroke(style.theme.dim, 1.5f);
            for (int side = -1; side <= 1; side += 2) {
                canvas.drawLine(side * 19, 7, side * 10, 5, ink);
                canvas.drawLine(side * 20, 45, side * 20, 67, ink);
                canvas.drawLine(side * 21, 89, side * 12, 92, ink);
            }
            canvas.restoreToCount(save);
        }

        private void drawSelection(Canvas canvas, float w, float h) {
            int inset = Math.max(1, style.dp(1));
            stroke(signalInk, style.dp(2));
            canvas.drawRect(inset, inset, w - inset, h - inset, ink);
            if (isSelected()) {
                int far = style.dp(19), near = style.dp(4);
                canvas.drawLine(w - far, h - near, w - near, h - far, ink);
                canvas.drawLine(w - far + style.dp(6), h - near, w - near, h - far + style.dp(6), ink);
            }
        }

        private float sp(int amount) { return amount * getResources().getDisplayMetrics().scaledDensity; }

        private void text(Canvas canvas, String value, float cx, float cy, float width, float size,
                          Typeface typeface, int color) {
            alignedText(canvas, value, cx, cy, width, size, typeface, color, Paint.Align.CENTER);
        }

        private void alignedText(Canvas canvas, String value, float anchor, float cy, float width, float size,
                                 Typeface typeface, int color, Paint.Align align) {
            if (value.isEmpty() || width <= 0 || size <= 0) return;
            fill(color);
            ink.setTextAlign(align);
            ink.setTypeface(typeface);
            ink.setTextSize(size);
            float pixels = ink.measureText(value);
            if (pixels > width) ink.setTextSize(size * width / pixels);
            if (design != null && typeface == DashStyle.DIGITS) ink.setTextSize(ink.getTextSize() * design.scale);
            ink.getFontMetrics(font);
            canvas.drawText(value, anchor, cy - (font.ascent + font.descent) * .5f, ink);
        }

        private void fill(int color) {
            ink.setColor(color);
            ink.setStyle(Paint.Style.FILL);
        }

        private void stroke(int color, float width) {
            ink.setColor(color);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(width);
        }
    }

    /** Geometry uses fixed base-unit bounds; presentation units only format the displayed number. */
    enum Meter {
        RPM(Metric.RPM, 0, PerformanceTelemetry.RPM_SCALE, false),
        SPEED(Metric.SPEED, 0, 320, false), BOOST(Metric.BOOST, 0, PerformanceTelemetry.BOOST_SCALE, false),
        OIL(Metric.OIL_TEMP, -50, 160, false), COOLANT(Metric.COOLANT_TEMP, -50, 160, false),
        LONG_G(Metric.G_LONGITUDINAL, -1, 1, true), LAT_G(Metric.G_LATERAL, -1, 1, true),
        STEERING(Metric.STEERING_ANGLE, -1080, 1080, true),
        // PEDAL spans the accepted raw codes, not known pedal travel. BRAKE has no validated scale.
        PEDAL(Metric.PEDAL_INPUT, 0, 254, false), BRAKE(Metric.BRAKE_INPUT, 0, Float.NaN, false),
        CHARGE(Metric.BATTERY_CHARGE, 0, 100, false),
        // Like the existing traces, these visual bounds are not vehicle output ratings.
        POWER(Metric.POWER, 0, 350, false), TORQUE(Metric.TORQUE, 0, 400, false),
        COMBINED_G(null, 0, 1.5f, false), TEMP_DELTA(null, -50, 50, true), NONE(null, 0, Float.NaN, false);

        final Metric metric;
        final float minimum, maximum;
        final boolean signed;

        Meter(Metric metric, float minimum, float maximum, boolean signed) {
            this.metric = metric;
            this.minimum = minimum;
            this.maximum = maximum;
            this.signed = signed;
        }

        static Meter forGauge(Gauge gauge) { return gauge.numeric() ? valueOf(gauge.name()) : NONE; }
        float fraction(float raw) { return Math.max(0, Math.min(1, (raw - minimum) / (maximum - minimum))); }
    }
}

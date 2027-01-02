// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.ImageButton;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.PerformanceTelemetry.Frame;

/** Read-only artwork. Native controls belong to the Activity, never to the downloaded design. */
final class CommunityView extends ViewGroup {
    private static final int WIDTH = 1920, HEIGHT = 720, TOP = 92;
    static final int WING = 602, MIDDLE = WIDTH - 2 * WING;
    private static final int CORNER_HEIGHT = 88;
    private final CreatorPainter painter;
    private final Freeform.Page freeform;
    private Settings settings;
    private ShiftAccent accent;
    private ViewGroup notices;
    private int noticeInset;
    private View holdProgress;
    private int targets;
    private final Rect button = new Rect();
    final boolean my;
    private final boolean preview;
    private final Rect clip = new Rect();
    private final DashboardUnits units;
    private boolean ready, painted;
    private float scale, originX, originY;

    CommunityView(Context context, CreatorTheme theme, String page, DashboardUnits units, int redline,
                  LiveDashboard.Actions actions) {
        this(context,theme,page,units,redline,actions,null);
    }

    CommunityView(Context context, CreatorTheme theme, String page, DashboardUnits units, int redline,
                  LiveDashboard.Actions actions, OnClickListener openSettings) {
        super(context);
        this.units = units;
        my = page.equals("my");
        preview = actions == null;
        setBackgroundColor(0xff090e15);
        setWillNotDraw(false);
        painter = new CreatorPainter(context, theme, page, units, redline);
        freeform = theme.freeform == null ? null : theme.freeform.page(page);
        if (!preview) {
            if (freeform == null) targets(theme,page,actions); else freeformTargets(actions);
            targets = getChildCount();
            if (freeform != null) {
                if (openSettings == null) throw new IllegalArgumentException("Missing native Settings action");
                settings = new Settings(context);
                settings.setOnClickListener(v -> {
                    if (v.isAttachedToWindow() && v.isShown() && v.hasWindowFocus()) openSettings.onClick(v);
                });
                addView(settings);
            }
        }
    }

    // Keep the optional shift overlay above all authored ink but below the button.
    void accent(ShiftAccent overlay) {
        accent = overlay;
        addView(overlay,targets);
    }

    // Both overlays move with the artwork. The creator's Settings button stays last and on top.
    void notices(ViewGroup stack, View progress) {
        notices = stack;
        holdProgress = progress;
        addView(notices, targets);
        if (progress != null) addView(progress, targets);
    }

    void mode(DriveModeLink.Mode current) {
        if (freeform == null) return;
        painter.freeform.mode(current);
        invalidate();
    }

    private long brakeUntil = -1;
    private final Runnable expireBrake = new Runnable() {
        @Override public void run() {
            long remaining = brakeUntil - android.os.SystemClock.elapsedRealtime();
            if (remaining > 0) postDelayed(this,remaining);
            else parkingBrake(-1);
        }
    };

    void parkingBrake(long deadline) {
        if (freeform == null || brakeUntil == deadline) return;
        long previous = brakeUntil;
        brakeUntil = deadline;
        painter.freeform.brake(deadline);
        invalidate();
        if (previous > android.os.SystemClock.elapsedRealtime() && deadline > previous) return;
        removeCallbacks(expireBrake);
        if (deadline >= 0) expireBrake.run();
    }

    @Override protected void onDetachedFromWindow() {
        parkingBrake(-1);
        super.onDetachedFromWindow();
    }

    boolean isFreeform() { return freeform != null; }
    boolean hasGear() { return painter.hasGear(); }
    boolean painted() { return painted; }

    // The V2 guide reserves the two upper corners, not the crown of the tachometer.
    // Older imports can put real content in the corners. Give those a separate strip.
    static boolean clearForControls(CreatorTheme theme, String page, boolean tabs) {
        if (theme.freeform != null) return false; // V3 never uses the V2 corner controls.
        for (CreatorTheme.Layer layer : theme.page(page)) {
            if (layer.y >= CORNER_HEIGHT || layer.type.equals("panel")) continue;
            if (tabs) return false;
            if (layer.type.equals("ellipse") || layer.type.equals("polygon")) continue;
            if (layer.x < WING || layer.x + layer.w > WIDTH - WING) return false;
        }
        return true;
    }

    void show(Frame fresh, Timeline.Peaks peaks, Readout selector, Sample previewGear,
              String manual, boolean estimate) {
        show(fresh, fresh, peaks, selector, previewGear, manual, estimate);
    }

    void show(Frame visible, Frame graphSamples, Timeline.Peaks peaks, Readout selector, Sample previewGear,
              String manual, boolean estimate) {
        // Mirror SelectorReadout on all pages: even a missing DCT preview vetoes a manual digit.
        Readout gear = MyDashData.displayedSelector(selector, previewGear);
        boolean manualShown = manual != null && selector == Readout.UNAVAILABLE && previewGear == Sample.OFF;
        String label = manualShown ? manual : gear.label;
        String kind = manualShown ? (estimate ? "6MT estimate" : "6MT beta") : gear.dctCaption();
        painter.update(visible, graphSamples, peaks, label, kind);
        boolean graph = !manualShown && (previewGear == Sample.OFF ||
                (selector != Readout.UNAVAILABLE && previewGear.readout == selector));
        for (int i = 0; i < targets; i++) {
            Target target = (Target) getChildAt(i);
            if (target.metric == Metric.GEAR_SELECTOR) target.gear(label, kind, graph);
            else if (target.metric != null) target.reading(visible, peaks);
        }
        ready = true;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int desired = preview ? Math.round(w * (HEIGHT - TOP) / (float) WIDTH) : 0;
        int h = resolveSize(desired, heightSpec);
        setMeasuredDimension(w, h);
        // Use exactly the same transform for the full drawing and its native graph targets.
        scale = Math.min(w / (float) WIDTH, h / (float) HEIGHT);
        originX = (w - WIDTH * scale) / 2f;
        originY = (h - HEIGHT * scale) / 2f;
        if (accent != null) measureExact(accent,w,h);
        if (settings != null) {
            int minimum = Math.round(48 * getResources().getDisplayMetrics().density);
            int inkSide = Math.round(Freeform.COG * scale);
            int side = Math.max(minimum,inkSide);
            side = Math.min(side,Math.min(w,h));
            int x = position(originX,WIDTH,freeform.settingsX,side);
            int y = position(originY,HEIGHT,freeform.settingsY,side);
            button.set(x,y,x+side,y+side);
            measureExact(settings,side,side);
            if (notices != null) {
                // Use the wider side of the actual (possibly enlarged) hit target, not design units.
                int room = Math.max(button.left, w - button.right);
                // The whole page translates while dragging and on entry. Inset only the notices.
                noticeInset = Math.round(DashboardSwipe.MAX_SLIDE_DP * getResources().getDisplayMetrics().density);
                notices.measure(MeasureSpec.makeMeasureSpec(Math.max(0, room - noticeInset), MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
            }
            if (holdProgress != null) measureExact(holdProgress, w, Math.round(2 * getResources().getDisplayMetrics().density));
            // At an edge the hit area grows inward, not equally around the authored cog.
            settings.setInk(position(originX,WIDTH,freeform.settingsX,inkSide)-x,
                    position(originY,HEIGHT,freeform.settingsY,inkSide)-y,inkSide);
        }
        for (int i = 0; i < targets; i++) {
            Target v = (Target) getChildAt(i);
            Rect box = v.box;
            v.x = Math.round(originX + box.left * scale);
            v.y = Math.round(originY + box.top * scale);
            int right = Math.round(originX + box.right * scale);
            int bottom = Math.round(originY + box.bottom * scale);
            v.measure(MeasureSpec.makeMeasureSpec(right - v.x, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(bottom - v.y, MeasureSpec.EXACTLY));
        }
    }

    private static void measureExact(View view, int w, int h) {
        view.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
    }

    private int position(float origin, int extent, int at, int side) {
        int centered = Math.round(origin + (at + Freeform.COG/2f)*scale - side/2f);
        return Math.max(Math.round(origin),Math.min(Math.round(origin + extent*scale)-side,centered));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (accent != null) accent.layout(0,0,r-l,b-t);
        if (notices != null) {
            int x = button.left >= r-l-button.right ? noticeInset : r-l-noticeInset-notices.getMeasuredWidth();
            notices.layout(x, 0, x+notices.getMeasuredWidth(), notices.getMeasuredHeight());
        }
        if (holdProgress != null) {
            int height = holdProgress.getMeasuredHeight();
            int y = button.centerY() < (b-t)/2 ? b-t-height : 0;
            holdProgress.layout(0, y, r-l, y+height);
        }
        if (settings != null) settings.layout(button.left,button.top,button.right,button.bottom);
        for (int i = 0; i < targets; i++) {
            Target v = (Target) getChildAt(i);
            v.layout(v.x, v.y, v.x + v.getMeasuredWidth(), v.y + v.getMeasuredHeight());
        }
    }

    // A consented report may only count a whole readout, including while notices change.
    private boolean coveredByNotice(Target target) {
        if (holdProgress != null && holdProgress.getScaleX() > 0 && target.getTop() < holdProgress.getBottom()
                && target.getBottom() > holdProgress.getTop()) return true;
        if (notices == null) return false;
        for (int i = 0; i < notices.getChildCount(); i++) {
            View v = notices.getChildAt(i);
            if (v.getVisibility() != VISIBLE) continue;
            if (notices.isLayoutRequested() || v.isLayoutRequested()) return true;
            int x = notices.getLeft() + v.getLeft(), y = notices.getTop() + v.getTop();
            if (target.getLeft() < x + v.getWidth() && target.getRight() > x
                    && target.getTop() < y + v.getHeight() && target.getBottom() > y) return true;
        }
        return false;
    }

    boolean selectorVisible() {
        if (!ready || !hasGear()) return false;
        for (int i = 0; i < targets; i++) {
            Target v = (Target) getChildAt(i);
            if (v.metric != Metric.GEAR_SELECTOR || !v.uncovered) continue;
            if (settings != null) {
                // Account for the *actual* enlarged/clamped target, not just its design coordinates.
                if (button.intersects(v.getLeft(),v.getTop(),v.getRight(),v.getBottom()) || coveredByNotice(v)) continue;
                if (accent != null) {
                    int edge = Math.round(9 * getResources().getDisplayMetrics().density);
                    if (v.getLeft() < edge || v.getTop() < edge || v.getRight() > getWidth()-edge ||
                            v.getBottom() > getHeight()-edge) continue;
                }
            }
            if (SelectorReadout.fullyVisible(v,clip)) return true;
        }
        return false;
    }

    private void freeformTargets(LiveDashboard.Actions actions) {
        Rect cog = new Rect(freeform.settingsX,freeform.settingsY,
                freeform.settingsX+Freeform.COG,freeform.settingsY+Freeform.COG);
        for (int i=0; i<freeform.layers.size(); i++) {
            Freeform.Layer l = freeform.layers.get(i);
            if (l.source == null) continue;
            Rect box = new Rect(l.x,l.y,l.x+l.w,l.y+l.h);
            boolean clear = l.alpha == 255 && !Rect.intersects(cog,box);
            if (l.source == CreatorTheme.Source.GEAR) {
                // No consented evidence if glyphs were supplied by a creator instead of NDash.
                clear &= l.atlas == null;
                for (int j=i+1; clear && j<freeform.layers.size(); j++) {
                    Freeform.Layer above = freeform.layers.get(j);
                    clear = !box.intersects(above.x,above.y,above.x+above.w,above.y+above.h);
                }
            }
            addTarget(actions,box,l.source.metric,l.source.peak(),clear);
        }
    }

    private void addTarget(LiveDashboard.Actions actions, Rect box, Metric metric, boolean peak, boolean clear) {
        Target target = new Target(box,metric,peak,clear);
        target.setOnClickListener(v -> {
            if (!v.isAttachedToWindow() || !v.isShown() || !v.isClickable() || !v.hasWindowFocus()) return;
            if (peak) actions.allPeaks();
            else if (metric != null) actions.metric(metric);
            else actions.gForceGraphs();
        });
        addView(target);
    }

    // Derive tap/visibility rectangles once, only from the validator's own canonical envelope.
    // Layer data never supplies callbacks. Restrict hits to the native read-only graph actions.
    private void targets(CreatorTheme theme, String page, LiveDashboard.Actions actions) {
        try {
            JSONArray layers = new JSONObject(theme.encode()).getJSONObject("design").getJSONObject("pages").getJSONArray(page);
            for (int i = 0; i < layers.length(); i++) {
                JSONObject layer = layers.getJSONObject(i);
                String type = layer.getString("type");
                if (type.equals("scale")) continue; // Unit-aware text, not a reading or graph target.
                String source = layer.optString("source", "");
                if (source.isEmpty() && !type.equals("force")) continue;
                Rect box = bounds(layer);
                Metric metric = metric(source);
                boolean peak = source.equals("peak") || source.equals("pspeed") || source.equals("pboost");
                // Never tell the consented recorder a digit is visible if another layer might obscure it.
                boolean clear = box.top >= TOP;
                if (metric == Metric.GEAR_SELECTOR) {
                    for (int j = i + 1; j < layers.length() && clear; j++)
                        clear = !Rect.intersects(box, bounds(layers.getJSONObject(j)));
                }
                addTarget(actions,box,metric,peak,clear);
            }
        } catch (JSONException malformed) { throw new IllegalArgumentException(malformed); }
    }

    private static Rect bounds(JSONObject layer) throws JSONException {
        int x = layer.getInt("x"), y = layer.getInt("y");
        return new Rect(x, y, x + layer.getInt("w"), y + layer.getInt("h"));
    }

    private static Metric metric(String source) {
        switch (source) {
            case "speed": case "pspeed": return Metric.SPEED;
            case "rpm": case "peak": return Metric.RPM;
            case "boost": case "pboost": return Metric.BOOST;
            case "oil": return Metric.OIL_TEMP;
            case "coolant": return Metric.COOLANT_TEMP;
            case "angle": return Metric.STEERING_ANGLE;
            case "accel": return Metric.PEDAL_INPUT;
            case "brake": return Metric.BRAKE_INPUT;
            case "power": return Metric.POWER;
            case "torque": return Metric.TORQUE;
            case "x": return Metric.G_LATERAL;
            case "y": return Metric.G_LONGITUDINAL;
            case "gear": return Metric.GEAR_SELECTOR;
            default: return null;
        }
    }

    /** An actual Android control. The parent pager can still claim a horizontal swipe. */
    private static final class Settings extends ImageButton {
        private final FreeformCog cog = new FreeformCog();
        private int inkX, inkY, inkSide;
        private final int slop;
        private float downX, downY;
        private boolean cancelled;

        Settings(Context context) {
            super(context);
            setBackground(null);
            setFocusable(true);
            setContentDescription("Settings");
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                for (ViewParent p = getParent(); p != null; p = p.getParent()) {
                    if (p instanceof DashboardSwipe) { ((DashboardSwipe)p).cancelHold(); break; }
                }
                cancelled = false;
                downX = e.getX(); downY = e.getY();
            }
            if (cancelled) return true;
            boolean reject = e.getPointerCount() != 1 || moved(e.getX(),e.getY());
            for (int i=0; !reject && i<e.getHistorySize(); i++)
                reject = moved(e.getHistoricalX(i),e.getHistoricalY(i));
            if (!reject) return super.onTouchEvent(e);
            cancelled = true;
            MotionEvent stop = MotionEvent.obtain(e);
            stop.setAction(MotionEvent.ACTION_CANCEL);
            try { super.onTouchEvent(stop); } finally { stop.recycle(); }
            return true;
        }

        private boolean moved(float x, float y) {
            return (x-downX)*(x-downX)+(y-downY)*(y-downY) > slop*slop;
        }

        void setInk(int x, int y, int side) {
            if (inkX == x && inkY == y && inkSide == side) return;
            inkX = x; inkY = y; inkSide = side;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            cog.draw(canvas,inkX,inkY,inkSide,isPressed() || isFocused());
        }
    }

    private final class Target extends View {
        final Rect box;
        int x, y;
        final Metric metric;
        final boolean peak, uncovered;
        private String gear, caption;
        private float previous = Float.POSITIVE_INFINITY;

        Target(Rect box, Metric metric, boolean peak, boolean clear) {
            super(CommunityView.this.getContext());
            this.box = box; this.metric = metric; this.peak = peak; uncovered = clear;
            setFocusable(true);
            if (metric == null) setContentDescription("G force graphs");
        }

        void gear(String label, String kind, boolean graph) {
            if (label.equals(gear) && kind.equals(caption) && graph == isClickable()) return;
            gear = label; caption = kind;
            setClickable(graph);
            setContentDescription(kind + " " + (PerformanceTelemetry.UNAVAILABLE.equals(label) ? "unavailable" : label)
                    + (graph ? ". Open graph." : "."));
        }

        void reading(Frame fresh, Timeline.Peaks peaks) {
            float value = peak ? peaks.high(metric) : fresh.get(metric);
            if (Float.compare(value, previous) == 0) return;
            previous = value;
            setContentDescription((peak ? "Peak " : "") + metric.label + " " + units.get(metric).displayWithUnit(value)
                    + (peak ? ". Open peaks." : ". Open graph."));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!ready || getWidth() <= 0 || getHeight() <= 0) return;
        int checkpoint = canvas.save();
        try {
            canvas.clipRect(0, 0, getWidth(), getHeight());
            // Always use the painter's full design space, including on compact screens or with tabs.
            canvas.translate(originX, originY);
            canvas.scale(scale, scale);
            painter.draw(canvas, WIDTH, HEIGHT, preview);
            painted = true;
        } finally { canvas.restoreToCount(checkpoint); }
    }
}
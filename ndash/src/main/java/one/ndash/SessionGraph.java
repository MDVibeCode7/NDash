// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Frozen review data with a moveable time window and an exact-sample cursor. */
final class SessionGraph extends View {
    interface Cursor { void show(long time, float reading); }
    interface CompareCursor { void show(long time, float first, float second); }

    private final DashStyle style;
    private final Timeline series;
    private final Timeline second;
    private final Metric metric;
    private final CompareCursor update;
    private final GraphViewport viewport;
    private final long peakTime;
    private final float peak;
    private final float low, high;
    private final String[] axis;
    private final String[] times = new String[5];
    private final boolean hasData;
    private boolean dirty = true;
    private boolean windowHasData;
    private final Path trace = new Path();
    private final Path overlay = new Path();
    private final RectF plot = new RectF();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selected = -1;
    private long comparedAt = -1;
    private float previousY;
    private boolean multiTouch;
    private float lastSeparation, lastFocus;
    private Button earlier, later, zoomIn, zoomOut, full;
    private final DashPathEffect dash;

    SessionGraph(Context context, DashStyle style, Timeline series, Metric metric, Unit unit,
                 long from, long to, float peak, long peakTime, Cursor update) {
        this(context, style, series, null, metric, unit, from, to, peak, peakTime, (time, reading, unused) -> update.show(time, reading));
    }

    SessionGraph(Context context, DashStyle style, Timeline series, Timeline second, Metric metric, Unit unit,
                 long from, long to, CompareCursor update) {
        this(context, style, series, second, metric, unit, from, to, Float.NaN, -1, update);
    }

    private SessionGraph(Context context, DashStyle style, Timeline series, Timeline second, Metric metric, Unit unit,
                         long from, long to, float peak, long peakTime, CompareCursor update) {
        super(context);
        this.style = style;
        this.series = series;
        this.second = second;
        this.metric = metric;
        viewport = new GraphViewport(from, to);
        this.peak = peak;
        this.peakTime = peakTime;
        this.update = update;
        float top = Float.NEGATIVE_INFINITY;
        float bottom = Float.POSITIVE_INFINITY;
        for (Timeline line : new Timeline[]{series, second}) {
            if (line == null) continue;
            int end = line.upperBound(viewport.to());
            for (int i = line.lowerBound(viewport.from()); i < end; i++) {
                float value = line.valueAt(i, metric);
                if (!usable(value)) continue;
                top = Math.max(top, value);
                bottom = Math.min(bottom, value);
            }
        }
        hasData = bottom <= top;
        if (!metric.numeric()) { low = 0; high = 3; }
        else if (!hasData) { low = 0; high = 1; }
        else {
            float padding = top == bottom ? Math.max(1, Math.abs(top) * .04f) : (top - bottom) * .07f;
            low = bottom - padding;
            high = top + padding;
        }
        axis = new String[metric.numeric() ? 5 : 4];
        for (int i = 0; i < axis.length; i++) axis[i] = unit.display(high - (high - low) * i / (axis.length - 1));

        dash = new DashPathEffect(new float[]{style.dp(7), style.dp(4)}, 0);
        ink.setTypeface(DashStyle.LABEL);
        ink.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        setFocusable(true);
        setClickable(true);
        setContentDescription(metric.label + (second != null ? " comparison" : " graph") + ". Tap or drag to inspect samples.");
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        float left = style.dp(14);
        for (String label : axis) left = Math.max(left, ink.measureText(label) + style.dp(14));
        plot.set(left, style.dp(17), w - style.dp(19), h - style.dp(32));
        dirty = true;
    }

    View navigation() {
        LinearLayout row = style.row();
        earlier = control(row, "‹ Window", "Earlier window", () -> pan(-1));
        zoomOut = control(row, "Zoom −", "Zoom out", () -> zoom(2));
        full = control(row, "Full", "Full window", () -> { if (viewport.reset()) windowChanged(); });
        zoomIn = control(row, "Zoom +", "Zoom in", () -> zoom(.5));
        later = control(row, "Window ›", "Later window", () -> pan(1));
        updateControls();
        return row;
    }

    private Button control(LinearLayout row, String text, String description, Runnable action) {
        Button button = style.button(text, view -> action.run());
        button.setPadding(style.dp(3), 0, style.dp(3), 0);
        button.setContentDescription(description);
        style.share(row, button, 1, row.getChildCount() == 0 ? 0 : 4, -2);
        return button;
    }

    private void updateControls() {
        if (full == null) return;
        enabled(earlier, viewport.canPan(-1));
        enabled(later, viewport.canPan(1));
        enabled(zoomIn, viewport.canZoomIn());
        enabled(zoomOut, !viewport.isFull());
        enabled(full, !viewport.isFull());
    }

    private static void enabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1 : .55f);
    }

    private void zoom(double ratio) {
        long anchor = selected >= 0 ? series.timeAt(selected) : comparedAt;
        double position = viewport.contains(anchor) ? (anchor - viewport.from()) / (double) viewport.span() : .5;
        if (viewport.zoom(ratio, position, position)) windowChanged();
    }

    private void pan(int direction) {
        if (viewport.pan(direction * Math.max(1, viewport.span() / 2))) windowChanged();
    }

    void restoreInspection(SessionGraph previous) {
        if (series != previous.series || metric != previous.metric || second != null || previous.second != null) return;
        viewport.restoreWindow(previous.viewport);
        windowChanged();
        choose(previous.selected); // Reformat the original sample in the current unit.
    }

    private void windowChanged() {
        if ((selected >= 0 && !viewport.contains(series.timeAt(selected)))
                || (comparedAt >= 0 && !viewport.contains(comparedAt))) {
            selected = -1;
            comparedAt = -1;
            update.show(-1, Float.NaN, Float.NaN);
        }
        updateControls();
        dirty = true;
        postInvalidateOnAnimation();
    }

    private void rebuild() {
        long duration = viewport.span();
        for (int i = 0; i < times.length; i++) {
            long time = viewport.from() + duration * i / (times.length - 1);
            times[i] = duration < 8000 ? DashTime.scrub(time) : DashTime.elapsed(time);
        }
        windowHasData = buildPath(trace, series);
        if (second != null) windowHasData |= buildPath(overlay, second);
        dirty = false;
    }

    private boolean buildPath(Path path, Timeline dataSet) {
        path.reset();
        int bucket = -1, minimum = -1, maximum = -1;
        long previous = -1;
        boolean connected = false, present = false;
        // Emit ordered extrema for each pixel bucket, keeping short spikes even on two-hour traces.
        int limit = dataSet.upperBound(viewport.to());
        for (int i = dataSet.lowerBound(viewport.from()); i <= limit; i++) {
            boolean inRange = i < limit;
            long time = inRange ? dataSet.timeAt(i) : -1;
            float value = inRange ? dataSet.valueAt(i, metric) : Float.NaN;
            boolean data = usable(value);
            int pixel = data ? Math.round(xAt(time)) : -1;
            boolean gap = !data || (previous >= 0 && time - previous > Timeline.BREAK_MS);
            if (pixel != bucket || gap) {
                if (minimum >= 0) connected = appendExtremes(path, dataSet, minimum, maximum, connected);
                bucket = pixel;
                minimum = maximum = -1;
                if (gap) connected = false;
            }
            if (data) {
                present = true;
                if (minimum < 0 || value < dataSet.valueAt(minimum, metric)) minimum = i;
                if (maximum < 0 || value >= dataSet.valueAt(maximum, metric)) maximum = i;
                previous = time;
            } else previous = -1;
        }
        return present;
    }

    private boolean appendExtremes(Path path, Timeline data, int a, int b, boolean continuing) {
        int first = Math.min(a, b), second = Math.max(a, b);
        addPoint(path, data, first, continuing);
        if (first != second) addPoint(path, data, second, true);
        return true;
    }

    private void addPoint(Path path, Timeline data, int at, boolean connected) {
        float x = xAt(data.timeAt(at));
        float y = yAt(data.valueAt(at, metric));
        if (!connected) { path.moveTo(x, y); path.lineTo(x + .6f, y); }
        else {
            if (!metric.numeric()) path.lineTo(x, previousY);
            path.lineTo(x, y);
        }
        previousY = y;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (plot.isEmpty()) return;
        if (dirty) rebuild();
        ink.setStrokeWidth(style.dp(1));
        ink.setStyle(Paint.Style.FILL);
        for (int i = 0; i < axis.length; i++) {
            float y = plot.top + plot.height() * i / (axis.length - 1);
            ink.setColor(style.theme.border);
            canvas.drawLine(plot.left, y, plot.right, y, ink);
            if (hasData) {
                ink.setColor(style.theme.dim);
                canvas.drawText(axis[i], plot.left - ink.measureText(axis[i]) - style.dp(8), y + style.dp(4), ink);
            }
        }
        for (int i = 0; i < times.length; i++) {
            float x = plot.left + plot.width() * i / (times.length - 1);
            ink.setColor(style.theme.border);
            canvas.drawLine(x, plot.top, x, plot.bottom, ink);
            ink.setColor(style.theme.dim);
            float labelX = Math.max(plot.left, Math.min(plot.right - ink.measureText(times[i]), x - ink.measureText(times[i]) / 2));
            canvas.drawText(times[i], labelX, plot.bottom + style.dp(20), ink);
        }
        if (!windowHasData) {
            ink.setColor(style.theme.dim);
            String message = "No readings in this graph";
            canvas.drawText(message, plot.centerX() - ink.measureText(message) / 2, plot.centerY(), ink);
        }

        canvas.save();
        canvas.clipRect(plot.left - style.dp(6), plot.top - style.dp(6), plot.right + style.dp(6), plot.bottom + style.dp(6));
        if (windowHasData) {
            ink.setColor(style.theme.accent);
            ink.setStrokeWidth(style.dp(2));
            ink.setStyle(Paint.Style.STROKE);
            canvas.drawPath(trace, ink);
            if (second != null) {
                ink.setColor(style.theme.text);
                ink.setPathEffect(dash);
                canvas.drawPath(overlay, ink);
                ink.setPathEffect(null);
            }
            ink.setStyle(Paint.Style.FILL);
            if (viewport.contains(peakTime) && usable(peak)) {
                canvas.drawCircle(xAt(peakTime), yAt(peak), style.dp(6), ink);
                ink.setColor(style.theme.panel);
                canvas.drawCircle(xAt(peakTime), yAt(peak), style.dp(2), ink);
            }
        }
        // An unavailable sample still has a timestamp. Keep its cursor without drawing a data dot.
        if (selected >= 0) {
            float x = xAt(series.timeAt(selected));
            float y = series.valueAt(selected, metric);
            ink.setColor(style.theme.text);
            ink.setStrokeWidth(style.dp(1));
            canvas.drawLine(x, plot.top, x, plot.bottom, ink);
            if (usable(y)) canvas.drawCircle(x, yAt(y), style.dp(4), ink);
        } else if (comparedAt >= 0 && viewport.contains(comparedAt)) {
            float x = xAt(comparedAt);
            ink.setColor(style.theme.dim);
            ink.setStrokeWidth(style.dp(1));
            canvas.drawLine(x, plot.top, x, plot.bottom, ink);
            if (windowHasData) {
                float a = TraceAlignment.at(series, metric, comparedAt), b = TraceAlignment.at(second, metric, comparedAt);
                if (usable(a)) { ink.setColor(style.theme.accent); canvas.drawCircle(x, yAt(a), style.dp(4), ink); }
                if (usable(b)) { ink.setColor(style.theme.text); canvas.drawCircle(x, yAt(b), style.dp(3), ink); }
            }
        }
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                multiTouch = false;
                lastSeparation = 0;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                selectX(event.getX());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                multiTouch = true;
                lastSeparation = 0;
                twoFinger(event);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() > 1) twoFinger(event);
                else if (!multiTouch) selectX(event.getX());
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                // Discard the old centroid if a different finger will replace it.
                lastSeparation = 0;
                return true;
            case MotionEvent.ACTION_UP:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!multiTouch) { selectX(event.getX()); performClick(); }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default: return super.onTouchEvent(event);
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        if (second != null) { if (comparedAt < 0) compare(viewport.from()); }
        else if (selected < 0) choose(viewport.nearest(series, viewport.contains(peakTime) ? peakTime : viewport.to()));
        return true;
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (series.size() > 0 && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            int step = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            if (second != null) compare(comparedAt < 0 ? viewport.from() : comparedAt + step * Math.max(125, viewport.span() / 80));
            else if (selected < 0) choose(viewport.nearest(series, viewport.from()));
            else choose(selected + step);
            return true;
        }
        return super.onKeyDown(key, event);
    }

    private void selectX(float x) {
        if (plot.isEmpty()) return;
        long at = viewport.timeAt(positionAt(x));
        if (second != null) compare(at);
        else choose(viewport.nearest(series, at));
    }

    private void twoFinger(MotionEvent event) {
        if (plot.isEmpty() || event.getPointerCount() < 2) return;
        float focus = (event.getX(0) + event.getX(1)) * .5f;
        float separation = (float) Math.hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1));
        if (lastSeparation > 0) {
            float minimum = style.dp(10);
            double ratio = lastSeparation >= minimum && separation >= minimum ? lastSeparation / (double) separation : 1;
            if (viewport.zoom(ratio, positionAt(lastFocus), positionAt(focus))) windowChanged();
        }
        lastFocus = focus;
        lastSeparation = separation;
    }

    private void choose(int index) {
        if (index < 0 || index >= series.size() || index == selected || !viewport.contains(series.timeAt(index))) return;
        selected = index;
        update.show(series.timeAt(index), series.valueAt(index, metric), Float.NaN);
        invalidate();
    }

    private void compare(long time) {
        long at = Math.max(viewport.from(), Math.min(viewport.to(), time));
        if (at == comparedAt) return;
        comparedAt = at;
        update.show(at, TraceAlignment.at(series, metric, at), TraceAlignment.at(second, metric, at));
        invalidate();
    }

    private boolean usable(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value)
                && (metric.numeric() || (value >= 0 && value <= 3 && value == (int) value));
    }

    private float positionAt(float x) { return (x - plot.left) / plot.width(); }
    private float xAt(long time) { return plot.left + plot.width() * ((time - viewport.from()) / (float) viewport.span()); }
    private float yAt(float value) { return plot.bottom - plot.height() * (value - low) / (high - low); }
}

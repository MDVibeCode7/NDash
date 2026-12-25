// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import one.ndash.DashboardTheme.RpmStripe;
import one.ndash.DashboardTheme.SlateDial;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

final class GaugeViews {
    static final class Arc extends View {
        private static final int SEGMENTS = 34;
        private static final String SLATE_RPM_END = Integer.toString((int) PerformanceTelemetry.RPM_SCALE);
        private final DashStyle style;
        private final Unit unit;
        private final boolean engine;
        private final boolean slateEngine;
        private final float max;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint digits = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private final Path stripe;
        private final String minimum;
        private final String maximum;
        private final float sp;
        private float reading = Float.NaN;
        private String value = PerformanceTelemetry.UNAVAILABLE;

        Arc(Context context, DashStyle style, Unit unit, boolean engine) {
            super(context);
            this.style = style;
            this.unit = unit;
            this.engine = engine;
            slateEngine = engine && style.theme.preset == DashboardTheme.N_SLATE;
            stripe = engine && style.theme.preset == DashboardTheme.N_MODE_INSPIRED ? new Path() : null;
            max = engine ? PerformanceTelemetry.RPM_SCALE : PerformanceTelemetry.BOOST_SCALE;
            minimum = unit.display(0);
            maximum = unit.display(max);
            sp = getResources().getDisplayMetrics().scaledDensity;
            digits.setTextAlign(Paint.Align.CENTER);
            digits.setTypeface(DashStyle.DIGITS);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(float sample) {
            if (Float.compare(sample, reading) == 0) return;
            reading = sample;
            value = unit.display(sample);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() * 0.5f;
            float y = engine ? getHeight() - style.dp(27) : getHeight() * 0.5f;
            float radius = engine ? Math.min(x - style.dp(13), y - style.dp(6))
                    : Math.min(x - style.dp(10), getHeight() * .43f);
            if (slateEngine) radius /= 1.08f; // Keep the outer rim and pointer inside the original measured box.
            if (radius < style.dp(12)) return;
            digits.setColor(style.theme.text);
            digits.setTextSize(Math.min((engine ? 59 : 63) * sp, radius * .66f));
            float space = radius * (engine ? 1.65f : 1.55f);
            float reserve = Math.max(digits.measureText(value), digits.measureText(engine ? maximum : "88.8"));
            if (reserve > space) digits.setTextSize(digits.getTextSize() * space / reserve);
            float baseline = engine ? y - style.dp(2) : y - (digits.ascent() + digits.descent()) * .5f;
            if (stripe != null) drawStripe(canvas, baseline, y);
            else if (slateEngine) drawSlateDial(canvas, x, y, radius);
            else drawDial(canvas, x, y, radius);
            canvas.drawText(value, x, baseline, digits);
        }

        private void drawDial(Canvas canvas, float x, float y, float radius) {
            float portion = Float.isNaN(reading) ? 0 : Math.max(0, Math.min(1, reading / max));
            arc.set(x - radius, y - radius, x + radius, y + radius);
            float start = engine ? 180 : 145;
            float sweep = engine ? 180 : 250;
            ink.setStrokeCap(Paint.Cap.BUTT);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(style.dp(engine ? 6 : 7));
            if (engine && style.theme.segmented) {
                int filled = (int) Math.ceil(portion * SEGMENTS);
                for (int i = 0; i < SEGMENTS; i++) {
                    float a = i / (float) SEGMENTS, b = (i + .74f) / SEGMENTS;
                    dialSpan(canvas, start, sweep, a, Math.min(b, style.redline), i < filled ? style.theme.accent : style.theme.track);
                    dialSpan(canvas, start, sweep, Math.max(a, style.redline), b, style.redGuide());
                    dialSpan(canvas, start, sweep, Math.max(a, style.redline), Math.min(b, portion), style.redFill());
                }
                ink.setColor(style.redGuide());
                ink.setStrokeWidth(style.dp(1));
                radialMark(canvas, x, y, style.redline, radius - style.dp(4), radius + style.dp(4));
            } else if (engine) {
                dialSpan(canvas, start, sweep, 0, style.redline, style.theme.track);
                dialSpan(canvas, start, sweep, style.redline, 1, style.redGuide());
                dialSpan(canvas, start, sweep, 0, Math.min(portion, style.redline), style.theme.accent);
                dialSpan(canvas, start, sweep, style.redline, portion, style.redFill());
            } else {
                ink.setColor(!style.theme.custom && style.theme.preset == DashboardTheme.N_SLATE ? SlateDial.STEEL : style.theme.track);
                canvas.drawArc(arc, start, sweep, false, ink);
                if (portion > 0) {
                    ink.setColor(style.theme.accent);
                    canvas.drawArc(arc, start, sweep * portion, false, ink);
                }
            }
            if (engine && style.theme.custom) {
                // Keep the tip outside the six-dp band, even when both live inks are identical.
                customRedlineMark(canvas, x, y, radius + style.dp(2), radius + style.dp(7));
            }
            ink.setStyle(Paint.Style.FILL);
            ink.setTypeface(DashStyle.LABEL);
            ink.setColor(style.theme.dim);
            ink.setTextSize(12 * sp);
            if (engine) {
                float textY = y + style.dp(15);
                canvas.drawText(minimum, x - radius, textY, ink);
                canvas.drawText(maximum, x + radius - ink.measureText(maximum), textY, ink);
                for (int i = 0; i < 12; i++) {
                    float cell = radius * 2 / 12;
                    float left = x - radius + cell * i;
                    ink.setColor(portion * 12 > i ? style.theme.accent : style.theme.track);
                    canvas.drawRect(left, getHeight() - style.dp(4), left + cell * .74f, getHeight() - style.dp(1), ink);
                }
            } else {
                float textY = y + radius * .72f;
                canvas.drawText(unit.label, x - ink.measureText(unit.label) / 2, textY, ink);
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth(style.dp(1));
                ink.setColor(style.theme.border);
                arc.inset(style.dp(10), style.dp(10));
                canvas.drawArc(arc, start, sweep, false, ink);
            }
        }

        private void dialSpan(Canvas canvas, float start, float sweep, float from, float to, int color) {
            if (to <= from) return;
            ink.setColor(color);
            canvas.drawArc(arc, start + sweep * from, sweep * (to - from), false, ink);
        }

        private void drawSlateDial(Canvas canvas, float x, float y, float radius) {
            float position = SlateDial.progress(reading);
            float band = radius * .091f;
            ink.setStrokeCap(Paint.Cap.BUTT);
            ink.setStyle(Paint.Style.STROKE);
            boolean custom = style.theme.custom;
            slateBand(canvas, x, y, radius - band * .58f, band * .53f, 1, custom ? style.theme.track : SlateDial.STEEL_INSET, SlateDial.RED_INSET);
            slateBand(canvas, x, y, radius, band, 1, custom ? style.theme.border : SlateDial.STEEL, style.redGuide());
            slateBand(canvas, x, y, radius + band * .35f, band * .23f, 1, custom ? style.theme.dim : SlateDial.STEEL_RIM, SlateDial.RED_RIM);
            if (position > 0) {
                // The measured sweep fills toward the center; the outer silhouette stays put.
                slateBand(canvas, x, y, radius - band * .33f, band * 1.62f, position, style.theme.accent, style.redFill());
            }
            ink.setStrokeWidth(Math.max(1f, band * .15f));
            for (int tick = 1; tick < 8; tick++) {
                float fraction = tick / 8f;
                ink.setColor(custom ? style.theme.panel : SlateDial.NOTCH);
                radialMark(canvas, x, y, fraction, radius - band * .52f, radius + band * .50f);
                ink.setColor(custom ? style.theme.dim : SlateDial.TICK);
                radialMark(canvas, x, y, fraction, radius - band * (tick % 2 == 0 ? 1.8f : 1.44f), radius - band * .85f);
            }
            if (custom) {
                float pointerEdge = radius + band * .72f;
                customRedlineMark(canvas, x, y, pointerEdge + style.dp(1), pointerEdge + style.dp(5));
            }
            if (position >= 0) {
                float pointer = Math.max(2f, band * .28f);
                if (custom) {
                    ink.setStrokeWidth(pointer + style.dp(2));
                    ink.setColor(style.theme.panel);
                    radialMark(canvas, x, y, position, radius - band * .25f, radius + band * .72f);
                }
                ink.setStrokeWidth(pointer);
                ink.setColor(custom ? style.theme.text : SlateDial.POINTER);
                // Keep the marker in the rim so the centered RPM digits cannot cover its tip.
                radialMark(canvas, x, y, position, radius - band * .25f, radius + band * .72f);
            }
            ink.setStyle(Paint.Style.FILL);
            ink.setTypeface(DashStyle.LABEL);
            ink.setColor(style.theme.dim);
            ink.setTextSize(Math.min(11 * sp, radius * .19f));
            float labelY = y + Math.min(style.dp(15), radius * .17f);
            float labelInset = band * .48f;
            String endLabel = unit == Unit.RPM ? SLATE_RPM_END : maximum;
            canvas.drawText(minimum, x - radius + labelInset, labelY, ink);
            canvas.drawText(endLabel, x + radius - labelInset - ink.measureText(endLabel), labelY, ink);
        }

        private void slateBand(Canvas canvas, float x, float y, float radius, float width, float portion, int blue, int red) {
            arc.set(x - radius, y - radius, x + radius, y + radius);
            ink.setStrokeWidth(width);
            dialSpan(canvas, 180, 180, 0, Math.min(portion, style.redline), blue);
            dialSpan(canvas, 180, 180, style.redline, portion, red);
        }

        private void radialMark(Canvas canvas, float x, float y, float position, float inner, float outer) {
            double angle = Math.PI * (1 + position);
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            canvas.drawLine(x + cos * inner, y + sin * inner, x + cos * outer, y + sin * outer, ink);
        }

        private void customRedlineMark(Canvas canvas, float x, float y, float inner, float outer) {
            ink.setColor(style.theme.text);
            ink.setStrokeWidth(style.dp(2.5f));
            radialMark(canvas, x, y, style.redline, inner, outer);
        }

        private void drawStripe(Canvas canvas, float baseline, float dialY) {
            float left = style.dp(7);
            float right = getWidth() - left;
            float top = style.dp(7);
            // Leave the same fitted RPM number its full space, even on a short tile.
            float bottom = Math.min(style.dp(29), baseline + digits.ascent() - style.dp(7));
            ink.setStyle(Paint.Style.FILL);
            if (bottom >= top + style.dp(5)) {
                float pitch = (right - left) / RpmStripe.CELLS;
                float width = pitch * .57f;
                float lean = pitch * .31f;
                float boundary = left + (right - left) * style.redline;
                float progress = left + (right - left) * Math.max(0, SlateDial.progress(reading));
                for (int cell = 0; cell < RpmStripe.CELLS; cell++) {
                    float start = left + cell * pitch;
                    float fill = RpmStripe.fill(reading, cell);
                    boolean crosses = start + width + lean > boundary;
                    if (fill < 1 || crosses) {
                        ink.setColor(style.theme.track);
                        stripeCell(canvas, start, top, bottom, width, lean);
                    }
                    if (fill > 0 && start < boundary) {
                        int clipped = crosses ? canvas.save() : -1;
                        if (crosses) canvas.clipRect(left, 0, boundary, bottom + 1);
                        ink.setColor(style.theme.stripeInk(cell));
                        stripeCell(canvas, start, top, bottom, width * fill, lean);
                        if (crosses) canvas.restoreToCount(clipped);
                    }
                    if (crosses) {
                        int clipped = canvas.save();
                        canvas.clipRect(boundary, 0, right, bottom + 1);
                        if (fill > 0 && progress > boundary) {
                            int live = canvas.save();
                            canvas.clipRect(boundary, top, progress, bottom + 1);
                            ink.setColor(style.redFill());
                            stripeCell(canvas, start, top, bottom, width * fill, lean);
                            canvas.restoreToCount(live);
                        }
                        ink.setColor(style.redGuide());
                        stripeCell(canvas, start + lean * .85f, style.dp(2), top - style.dp(2), width, lean * .15f);
                        canvas.restoreToCount(clipped);
                    }
                }
                ink.setColor(style.redGuide());
                ink.setStrokeWidth(style.dp(1));
                canvas.drawLine(boundary, style.dp(1), boundary, top + style.dp(2), ink);
                ink.setColor(style.theme.border);
                ink.setStrokeWidth(style.dp(1));
                float rail = bottom + style.dp(2);
                canvas.drawLine(left, rail, right, rail, ink);
                for (int tick = 0; tick <= 4; tick++) {
                    float x = left + (right - left) * tick / 4;
                    canvas.drawLine(x, rail, x, rail + style.dp(3), ink);
                }
            }
            ink.setColor(style.theme.dim);
            ink.setTypeface(DashStyle.LABEL);
            ink.setTextSize(12 * sp);
            float textY = dialY + style.dp(15);
            canvas.drawText(minimum, left, textY, ink);
            canvas.drawText(maximum, right - ink.measureText(maximum), textY, ink);
        }

        private void stripeCell(Canvas canvas, float left, float top, float bottom, float width, float lean) {
            stripe.rewind();
            stripe.moveTo(left, bottom);
            stripe.lineTo(left + lean, top);
            stripe.lineTo(left + lean + width, top);
            stripe.lineTo(left + width, bottom);
            stripe.close();
            canvas.drawPath(stripe, ink);
        }
    }

    static final class MiniTrace extends View {
        private final DashStyle style;
        private final PerformanceHistory history;
        private final Metric metric;
        private final float scale, floor;
        private final Path path = new Path();
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long now;
        private int window;

        MiniTrace(Context context, DashStyle style, PerformanceHistory history, Metric metric, float scale) {
            this(context, style, history, metric, 0, scale);
        }

        MiniTrace(Context context, DashStyle style, PerformanceHistory history, Metric metric, float floor, float scale) {
            super(context);
            this.style = style;
            this.history = history;
            this.metric = metric;
            this.floor = floor;
            this.scale = scale;
            window = history.windowMs;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(long time) { update(time, history.windowMs); }

        void update(long time, int spanMs) { now = time; window = spanMs; invalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            float edge = style.dp(2);
            float span = getHeight() - edge * 2;
            if (span <= 0) return;
            float maximum = scale;
            long cutoff = now - window;
            for (int i = 0; i < history.size(); i++) {
                if (history.timeAt(i) >= cutoff) maximum = Math.max(maximum, finiteOrZero(history.valueAt(i, metric)));
            }
            ink.setColor(style.theme.border);
            ink.setStrokeWidth(style.dp(1));
            canvas.drawLine(0, getHeight() - edge, getWidth(), getHeight() - edge, ink);
            path.reset();
            boolean connected = false;
            long previous = 0;
            for (int i = 0; i < history.size(); i++) {
                long at = history.timeAt(i);
                float value = history.valueAt(i, metric);
                if (at < cutoff || Float.isNaN(value)) { connected = false; continue; }
                float x = (at - cutoff) / (float) window * (getWidth() - edge);
                float y = getHeight() - edge - Math.max(0, Math.min(1, (value - floor) / (maximum - floor))) * span;
                if (!connected || at - previous > Math.max(Timeline.BREAK_MS, 2 * history.intervalMs)) {
                    path.moveTo(x, y);
                    path.lineTo(x + .5f, y);
                } else path.lineTo(x, y);
                connected = true;
                previous = at;
            }
            ink.setColor(style.theme.accent);
            ink.setStrokeWidth(style.dp(2));
            ink.setStyle(Paint.Style.STROKE);
            canvas.drawPath(path, ink);
            ink.setStyle(Paint.Style.FILL);
        }

        private float finiteOrZero(float value) { return Float.isNaN(value) ? 0 : value; }
    }

    private GaugeViews() {}
}

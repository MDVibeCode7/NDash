package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

final class GaugeViews {
    static final class Arc extends View {
        private static final int SEGMENTS = 34;
        private final DashStyle style;
        private final Unit unit;
        private final boolean engine;
        private final float max;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint digits = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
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
            if (radius < style.dp(12)) return;
            float portion = Float.isNaN(reading) ? 0 : Math.max(0, Math.min(1, reading / max));
            arc.set(x - radius, y - radius, x + radius, y + radius);
            float start = engine ? 180 : 145;
            float sweep = engine ? 180 : 250;
            ink.setStrokeCap(Paint.Cap.BUTT);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(style.dp(engine ? 6 : 7));
            if (engine && style.theme.segmented) {
                float step = sweep / SEGMENTS;
                int filled = (int) Math.ceil(portion * SEGMENTS);
                for (int i = 0; i < SEGMENTS; i++) {
                    ink.setColor(i < filled ? style.theme.accent : style.theme.track);
                    canvas.drawArc(arc, start + step * i, step * .74f, false, ink);
                }
            } else {
                ink.setColor(style.theme.track);
                canvas.drawArc(arc, start, sweep, false, ink);
                if (portion > 0) {
                    ink.setColor(style.theme.accent);
                    canvas.drawArc(arc, start, sweep * portion, false, ink);
                }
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
            digits.setColor(style.theme.text);
            digits.setTextSize(Math.min((engine ? 59 : 63) * sp, radius * .66f));
            float space = radius * (engine ? 1.65f : 1.55f);
            float reserve = Math.max(digits.measureText(value), digits.measureText(engine ? maximum : "88.8"));
            if (reserve > space) digits.setTextSize(digits.getTextSize() * space / reserve);
            float baseline = engine ? y - style.dp(2) : y - (digits.ascent() + digits.descent()) * .5f;
            canvas.drawText(value, x, baseline, digits);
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

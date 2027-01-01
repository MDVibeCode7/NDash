// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Stateless with respect to vehicle data. Geometry and paints are local to one instrument. */
final class InstrumentArt {
    private static final Typeface SPRINT = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC);
    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);
    private static final Typeface FINE = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final int[] LED = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
    private final DashStyle style;
    private final InstrumentStyle look;
    private final DashboardPalette colors;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final RectF box = new RectF();
    private final Path shape = new Path();
    private final String[] ticks = new String[9];
    private static final String[] THOUSANDS = {"0", "1", "2", "3", "4", "5", "6", "7", "8"};
    private static final int STEPS = 64;
    private static final class Sweep {
        final float[] dx = new float[STEPS + 1], dy = new float[STEPS + 1];
        final float start, span;
        Sweep(float start, float span) {
            this.start = start;
            this.span = span;
            for (int i = 0; i <= STEPS; i++) {
                double angle = Math.toRadians(start + span * i / STEPS);
                dx[i] = (float) Math.cos(angle);
                dy[i] = (float) Math.sin(angle);
            }
        }
    }
    private static final Sweep ROUND = new Sweep(140, 260);
    private static final Sweep IVORY = new Sweep(151, 238);
    private final Metric metric;
    private final Typeface digits;
    private final float dp;
    private int accent, second;
    private LinearGradient sun;
    private float sunrise;
    private Unit scaleUnit;
    private float scale = 1;

    InstrumentArt(DashStyle style, Metric metric) {
        this.style = style;
        this.metric = metric;
        colors = style.theme;
        look = style.instruments;
        digits = type(look);
        dp = style.dp(10) * .1f;
        configure(colors.accent, 1);
    }

    static Typeface type(InstrumentStyle look) {
        switch (look) {
            case ATTACK: case SPLIT: case VECTOR: case GLOW: return SPRINT;
            case NIGHTSHIFT: case FLIGHT: case PULSE: case PIT: return MONO;
            case PAPER: return FINE;
            case TWIN: case ENDURANCE: return DashStyle.TITLE;
            default: return DashStyle.DIGITS;
        }
    }

    void configure(int ink, float digitScale) {
        scale = digitScale;
        accent = colors.tileText(ink);
        int tint = look == InstrumentStyle.NIGHTSHIFT ? 0xff83f0ce : look == InstrumentStyle.GLOW ? 0xffff72c9
                : look == InstrumentStyle.ENDURANCE ? 0xff6bdae9 : look == InstrumentStyle.PULSE ? 0xffffc472 : colors.dim;
        second = colors.tileText(tint);
    }

    private void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, width));
        paint.setColor(color);
    }

    // Text is measured at the requested point size, then reduced for both axes. Never ellipsize a reading.
    void text(Canvas c, String s, float x, float y, float width, float height, int color, Typeface font) {
        if (s == null || s.isEmpty() || width < 1 || height < 1) return;
        fill(color);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(font);
        paint.setTextSize(height);
        paint.getFontMetrics(fm);
        float fit = Math.min(height / (fm.descent - fm.ascent), width * .94f / Math.max(1, paint.measureText(s)));
        paint.setTextSize(height * Math.min(1, fit));
        paint.getFontMetrics(fm);
        c.drawText(s, x, y - (fm.ascent + fm.descent) * .5f, paint);
    }

    String display(String number) {
        // Only remove the grouping separator, never the decimal point or the sign.
        return look == InstrumentStyle.NIGHTSHIFT ? number.replace(",", "") : number;
    }

    private static boolean ledDigits(String value) {
        if (value.isEmpty() || value.length() > 4) return false;
        for (int i = 0; i < value.length(); i++) if (value.charAt(i) < '0' || value.charAt(i) > '9') return false;
        return true;
    }

    private void value(Canvas c, String number, String unit, float x, float y, float w, float h, int ink) {
        boolean suffix = !unit.isEmpty();
        float top = suffix ? .77f : 1;
        boolean led = look == InstrumentStyle.NIGHTSHIFT && ledDigits(number);
        if (led) segments(c, number, x, y - h * (1 - top) * .5f, w, h * top * .87f * scale, accent);
        else {
            if (look == InstrumentStyle.GLOW && !style.lightChrome()) {
                text(c, number, x + dp, y - h * (1 - top) * .5f + dp * 2, w, h * top * scale, 0xffbc1267, digits);
            }
            text(c, number, x, y - h * (1 - top) * .5f, w, h * top * scale, ink, digits);
        }
        if (suffix) text(c, unit, x, y + h * .384f, w, Math.min(dp * 20, h * .225f), accent, DashStyle.TITLE);
    }

    private void segments(Canvas c, String number, float x, float y, float w, float h, int color) {
        float s = Math.min(w / number.length(), h * .60f), a = .078f * s;
        h = Math.min(h, 1.9f * s);
        float l = x - s * number.length() / 2, t = y - h / 2;
        fill(color);
        for (int i = 0; i < number.length(); i++, l += s) {
            int b = LED[number.charAt(i) - '0'];
            float r = l + .84f * s;
            if ((b & 1) != 0) c.drawRect(l + a, t, r - a, t + a, paint);
            if ((b & 2) != 0) c.drawRect(r - a, t + a, r, y - a / 2, paint);
            if ((b & 4) != 0) c.drawRect(r - a, y + a / 2, r, t + h - a, paint);
            if ((b & 8) != 0) c.drawRect(l + a, t + h - a, r - a, t + h, paint);
            if ((b & 16) != 0) c.drawRect(l, y + a / 2, l + a, t + h - a, paint);
            if ((b & 32) != 0) c.drawRect(l, t + a, l + a, y - a / 2, paint);
            if ((b & 64) != 0) c.drawRect(l + a, y - a / 2, r - a, y + a / 2, paint);
        }
    }

    private void scale(Unit unit) {
        if (scaleUnit == unit) return;
        scaleUnit = unit;
        float maximum = metric == Metric.RPM ? PerformanceTelemetry.RPM_SCALE
                : metric == Metric.SPEED ? 320 : PerformanceTelemetry.BOOST_SCALE;
        for (int i = 0; i <= 8; i++) ticks[i] = unit.display(i * maximum / 8);
    }

    // Raw values always drive geometry. Only numbers and scale labels use the user's unit.
    void main(Canvas c, float w, float h, Unit unit, String number, float raw, float low, float high,
              PerformanceHistory history, long time) {
        if (w < 2 || h < 2) return;
        float max = metric == Metric.RPM ? PerformanceTelemetry.RPM_SCALE
                : metric == Metric.SPEED ? 320 : PerformanceTelemetry.BOOST_SCALE;
        float level = Math.max(0, Math.min(1, raw / max));
        float body = Float.isNaN(high) && Float.isNaN(low) ? h : h * .93f;
        scale(unit);
        int save = c.save();
        c.clipRect(0, 0, w, h);
        if (body < dp * 66 && w > body * 1.55f && look != InstrumentStyle.PULSE) {
            compact(c, w, body, level, number, unit.label);
        } else if (look == InstrumentStyle.PULSE && history != null && w >= h * 1.4f) {
            value(c, number, unit.label, w * .17f, body / 2, w * .33f, body * .9f, colors.text);
            c.save(); c.translate(w * .36f, 0);
            trace(c, w * .63f, body, history, time, max, metric == Metric.RPM ? second : metric == Metric.BOOST ? colors.tileText(0xff63afff) : accent);
            c.restore();
        } else if (look == InstrumentStyle.GLOW && metric == Metric.SPEED && body > dp * 32) {
            horizon(c, w, body);
            value(c, number, unit.label, w * .5f, body * .68f, w * .76f, body * .61f, colors.text);
        } else if ((look == InstrumentStyle.TWIN || look == InstrumentStyle.APEX || look == InstrumentStyle.CLASSIC
                || look == InstrumentStyle.ENDURANCE) && w < body * 2.75f && w > body * .47f
                && (look != InstrumentStyle.TWIN || (Math.min(w, body) > dp * 120 && metric != Metric.BOOST))) {
            dial(c, w, body, level, number, unit.label);
        } else if (look == InstrumentStyle.FLIGHT) {
            tape(c, w, body, level, number, unit.label);
        } else if (look == InstrumentStyle.ATTACK && body > w * .64f) {
            ladder(c, w, body, level);
            value(c, number, unit.label, w * .37f, body * .50f, w * .68f, body * .70f, colors.text);
        } else if (metric == Metric.SPEED && look != InstrumentStyle.ENDURANCE) {
            // Keep speed dominant rather than repeating a full-size horizontal tachometer.
            float band = body * (look == InstrumentStyle.NIGHTSHIFT ? .12f : .095f);
            c.save(); c.translate(0, body - band);
            strip(c, w, band, level);
            c.restore();
            value(c, number, unit.label, w * .5f, (body - band) / 2, w * .96f, body - band, colors.text);
        } else {
            boolean broad = w > body * 3.8f;
            float width = broad ? w * .75f : w;
            float band = broad ? body * .82f : body * (look == InstrumentStyle.PAPER ? .19f : .32f);
            int offset = c.save();
            boolean below = look == InstrumentStyle.PAPER || look == InstrumentStyle.PIT;
            c.translate(0, below ? body - band : 0);
            strip(c, width, band, level);
            c.restoreToCount(offset);
            if (broad) value(c, number, unit.label, w * .878f, body * .5f, w * .234f, body * .96f, colors.text);
            else value(c, number, unit.label, w * .5f, (body + (below ? -band : band)) / 2, w * .94f,
                    (body - band) * .99f, colors.text);
        }
        if (body < h) {
            stroke(colors.track, dp);
            c.drawLine(0, h * .97f, w, h * .97f, paint);
            marker(c, w, h, low, second);
            marker(c, w, h, high, accent);
        }
        c.restoreToCount(save);
    }

    // Short Pit Wall cells need the same numbers and units as the full-size face.
    // The scale becomes a rail instead of forcing a complete dial into the available height.
    private void compact(Canvas c, float w, float h, float level, String number, String unit) {
        boolean side = w > 4 * h;
        float rail = side ? w * .43f : w;
        float height = side ? h * .73f : h * .18f;
        c.save();
        c.translate(0, side ? (h - height) / 2 : h - height);
        if (look == InstrumentStyle.GLOW && metric == Metric.SPEED && side) horizon(c, rail, height);
        else if (look == InstrumentStyle.FLIGHT || look == InstrumentStyle.APEX || look == InstrumentStyle.TWIN) {
            int bars = 20;
            for (int i = 0; i <= bars; i++) {
                float u = i / (float)bars;
                stroke(bandColor(u, u <= level), dp);
                c.drawLine(u * rail, height, u * rail, height * (i % 5 == 0 ? 0 : .48f), paint);
            }
            if (!Float.isNaN(level)) {
                stroke(accent, dp * 2.5f);
                c.drawLine(level * rail, 0, level * rail, height, paint);
            }
            if (metric == Metric.RPM) {
                float x = rail * style.redline;
                redlineMark(c, x, 0, x, height * .6f);
            }
        } else strip(c, rail, height, level);
        c.restore();
        float x = side ? w * .44f : 0, space = w - x;
        float area = side ? h : h - height;
        float width = space * (unit.length() > 3 ? .64f : .72f);
        if (look == InstrumentStyle.NIGHTSHIFT && ledDigits(number)) {
            segments(c, number, x + .5f*width, area * .48f, width * .91f, area * scale * .82f, accent);
        } else text(c, number, x + .5f*width, area * .49f, width, area * scale * .95f, colors.text, digits);
        text(c, unit, x + (space + width) / 2, area * .54f, space - width, Math.min(17*dp, area * .60f), accent, DashStyle.TITLE);
    }

    // Frame the existing native selector rather than taking responsibility for its state,
    // text, focus, gestures or the visibility test used by consented diagnostics.
    void selector(Canvas c, float w, float h) {
        if (h < 8 * dp || w < 12 * dp) return;
        float x = w / 2, y = h / 2;
        float r = Math.min(w, h) * .436f;
        float l = w * .07f, t = h * .09f;
        shape.rewind();
        switch (look) {
            case VECTOR:
                float a = Math.min(w * .43f, h * .79f);
                shape.moveTo(x - a * .72f, t); shape.lineTo(x + a * .72f, t);
                shape.lineTo(x + a, y); shape.lineTo(x + a * .72f, h - t);
                shape.lineTo(x - a * .72f, h - t); shape.lineTo(x - a, y);
                break;
            case SPLIT:
                shape.moveTo(w * .22f, t); shape.lineTo(w - l, t);
                shape.lineTo(w * .78f, h - t); shape.lineTo(l, h - t);
                break;
            case PAPER:
                shape.addCircle(x, y, r, Path.Direction.CW);
                break;
            case APEX:
                shape.moveTo(l, 2*t); shape.lineTo(2*l, t); shape.lineTo(w-2*l, t);
                shape.lineTo(w-l, 2*t); shape.lineTo(w-l, h-t); shape.lineTo(l, h-t);
                break;
            case FLIGHT: case PULSE: case NIGHTSHIFT:
                stroke(accent, dp * 1.25f);
                for (int i = 0; i < 4; i++) {
                    float sx = (i & 1) == 0 ? 1 : -1, sy = i < 2 ? 1 : -1;
                    float left = sx == 1 ? l : w - l, top = sy == 1 ? t : h - t;
                    c.drawLine(left, top, left + sx * .115f * w, top, paint);
                    c.drawLine(left, top, left, top + sy * .14f * h, paint);
                }
                return;
            case GLOW: case ENDURANCE: case ATTACK:
                stroke(look == InstrumentStyle.GLOW ? second : accent, dp * 1.5f);
                c.drawLine(w * .24f, h-t, w * .76f, h-t, paint);
                stroke(look == InstrumentStyle.ENDURANCE ? second : accent, dp);
                c.drawLine(w * .33f, h-t+dp*3, w * .67f, h-t+dp*3, paint);
                return;
            case PIT:
                float s = Math.min(h * .04f, w * .055f);
                fill(accent);
                for (int i = -6; i < 6; i++) {
                    float offset = t + (i & 1) * s;
                    c.drawRect(x + i*s, offset, x + (i+1)*s, offset+s, paint);
                }
                return;
            default: return;
        }
        shape.close();
        fill((accent & 0xffffff) | 0x16000000); c.drawPath(shape, paint);
        stroke(accent, dp * 1.3f); c.drawPath(shape, paint);
    }

    private void marker(Canvas c, float w, float h, float level, int ink) {
        if (Float.isNaN(level)) return;
        stroke(ink, dp * 2);
        float x = dp + (w - dp * 2) * level;
        c.drawLine(x, h * .934f, x, h, paint);
    }

    private int bandColor(float fraction, boolean lit) {
        if (metric == Metric.RPM && fraction >= style.redline) return lit ? style.redFill() : style.redGuide();
        return lit ? (look == InstrumentStyle.NIGHTSHIFT && metric == Metric.RPM ? second : accent) : colors.track;
    }

    // The accent can match the high fill. Keep the exact threshold visible both
    // between ticks (red edge) and over a fully lit scale (contrasting centre).
    private void redlineMark(Canvas c, float x1, float y1, float x2, float y2) {
        stroke(style.redGuide(), dp * 3.5f);
        c.drawLine(x1, y1, x2, y2, paint);
        stroke(style.redlineNotch(), dp * 1.5f);
        c.drawLine(x1, y1, x2, y2, paint);
    }

    private void dialRedline(Canvas c, float x, float y, float r) {
        double angle = Math.toRadians(ROUND.start + ROUND.span * style.redline);
        float dx = (float) Math.cos(angle) * r, dy = (float) Math.sin(angle) * r;
        redlineMark(c, x + dx * .89f, y + dy * .89f, x + dx * .99f, y + dy * .99f);
    }

    void cluster(Canvas c, float w, float h, Unit engineUnit, String rpm, float raw, Unit roadUnit, String speed) {
        float r = Math.min(w, h) * .492f, x = w / 2, y = h / 2;
        float level = Math.min(1, Math.max(0, raw / PerformanceTelemetry.RPM_SCALE));
        scale(engineUnit);
        fill(colors.panel); c.drawCircle(x, y, r, paint);
        stroke(colors.border, r * .035f); c.drawCircle(x, y, r * .975f, paint);
        stroke(accent, r * .009f); c.drawCircle(x, y, r * .946f, paint);
        box.set(x - .893f*r, y - .893f*r, x + .893f*r, y + .893f*r);
        stroke(colors.track, r * .055f); c.drawArc(box, ROUND.start, ROUND.span, false, paint);
        stroke(style.redGuide(), r * .055f);
        c.drawArc(box, ROUND.start + ROUND.span * style.redline, ROUND.span * (1 - style.redline), false, paint);
        if (!Float.isNaN(level)) {
            stroke(accent, r * .055f);
            c.drawArc(box, ROUND.start, ROUND.span * Math.min(level, style.redline), false, paint);
            if (level > style.redline) {
                stroke(style.redFill(), r * .055f);
                c.drawArc(box, ROUND.start + ROUND.span * style.redline, ROUND.span * (level - style.redline), false, paint);
            }
        }
        dialRedline(c, x, y, r);
        if (!Float.isNaN(level)) {
            double angle = Math.toRadians(ROUND.start + ROUND.span * level);
            float dx = (float) Math.cos(angle)*r, dy = (float) Math.sin(angle)*r;
            stroke(colors.text, r * .027f);
            c.drawLine(x + dx * .755f, y + dy * .755f, x + dx * .95f, y + dy * .95f, paint);
        }
        for (int i = 0; i <= STEPS; i++) {
            boolean major = i % 8 == 0;
            float dx = ROUND.dx[i] * r, dy = ROUND.dy[i] * r;
            float radius = major ? .754f : .815f;
            stroke(major ? colors.text : colors.dim, r * (major ? .014f : .007f));
            c.drawLine(x + dx * radius, y + dy * radius, x + dx * .86f, y + dy * .86f, paint);
            if (major) text(c, engineUnit == Unit.RPM ? THOUSANDS[i/8] : ticks[i/8], x + dx * .66f, y + dy * .66f,
                    .205f*r, .147f*r, colors.text, DashStyle.TITLE);
        }
        text(c, engineUnit == Unit.RPM ? "RPM × 1000" : engineUnit.label, x, y - .41f*r, .68f*r, .113f*r, colors.dim, DashStyle.TITLE);
        text(c, speed, x, y - .096f*r, .982f*r, .52f*r, colors.text, digits);
        text(c, roadUnit.label, x, y + .157f*r, .61f*r, .144f*r, colors.dim, DashStyle.TITLE);
        stroke(colors.border, dp); c.drawLine(x - .31f*r, y + .29f*r, x + .31f*r, y + .29f*r, paint);
        text(c, rpm, x, y + .49f*r, .723f*r, .275f*r, accent, digits);
        text(c, engineUnit.label, x, y + .697f*r, .68f*r, .14f*r, colors.dim, DashStyle.TITLE);
    }

    private void dial(Canvas c, float w, float h, float level, String number, String unit) {
        boolean analog = look == InstrumentStyle.TWIN;
        float r = Math.min(w * .49f, h * .495f), x = w / 2, y = h / 2;
        if (w > h * 1.57f && !analog) x = r + dp;
        int ink = analog ? 0xff231f18 : colors.text;
        fill(analog ? 0xfff3e9d2 : colors.background);
        c.drawCircle(x, y, r * .97f, paint);
        stroke(analog ? 0xffad9567 : colors.border, r * .045f);
        c.drawCircle(x, y, r * .97f, paint);
        stroke(analog ? 0xff61472d : accent, r * .012f);
        c.drawCircle(x, y, r * .91f, paint);
        Sweep sweep = analog ? IVORY : ROUND;
        boolean numbered = r > dp * 61;
        for (int i = 0; i <= STEPS; i++) {
            float u = i / (float)STEPS;
            float dx = sweep.dx[i], dy = sweep.dy[i];
            boolean major = i % 8 == 0;
            int color = analog ? (metric == Metric.RPM && u >= style.redline ? 0xffad291b : ink) : bandColor(u, u <= level);
            stroke(color, r * (analog ? (major ? .018f : .009f) : .036f));
            float start = r * (major ? (numbered ? .79f : .735f) : .825f);
            c.drawLine(x + dx * start, y + dy * start, x + dx * .89f * r, y + dy * .89f * r, paint);
            if (major && numbered && (i % 16 == 0 || metric == Metric.SPEED)) {
                text(c, ticks[i / 8], x + dx * r * .64f, y + dy * r * .64f, .278f * r, r * .147f, ink, DashStyle.TITLE);
            }
        }
        if (metric == Metric.RPM && !analog) dialRedline(c, x, y, r);
        if (!Float.isNaN(level)) {
            double a = Math.toRadians(sweep.start + sweep.span * level);
            float dx = (float)Math.cos(a) * r, dy = (float)Math.sin(a) * r;
            stroke(analog ? 0xffc22d20 : accent, r * .035f);
            // Leave the numeral ring clear at every angle, including zero and redline.
            if (analog && numbered) c.drawLine(x, y, x + dx * .45f, y + dy * .45f, paint);
            float start = numbered ? .806f : analog ? 0 : .71f;
            c.drawLine(x + dx * start, y + dy * start, x + dx * .9f, y + dy * .9f, paint);
            if (analog) { fill(ink); c.drawCircle(x, y, .058f * r, paint); }
        }
        if (x < w * .49f) value(c, number, unit, (w + 2 * x) / 2, y, w - x * 2, h * .84f, colors.text);
        else if (analog) {
            fill(colors.panel); box.set(x - r * .418f, y + r * .385f, x + r * .418f, y + r * .818f);
            c.drawRoundRect(box, dp * 3, dp * 3, paint);
            value(c, number, unit, x, y + r * .60f, r * .82f, r * .42f, colors.text);
        } else value(c, number, unit, x, y, r * (numbered ? .88f : 1.04f), r * (numbered ? .78f : .90f), colors.text);
    }

    private void strip(Canvas c, float w, float h, float level) {
        int count = w > dp * 300 ? 64 : 32;
        boolean twin = look == InstrumentStyle.VECTOR;
        boolean stepped = look == InstrumentStyle.NIGHTSHIFT;
        boolean slant = look == InstrumentStyle.SPLIT || look == InstrumentStyle.ATTACK;
        float pitch = w / count, base = h * .94f;
        for (int i = 0; i < count; i++) {
            float f = (i + .5f) / count;
            float u = twin ? Math.abs(2 * f - 1) : f;
            float x = pitch * (i + .5f);
            int ink = bandColor(u, u < level);
            if (look == InstrumentStyle.PAPER) {
                stroke(ink, pitch * .18f);
                c.drawLine(x, base, x, i % 4 == 0 ? 0 : h * .48f, paint);
            } else if (stepped) {
                float bottom = base - h * .53f * Math.min(1, u * 2);
                fill(ink);
                for (int k = 0; k < 3; k++) c.drawRect(x - pitch * .41f, bottom - h * (.11f + .135f * k), x + pitch * .41f, bottom - h * .135f * k, paint);
            } else {
                float y = twin ? (.57f - u * .50f) * h : look == InstrumentStyle.GLOW ? (.79f - u * .76f) * h : h * .06f;
                if (look == InstrumentStyle.ENDURANCE && u < level && u < .55f) ink = second;
                stroke(ink, pitch * (look == InstrumentStyle.PIT ? .70f : .79f));
                float lean = slant ? pitch * .44f : 0;
                c.drawLine(x - lean, base, x + lean, y, paint);
            }
        }
        if (metric == Metric.RPM) {
            stroke(colors.text, Math.max(dp, pitch * .09f));
            float p = twin ? (1 + style.redline) * .5f : style.redline;
            c.drawLine(w * p, 0, w * p, h, paint);
            if (twin) c.drawLine(w * (1 - p), 0, w * (1 - p), h, paint);
        }
        if (!Float.isNaN(level) && look == InstrumentStyle.PAPER) {
            stroke(accent, dp * 3); c.drawLine(w * level, 0, w * level, h, paint);
        }
    }

    private void ladder(Canvas c, float w, float h, float level) {
        float step = h / 22;
        for (int i = 0; i < 22; i++) {
            float u = (i + .5f) / 22, y = h * (1 - u);
            stroke(bandColor(u, u < level), step * .76f);
            c.drawLine(w * (.88f - .16f * u * u), y, w * .98f, y - step * .32f, paint);
        }
        if (metric == Metric.RPM) {
            float u = style.redline, y = h * (1 - u);
            redlineMark(c, w * (.88f - .16f * u * u), y, w * .98f, y - step * .32f);
        }
    }

    private void tape(Canvas c, float w, float h, float level, String n, String unit) {
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? w * .06f : w * .94f, dir = side == 0 ? 1 : -1;
            stroke(second, dp);
            c.drawLine(x, .07f * h, x, .93f * h, paint);
            for (int i = 0; i <= 24; i++) {
                float u = i / 24f, y = (.93f - .86f * u) * h;
                stroke(bandColor(u, u <= level), dp * 1.4f);
                c.drawLine(x, y, x + dir * w * (i % 4 == 0 ? .064f : .027f), y, paint);
            }
            if (!Float.isNaN(level)) {
                float y = (.93f - .86f * level) * h;
                stroke(accent, dp * 2); c.drawLine(x - .04f * w, y, x + .04f * w, y, paint);
            }
            if (metric == Metric.RPM) {
                float y = (.93f - .86f * style.redline) * h;
                redlineMark(c, x, y, x + dir * w * .064f, y);
            }
        }
        stroke(accent, dp);
        float a = h * .305f, b = h * .694f;
        c.drawLine(.168f*w, a, .832f*w, a, paint);
        c.drawLine(.168f*w, b, .832f*w, b, paint);
        value(c, n, unit, w / 2, h / 2, w * .74f, h * .38f, colors.text);
    }

    private void horizon(Canvas c, float w, float h) {
        float radius = Math.min(h * .26f, w * .20f);
        if (sun == null || sunrise != radius) {
            sunrise = radius;
            sun = new LinearGradient(0, 0, 0, radius * 1.7f, 0xffffe779, 0xfffd2377, Shader.TileMode.CLAMP);
        }
        c.save(); c.clipRect(0, 0, w, h * .37f);
        fill(0xffffffff); paint.setShader(sun); c.drawCircle(w / 2, radius * 1.05f, radius, paint); paint.setShader(null);
        stroke(colors.panel, dp);
        for (int i = 2; i <= 8; i++) c.drawLine(0, i * radius * .2f, w, i * radius * .2f, paint);
        shape.rewind(); shape.moveTo(0, h * .34f);
        for (int i = 0; i <= 20; i++) shape.lineTo(i * w / 20, h * (.18f + (i * 7 % 4) * .036f + (10 - Math.abs(i - 10)) * .01f));
        shape.lineTo(w, h); shape.lineTo(0, h); shape.close();
        fill(colors.background); c.drawPath(shape, paint); stroke(second, dp); c.drawPath(shape, paint); c.restore();
        stroke((second & 0xffffff) | 0x4c000000, dp * .7f);
        for (int i = -8; i <= 8; i++) c.drawLine(w / 2 + w * i / 22, h * .37f, w / 2 + w * i / 8, h, paint);
        for (int i = 0; i < 7; i++) c.drawLine(0, h * (.37f + .017f * i * i), w, h * (.37f + .017f * i * i), paint);
    }

    private static float traceY(float h, float fraction) {
        return h * (.96f - .92f * Math.min(1, Math.max(0, fraction)));
    }

    void trace(Canvas c, float w, float h, PerformanceHistory history, long now, float maximum, int color) {
        stroke(colors.track, dp * .6f);
        for (int i = 0; i <= 4; i++) c.drawLine(0, h * i / 4, w, h * i / 4, paint);
        for (int i = 0; i <= 10; i++) c.drawLine(w * i / 10, 0, w * i / 10, h, paint);
        if (metric == Metric.RPM) {
            // A dashed scale guide, separate from the history path and its gaps.
            float y = traceY(h, style.redline);
            stroke(style.redGuide(), dp * 1.25f);
            for (int i = 0; i < 20; i++) c.drawLine(w * i / 20, y, w * (i + .6f) / 20, y, paint);
        }
        long start = now - history.windowMs, last = -1;
        shape.rewind();
        for (int i = history.lowerBound(start); i < history.size(); i++) {
            long at = history.timeAt(i);
            float v = history.valueAt(i, metric);
            if (at > now) break;
            if (Float.isNaN(v) || Float.isInfinite(v)) { last = -1; continue; }
            float x = w * (at - start) / history.windowMs;
            float y = traceY(h, v / maximum);
            if (last < 0 || at - last > Timeline.BREAK_MS) shape.moveTo(x, y);
            else shape.lineTo(x, y);
            last = at;
        }
        stroke(color, dp * 1.6f); c.drawPath(shape, paint);
    }
}

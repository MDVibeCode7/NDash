// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import one.ndash.MyDashLayout.Accent;
import one.ndash.MyDashLayout.Digits;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Tile;
import one.ndash.MyDashView.Meter;

/** Adaptive artwork for configured tiles. All coordinates here are inside the padded body. */
final class MyDashArt {
    private final DashStyle style;
    private final DashboardPalette colors;
    private final Meter meter;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics font = new Paint.FontMetrics();
    private final RectF box = new RectF();
    private final Path path = new Path();
    private Tile tile;
    private Face face;
    private String number, unit;
    private int digits;
    private final float origin;
    private float level;
    int accent, emphasis;
    float scale, low, high;

    MyDashArt(DashStyle style, Meter meter) {
        this.style = style;
        colors = style.theme;
        this.meter = meter;
        origin = meter.signed ? .5f : 0;
        dp = style.dp(10) * .1f;
        p.setTextAlign(Paint.Align.CENTER);
    }

    void configure(Tile tile, Face face) {
        this.tile = tile;
        this.face = face;
        scale = tile.digits == Digits.SMALL ? .68f : tile.digits == Digits.MEDIUM ? .87f
                : tile.digits == Digits.LARGE ? 1 : .94f;
        boolean light = style.lightChrome();
        switch (tile.accent) {
            case RED: accent = light ? 0xffb52b40 : 0xffff364b; break;
            case ICE: accent = light ? 0xff145987 : 0xffa4d4ff; break;
            case AMBER: accent = light ? 0xff875004 : 0xffffc264; break;
            case WHITE: accent = light ? colors.text : 0xfffff7f7; break;
            default: accent = colors.accent;
        }
        boolean visible = DashboardPalette.hasSignalContrast(accent, colors.panel);
        if (colors.custom && tile.accent != Accent.THEME) {
            // Fit the requested hue for digits and peak text before any signal fallback.
            emphasis = colors.tileText(accent);
            if (!visible) accent = emphasis;
        } else {
            if (!visible) accent = colors.text;
            emphasis = !light && tile.accent == Accent.RED && !colors.preset.carbon ? 0xffff6675 : accent;
        }
    }

    void update(String number, String unit, float raw, float min, float max) {
        this.number = number;
        this.unit = unit;
        level = meter.fraction(raw);
        low = tile.marker ? meter.fraction(min) : Float.NaN;
        high = tile.marker ? meter.fraction(max) : Float.NaN;
        boolean highlight = tile.mode == Mode.PEAK || !tile.gauge.numeric()
                || (face == Face.DIGITAL && tile.mode == Mode.LIVE);
        digits = highlight && !Float.isNaN(raw) ? emphasis : colors.text;
    }

    boolean draw(Canvas c, float w, float h, MyDashData data, String title, String summary) {
        if (w <= 1 || h <= 1) return true;
        switch (face) {
            case DIGITAL: group(c, w * .5f, h * .5f, w, h * .88f); break;
            case PIT_BOARD: board(c, w, h); break;
            case PEAK_BAR: case BALANCE: case SEGMENTS: case MOTORSPORT: bar(c, w, h); break;
            case RACE_TACH: tach(c, w, h, title, summary); break;
            case REV_LAMPS: lamps(c, w, h); break;
            case TRACE: trace(c, w, h, data); break;
            case G_TRACE: scope(c, w, h, data); break;
            case NEEDLE: needle(c, w, h); break;
            case HALO: ring(c, w, h); break;
            case TOWER: stack(c, w, h); break;
            default: return false;
        }
        return true;
    }

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void line(int color, float width) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, width));
        p.setColor(color);
    }

    private void text(Canvas c, String s, float x, float y, float width, float size, int color, Typeface fontFace) {
        if (s.isEmpty() || width <= 0 || size <= 0) return;
        fill(color);
        p.setTypeface(fontFace);
        p.setTextSize(size);
        float length = p.measureText(s);
        if (length > width) p.setTextSize(size * width / length);
        p.getFontMetrics(font);
        c.drawText(s, x, y - (font.ascent + font.descent) * .5f, p);
    }

    /** Fit number and suffix as one group, then apply the user's size even on width-bound cards. */
    private void group(Canvas c, float x, float y, float width, float size) {
        if (width <= 0 || size <= 0) return;
        p.setTypeface(DashStyle.DIGITS);
        p.setTextSize(size);
        float a = p.measureText(number);
        float us = Math.min(size * .40f, Math.max(16 * dp, size * .26f));
        // In a short, broad slot keep the unit inline. Two tiny stacked lines waste its width.
        if (style.compact && width > 3 * size) us = Math.max(us, Math.min(12 * dp, size * .69f));
        p.setTypeface(DashStyle.TITLE);
        p.setTextSize(us);
        float b = unit.isEmpty() ? 0 : p.measureText(unit);
        float space = b == 0 ? 0 : size * .085f;
        float fit = scale * Math.min(1, width * .98f / (a + b + space));
        if (b > 0 && us * fit < dp * 7 && size > dp * 9) {
            // Narrow tiles can afford a second line more easily than a shrunken suffix.
            float small = Math.min(size * .38f, dp * 9);
            text(c, number, x, y - small * .53f, width * scale, (size - small) * scale, digits, DashStyle.DIGITS);
            text(c, unit, x, y + (size - small) * .51f, width, small, colors.dim, DashStyle.TITLE);
            return;
        }
        text(c, number, x - (space + b) * fit * .5f, y, a * fit, size * fit, digits, DashStyle.DIGITS);
        text(c, unit, x + (space + a) * fit * .5f, y + (size - us) * fit * .33f,
                b * fit, us * fit, colors.dim, DashStyle.TITLE);
    }

    private static float advance(char ch) {
        if (ch == '.' || ch == ',') return .23f;
        return ch == 'M' || ch == '—' ? .94f : .67f;
    }

    private void board(Canvas c, float w, float h) {
        float span = 0;
        for (int i = 0; i < number.length(); i++) span += advance(number.charAt(i));
        float tail = unit.isEmpty() ? 0 : .12f + .17f * unit.length();
        float f = Math.min(h * .94f, w / (span + tail)) * (.75f + .25f * scale);
        boolean stack = tail > 0 && f * .26f < dp * 7 && h > 14 * dp;
        float caption = stack ? Math.min(h * .28f, dp * 10) : 0;
        if (stack) {
            tail = 0;
            f = Math.min((h - caption) * .92f, w / span) * (.75f + .25f * scale);
        }
        float x = (w - (span + tail) * f) * .5f, cy = (h - caption) * .5f;
        p.setTypeface(DashStyle.DIGITS);
        for (int i = 0; i < number.length(); i++) {
            char ch = number.charAt(i);
            float dx = advance(ch) * f;
            if (ch != '.' && ch != ',') {
                box.set(x + .025f * f, cy - .5f * f, x + dx - .025f * f, cy + .5f * f);
                fill(colors.text);
                p.setAlpha(35);
                c.drawRoundRect(box, f * .05f, f * .05f, p);
                box.top = cy;
                fill(colors.panel);
                p.setAlpha(75);
                c.drawRoundRect(box, f * .045f, f * .045f, p);
                fill(accent);
                c.drawRect(x + f * .07f, cy + f * .435f, x + dx - f * .07f, cy + f * .461f, p);
            }
            fill(colors.text);
            float size = f * .79f * scale;
            p.setTextSize(size);
            float length = p.measureText(number, i, i + 1);
            if (length > dx * .88f) p.setTextSize(size * dx * .88f / length);
            p.getFontMetrics(font);
            c.drawText(number, i, i + 1, x + dx * .5f, cy - (font.ascent + font.descent) * .5f, p);
            x += dx;
        }
        if (stack) text(c, unit, w * .5f, h - caption * .5f, w, caption * .84f, colors.dim, DashStyle.TITLE);
        else text(c, unit, x + (tail + .07f) * f * .5f, cy + f * .21f,
                (tail - .07f) * f, f * .26f, colors.dim, DashStyle.TITLE);
    }

    private void bar(Canvas c, float w, float h) {
        float height = Math.min(23 * dp, h * .17f), bottom = h - height * .35f, top = bottom - height;
        group(c, w * .5f, top * .46f, w, top * .83f);
        int count = face == Face.SEGMENTS ? Math.max(12, Math.min(56, Math.round(w / (11 * dp)))) : 1;
        float gap = count == 1 ? 0 : Math.min(2 * dp, w / count * .22f);
        float left = w * Math.min(level, origin), right = w * Math.max(level, origin);
        for (int i = 0; i < count; i++) {
            float a = w * i / count + gap * .5f, b = w * (i + 1) / count - gap * .5f;
            fill(colors.track);
            c.drawRect(a, top, b, bottom, p);
            a = Math.max(left, a);
            b = Math.min(right, b);
            if (a < b) {
                fill(accent);
                c.drawRect(a, top, b, bottom, p);
            }
        }
        if (meter.signed) {
            line(colors.dim, dp);
            c.drawLine(w * .5f, top - height * .28f, w * .5f, h, p);
        }
        if (!Float.isNaN(level)) {
            line(colors.text, dp * 1.3f);
            c.drawLine(w * level, top, w * level, bottom, p);
        }
        railMarks(c, w, top, bottom);
    }

    void railMarks(Canvas c, float w, float top, float bottom) {
        float gap = Math.min(dp * 3, (bottom - top) * .3f);
        if (!Float.isNaN(low)) mark(c, w * low, top - gap, w * low, bottom + gap);
        if (!Float.isNaN(high)) mark(c, w * high, top - gap, w * high, bottom + gap);
    }

    /** A contrasting keyline keeps white-on-white and red-on-red peaks legible. */
    void mark(Canvas c, float x, float y, float x2, float y2) {
        line(colors.panel, dp * 4.6f);
        c.drawLine(x, y, x2, y2, p);
        line(colors.text, dp * 2.3f);
        c.drawLine(x, y, x2, y2, p);
    }

    private static final String[] THOUSANDS = {"0", "1", "2", "3", "4", "5", "6", "7", "8"};

    boolean inlineTach(float width) { return width >= dp * 210; }

    private void tach(Canvas c, float w, float h, String title, String summary) {
        boolean inline = inlineTach(w);
        float column = inline ? Math.max(w * .19f, Math.min(w * .39f, h * 2.7f)) : w * .40f;
        // With a full-width peak or range caption, fit the title above the readout instead.
        boolean hasSummary = inline && !summary.isEmpty();
        float titleRow = hasSummary && !title.isEmpty() ? Math.min(h * .18f, dp * 20) : 0;
        if (titleRow > 0) text(c, title, column * .48f, titleRow * .5f,
                column * .96f, titleRow * .76f, colors.dim, DashStyle.TITLE);
        group(c, column * .48f, h * .37f + titleRow * .5f, column * .96f, h * .68f - titleRow);
        text(c, !inline ? "×1,000 rpm" : hasSummary ? summary : title, column * .48f, h * .85f,
                column * .96f, h * .21f, hasSummary ? emphasis : colors.dim, DashStyle.TITLE);
        float edge = Math.min(w * .035f, h * .18f), left = column + edge;
        float width = w - left - edge, bottom = h * .80f;
        int count = width > dp * 420 ? 48 : width > dp * 175 ? 32 : 16;
        float pitch = width / count, slant = Math.min(pitch * .52f, h * .135f);
        float bar = pitch - Math.min(dp * 3, pitch * .22f);
        // Red is a static, user-positioned scale band, not an ECU limit or a shift cue.
        for (int i = 0; i < count; i++) {
            float top = h * (.54f - .25f * i / count);
            float x = left + pitch * i;
            float band = Math.max(0, Math.min(1, style.redline * count - i));
            float lit = Float.isNaN(level) ? 0 : Math.max(0, Math.min(1, level * count - i));
            facet(c, x, top, bottom, slant, bar * band, colors.track, 255);
            facet(c, x + bar * band, top, bottom, slant, bar * (1 - band), style.redGuide(), 135);
            facet(c, x, top, bottom, slant, bar * Math.min(band, lit), accent, 255);
            facet(c, x + bar * band, top, bottom, slant, bar * (lit - band), style.redFill(), 255);
        }
        // The scale is always thousands of RPM, even when the numeric readout is in rev/s.
        for (int i = 0; i <= 8; i++) {
            float f = i / 8f, x = left + width * f;
            text(c, THOUSANDS[i], x + slant * .33f, h * (.395f - .25f * f),
                    width / 10, Math.min(h * .27f, width / 11),
                    f >= style.redline ? style.redGuide() : colors.text, DashStyle.DIGITS);
            line(colors.dim, dp);
            c.drawLine(x, bottom + h * .04f, x, bottom + h * .105f, p);
        }
        if (inline) text(c, "×1,000 rpm", left + width * .15f, h * .12f,
                width * .31f, Math.min(h * .14f, dp * 15), colors.dim, DashStyle.TITLE);
        float boundary = left + width * style.redline;
        line(colors.text, dp);
        c.drawLine(boundary, bottom, boundary + slant, h * (.54f - .25f * style.redline), p);
        if (!Float.isNaN(low)) tachMark(c, left, width, h, slant, low);
        if (!Float.isNaN(high)) tachMark(c, left, width, h, slant, high);
    }

    private void facet(Canvas c, float x, float y, float bottom, float slant, float width, int color, int alpha) {
        if (width <= 0) return;
        path.rewind();
        path.moveTo(x, bottom);
        path.lineTo(x + slant, y);
        path.lineTo(x + slant + width, y);
        path.lineTo(x + width, bottom);
        path.close();
        fill(color);
        p.setAlpha(alpha);
        c.drawPath(path, p);
    }

    private void tachMark(Canvas c, float left, float width, float h, float slant, float value) {
        float x = left + width * value;
        mark(c, x, h * .82f, x + slant, h * (.52f - .25f * value));
        triangle(c, x, h * .83f, -Math.min(dp * 5, h * .07f));
    }

    private void triangle(Canvas c, float x, float y, float r) {
        path.rewind();
        path.moveTo(x, y);
        path.lineTo(x - r, y - 1.5f * r);
        path.lineTo(x + r, y - 1.5f * r);
        path.close();
        fill(colors.text);
        c.drawPath(path, p);
    }

    private void lamps(Canvas c, float w, float h) {
        boolean stack = w < h * 3.8f;
        float readout = stack ? 0 : Math.min(w * .47f, h * 2.85f);
        group(c, w * .5f, h * (stack ? .33f : .49f), stack ? w : readout * .93f, h * (stack ? .57f : .74f));
        float step = (w - readout) / 16, r = Math.min(h * (stack ? .125f : .27f), step * .39f);
        float y = h * (stack ? .77f : .49f);
        for (int i = 0; i < 8; i++) {
            float portion = Math.min(1, level * 8 - i);
            float f = (i + .5f) / 8;
            int color = f >= style.redline ? style.redFill() : f >= .5f && !colors.custom
                    ? (style.lightChrome() ? 0xff875004 : 0xffffc264) : accent;
            for (int side = -1; side <= 1; side += 2) {
                float x = side == -1 ? step * (i + .5f) : w - step * (i + .5f);
                fill(colors.track);
                c.drawCircle(x, y, r, p);
                line(colors.border, dp);
                c.drawCircle(x, y, r, p);
                if (portion > 0) {
                    int save = c.save();
                    if (portion < 1) c.clipRect(x - r, y + r - 2 * r * portion, x + r, y + r);
                    fill(color);
                    c.drawCircle(x, y, r, p);
                    fill(colors.panel);
                    p.setAlpha(60);
                    c.drawCircle(x - r * .18f, y - r * .23f, r * .35f, p);
                    c.restoreToCount(save);
                }
                if (lampAt(i, high) || lampAt(i, low)) triangle(c, x, y + r * 1.12f, -r * .44f);
            }
        }
    }

    private static boolean lampAt(int i, float pos) {
        return !Float.isNaN(pos) && Math.max(0, Math.ceil(pos * 8) - 1) == i;
    }

    void trace(Canvas c, float w, float h, MyDashData data) {
        int save = c.save();
        boolean inline = style.compact && h < dp * 50 && w > h * 3;
        float top = h * (inline ? .12f : .63f), bottom = h * .95f, height = bottom - top;
        if (inline) {
            group(c, w * .255f, h * .49f, w * .49f, h * .82f);
            c.translate(w * .53f, 0);
            w *= .45f;
        } else group(c, w * .5f, top * .46f, w, h * .50f);
        line(colors.border, dp);
        for (int i = 0; i < 3; i++) {
            float y = top + i * .5f * height;
            c.drawLine(0, y, w, y, p);
        }
        float weight = Math.min(dp * 2.4f, height * .14f);
        int count = data.count();
        float prev = Float.NaN, lastX = 0;
        for (int i = 0; i < count; i++) {
            float sample = data.history(tile.gauge, i);
            if (Float.isNaN(sample) || Float.isInfinite(sample)) {
                prev = Float.NaN;
                continue;
            }
            float x = count == 1 ? w : w * i / (count - 1);
            float y = bottom - height * meter.fraction(sample);
            if (!Float.isNaN(prev)) {
                // Fill each valid interval only; neither the line nor the wash bridges a gap.
                path.rewind();
                path.moveTo(lastX, prev);
                path.lineTo(x, y);
                path.lineTo(x, bottom);
                path.lineTo(lastX, bottom);
                path.close();
                fill(accent);
                p.setAlpha(43);
                c.drawPath(path, p);
                line(accent, weight);
                c.drawLine(lastX, prev, x, y, p);
            }
            fill(accent);
            c.drawCircle(x, y, weight * .51f, p);
            if (i == count - 1 && !Float.isNaN(level) && !data.held(tile.gauge)) {
                dot(c, x, y, weight * 1.65f);
            }
            prev = y;
            lastX = x;
        }
        if (!Float.isNaN(low)) mark(c, w * .94f, bottom - height * low, w, bottom - height * low);
        if (!Float.isNaN(high)) mark(c, 0, bottom - height * high, w * .06f, bottom - height * high);
        c.restoreToCount(save);
    }

    private void dot(Canvas c, float x, float y, float r) {
        fill(colors.text);
        c.drawCircle(x, y, r, p);
        fill(accent);
        c.drawCircle(x, y, r * .72f, p);
    }

    private void scope(Canvas c, float w, float h, MyDashData data) {
        float cx = w * .5f, cy = h * .385f, r = Math.min(w * .445f, cy * .90f);
        line(colors.border, dp * 1.25f);
        c.drawLine(cx - r * 1.07f, cy, cx + r * 1.07f, cy, p);
        c.drawLine(cx, cy - r * 1.07f, cx, cy + r * 1.07f, p);
        for (int i = 1; i <= 3; i++) c.drawCircle(cx, cy, r * i / 3, p);
        int save = c.save();
        c.translate(cx, cy);
        for (int i = 0; i < 40; i++) {
            line(colors.dim, i % 5 == 0 ? dp * 1.5f : dp);
            c.drawLine(r * (i % 5 == 0 ? .925f : .966f), 0, r, 0, p);
            c.rotate(9);
        }
        c.restoreToCount(save);
        // Magnitude extrema have no direction; mark radii, never invent a historical vector.
        line(colors.dim, dp);
        if (!Float.isNaN(low)) c.drawCircle(cx, cy, r * low, p);
        if (!Float.isNaN(high)) c.drawCircle(cx, cy, r * high, p);
        int count = data.count();
        float prevX = Float.NaN, prevY = Float.NaN;
        for (int i = 0; i <= count; i++) {
            boolean now = i == count;
            float lat = now ? data.value(Gauge.LAT_G) : data.history(Gauge.LAT_G, i);
            float lon = now ? data.value(Gauge.LONG_G) : data.history(Gauge.LONG_G, i);
            if (Float.isNaN(lat) || Float.isNaN(lon) || Float.isInfinite(lat) || Float.isInfinite(lon)) {
                prevX = Float.NaN;
                continue;
            }
            float k = (float) (r / Math.max(meter.maximum, Math.hypot(lat, lon)));
            float x = cx + k * lat, y = cy - k * lon;
            if (now) {
                if (!Float.isNaN(level)) dot(c, x, y, Math.min(dp * 9, r * .097f));
            } else {
                float thick = Math.min(dp * 4.4f, r * .05f);
                int opacity = 40 + 190 * (i + 1) / count;
                if (!Float.isNaN(prevX)) {
                    line(accent, thick);
                    p.setAlpha(opacity);
                    c.drawLine(prevX, prevY, x, y, p);
                }
                fill(accent);
                p.setAlpha(opacity);
                c.drawCircle(x, y, thick * .5f, p);
                prevX = x;
                prevY = y;
            }
        }
        group(c, cx, h * .885f, w, h * .197f);
    }

    // Only rebuild scale text on binding or a unit change, never for an RPM tick.
    private String[] divisions;

    void scaleLabels(MyDashData data) {
        if (face != Face.NEEDLE) return;
        if (tile.gauge == Gauge.RPM && "rpm".equals(data.unit(tile.gauge))) {
            divisions = THOUSANDS;
            return;
        }
        int n = meter.signed ? 4 : 6;
        divisions = new String[n + 1];
        for (int i = 0; i <= n; i++) {
            float raw = meter.minimum + (meter.maximum - meter.minimum) * i / n;
            divisions[i] = data.number(tile.gauge, raw);
        }
    }

    private void needle(Canvas c, float w, float h) {
        float x = w * .5f, y = h * .665f, r = Math.min(w * .46f, h * .61f);
        float start = 160, sweep = 220;
        box.set(x - r, y - r, x + r, y + r);
        line(colors.track, r * .044f);
        c.drawArc(box, start, sweep, false, p);
        if (!Float.isNaN(level)) {
            line(accent, r * .044f);
            c.drawArc(box, start + sweep * Math.min(origin, level), sweep * Math.abs(level - origin), false, p);
        }
        int n = (divisions.length - 1) * 5;
        int save = c.save();
        c.translate(x, y);
        c.rotate(start);
        for (int i = 0; i <= n; i++) {
            boolean major = i % 5 == 0;
            line(major ? colors.text : colors.dim, r * (major ? .022f : .011f));
            c.drawLine(r * (major ? .83f : .898f), 0, r * .955f, 0, p);
            c.rotate(sweep / n);
        }
        c.restoreToCount(save);
        boolean labels = r > (divisions == THOUSANDS ? dp * 35 : dp * 66);
        for (int i = 0; labels && i < divisions.length; i++) {
            double a = Math.toRadians(start + sweep * i / (divisions.length - 1));
            float dx = (float) Math.cos(a) * r * .70f, dy = (float) Math.sin(a) * r * .70f;
            text(c, divisions[i], x + dx, y + dy, r * .215f, r * .132f, colors.text, DashStyle.TITLE);
        }
        if (!Float.isNaN(level)) {
            save = c.save();
            c.translate(x, y);
            c.rotate(start + sweep * level);
            // Clear the number ring: a tapered pointer and matching outer index bracket it.
            path.rewind();
            path.moveTo(0, -r * .046f);
            path.lineTo(r * (labels ? .563f : .94f), 0);
            path.lineTo(0, r * .046f);
            path.close();
            fill(accent);
            c.drawPath(path, p);
            line(accent, r * .034f);
            c.drawLine(r * .822f, 0, r * .968f, 0, p);
            c.restoreToCount(save);
        }
        fill(colors.text);
        c.drawCircle(x, y, r * .076f, p);
        fill(colors.panel);
        c.drawCircle(x, y, r * .05f, p);
        radialMarks(c, x, y, r, start, sweep);
        float readout = h >= r * 2.55f ? w : r * (divisions == THOUSANDS ? 1.20f : 1.08f);
        group(c, x, h * .861f, readout, h * .257f);
    }

    private void ring(Canvas c, float w, float h) {
        float x = w * .5f, y = h * .555f, r = Math.min(w * .435f, h * .49f);
        float start = 134, sweep = 272, step = sweep / 54;
        box.set(x - r, y - r, x + r, y + r);
        for (int i = 0; i < 54; i++) {
            float mid = (i + .5f) / 54;
            boolean lit = mid >= Math.min(level, origin) && mid <= Math.max(level, origin);
            line(lit ? accent : colors.track, r * .125f);
            c.drawArc(box, start + i * step, step * .76f, false, p);
        }
        line(colors.border, dp);
        box.set(x - r * .869f, y - r * .869f, x + r * .869f, y + r * .869f);
        c.drawArc(box, start, sweep, false, p);
        if (!Float.isNaN(level)) {
            int save = c.save();
            c.rotate(start + sweep * level, x, y);
            dot(c, x + r, y, r * .068f);
            c.restoreToCount(save);
        }
        radialMarks(c, x, y, r, start, sweep);
        text(c, number, x, y - r * .08f, r * 1.54f * scale, r * .82f * scale, digits, DashStyle.DIGITS);
        text(c, unit, x, y + r * .52f, r * 1.1f, r * .205f, colors.dim, DashStyle.TITLE);
    }

    void radialMarks(Canvas c, float x, float y, float r, float start, float sweep) {
        if (!Float.isNaN(low)) radialMark(c, x, y, r, start + sweep * low);
        if (!Float.isNaN(high)) radialMark(c, x, y, r, start + sweep * high);
    }

    private void radialMark(Canvas c, float x, float y, float r, float angle) {
        int save = c.save();
        c.rotate(angle, x, y);
        mark(c, x + r * .884f, y, x + r * 1.10f, y);
        c.restoreToCount(save);
    }

    private void stack(Canvas c, float w, float h) {
        float x = w - Math.min(w * .20f, dp * 78), height = h * .90f, bottom = h * .94f;
        int n = h > dp * 105 ? 20 : 12;
        float pitch = height / n;
        for (int i = 0; i < n; i++) {
            float mid = (i + .5f) / n;
            boolean lit = mid >= Math.min(level, origin) && mid <= Math.max(level, origin);
            fill(lit ? accent : colors.track);
            c.drawRect(x, bottom - (i + .87f) * pitch, w, bottom - (i + .10f) * pitch, p);
        }
        if (!Float.isNaN(level)) {
            line(colors.text, dp * 1.35f);
            c.drawLine(x, bottom - height * level, w, bottom - height * level, p);
        }
        float gap = Math.min(dp * 5, w * .02f);
        if (!Float.isNaN(low)) mark(c, x - gap, bottom - height * low, w + gap, bottom - height * low);
        if (!Float.isNaN(high)) mark(c, x - gap, bottom - height * high, w + gap, bottom - height * high);
        group(c, x * .475f, h * .48f, x * .94f, h * .74f);
    }
}

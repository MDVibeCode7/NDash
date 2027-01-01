// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.Locale;
import one.ndash.MyDashLayout.Accent;
import one.ndash.MyDashLayout.Digits;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Tile;
import one.ndash.MyDashView.Meter;

import static android.graphics.Paint.Align.CENTER;
import static android.graphics.Paint.Align.LEFT;
import static android.graphics.Paint.Align.RIGHT;
import static one.ndash.InstrumentStyle.*;

/** My Dash study coordinates are local to a tile, not a screen or a particular preset. */
abstract class StudioCanvas {
    // Panel, rule, value, label, highlight and unlit scale. These are the study inks, not
    // the auto-contrasted control colours of the settings UI. Saved colours bypass this table.
    private static final int[][] INKS = {
        {0xff102439, 0xff39556e, 0xfff3faff, 0xffb5d1e7, 0xff82dbff, 0xff264963},
        {0xff1a1d20, 0xff42474b, 0xffffffff, 0xffc2c7c8, 0xffd5ff32, 0xff383e42},
        {0xff191610, 0xff624935, 0xffffbf68, 0xfff6d098, 0xff83f0ce, 0xff34443a},
        {0xff102a24, 0xff8f825e, 0xfffff4d7, 0xffe8d4a5, 0xffefd299, 0xff374d42},
        {0xff160e2c, 0xff713974, 0xfffff8ff, 0xfffdb8e3, 0xff64f1ed, 0xff493059},
        {0xff1b1719, 0xff7e3930, 0xfffff8f3, 0xffeac7b8, 0xffff6844, 0xff482525},
        {0xfff4f4ee, 0xff9aa29b, 0xff111510, 0xff424942, 0xffd84316, 0xffd4d6ce},
        {0xff0c1b22, 0xff294451, 0xffeefbf8, 0xffa8cacf, 0xff50ebcd, 0xff284552},
        {0xff031109, 0xff256a42, 0xffd9ffe2, 0xff95ddaa, 0xff8dfca7, 0xff1c4831}
    };
    static final int MINT = 0xff7ef3d0, AMBER = 0xffffb34d, HONEY = 0xffffd694;
    static final String[] THOUSANDS = {"0", "1", "2", "3", "4", "5", "6", "7", "8"};
    static final int[] METAL = {0xff4c5f74, 0xffa8bfcf, 0xff4c647b, 0xff111f37, 0xff6884a0, 0xffb4cfe4, 0xff384459};
    static final int[] ALLOY = {0xff9a9c9b, 0xfffef3dc, 0xffa69d86, 0xff42463e, 0xffeee0bd, 0xff635d52, 0xff181d1c};
    private static final int[] NEON = {0xff481958, 0xffe84ae4, 0xff5aedff, 0xffe84ae4, 0xff481958};
    final InstrumentStyle look;
    final Tile tile;
    final Gauge gauge;
    final Face face;
    final Meter meter;
    final boolean signature, styled, rpm, speed;
    final int panel, edge, fg, dim, accent, rail, channel, red;
    final float redline, size;
    final Typeface digits, label, mono, ox;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] advances = new float[64];
    float outline;
    private final boolean sun, main, styleFaces;
    private final float origin;
    private Shader stripe, trim;
    private float stripeWidth, trimHeight;
    String title, summary, number, unit, reading;
    private String previousTitle, previousSummary;
    float raw, level, low, high;
    boolean valid;

    StudioCanvas(Context context, DashStyle style, Tile tile, Face face, Meter meter, boolean styled) {
        this.tile = tile;
        this.face = face;
        this.meter = meter;
        this.styled = styled;
        styleFaces = style.styledFaces;
        gauge = tile.gauge;
        rpm = gauge == Gauge.RPM;
        speed = gauge == Gauge.SPEED;
        origin = meter.signed ? .5f : 0;
        look = style.instruments;
        DashboardPalette palette = style.theme;
        signature = look.signature(palette);
        int[] ink = INKS[look.ordinal() - APEX.ordinal()];
        panel = signature ? ink[0] : palette.panel;
        edge = signature ? ink[1] : palette.border;
        fg = signature ? ink[2] : palette.text;
        dim = signature ? ink[3] : palette.dim;
        accent = signature ? ink[4] : palette.accent;
        rail = signature ? ink[5] : palette.track;
        red = signature ? (look == PAPER ? 0xffb82425 : 0xffff5662) : style.redFill();
        redline = style.redline;
        channel = channel(style);
        size = tile.digits == Digits.SMALL ? .72f : tile.digits == Digits.MEDIUM ? .95f
                : tile.digits == Digits.LARGE ? 1.04f : 1;
        main = tile.slot.height >= 5;
        // The dark title only belongs over the sun. A moved tile can be over night sky.
        sun = signature && look == GLOW && styled && speed && main && tile.slot.y == 0
                && tile.slot.x * 2 + tile.slot.width == MyDashLayout.COLUMNS;
        int value = look == SPLIT || look == VECTOR ? StudioFonts.ITALIC : look == TWIN ? StudioFonts.COND
                : look == PAPER ? StudioFonts.GROB : look == APEX || look == GLOW ? StudioFonts.OXB : StudioFonts.MONO;
        digits = StudioFonts.get(context, value);
        label = StudioFonts.get(context, value == StudioFonts.ITALIC ? StudioFonts.COND
                : look == PAPER ? StudioFonts.GRO : value == StudioFonts.OXB ? StudioFonts.OX : value);
        mono = StudioFonts.get(context, StudioFonts.MONO);
        ox = StudioFonts.get(context, StudioFonts.OX);
    }

    private int channel(DashStyle style) {
        boolean light = signature ? look == PAPER : style.lightChrome();
        int ink;
        switch (tile.accent) {
            case RED: ink = light ? 0xffb82425 : 0xffff5662; break;
            case AMBER: ink = light ? 0xff8d4c09 : 0xffffc168; break;
            case ICE: ink = light ? 0xff146291 : 0xff9fdaff; break;
            case WHITE: ink = fg; break;
            default:
                if (signature && (look == PULSE || look == GLOW)) {
                    switch (gauge) {
                        case RPM: return look == PULSE ? 0xffffbc63 : 0xffff65bf;
                        case BOOST: return look == PULSE ? 0xff75baff : 0xff72eaff;
                        case POWER: return 0xffff9bcb;
                        case OIL: return 0xffffbd6c;
                        case COOLANT: return 0xff7cc6ff;
                        default: break;
                    }
                }
                if (signature && look == NIGHTSHIFT && (speed || gauge == Gauge.OIL || gauge == Gauge.COOLANT))
                    return 0xffffb957;
                ink = accent;
        }
        return signature ? ink : style.theme.tileText(ink);
    }

    // Preserve the model's qualifiers and the selected units. Abbreviate only an exact,
    // unqualified caption; never replace a PEAK/LAST label, selector caption or saved result.
    private String caption(String value) {
        if (value.equals(gauge.label)) {
            switch (gauge) {
                case RPM: if (face == Face.RACE_TACH) value = "Engine speed"; break;
                case POWER: value = "Power est."; break;
                case TORQUE: value = "Torque est."; break;
                case COOLANT: value = "Coolant temp."; break;
                case CHARGE: value = "12V charge est."; break;
                default: break;
            }
        }
        return look == PAPER ? value : value.toUpperCase(Locale.CANADA);
    }

    final void update(String name, String peak, String value, String suffix, String full,
                      float raw, float min, float max) {
        if (!name.equals(previousTitle)) {
            previousTitle = name;
            title = caption(name);
        }
        if (!peak.equals(previousSummary)) {
            previousSummary = peak;
            summary = look == PAPER ? peak : peak.toUpperCase(Locale.CANADA);
        }
        number = value;
        unit = suffix;
        reading = full;
        this.raw = raw;
        valid = !Float.isNaN(raw);
        level = meter.fraction(raw);
        low = tile.marker ? meter.fraction(min) : Float.NaN;
        high = tile.marker ? meter.fraction(max) : Float.NaN;
    }

    final int tone(int original, int saved) { return signature ? original : saved; }

    // The studies use a dedicated colour for some face details and carry the tile
    // accent in the peak caption. With no caption, keep that choice visible on the face.
    final int tint(int original) {
        return signature && (tile.accent == Accent.THEME || !summary.isEmpty()) ? original : channel;
    }
    final void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }
    final void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
    }
    final void line(Canvas c, float x, float y, float x2, float y2, int color, float weight) {
        stroke(color, weight);
        c.drawLine(x, y, x2, y2, paint);
    }
    final void disk(Canvas c, float x, float y, float r, int color) {
        fill(color);
        c.drawCircle(x, y, r, paint);
    }
    final void disk(Canvas c, float x, float y, float r, Shader shader) {
        fill(fg);
        paint.setShader(shader);
        c.drawCircle(x, y, r, paint);
        paint.setShader(null);
    }
    final void ring(Canvas c, float x, float y, float r, int color, float weight) {
        stroke(color, weight);
        c.drawCircle(x, y, r, paint);
    }
    final void box(Canvas c, float x, float y, float w, float h, int color, float r) {
        if (w <= 0 || h <= 0) return;
        fill(color);
        rect.set(x, y, x + w, y + h);
        if (r > 0) c.drawRoundRect(rect, r, r, paint);
        else c.drawRect(rect, paint);
    }
    private void frame(Canvas c, float w, float h, float inset, float r, int color, float weight) {
        rect.set(inset, inset, w - inset, h - inset);
        stroke(color, weight);
        c.drawRoundRect(rect, r, r, paint);
    }
    final void start(float x, float y) {
        path.rewind();
        path.moveTo(x, y);
    }
    final void polygon(Canvas c, int color) {
        path.close();
        fill(color);
        c.drawPath(path, paint);
    }
    final void triangle(Canvas c, float x, float y, float x2, float y2, float x3, float y3, int color) {
        start(x, y);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        polygon(c, color);
    }
    final void slat(Canvas c, float x, float y, float dx, float rise, float w, int color) {
        start(x, y);
        path.lineTo(x + dx, y - rise);
        path.lineTo(x + dx + w, y - rise);
        path.lineTo(x + w, y);
        polygon(c, color);
    }
    final void bracket(Canvas c, float x, float y, float width, float height, float len, int color, float weight) {
        path.rewind();
        for (int i = 0; i < 4; i++) {
            float a = (i & 1) == 0 ? x : x + width, b = i < 2 ? y : y + height;
            path.moveTo(a + ((i & 1) == 0 ? len : -len), b);
            path.lineTo(a, b);
            path.lineTo(a, b + (i < 2 ? len : -len));
        }
        stroke(color, weight);
        c.drawPath(path, paint);
    }
    // In the artwork, zero is twelve o'clock, increasing clockwise.
    static float dx(float degrees) { return (float) Math.sin(Math.toRadians(degrees)); }
    static float dy(float degrees) { return -(float) Math.cos(Math.toRadians(degrees)); }
    final void arc(Canvas c, float x, float y, float r, float a, float b, int color, float weight) {
        if (!(b > a)) return;
        stroke(color, weight);
        rect.set(x - r, y - r, x + r, y + r);
        c.drawArc(rect, a - 90, b - a, false, paint);
    }
    final void tick(Canvas c, float x, float y, float a, float inner, float outer, int color, float weight) {
        float u = dx(a), v = dy(a);
        line(c, x + u * inner, y + v * inner, x + u * outer, y + v * outer, color, weight);
    }
    final void index(Canvas c, float x, float y, float x2, float y2, float weight) {
        line(c, x, y, x2, y2, panel, weight * 2);
        line(c, x, y, x2, y2, fg, weight);
    }
    final void radialMarks(Canvas c, float y, float a, float span, float r) {
        for (int i = 0; i < 2; i++) {
            float f = i == 0 ? low : high;
            if (Float.isNaN(f)) continue;
            float angle = a + span * f;
            tick(c, 0, y, angle, r - 6, r + 6, panel, 6);
            tick(c, 0, y, angle, r - 6, r + 6, fg, 3);
        }
    }
    final void barMarks(Canvas c, float x, float y, float w, float h) {
        for (int i = 0; i < 2; i++) {
            float pos = x + w * (i == 0 ? low : high);
            if (!Float.isNaN(pos)) index(c, pos, y - 3, pos, y + h + 3, 2.5f);
        }
    }

    // SVG baselines and tracking. API 19 has no Paint.setLetterSpacing. Fit the entire
    // string (including signs and units) before placing glyphs, even after a unit change.
    final void text(Canvas c, String text, float x, float y, float max, float em, int color, Typeface font,
                    Paint.Align align, float spacing) {
        if (text.isEmpty() || max <= 0 || em <= 0) return;
        if (outline > 0) stroke(color, outline);
        else fill(color);
        paint.setTypeface(font);
        paint.setTextSize(em);
        int n = text.length();
        if (n > advances.length || n == 1) spacing = 0;
        float span = 0;
        if (spacing == 0) span = paint.measureText(text);
        else {
            paint.getTextWidths(text, advances);
            for (int i = 0; i < n; i++) span += advances[i];
            span += spacing * (n - 1);
        }
        float fit = span > max ? max / span : 1;
        if (fit < 1) paint.setTextSize(em * fit);
        if (spacing == 0) {
            paint.setTextAlign(align);
            c.drawText(text, x, y, paint);
            return;
        }
        paint.setTextAlign(LEFT);
        if (align != LEFT) x -= span * fit * (align == CENTER ? .5f : 1);
        for (int i = 0; i < n; i++) {
            c.drawText(text, i, i + 1, x, y, paint);
            x += fit * (advances[i] + spacing);
        }
    }
    final void center(Canvas c, String s, float x, float y, float max, float em, int color, Typeface font, float space) {
        text(c, s, x, y, max, em, color, font, CENTER, space);
    }
    private void tag(Canvas c, String s, float x, float y, float width, float em, int color, Paint.Align anchor, float spacing) {
        boolean condensed = look == SPLIT || look == TWIN || look == VECTOR;
        text(c, s, x, y, width, condensed ? em * 1.15f : em, color, label, anchor, look == PAPER ? 0 : spacing);
    }
    private void captionPair(Canvas c, float w, float left, float y, float em, float peakEm,
                             int color, float space, float tracking) {
        if (summary.isEmpty()) {
            tag(c, title, w / 2, y, w - 2 * left, em, color, CENTER, space);
            return;
        }
        float available = w - 2 * left;
        float part = title.isEmpty() ? 0 : Math.max(.26f, Math.min(.65f,
                title.length() * em / (title.length() * em + summary.length() * peakEm)));
        tag(c, title, left, y, available * part - 4, em, color, LEFT, space);
        tag(c, summary, w - left, y, available * (1 - part) - 4, peakEm, channel, RIGHT, tracking);
        if (!Float.isNaN(high)) disk(c, w - left * .55f, y - peakEm * .32f, peakEm * .13f, channel);
    }

    final void rules(Canvas c, float x, float y, float w, float h, float gap) {
        float k = Math.min(1, h / 100);
        if (tile.slot.x > 0) line(c, x - gap, y + 5, x - gap, y + h - 5, tone(0xffa8afa7, edge), 2 * k);
        if (tile.slot.y > 0) line(c, x + 5, y - gap, x + w - 5, y - gap, tone(0xff858b83, edge), 1.8f * k);
    }

    private void plate(Canvas c, float w, float h) {
        float k = Math.min(1, Math.min(w / (154.5f * tile.slot.width - 10), h / (75.5f * tile.slot.height - 10)));
        float line = Math.max(.9f, 2 * k), inset = line * .5f;
        switch (look) {
            case SPLIT: case VECTOR:
                boolean vector = look == VECTOR;
                float cut = k * (vector ? main ? 39 : 18 : 21);
                start(cut, inset);
                if (vector) path.lineTo(w - cut, inset);
                path.lineTo(w - inset, vector ? cut : inset);
                path.lineTo(w - inset, h - cut);
                path.lineTo(w - cut, h - inset);
                path.lineTo(vector ? cut : inset, h - inset);
                if (vector) path.lineTo(inset, h - cut);
                path.lineTo(inset, cut);
                polygon(c, vector ? tone(main ? 0xdb140e10 : 0xf5151519, panel) : panel);
                stroke(vector ? tone(0xff88342c, edge) : edge, line * (vector ? 1.2f : 1));
                c.drawPath(path, paint);
                if (vector) line(c, w * .33f, line, w * .67f, line, tone(0xffec4626, accent), 3 * k);
                return;
            case PAPER:
                if (!signature) box(c, 0, 0, w, h, panel, 0);
                return;
            default: break;
        }
        int bg = panel, border = edge;
        float radius = 0;
        switch (look) {
            case APEX: bg = tone(0xde0a1b2e, panel); radius = 14; break;
            case NIGHTSHIFT: radius = 5; break;
            case TWIN: bg = tone(main ? 0x800c201d : 0xff081914, panel); radius = 18; break;
            case GLOW:
                if (main && styleFaces) bg = tone(sun ? 0x1817092a : 0x80140927, panel);
                border = tone(0xff9b4499, edge);
                radius = 7;
                break;
            case PULSE: radius = 4; break;
            default: break;
        }
        box(c, inset, inset, w - line, h - line, bg, radius * k);
        frame(c, w, h, inset, radius * k, border, look == FLIGHT ? line * .75f : line);
        switch (look) {
            case APEX: line(c, 17 * k, line, w - 17 * k, line, tone(0x55a1d4ff, edge), line); break;
            case NIGHTSHIFT: frame(c, w, h, 6 * k, 3 * k, tone(0xff50341c, rail), k); break;
            case TWIN: frame(c, w, h, 7 * k, 13 * k, tone(0x4caf9c68, rail), 1.8f * k); break;
            case GLOW:
                if (signature) {
                    if (stripe == null || stripeWidth != w) {
                        stripeWidth = w;
                        stripe = new LinearGradient(24 * k, 0, w - 24 * k, 0, NEON, null, Shader.TileMode.CLAMP);
                    }
                    paint.setShader(stripe);
                }
                line(c, 24 * k, h - line, w - 24 * k, h - line, accent, 3 * k);
                paint.setShader(null);
                break;
            case PULSE: line(c, 18 * k, line, 61 * k, line, accent, 3.5f * k); break;
            case FLIGHT: bracket(c, line, line, w - 2 * line, h - 2 * line, 17 * k, tone(0xff57b67b, accent), 2.6f * k); break;
            default: break;
        }
    }

    final float heading(Canvas c, float w, float h) {
        float k = Math.min(Math.min(1, w / 400), h / 300);
        if (tile.mode == Mode.PEAK && !Float.isNaN(high)) disk(c, w - 24 * k, 26 * k, 4 * k, channel);
        if (title.isEmpty() && summary.isEmpty()) return 8 * k;
        int color = look == NIGHTSHIFT ? tone(MINT, dim) : look == FLIGHT ? accent : dim;
        if (sun) {
            if (summary.isEmpty()) color = 0xff30102d;
            else box(c, 2 * k, 2 * k, w - 4 * k, 55 * k, 0xef130925, 5 * k);
        }
        captionPair(c, w, 32 * k, 41 * k, 26 * k, 22 * k, color, 2.4f * k, k);
        return 50 * k;
    }

    /** Other saved faces, e.g. lamps, the steering illustration and pit boards, stay
     * with their own renderers. Never infer an override by matching a saved preset. */
    final boolean render(Canvas c, float w, float h, MyDashData data) {
        if (w < 2 || h < 2) return true;
        plate(c, w, h);
        int rows = tile.slot.height;
        if (face == Face.RACE_TACH) {
            race(c, w, h);
        } else if (face == Face.G_TRACE) {
            scope(c, w, h, data);
        } else if (rows >= 4 && (face == Face.TRACE || face == Face.DIGITAL && (!styled || speed && rows == 4))) {
            track(c, w, h, data);
        } else if (rows >= 4 && (styled || face == Face.NEEDLE || face == Face.TURBINE
                || face == Face.HALO || face == Face.TOWER)) {
            float top = heading(c, w, h);
            float span = !styled ? 470 : look == APEX || look == TWIN ? 394 : look == SPLIT ? 606 : 560;
            float scale = Math.min((h - top) / 393, w / span);
            int save = c.save();
            c.translate(w / 2, (h + top) / 2);
            c.scale(scale, scale);
            if (styled) principal(c, data);
            else saved(c);
            c.restoreToCount(save);
        } else if (rows < 4 && (styled || face == Face.DIGITAL || face == Face.TRACE || face == Face.SEGMENTS
                || face == Face.BALANCE || face == Face.PEAK_BAR || face == Face.WEDGE || face == Face.CHEVRONS
                || face == Face.LED && gauge == Gauge.POWER && tile.mode == Mode.LIVE)) {
            shortTile(c, w, h, data);
        } else return false;
        return true;
    }

    abstract void principal(Canvas c, MyDashData data);

    // Trace coordinates follow the bounded model ring. No interpolated samples, no
    // wash across a gap, no current dot on a missing value or a held temperature.
    final void trace(Canvas c, MyDashData data, float x, float y, float w, float h, int color, boolean large) {
        int columns = large ? 10 : 8, rows = large ? 5 : 3;
        int grid = (rail & 0xffffff) | 0xbb000000;
        for (int j = 0; j <= columns; j++) line(c, x + j * w / columns, y, x + j * w / columns, y + h, grid, 1.5f);
        for (int j = 0; j <= rows; j++) line(c, x, y + j * h / rows, x + w, y + j * h / rows, grid, 1.5f);
        if (tile.mode == Mode.PEAK) return;
        int count = data.count();
        float lastX = 0, lastY = Float.NaN, span = w * (large ? .84f : .96f), weight = large ? 4 : 3;
        for (int i = 0; i < count; i++) {
            float v = data.history(gauge, i);
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                lastY = Float.NaN;
                continue;
            }
            float px = x + span * i / Math.max(1, count - 1);
            float py = y + h - 5 - (h - 10) * meter.fraction(v);
            if (!Float.isNaN(lastY)) {
                start(lastX, lastY);
                path.lineTo(px, py);
                path.lineTo(px, y + h);
                path.lineTo(lastX, y + h);
                polygon(c, (color & 0xffffff) | 0x14000000);
                line(c, lastX, lastY, px, py, color, weight);
            }
            disk(c, px, py, weight / 2, color);
            if (i == count - 1 && valid && !data.held(gauge)) {
                if (large) for (float dash = 0; dash < h; dash += 10)
                    line(c, px, y + dash, px, y + Math.min(h, dash + 5), fg, 1.7f);
                disk(c, px, py, large ? 8 : 5.5f, panel);
                disk(c, px, py, large ? 6 : 3.5f, color);
            }
            lastX = px;
            lastY = py;
        }
        if (!Float.isNaN(low)) index(c, x + .94f * w, y + h * (1 - low), x + w, y + h * (1 - low), 2);
        if (!Float.isNaN(high)) index(c, x, y + h * (1 - high), x + .06f * w, y + h * (1 - high), 2);
    }

    private void track(Canvas c, float w, float h, MyDashData data) {
        int save = c.save();
        float scale = Math.min(h / 292, w / (styled && speed ? 370 : 270));
        c.translate(w / 2, h / 2 - 146 * scale);
        c.scale(scale, scale);
        float full = w / scale - 54;
        tag(c, title, 0, 44, full, scale < .58f ? 30 : 25, dim, CENTER, 1.4f);
        if (face == Face.TRACE) {
            center(c, reading, 0, 134, full, 61 * size, fg, digits, 0);
            trace(c, data, -full / 2 + 8, 163, full - 16, 65, channel, true);
        } else if (gauge == Gauge.DCT) {
            center(c, number, 0, 194, full, 112 * size, valid ? channel : dim, digits, 0);
        } else {
            boolean trim = styled && speed;
            if (trim) speedTrim(c, full + 54, false);
            center(c, number, 0, 168, trim ? full - 150 : full, 108 * size, valid ? tint(fg) : fg, digits, -3);
            center(c, unit, 0, 231, full, 28, dim, digits, 0);
        }
        footer(c, full, 270, 22, channel);
        c.restoreToCount(save);
    }

    private void footer(Canvas c, float w, float y, float em, int color) {
        tag(c, summary, 0, y, w - 12, em, color, CENTER, 1.1f);
        if (!summary.isEmpty() && !Float.isNaN(high)) {
            float tracking = look == PAPER ? 0 : (summary.length() - 1) * 1.1f;
            float end = (paint.measureText(summary) + tracking) / 2;
            disk(c, Math.min(w / 2, end + em * .45f), y - em * .32f, em * .13f, color);
        }
    }

    private void scope(Canvas c, float w, float h, MyDashData data) {
        int save = c.save();
        float scale = Math.min(h / 443, w / 300);
        c.translate(w / 2, h / 2 - 221.5f * scale);
        c.scale(scale, scale);
        float full = w / scale - 50, r = 130, y = 198;
        tag(c, title, 0, 41, full, 24, dim, CENTER, 1.4f);
        ring(c, 0, y, r, edge, 2);
        ring(c, 0, y, r * .67f, rail, 2);
        ring(c, 0, y, r * .33f, rail, 1.6f);
        line(c, -r, y, r, y, edge, 2);
        line(c, 0, y - r, 0, y + r, edge, 2);
        for (int i = 0; i < 32; i++) tick(c, 0, y, i * 11.25f, r - (i % 4 == 0 ? 13 : 6), r,
                i % 4 == 0 ? dim : edge, 2);
        if (!Float.isNaN(low)) ring(c, 0, y, r * low, dim, 1.5f);
        if (!Float.isNaN(high)) ring(c, 0, y, r * high, dim, 1.5f);
        float prevX = Float.NaN, prevY = 0;
        int count = data.count();
        for (int i = 0; i <= count; i++) {
            boolean now = i == count;
            float lat = now ? data.value(Gauge.LAT_G) : data.history(Gauge.LAT_G, i);
            float lon = now ? data.value(Gauge.LONG_G) : data.history(Gauge.LONG_G, i);
            if (Float.isNaN(lat) || Float.isNaN(lon) || Float.isInfinite(lat) || Float.isInfinite(lon)) {
                prevX = Float.NaN;
                continue;
            }
            float k = (float) (r / Math.max(meter.maximum, Math.hypot(lat, lon)));
            float px = k * lat, py = y - k * lon;
            if (now) {
                if (valid) {
                    disk(c, px, py, 11, fg);
                    disk(c, px, py, 9, channel);
                }
            } else {
                if (!Float.isNaN(prevX)) line(c, prevX, prevY, px, py, channel, 3);
                disk(c, px, py, 1.5f, channel);
                prevX = px;
                prevY = py;
            }
        }
        center(c, reading, 0, 385, full, 52 * size, fg, digits, 0);
        footer(c, full, 426, 20, channel);
        c.restoreToCount(save);
    }

    private boolean liveStrip() {
        return tile.slot.height == 2 && !styled && tile.mode == Mode.LIVE && tile.accent == Accent.THEME
                && (face == Face.CHEVRONS || face == Face.WEDGE || face == Face.LED && gauge == Gauge.POWER);
    }

    final boolean sidePlot() { return styleFaces && look == PULSE && liveStrip(); }

    // On the wide, live-only strips the study uses the spare horizontal room for a plot
    // or a rule. Retain the user's segment digits and strip shape in the reading column.
    private void inlineStrip(Canvas c, float w, MyDashData data) {
        boolean plot = look == PULSE;
        c.translate(-w / 2, 0);
        tag(c, title, 25, 33, plot ? 212 : w - 50, 23, plot ? channel : dim, LEFT, .3f);
        if (face == Face.LED) segments(c, 81, 84, 117, 47 * size, fg, 3, rail);
        else text(c, number, 23, 105, 117, (plot ? 60 : 58) * size, fg, digits, LEFT, -2);
        text(c, unit, 150, 104, 83, plot ? 26 : 29, plot ? channel : dim, plot ? mono : digits, LEFT, 0);
        if (plot) trace(c, data, 259, 27, w - 285, 89, channel, false);
        else {
            line(c, 25, 121, w - 25, 121, rail, 6);
            if (valid) line(c, 25 + (w - 50) * origin, 121, 25 + (w - 50) * level, 121, tone(0xfff3551d, channel), 6);
        }
        if (face != Face.LED) trackFill(c, 25, plot ? 118 : 130, plot ? 207 : w - 50, plot ? 8 : 4, face);
    }

    private void shortTile(Canvas c, float w, float h, MyDashData data) {
        boolean shortRow = tile.slot.height == 2;
        float height = shortRow ? 141 : 216;
        float scale = Math.min(h / height, w / (shortRow ? 230 : 300));
        boolean dense = scale < .58f;
        int save = c.save();
        c.translate(w / 2, (h - scale * height) / 2);
        c.scale(scale, scale);
        float full = w / scale, half = full / 2;
        float left = Math.min(full * .075f, full < 365 ? 22 : 26), inner = full - 2 * left;
        boolean range = tile.mode == Mode.RANGE, small = full < 365;
        boolean trim = styled && speed && face == Face.DIGITAL;
        boolean band = face != Face.DIGITAL;
        boolean strip = liveStrip();
        if (strip && styleFaces && (look == PAPER || look == PULSE) && full >= 395) {
            inlineStrip(c, full, data);
            c.restoreToCount(save);
            return;
        }
        if (trim) {
            c.save();
            if (!shortRow) c.translate(0, -18);
            speedTrim(c, full, shortRow);
            c.restore();
        }
        if (range || summary.isEmpty()) {
            int color = strip && look == NIGHTSHIFT ? tone(MINT, dim) : dim;
            tag(c, title, 0, 33, inner, dense ? 29 : strip ? 23 : small ? 21 : 22, color, CENTER, strip ? 1.7f : .7f);
        } else {
            c.save();
            c.translate(-half, 0);
            captionPair(c, full, left, 34, dense ? 29 : 21, dense ? 26 : 18.5f, dim, .3f, .1f);
            c.restore();
        }
        if (!styled && face == Face.LED) {
            boolean outputRail = strip && styleFaces && look != NIGHTSHIFT;
            float cap = Math.min((outputRail ? 45 : 66) * size, inner / 4);
            int led = outputRail ? fg : look == NIGHTSHIFT ? tone(AMBER, channel) : channel;
            segments(c, -cap * .48f, outputRail ? 76 : height * .62f, inner * .7f, cap, led, 3, rail);
            text(c, unit, cap * .88f, outputRail ? 95 : height * .73f, inner * .25f, outputRail ? 36 : 27,
                    outputRail ? fg : dim, label, LEFT, 0);
            if (outputRail) trackFill(c, -inner / 2, 112, inner, 17, Face.SEGMENTS);
        } else {
            float em = strip ? (look == APEX || look == GLOW ? 55 : 50) : gauge == Gauge.DCT ? 63
                    : range ? 40 : !shortRow ? 64 : band ? 47 : 58;
            float y = strip ? 95 : !shortRow ? 115 : range ? 84 : band ? 94 : 109;
            float max = trim ? inner - Math.min(shortRow ? 100 : 180, inner * .35f) : inner;
            center(c, reading, 0, y, max, em * size, !band && valid ? channel : fg, digits, -1.1f);
            if (range) {
                float pos = shortRow ? 98 : 144;
                if (face == Face.TRACE) trace(c, data, -inner / 2, pos - 3, inner, shortRow ? 15 : 23, channel, false);
                else if (band) trackFill(c, -inner / 2, pos, inner, shortRow ? 7 : 14, face);
                footer(c, inner, shortRow ? 130 : 193, dense ? 22 : shortRow ? 18 : 21, dim);
            } else if (face == Face.TRACE || styled && look == PULSE && !trim && tile.mode != Mode.PEAK) {
                trace(c, data, -inner / 2, shortRow ? 109 : 139, inner, shortRow ? 19 : height - 160, channel, false);
            } else if (band) {
                trackFill(c, -inner / 2, shortRow ? 112 : 151, inner, strip ? 17 : shortRow ? 14 : 32, face);
            }
        }
        c.restoreToCount(save);
    }

    private boolean lit(float f) { return f >= Math.min(origin, level) && f <= Math.max(origin, level); }

    private void trackFill(Canvas c, float x, float y, float w, float h, Face type) {
        if (type == Face.BALANCE || type == Face.PEAK_BAR || type == Face.MOTORSPORT) {
            float r = type == Face.PEAK_BAR ? h / 3 : 2;
            box(c, x, y, w, h, rail, r);
            if (meter.signed) line(c, x + w / 2, y - 3, x + w / 2, y + h + 3, dim, 2);
            if (!Float.isNaN(level)) box(c, x + w * Math.min(origin, level), y, w * Math.abs(level - origin), h, channel, r);
        } else {
            int count = type == Face.CHEVRONS ? 15 : type == Face.WEDGE ? 38 : 29;
            float step = w / count;
            for (int k = 0; k < count; k++) {
                float a = x + k * step;
                int color = lit((k + .5f) / count) ? channel : rail;
                if (type == Face.CHEVRONS) {
                    start(a, y);
                    path.lineTo(a + step * .61f, y);
                    path.lineTo(a + step * .9f, y + h / 2);
                    path.lineTo(a + step * .61f, y + h);
                    path.lineTo(a, y + h);
                    path.lineTo(a + step * .29f, y + h / 2);
                    polygon(c, color);
                } else {
                    float rise = type == Face.WEDGE ? h * (.13f + .87f * (k + 1) / count) : h;
                    if ((look == SPLIT || look == VECTOR) && styleFaces)
                        slat(c, a, y + h, Math.min(4, step * .4f), rise, step - Math.min(5, step * .5f), color);
                    else box(c, a, y + h - rise, step - Math.min(2.5f, step * .25f), rise, color, 1);
                }
            }
        }
        if (!Float.isNaN(level)) line(c, x + w * level, y - 2, x + w * level, y + h + 2, fg, 2.4f);
        barMarks(c, x, y, w, h);
    }

    private void race(Canvas c, float w, float h) {
        // The eighty 100-rpm divisions stay in base units, even for a rev/s readout.
        float k = Math.min(w / 820, h / 141);
        int save = c.save();
        c.translate(0, (h - k * 141) / 2);
        c.scale(k, k);
        float full = w / k, start = Math.min(411, full * .34f), step = (full - start - 57) / 80;
        tag(c, title, 43, 36, start - 75, k < .58f ? 28 : 22, dim, LEFT, 1.4f);
        text(c, number, 44, 113, start - 174, 63 * size, fg, digits, LEFT, -2);
        tag(c, unit, start - 65, 105, 58, 25, dim, RIGHT, 0);
        for (int i = 0; i < 80; i++) {
            float x = start + i * step;
            boolean hot = i >= Math.round(redline * 80), on = i + .5f <= level * 80;
            int color = on ? hot ? fg : channel : hot ? tone(look == PAPER ? 0xfffc967c : 0xff842938, red) : rail;
            float bar = step - Math.min(3, step * .19f);
            if (!styled || look == SPLIT) slat(c, x, 90, 14, 36, bar, color);
            else if (look == NIGHTSHIFT) {
                for (int j = 0; j < 4; j++) box(c, x, 54 + j * 10, bar, 7, color, 1);
            } else if (look == TWIN) {
                float r = Math.min(7, step * .4f);
                disk(c, x + step / 2, 72, r, color);
                ring(c, x + step / 2, 72, r, edge, 1.5f);
            } else if (look == GLOW || look == VECTOR) slat(c, x, 90, 10, 15 + 21f * i / 79, bar, color);
            else if (look == PAPER || look == FLIGHT) line(c, x + 6, 90, x + 6, i % 10 == 0 ? 50 : i % 5 == 0 ? 58 : 65,
                    color, Math.min(step * .7f, look == PAPER ? 8 : 5));
            else box(c, x, 54, bar, 36, color, look == APEX ? 6 : 0);
        }
        for (int i = 0; i <= 8; i++) tag(c, THOUSANDS[i], start + 20 + step * i * 10, 40, step * 8, 22,
                i / 8f >= redline ? red : dim, CENTER, 1);
        barMarks(c, start, 54, step * 80, 36);
        tag(c, "RPM × 1000", start, 122, step * 28, 20, dim, LEFT, 1.4f);
        tag(c, summary, full - 49, 122, step * 49, k < .58f ? 26 : 21, channel, RIGHT, 1.4f);
        c.restoreToCount(save);
    }

    private void speedTrim(Canvas c, float w, boolean shortRow) {
        float y = shortRow ? 85 : 140, height = shortRow ? 62 : 154, side = shortRow ? 29 : 49;
        int color = tile.accent == Accent.WHITE ? accent : channel;
        float bottom = y + height / 2, top = y - height / 2;
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * (w / 2 - side);
            if (look == APEX || look == TWIN) {
                float r = height * .79f, off = x - sign * r, a = sign * 90 - 40, b = a + 80;
                float angle = sign * (130 - 80 * level);
                if (signature) {
                    if (trim == null || height != trimHeight) {
                        trimHeight = height;
                        trim = new LinearGradient(0, top, 0, bottom, look == APEX ? METAL : ALLOY, null, Shader.TileMode.CLAMP);
                    }
                    paint.setShader(trim);
                }
                arc(c, off, y, r + 6, a, b, edge, 3);
                paint.setShader(null);
                arc(c, off, y, r, a, b, rail, 5);
                arc(c, off, y, r, sign > 0 ? angle : a, sign > 0 ? b : angle, color, 5);
                for (int i = 0; i <= 16; i++) tick(c, off, y, a + i * 5, r - (i % 4 == 0 ? 14 : 9), r - 5,
                        dim, i % 4 == 0 ? 2 : 1);
                if (valid) {
                    float px = off + r * dx(angle), py = y + r * dy(angle);
                    disk(c, px, py, shortRow ? 5 : 7, fg);
                    disk(c, px, py, shortRow ? 3 : 5, color);
                }
            } else if (look == SPLIT || look == VECTOR) {
                int n = shortRow ? 7 : 12;
                float dy = height / n, span = sign * (shortRow ? 20 : 35);
                for (int i = 0; i < n; i++) {
                    float step = i - n / 2f;
                    float px = x + sign * (look == SPLIT ? step * 1.55f : Math.abs(step) * 2.7f), py = bottom - dy * i;
                    start(px, py);
                    path.lineTo(px - span, py - 4);
                    path.lineTo(px - span, py - 1 - dy);
                    path.lineTo(px, py + 3 - dy);
                    polygon(c, i + .5f <= n * level ? color : rail);
                }
            } else if (look == NIGHTSHIFT || look == PULSE) {
                int n = shortRow ? 9 : 16;
                float dy = height / n;
                for (int i = 0; i < n; i++) for (int j = 0; j < (look == PULSE ? 1 : 3); j++)
                    box(c, x - 10 + j * 7, bottom - (i + 1) * dy, look == PULSE ? i % 4 == 0 ? 25 : 13 : 5,
                            dy - 2, i + .5f <= n * level ? color : rail, 1);
            } else if (look == GLOW) {
                for (int j = -1; j <= 1; j++) {
                    float a = x - sign * j * 9;
                    line(c, a - 7 * sign, bottom, a + 7 * sign, top, rail, 4);
                    if (valid) line(c, a - 7 * sign, bottom, a + (14 * level - 7) * sign,
                            bottom - height * level, j == 0 ? color : dim, 4);
                }
            } else {
                line(c, x, top, x, bottom, edge, 2);
                for (int i = 0; i <= 12; i++) {
                    float py = top + i * height / 12;
                    line(c, x, py, x - sign * (i % 3 == 0 ? 15 : 6), py, dim, i % 3 == 0 ? 2 : 1);
                }
                if (valid) {
                    float py = bottom - height * level;
                    if (look == PAPER) disk(c, x, py, 6, color);
                    else triangle(c, x, py, x + sign * 13, py - 7, x + sign * 13, py + 7, color);
                }
            }
        }
    }

    final void point(Canvas c, float y, float angle, float length, float halfWidth, int color) {
        c.save();
        c.translate(0, y);
        c.rotate(angle);
        start(-halfWidth, 15);
        path.lineTo(-2, -length);
        path.lineTo(2, -length);
        path.lineTo(halfWidth, 15);
        polygon(c, color);
        disk(c, 0, 0, 16, color);
        disk(c, 0, 0, 8, tone(0xff0c121b, panel));
        c.restore();
    }

    private void saved(Canvas c) {
        if (face == Face.NEEDLE) {
            for (int i = 0; i <= 40; i++) tick(c, 0, 41, -72 + 144f * i / 40, i % 5 == 0 ? 176 : 194, 215,
                    i % 5 == 0 ? fg : dim, i % 5 == 0 ? 4 : 2);
            radialMarks(c, 41, -72, 144, 209);
            if (valid) point(c, 41, -72 + 144 * level, 195, 10, channel);
            else ring(c, 0, 41, 10, dim, 3);
            center(c, number, 0, 126, 430, 76 * size, fg, digits, -2);
            center(c, unit, 0, 181, 380, 24, dim, label, 1.4f);
        } else if (face == Face.TOWER) {
            for (int i = 0; i < 24; i++) box(c, -224, 150 - i * 13, 67, 9, lit((i + .5f) / 24) ? channel : rail, 2);
            center(c, number, 53, 22, 320, 101 * size, fg, digits, -3);
            center(c, unit, 53, 94, 320, 31, channel, label, 1.4f);
            if (valid) {
                float y = 161 - level * 311;
                triangle(c, -143, y, -123, y - 9, -123, y + 9, fg);
            }
            if (!Float.isNaN(low)) index(c, -225, 161 - 311 * low, -154, 161 - 311 * low, 3);
            if (!Float.isNaN(high)) index(c, -225, 161 - 311 * high, -154, 161 - 311 * high, 3);
        } else {
            float a = -143 + 286 * level, r = face == Face.HALO ? 165 : 161;
            if (face == Face.HALO) {
                float z = -143 + 286 * origin;
                arc(c, 0, 0, r, -143, 143, rail, 22);
                arc(c, 0, 0, r, Math.min(a, z), Math.max(a, z), channel, 22);
                arc(c, 0, 0, 137, -143, 143, edge, 2);
            } else {
                for (int i = 0; i < 52; i++) {
                    float angle = -143 + 286f * i / 51;
                    line(c, dx(angle - 3) * 144, dy(angle - 3) * 144, dx(angle) * 181, dy(angle) * 181,
                            lit((i + .5f) / 52) ? channel : rail, 9);
                }
            }
            radialMarks(c, 0, -143, 286, 180);
            if (valid) {
                disk(c, dx(a) * r, dy(a) * r, 15, fg);
                disk(c, dx(a) * r, dy(a) * r, 9, channel);
            }
            center(c, number, 0, 27, 248, (rpm ? 78 : 109) * size, fg, digits, -3);
            center(c, unit, 0, 93, 176, 30, dim, label, 0);
        }
    }

    private static final int[] LED = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
    final void segments(Canvas c, float cx, float cy, float width, float height, int color, int slots, int ghost) {
        int cells = 0, dots = 0;
        for (int i = 0; i < number.length(); i++) {
            char ch = number.charAt(i);
            if (ch == '.') dots++;
            else if (ch != ',') cells++;
        }
        int blanks = valid ? Math.max(0, slots - cells) : 0;
        float span = (cells + blanks) * 65 + dots * 15 - 11;
        float k = Math.min(height / 100, width / (span + 10));
        int save = c.save();
        c.translate(cx, cy - 50 * k);
        c.scale(k, k);
        c.skew(-.08749f, 0);
        c.translate(4.4f - span / 2, 0);
        for (int i = -blanks; i < number.length(); i++) {
            char ch = i < 0 ? ' ' : number.charAt(i);
            if (ch == ',') continue;
            if (ch == '.') {
                box(c, -5, 88, 12, 12, color, 1);
                c.translate(15, 0);
                continue;
            }
            int bits = ch >= '0' && ch <= '9' ? LED[ch - '0'] : ch == ' ' ? 0 : 64;
            for (int j = 0; j < 7; j++) {
                c.save();
                if (j == 1 || j == 2) { c.translate(54, 0); c.scale(-1, 1); }
                if (j >= 2 && j <= 4) { c.translate(0, 100); c.scale(1, -1); }
                if (j == 0 || j == 3) {
                    start(10, 0); path.lineTo(44, 0); path.lineTo(49, 5);
                    path.lineTo(42, 12); path.lineTo(12, 12); path.lineTo(5, 5);
                } else if (j == 6) {
                    start(6, 50); path.lineTo(13, 44); path.lineTo(41, 44);
                    path.lineTo(48, 50); path.lineTo(41, 56); path.lineTo(13, 56);
                } else {
                    start(4, 7); path.lineTo(12, 15); path.lineTo(12, 41);
                    path.lineTo(5, 48); path.lineTo(0, 43); path.lineTo(0, 12);
                }
                polygon(c, (bits & (1 << j)) != 0 ? color : ghost);
                c.restore();
            }
            c.translate(65, 0);
        }
        c.restoreToCount(save);
    }
}

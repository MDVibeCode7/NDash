// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Tile;
import one.ndash.MyDashView.Meter;
import one.ndash.PerformanceTelemetry.Unit;

import static android.graphics.Paint.Align.LEFT;
import static android.graphics.Paint.Align.RIGHT;
import static android.graphics.Shader.TileMode.CLAMP;
import static one.ndash.InstrumentStyle.*;

/** The nine original My Dash faces, in their 608 × 393 drawing space. Unlike Street,
 * each slot has its own scale, peak marks, accent, title and selectable digit size. */
final class StudioFaces extends StudioCanvas {
    private static final int[] DIAL = {0xff193752, 0xff0b2138, 0xff081728, 0xff102139};
    private static final int[] ICE = {0xff5599ff, 0xff86dfff, 0xffe0ffff};
    private static final int[] ENAMEL = {0xfffffcf1, 0xfff8f2df, 0xfff0e6c9, 0xffd4c6a8};
    private static final int[] RED_BODY = {0xffff6339, 0xffed371e, 0xffcc200d, 0xff8d1c18};
    private static final int[] GUNMETAL = {0xff404348, 0xff23252c, 0xff14161a, 0xff303238};
    private Shader rim, field, highlight;
    private String[] labels;
    private int divisions, samples;
    private String sampleLabel;
    private float speedFactor;

    StudioFaces(Context context, DashStyle style, Tile tile, Face face, Meter meter, boolean styled) {
        super(context, style, tile, face, meter, styled);
        if (!styled || !signature || tile.slot.height < 4) return;
        switch (look) {
            case APEX:
                rim = new LinearGradient(0, -187, 0, 187, METAL, null, CLAMP);
                field = new RadialGradient(0, 0, 182, DIAL, null, CLAMP);
                highlight = new LinearGradient(-155, 0, 155, 0, ICE, null, CLAMP);
                break;
            case TWIN:
                rim = new LinearGradient(0, -189, 0, 189, ALLOY, null, CLAMP);
                field = new RadialGradient(0, 0, 173, ENAMEL, null, CLAMP);
                highlight = new LinearGradient(0, -25, 0, 15, ALLOY, null, CLAMP);
                break;
            case VECTOR:
                if (speed) {
                    rim = new LinearGradient(0, -161, 0, 146, GUNMETAL, null, CLAMP);
                    field = new LinearGradient(0, -161, 0, 146, RED_BODY, null, CLAMP);
                }
                break;
            default: break;
        }
    }

    // Build the scale only when binding or changing presentation units. Live position
    // always uses the base-unit sample, not a rounded display string.
    void scale(Unit display) {
        if (tile.slot.height < 4) return;
        if (look == FLIGHT) {
            speedFactor = display == Unit.MPH ? .621371f : 1;
            int count = (int) (meter.maximum * (speed ? speedFactor / 10 : rpm ? 1f / 500 : 1f / 2.5f));
            labels = new String[count + 1];
            for (int i = 0; i <= count; i++) {
                if (speed) labels[i] = Integer.toString(i * 10);
                else if (display == Unit.RPM) labels[i] = (i / 2) + (i % 2 == 0 ? ".0" : ".5");
                else labels[i] = display.display(i * (rpm ? 500 : 2.5f));
            }
            return;
        }
        divisions = rpm || speed && look == TWIN ? 8 : speed ? 4 : 6;
        if (display == Unit.RPM) {
            labels = THOUSANDS;
            return;
        }
        labels = new String[divisions + 1];
        for (int i = 0; i <= divisions; i++) {
            String s = display.display(i * meter.maximum / divisions);
            labels[i] = s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
        }
    }

    @Override void principal(Canvas c, MyDashData data) {
        switch (look) {
            case APEX: apex(c); break;
            case SPLIT: split(c); break;
            case NIGHTSHIFT: night(c); break;
            case TWIN: twin(c); break;
            case GLOW: glow(c); break;
            case VECTOR: vector(c); break;
            case PAPER: paper(c); break;
            case PULSE: pulse(c, data); break;
            case FLIGHT: flight(c); break;
            default: throw new AssertionError(look);
        }
    }

    private boolean hot(float f) { return rpm && f >= redline; }

    private void apex(Canvas c) {
        disk(c, 0, 2, 190, tone(0xff030a12, edge));
        if (signature) {
            disk(c, 0, 0, 187, rim);
            disk(c, 0, 0, 182, field);
        } else {
            disk(c, 0, 0, 187, rail);
            disk(c, 0, 0, 182, panel);
        }
        ring(c, 0, 0, 179, tone(0xff1c3c56, edge), 2);
        ring(c, 0, 0, 169, tone(0xff6484a1, dim), 1.6f);
        for (int i = 0; i < 117; i++) tick(c, 0, 0, i * 360f / 117, 171, 177, tone(0xff527188, edge), 1.4f);
        float angle = -133 + 266 * level;
        if (rpm) {
            for (int i = 0; i < 64; i++) {
                float a = -133 + 266f * i / 63;
                boolean hot = hot(i / 64f), lit = i + .5f <= level * 64;
                int color = lit ? hot ? tone(0xffff4659, red) : channel : hot ? tone(0xff79414e, edge) : tone(0xff284961, rail);
                line(c, 143 * dx(a - 2), 143 * dy(a - 2), 165 * dx(a), 165 * dy(a), color, 6.5f);
            }
            arc(c, 0, 0, 168, -133 + 266 * redline, 133, tone(0xffff465b, red), 4);
            for (int i = 0; i <= 8; i++) {
                float a = -133 + 266f * i / 8;
                center(c, labels[i], 123 * dx(a), 123 * dy(a) + 8, 42, 22, hot(i / 8f) ? tone(0xffff7988, red) : dim, ox, -1);
            }
        } else {
            arc(c, 0, 0, 155, -133, 133, tone(0xff24445d, rail), 17);
            paint.setShader(highlight);
            arc(c, 0, 0, 155, -133, angle, channel, 17);
            paint.setShader(null);
            arc(c, 0, 0, 165, -133, angle, tone(0xffc4f9ff, fg), 2);
            for (int i = 0; i <= 48; i++) {
                boolean major = i % 4 == 0;
                tick(c, 0, 0, -133 + 266f * i / 48, major ? 129 : 137, 144,
                        major ? tone(0xffecfaff, fg) : tone(0xff6995af, dim), major ? 3 : 1.4f);
            }
        }
        radialMarks(c, 0, -133, 266, 170);
        if (valid) {
            disk(c, dx(angle) * 155, dy(angle) * 155, 9.5f, tone(0xff173850, panel));
            disk(c, dx(angle) * 155, dy(angle) * 155, 6.5f, tone(0xfff8fafc, fg));
        }
        if (!speed && !rpm) {
            for (int i = 0; i <= 6; i++) {
                float a = -133 + 266f * i / 6;
                center(c, labels[i], 111 * dx(a) + (i == 6 ? 9 : i == 0 ? -9 : 0), 111 * dy(a) + 7, 38, 21, dim, ox, -1);
            }
            if (valid) point(c, 0, angle, 85, 6, channel);
            center(c, number, 0, 87, 140, 67 * size, tone(0xfff8fafc, fg), ox, -3);
            center(c, unit, 0, 132, 120, 26, channel, ox, 1);
        } else {
            center(c, number, 0, 24, rpm ? 195 : 236, (rpm ? 64 : 110) * size, fg, digits, rpm ? -2.6f : -5);
            center(c, unit, 0, speed ? 85 : 73, 165, 29, channel, ox, 1);
            line(c, -28, 133, 28, 133, channel, 3);
        }
    }

    private void split(Canvas c) {
        int surface = tint(accent);
        int fill = speed ? (signature && surface == accent ? 0xff111408 : DashboardPalette.preferredText(surface)) : channel;
        int white = speed ? (signature && surface == accent ? 0xff0a0c0e : fill) : fg;
        if (speed) {
            start(-256, -178);
            path.lineTo(295, -178); path.lineTo(245, 180); path.lineTo(-298, 180);
            polygon(c, surface);
            triangle(c, -296, -178, -269, -178, -294, -18, surface);
            triangle(c, 260, 180, 294, 180, 294, -61, surface);
        }
        float w = speed ? 421 : 483, left = -w / 2, step = w / 48;
        for (int i = 0; i <= divisions; i++) center(c, labels[i], left + 17 + w * i / divisions, -118,
                w / divisions - 5, 25, hot((float)i / divisions) ? tone(0xffff5865, red) : white, digits, .7f);
        for (int i = 0; i < 48; i++) {
            boolean lit = i + .5f <= 48 * level;
            int col = hot((i + .5f) / 48) ? lit ? tone(0xffff3045, red) : tone(0xff77333c, edge)
                    : lit ? fill : speed ? signature && surface == accent ? 0xffa5c71f : (fill & 0xffffff) | 0x40000000 : rail;
            slat(c, left + step * i, -38, 18, 61, step - 2, col);
        }
        barMarks(c, left, -46, w, 8);
        if (valid) {
            float x = left + w * level;
            triangle(c, x, -35, x - 7, -23, x + 7, -23, white);
        }
        center(c, number, -5, 107, 438, (speed ? 158 : 140) * size, white, digits, -3);
        center(c, unit, 0, 174, 402, 32, fill, digits, 2);
    }

    private float bank(float i) {
        return rpm ? -52 - Math.min(88, Math.round(Math.sqrt(i / 40) * 11) * 8)
                : speed ? -133 : -67 - 1.55f * i;
    }

    private void night(Canvas c) {
        float w = 485;
        for (int i = 0; i < 40; i++) {
            boolean lit = i + .5f <= level * 40, hot = hot(i / 40f);
            int col = lit ? hot ? tone(0xffff553a, red) : rpm && i >= 24 ? tone(AMBER, channel) : channel
                    : hot ? tone(0xff64332a, edge) : tone(0xff29362f, rail);
            for (int j = 0; j < (speed ? 3 : 4); j++) box(c, -w / 2 + i * w / 40, bank(i) + j * 10, 9.7f, 7.6f, col, .8f);
        }
        for (int i = 0; i <= divisions; i++) center(c, labels[i], -w / 2 + i * w / divisions + 4,
                bank(40f * i / divisions) - 13, 54, 23, hot((float)i / divisions) ? tone(0xffff7651, red) : tone(HONEY, dim), mono, 0);
        for (int i = 0; i < 2; i++) {
            float p = i == 0 ? low : high;
            if (!Float.isNaN(p)) index(c, -w / 2 + w * p, bank(p * 40), -w / 2 + w * p, bank(p * 40) + 25, 3);
        }
        segments(c, 0, speed ? 3 : 58, 490, (speed ? 161 : rpm ? 117 : 125) * size,
                tint(rpm ? MINT : AMBER), rpm ? 4 : 3, tone(0xff302419, rail));
        center(c, unit, 0, speed ? 143 : 166, 370, 32, tone(speed ? MINT : HONEY, dim), mono, 2.8f);
    }

    private void twin(Canvas c) {
        int black = tone(0xff25231d, fg), fire = tone(0xffc32223, channel);
        disk(c, 0, 3, 192, tone(0xff050d0d, edge));
        if (signature) disk(c, 0, 0, 189, rim);
        else disk(c, 0, 0, 189, rail);
        ring(c, 0, 0, 185, tone(0xffded5ba, dim), 1.8f);
        disk(c, 0, 0, 180, tone(0xff1d201b, edge));
        if (signature) disk(c, 0, 0, 173, field);
        else disk(c, 0, 0, 173, panel);
        ring(c, 0, 0, 166, tone(0xff8b7859, dim), 1.2f);
        arc(c, 0, -5, 151, -122, 122, black, 2.2f);
        arc(c, 0, -5, 130, -122, 122, tone(0xff98866c, dim), 1.3f);
        if (rpm) arc(c, 0, -5, 153, -122 + 244 * redline, 122, fire, 6);
        for (int i = 0; i <= divisions * 10; i++) {
            float f = i / (divisions * 10f);
            tick(c, 0, -5, -122 + 244 * f, i % 10 == 0 ? 130 : i % 5 == 0 ? 134 : 141,
                    151, hot(f) ? fire : black, i % 10 == 0 ? 3.6f : 1.6f);
        }
        for (int i = 0; i <= divisions; i++) {
            float f = i / (float)divisions, a = -122 + 244 * f;
            center(c, labels[i], 108 * dx(a), 108 * dy(a) + (rpm ? 5 : 3), 38, rpm ? 30 : speed ? 21 : 25,
                    hot(f) ? fire : black, digits, 0);
        }
        radialMarks(c, -5, -122, 244, 158);
        if (valid) {
            c.save();
            c.translate(0, -5);
            c.rotate(-122 + 244 * level);
            for (int i = 0; i < 2; i++) {
                c.save();
                if (i == 0) c.translate(2, 3);
                start(-5, 25);
                path.lineTo(-4, -36); path.lineTo(-1, -83); path.lineTo(1, -83);
                path.lineTo(4, -36); path.lineTo(5, 25);
                polygon(c, i == 0 ? 0x33111110 : fire);
                c.restore();
            }
            start(-7, -155); path.lineTo(7, -155); path.lineTo(4, -141); path.lineTo(0, -136); path.lineTo(-4, -141);
            polygon(c, fire);
            stroke(tone(0xfffbefd1, panel), 1.3f);
            c.drawPath(path, paint);
            c.restore();
        }
        if (signature) disk(c, 0, -5, 20, highlight);
        else disk(c, 0, -5, 20, dim);
        disk(c, 0, -5, 14, tone(0xff33332c, rail));
        disk(c, 0, -5, 10, tone(0xff141910, panel));
        ring(c, 0, -5, 12, tone(0xff9f8a72, accent), 1.2f);
        box(c, -78, 68, 156, 57, tone(0xffac9d82, edge), 6);
        box(c, -75, 71, 150, 51, tone(0xff17211c, panel), 4);
        center(c, number, 0, 110, 140, (rpm ? 41 : 45) * size, tint(0xfffff5d9), mono, -2);
        center(c, unit, 0, 150, 120, 21, black, digits, .8f);
        line(c, -23, 157, 23, 157, fire, 2);
        for (int x = -118; x <= 118; x += 236) {
            disk(c, x, 96, 6, tone(0xff88795d, dim));
            disk(c, x, 96, 4.5f, tone(0xffbdb393, edge));
            line(c, x - 3, 99, x + 3, 93, tone(0xff645a44, fg), 1.5f);
        }
    }

    private void glow(Canvas c) {
        int cyan = tint(0xff61fffc), pink = tone(0xffff70b9, channel);
        if (speed) {
            neon(c, -3, 87, 163, tone(0xfffffdf2, fg));
            center(c, unit, 0, 159, 375, 38, cyan, digits, 1.5f);
            for (int sign = -1; sign <= 1; sign += 2)
                line(c, 254 * sign, 37, 184 * sign, -102, tone(0xfffc6bea, channel), 3);
        } else {
            for (int i = 0; i < 48; i++) {
                float h = 27 + 2.25f * i;
                boolean hot = hot((i + .5f) / 48);
                int color = i + .5f <= level * 48 ? hot ? tone(0xffff454e, red) : i > 29 ? pink : cyan
                        : hot ? tone(0xff6b264e, edge) : tone(0xff462052, rail);
                slat(c, -241 + i * 9.4f, -18, h * .22f, h, 7, color);
            }
            barMarks(c, -241, -33, 451, 15);
            for (int i = 0; i <= divisions; i++) center(c, labels[i], -237 + i * 451f / divisions, 12, 48,
                    21, tone(0xffecbcef, dim), mono, 0);
            neon(c, 0, 117, 110, tone(0xfffff7fb, fg));
            center(c, unit, 0, 179, 375, 30, cyan, mono, 2);
        }
    }

    private void neon(Canvas c, float x, float y, float em, int color) {
        c.save();
        c.translate(x, y);
        c.skew(-.176327f, 0);
        center(c, number, 4, 6, 398, em * size, tone(0xffce1d88, rail), digits, -5);
        outline = 5;
        center(c, number, 0, 0, 398, em * size, tone(0xff180b2b, panel), digits, -5);
        outline = 0;
        center(c, number, 0, 0, 398, em * size, color, digits, -5);
        c.restore();
    }

    private void vector(Canvas c) {
        if (speed) {
            start(-145, -161);
            path.lineTo(145, -161); path.lineTo(220, -36); path.lineTo(152, 146);
            path.lineTo(-152, 146); path.lineTo(-220, -36); path.close();
            c.save();
            for (int i = 0; i < 2; i++) {
                if (i == 1) c.scale(.925f, .925f);
                fill(i == 0 ? rail : accent);
                paint.setShader(i == 0 ? rim : field);
                c.drawPath(path, paint);
                paint.setShader(null);
                stroke(tone(i == 0 ? 0xffec4529 : 0xffff9a76, edge), i == 0 ? 3 : 2.2f);
                c.drawPath(path, paint);
            }
            c.restore();
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int i = 0; i < 13; i++) line(c, 232 * sign, 56 - i * 9, 274 * sign, 50 - i * 9,
                        i + .5f <= 13 * level ? tint(0xffff713c) : tone(0xff702e26, rail), 4);
                float mark = sign < 0 ? low : high;
                if (!Float.isNaN(mark)) index(c, 229 * sign, 56 - 108 * mark, 276 * sign, 50 - 108 * mark, 3);
            }
            int contrast = DashboardPalette.preferredText(accent);
            center(c, number, -8, 29, 331, 178 * size, tone(0xfff8fafc, contrast), digits, -3);
            center(c, unit, 0, 116, 250, 38, tone(0xfffff6e8, contrast), digits, 2);
            return;
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            c.save();
            c.scale(sign, 1);
            for (int i = 0; i < 25; i++) {
                float x = 12 + i * 9.9f, y = -59 - i * 3.2f;
                boolean hot = hot((i + .5f) / 25);
                int col = i + .5f <= 25 * level ? hot ? tone(0xfffff4ce, red) : tone(i < 15 ? 0xffff512d : 0xffff8d47, channel)
                        : hot ? tone(0xff853026, edge) : tone(0xff4b302b, rail);
                start(x, y); path.lineTo(x + 7.6f, y - 2.4f); path.lineTo(x + 25.6f, y + 56.6f);
                path.lineTo(x + 18, y + 59);
                polygon(c, col);
            }
            line(c, 10, -67, 264, -149, tone(0xffa74430, edge), 2);
            for (int i = 0; i < 2; i++) {
                float m = i == 0 ? low : high;
                if (!Float.isNaN(m)) index(c, 12 + m * 247, -68 - m * 80, 16 + m * 247, -53 - m * 80, 3);
            }
            c.restore();
        }
        center(c, number, -5, 107, 432, 136 * size, fg, digits, -3);
        center(c, unit, 0, 179, 360, 34, tint(0xffff8158), digits, 2.4f);
    }

    private void paper(Canvas c) {
        int orange = tint(0xfff4511c);
        center(c, number, -6, 3, 512, (speed ? 179 : rpm ? 151 : 161) * size, fg, digits, speed ? -10 : -8);
        center(c, unit, 0, 94, 390, 33, dim, label, .1f);
        line(c, -251, 130, 251, 130, fg, 2);
        for (int i = 0; i <= divisions * 6; i++) {
            float f = i / (divisions * 6f), x = -251 + 502 * f;
            line(c, x, 130, x, i % 6 == 0 ? 149 : 139, hot(f) ? orange : fg, i % 6 == 0 ? 3 : 1.4f);
        }
        for (int i = 0; i <= divisions; i++) center(c, labels[i], -251 + 502f * i / divisions, 177,
                54, 22, hot(i / (float)divisions) ? orange : dim, digits, 0);
        if (valid) {
            float x = -251 + 502 * level;
            line(c, -251, 130, x, 130, orange, 5);
            disk(c, x, 130, 10, orange);
            disk(c, x, 130, 3, panel);
        }
        barMarks(c, -251, 122, 502, 15);
    }

    private void pulse(Canvas c, MyDashData data) {
        int color = tint(rpm ? 0xffffb557 : speed ? 0xff52f1d4 : 0xff6fb0ff);
        text(c, number, -258, -48, 390, 110 * size, fg, ox, LEFT, -6);
        text(c, unit, 253, -51, 108, 31, color, mono, RIGHT, 0);
        if (tile.mode == Mode.PEAK) {
            // A peak is not a live curve. Retain the peak-only label and show its position.
            line(c, -252, 63, 252, 63, rail, 12);
            if (valid) line(c, -252, 63, -252 + 504 * level, 63, color, 12);
            barMarks(c, -252, 51, 504, 24);
            return;
        }
        trace(c, data, -252, -12, 504, 151, color, true);
        // The My Dash ring exposes sample indices, not timestamps. Do not invent a timebase.
        if (valid && data.count() > 0) {
            if (samples != data.count()) {
                samples = data.count();
                sampleLabel = "#" + samples;
            }
            text(c, "#1", -250, 176, 220, 21, dim, mono, LEFT, 0);
            text(c, sampleLabel, 251, 176, 220, 21, color, mono, RIGHT, 0);
        }
    }

    private void flight(Canvas c) {
        if (speed) {
            bracket(c, -209, -69, 418, 180, 35, tint(accent), 4);
            if (valid) {
                float v = raw * speedFactor;
                int first = Math.max(0, (int)(v / 2) - 17), end = Math.min((int)(meter.maximum * speedFactor / 2), first + 35);
                for (int i = first; i <= end; i++) {
                    float x = (i * 2 - v) * 7.4f;
                    if (Math.abs(x) > 241) continue;
                    boolean major = i % 5 == 0;
                    line(c, x, -129, x, major ? -108 : -119, accent, major ? 3 : 1.6f);
                    if (major) center(c, labels[i / 5], x, -142, 62, 21, dim, mono, 0);
                }
                triangle(c, 0, -110, -11, -96, 11, -96, fg);
            }
            center(c, number, -5, 59, 386, 164 * size, fg, mono, -8);
            center(c, unit, 0, 159, 372, 31, accent, mono, 3);
        } else {
            int sign = rpm ? -1 : 1, x = sign * 235;
            line(c, x, -156, x, 156, edge, 2);
            if (valid) {
                float step = rpm ? 100 : .5f;
                for (int i = 0; i <= meter.maximum / step; i++) {
                    float y = (raw / step - i) * 15.4f;
                    if (Math.abs(y) > 144) continue;
                    boolean major = i % 5 == 0;
                    line(c, x, y, x - sign * (major ? 30 : 15), y, accent, major ? 3 : 1.4f);
                    if (major) center(c, labels[i / 5], x - sign * 61, y + 7, 58, 21, dim, mono, 0);
                }
                triangle(c, x, 0, x + sign * 19, 9, x + sign * 19, -9, fg);
            }
            int cx = -47 * sign;
            bracket(c, cx - 188, -67, 376, 126, 22, tint(accent), 3);
            center(c, number, cx, 28, 345, 90 * size, fg, mono, -3);
            center(c, unit, cx, 114, 300, 27, accent, mono, 2);
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import static one.ndash.PerformanceTelemetry.RPM_SCALE;

/** Foreground instruments in the original 1920 × 720 artwork coordinates. */
final class StudioSpeed extends StudioScene {
    private static final String[] KMH = {"0", "40", "80", "120", "160", "200", "240", "280", "320"};
    private static final String[] MPH = {"0", "20", "40", "60", "80", "100", "120", "140", "160", "180", "200"};
    private static final int BLACK = 0x191d1a, FIRE = 0xc5211e;
    private static final int CREAM = 0xfff2d3, GOLD = 0xeacd91, GRAY = 0xb2c7bb;
    private static final int PINK = 0xff72bc, CYAN = 0x63eff4, PALE = 0xe0caec;
    private static final int INK = 0xf8fafc;

    private final int limit;
    private final boolean markLimit;
    private final Enamel enamel;
    private final Path bankClip;

    StudioSpeed(Context context, DashStyle style, boolean track) {
        super(context, style, track);
        limit = Math.round(redline);
        markLimit = !signature || limit != RpmRedline.DEFAULT_RPM;
        enamel = look == InstrumentStyle.TWIN ? new Enamel() : null;
        // In the original the shield was painted *after* the two banks. Keep its
        // bevel above the innermost segments even though it is now on the plate.
        bankClip = look == InstrumentStyle.VECTOR ? silhouette(410, 90, 1510, 90, 1510, 320,
                1089.46f, 320, 1098.66f, 292.79f, 1027.81f, 185.5f, 892.19f, 185.5f,
                821.34f, 292.79f, 830.54f, 320, 410, 320) : null;
    }

    @Override void paint() {
        switch (look) {
            case TWIN: twin(); break;
            case GLOW: afterglow(); break;
            case VECTOR: vector(); break;
            default: break;
        }
    }

    private static Path silhouette(float... xy) {
        Path path = new Path();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        return path;
    }

    // Twin Spark uses separate inputs, scales and rim indices, not a mirrored tach.
    private final class Enamel {
        private final Path shadow = silhouette(-7, 42, -6, -47, -2, -147, 3, -147, 7, -47, 8, 42);
        private final Path blade = silhouette(-8, 40, -6, -62, -2, -150, 2, -150, 6, -62, 8, 40);
        private final Path index = silhouette(-9, -264, 9, -264, 6, -244, 0, -233, -6, -244);
        private final Shader alloy = new LinearGradient(0, -32, 0, 32, new int[]{
                color(0x5d5e59), color(0xf5eee0), color(0x8f8a80), color(0x444845),
                color(0xe4d5bd), color(0x5c605b), color(0x191e1c)}, null, Shader.TileMode.CLAMP);
        private final Shader cap = new LinearGradient(0, -17, 0, 17, new int[]{
                color(0x9c978d), color(0x413f3b), color(0x20211f)}, null, Shader.TileMode.CLAMP);
        private final RectF window = new RectF();

        Enamel() { shadow.offset(3, 5); }

        void dial(boolean tach) {
            c.save();
            c.translate(tach ? 330 : 1590, 397);
            float hot = -130 + 260 * limit / RPM_SCALE;
            if (tach) {
                arc(0, 0, 259, hot, 130, FIRE, 9);
                arc(0, 0, 218, hot, 130, FIRE, 3);
            }
            String[] labels = tach ? rpmScale : mph ? MPH : KMH;
            int sections = labels.length - 1;
            for (int i = 0; i <= sections * 10; i++) {
                boolean major = i % 10 == 0, half = i % 5 == 0;
                tick(0, 0, -130 + 26f * i / sections, major ? 219 : half ? 228 : 239, 255,
                        tach && i * 100 >= limit ? FIRE : BLACK, major ? 6 : half ? 3.8f : 2);
            }
            if (tach && markLimit) {
                tick(0, 0, hot, 214, 231, BLACK, 6);
                tick(0, 0, hot, 214, 231, 0xfff3db, 2.5f);
            }
            float radius = tach ? 188 : 184;
            for (int i = 0; i <= sections; i++) {
                float a = -130 + 260f * i / sections;
                text(COND, px(0, radius, a), py(0, radius, a) + (tach ? perSecond ? 11 : 16 : 13),
                        labels[i], tach ? perSecond ? 34 : 49 : 37, tach && i * 1000 >= limit ? FIRE : BLACK,
                        MID, 0, tach ? 54 : 58);
            }
            float raw = tach ? rawRpm : rawSpeed;
            if (!Float.isNaN(raw) && !Float.isInfinite(raw)) {
                float level = tach ? raw / RPM_SCALE : mph ? raw * .621371f / 200 : raw / 320;
                c.save();
                c.rotate(-130 + 260 * clamp(level));
                fill(0x29000000);
                c.drawPath(shadow, brush);
                fill(FIRE);
                c.drawPath(blade, brush);
                line(-1, -34, 0, -144, 0xff7961, 2);
                fill(FIRE);
                c.drawPath(index, brush);
                stroke(0xfff3db, 2);
                c.drawPath(index, brush);
                c.restore();
            }
            dot(2, 4, 33, 0x40000000);
            fill(0xffffff);
            brush.setShader(alloy);
            c.drawCircle(0, 0, 32, brush);
            dot(0, 0, 24, 0x282b26);
            fill(0xffffff);
            brush.setShader(cap);
            c.drawCircle(0, 0, 17, brush);
            ring(0, 0, 15, 0x7e7769, 1.1f);

            float halfWidth = tach ? 111 : 95;
            window.set(-halfWidth - 3, 101, halfWidth + 3, 184);
            fill(0xa8a28e);
            c.drawRoundRect(window, 8, 8, brush);
            window.set(-halfWidth, 104, halfWidth, 181);
            fill(0x1c2420);
            c.drawRoundRect(window, 6, 6, brush);
            line(-halfWidth + 6, 110, halfWidth - 6, 110, 0x060809, 3);
            text(MONO, 0, 164, tach ? rpm : speed, tach ? 57 : 61,
                    track && tach ? 0xffc47c : 0xfff6db, MID, -2, 2 * halfWidth - 14);
            text(COND, 0, 222, tach ? perSecond ? rpmUnit : "RPM × 1000" : speedUnit,
                    30, 0x393831, MID, 1.6f, 208);
            line(-41, 238, 41, 238, FIRE, 3);
            c.restore();
        }
    }

    private void twin() {
        enamel.dial(true);
        enamel.dial(false);
        selectorText(COND, 760, 267, gear, gear.length() > 1 ? 101 : 122, CREAM, 0, 166);
        text(COND, 760, 318, kindCaps, 24, GOLD, MID, 1, 170);
        if (forceVisible) {
            plot(960, 222, 78, GOLD, 0x60766b, 0xff765d, false);
            text(COND, 960, 334, "G FORCE / 1 g", 23, GRAY, MID, 1, 185);
        }
        if (boostVisible) {
            text(COND, 1161, 182, "BOOST", 25, GOLD, MID, 3, 165);
            text(COND, 1161, 258, boost, 77, CREAM, MID, 0, 168);
            text(COND, 1161, 311, boostUnit, 30, GRAY, MID, 0, 165);
        }
        for (int i = 0; i < aux.length; i++) {
            float x = 683 + (i % 2) * 288, y = 366 + (i / 2) * (track ? 148 : 74);
            if (!track && i >= 2) line(x, y, x + 255, y, 0x33483e, 1.6f);
            Cell a = aux[i];
            if (a.empty) continue;
            if (track) {
                float unitWidth = Math.min(80, width(COND, a.unit, 27, 0));
                icon(a.icon, x + 20, y + 45, 36, GOLD);
                text(COND, x + 52, y + 53, a.caps, 28, GRAY, LEFT, 1, 198);
                text(COND, x + 8, y + 127, a.value, 72, CREAM, LEFT, 0, 229 - unitWidth);
                text(COND, x + 247, y + 125, a.unit, 27, GOLD, RIGHT, 0, 80);
            } else {
                float valueWidth = Math.min(110, width(COND, a.value, 37, 0));
                text(COND, x + 3, y + 45, a.caps, 22, GRAY, LEFT, .6f, 195 - valueWidth);
                text(COND, x + 206, y + 49, a.value, 37, CREAM, RIGHT, 0, 110);
                text(COND, x + 251, y + 47, a.unit, 20, GOLD, RIGHT, 0, 39);
            }
        }
    }

    private void afterglow() {
        text(MONO, 51, 141, perSecond ? "TACH / rev/s" : "TACH / ×1000", 26, 0xff87cd, LEFT, 2.6f, 366);
        float level = rawRpm / 100;
        for (int i = 0; i < 80; i++) {
            boolean hot = i * 100 >= limit;
            float x = 53 + 4.67f * i, height = 42 + 1.39f * i;
            slice(x, height, 3.3f, hot ? 0x772346 : 0x36234f);
            if (level > i) slice(x, height, 3.3f * clamp(level - i),
                    hot ? 0xff434a : i < 50 ? 0x51efe8 : 0xff52bd);
        }
        if (markLimit) {
            float step = limit / 100f, x = 53 + 4.67f * step - .685f, height = 42 + 1.39f * step;
            notch(x - .68f, 315, x + (height + 6) * .17f, 305 - height);
        }
        for (int i = 0; i <= 8; i += 2) {
            text(MONO, 53 + 46.7f * i, 348, rpmScale[i], 25,
                    i * 1000 >= limit ? 0xff7086 : 0xcfbcea, MID, 0, i == 8 ? 43 : 78);
        }
        if (!track || boostVisible) {
            neon(211, 454, track ? boost : rpm, 97, 0xfff8fd, 342);
            text(MONO, 211, 507, track ? boostLabel : rpmUnit, 27, 0x5cf3ea, MID, 2, 328);
        }
        neon(945, track ? 454 : 455, track ? rpm : speed, track ? 151 : 201, 0xfff6ef, 416);
        text(OX, 948, 519, track ? rpmUnit : speedUnit, 38, CYAN, MID, 2, 353);
        selectorText(ITALIC, 627, 446, gear, gear.length() > 1 ? 116 : 140, CYAN, -2, 165);
        text(UIB, 620, 500, kindCaps, 22, PALE, MID, 1.2f, 217);
        if (track || boostVisible) {
            text(ITALIC, 1297, 439, track ? speed : boost, 106, 0xfff7fb, MID, 0, 232);
            text(OXB, 1294, 498, track ? speedUnit : boostLabel, track ? 34 : 26, PINK, MID, 1.7f, 252);
        }
        if (forceVisible) {
            text(MONO, 1683, 136, "G FORCE / 1 G", 24, PINK, MID, 1.5f, 345);
            plot(1683, 278, 112, CYAN, 0x764492, PINK, false);
            for (int i = 0; i < 2; i++) {
                boolean g = "g".equals(i == 0 ? lonUnit : latUnit);
                String value = i == 0 ? (g ? lon : lonWithUnit) : (g ? lat : latWithUnit);
                text(MONO, 1550, 449 + 59 * i, i == 0 ? "LONG" : "LAT", 25, PALE, LEFT, 1.5f, 78);
                text(MONO, 1856, 451 + 59 * i, value, g ? 48 : 36, CYAN, RIGHT, -1, 219);
            }
        }
        float w = 1880f / aux.length;
        for (int i = 0; i < aux.length; i++) {
            Cell a = aux[i];
            if (a.empty) continue;
            float x = 20 + (i + .5f) * w;
            float valueX = x - (track ? 18 : "lb-ft".equals(a.unit) ? 31 : 21);
            float unitX = x + w / 2 - (track ? 46 : 26);
            float unitSize = track ? 30 : 20, unitMax = track ? 100 : 65;
            float unitLeft = unitX - Math.min(unitMax, width(MONO, a.unit, unitSize, 0));
            float room = Math.min(valueX - (x - w / 2 + 11), unitLeft - 7 - valueX);
            text(MONO, x, 601, a.caps, track ? 30 : 22, PINK, MID, track ? 2.3f : 1.2f, w - 36);
            text(OX, valueX, 682, a.value, track ? 76 : a.value.length() > 4 ? 49 : 58,
                    0xfff4fc, MID, -1.5f, room * 2);
            text(MONO, unitX, 679, a.unit, unitSize, CYAN, RIGHT, 0, unitMax);
        }
    }

    private void slice(float x, float height, float w, int rgb) {
        float top = 311 - height, tip = x + height * .17f;
        quad(x, 311, x + w, 311, tip + w, top, tip, top, rgb);
    }

    private void vector() {
        c.save();
        c.clipPath(bankClip);
        bank(-1);
        bank(1);
        c.restore();
        text(ITALIC, 960, 141, perSecond ? rpmUnit : "RPM × 1000", 34, 0xffa586, MID, 3, 380);
        selectorText(ITALIC, 957, 355, gear, gear.length() > 1 ? 121 : 160, 0xfff9ef, -3, 163);
        text(COND, 960, 400, kindCaps, 25, 0xfff7e9, MID, 1, 152);
        text(ITALIC, 629, 451, speed, track ? 170 : 196, INK, MID, -6, 352);
        text(ITALIC, 620, 506, speedUnit, 40, 0xff7857, MID, 2, 317);
        text(ITALIC, 1270, 451, rpm, track ? 150 : 126, INK, MID, -3, 358);
        text(ITALIC, 1270, 506, rpmUnit, 39, 0xff7857, MID, 3, 317);
        if (boostVisible) {
            text(ITALIC, 540, 581, "BOOST", 29, 0xd8d9df, LEFT, 1.6f, 81);
            text(ITALIC, 767, 595, boost, 67, 0xfff9f9, RIGHT, 0, 137);
            text(COND, 791, 591, boostUnit, 31, 0xffa583, LEFT, 0, 72);
            for (int i = 0; i < 30; i++) {
                float x = 531 + i * 10;
                quad(x, 643, x + 9, 616, x + 16, 616, x + 7, 643, rawBoost > i ? 0xff5033 : 0x4e342f);
            }
        }
        if (forceVisible) {
            plot(960, 597, 83, 0xff734e, 0x68433f, 0xff633c, false);
            if (!"g".equals(lonUnit) || !"g".equals(latUnit)) {
                text(COND, 960, 506, "±1 g", 20, 0xff7e62, MID, 0, 120);
            }
            text(ITALIC, 1158, 585, "LONG", 29, 0xd8d9df, LEFT, 1.3f, 69);
            text(ITALIC, 1158, 645, "LAT", 29, 0xd8d9df, LEFT, 1.3f, 69);
            for (int i = 0; i < 2; i++) {
                text(ITALIC, 1348, 590 + i * 60, i == 0 ? lon : lat, 50, INK, RIGHT, -.5f, 119);
                text(COND, 1364, 587 + i * 60, i == 0 ? lonUnit : latUnit, 28, 0xff7e62, LEFT, 0, 70);
            }
        }
        int rows = aux.length / 2;
        for (int i = 0; i < aux.length; i++) {
            Cell a = aux[i];
            if (a.empty) continue;
            float x = i >= rows ? 1540 : 36, y = 96 + (i % rows) * (600f / rows);
            float size = track ? 35 : 30, unitWidth = Math.min(100, width(COND, a.unit, size, 1));
            icon(a.icon, x + 24, y + (track ? 70 : 54), track ? 48 : 38, 0xff7050);
            text(ITALIC, x + 63, y + (track ? 82 : 64), a.caps, track ? 37 : 30,
                    0xd7d7da, LEFT, 1.5f, 273);
            text(ITALIC, x + 2, y + (track ? 226 : 136), a.value,
                    track ? (a.value.length() > 4 ? 98 : 132) : 77, INK, LEFT, -2, 314 - unitWidth);
            text(COND, x + 330, y + (track ? 223 : 132), a.unit, size, 0xff8669, RIGHT, 1, 100);
        }
    }

    private void bank(int side) {
        float level = rawRpm / 200;
        for (int i = 0; i < 40; i++) {
            float a = i / 40f, b = (i + .8f) / 40, h = 45 + 22 * a;
            boolean hot = i * 200 >= limit;
            vane(side, a, b, h, hot ? 0x77151c : 0x29292f);
            if (level > i) vane(side, a, a + (b - a) * clamp(level - i), h,
                    hot ? 0xff2035 : i < 21 ? 0xff432b : i < 30 ? 0xff8b4c : 0xffe1a4);
        }
        // The top rail is continuous: a 100 RPM setting is half a vane, not a whole one.
        float hot = limit / RPM_SCALE;
        float x = 960 + side * (124 + 371 * hot), y = 258 - 101 * hot;
        line(x - side * 7 * .27f, y - 7, 960 + side * (495 - 7 * .27f), 150, 0xff3544, 5);
        line(960 + side * (124 + 57 * .27f), 315, 960 + side * (495 + 79 * .27f), 236, 0x682b24, 2);
        if (markLimit) notch(x - side * 12 * .27f, y - 12, x + side * 3 * .27f, y + 3);
        for (int j = 0; j <= 8; j++) {
            float t = j / 8f;
            text(ITALIC, 960 + side * (115 + 371 * t), 241 - 101 * t, rpmScale[j],
                    perSecond ? 27 : 34, j * 1000 >= limit ? 0xff5b5d : INK, MID, 0, 40);
        }
    }

    private void vane(int side, float a, float b, float h, int rgb) {
        float x = 960 + side * (124 + 371 * a), y = 258 - 101 * a;
        float u = 960 + side * (124 + 371 * b), v = 258 - 101 * b, dx = side * h * .27f;
        quad(x, y, u, v, u + dx, v + h, x + dx, y + h, rgb);
    }

    private void notch(float x, float y, float u, float v) {
        line(x, y, u, v, 0x100e12, 5);
        line(x, y, u, v, 0xfff9ef, 2);
    }
}

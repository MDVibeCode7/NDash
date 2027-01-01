// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;

/** Live layers in the original 1920 x 720 instrument coordinates, including the header. */
final class StudioTouring extends StudioScene {
    private static final int INK = 0xf8fafc, MIST = 0xb3c6d9, BLUE = 0x87d8ff, RED = 0xff4659;
    private static final int LIME = 0xd2ff35, SLATE = 0xbfc6c9;
    private static final int AMBER = 0xffb34d, MINT = 0x7ef3d0, HONEY = 0xffd694;
    private static final float STOCK_RED = 6700, MAX_RPM = 8000;
    private static final float SPLIT_X = 53, PITCH = 22.4f;
    private static final float LADDER_X = 449, STEP = 25.4f;

    private final float hotRpm;
    private final RectF bounds = new RectF();
    private final ApexInk apex;
    private final Path gearCutout;

    StudioTouring(Context context, DashStyle style, boolean track) {
        super(context, style, track);
        hotRpm = Math.max(0, Math.min(MAX_RPM, redline));
        apex = look == InstrumentStyle.APEX ? new ApexInk() : null;
        if (look == InstrumentStyle.NIGHTSHIFT) {
            // The original draws the selector over the bottom two cells in the sixth column.
            gearCutout = new Path();
            bounds.set(586, 367, 770, 474);
            gearCutout.addRoundRect(bounds, 6, 6, Path.Direction.CW);
        } else {
            gearCutout = null;
        }
    }

    @Override void paint() {
        switch (look) {
            case APEX: paintApex(); break;
            case SPLIT: paintSplitline(); break;
            case NIGHTSHIFT: paintNightshift(); break;
            default: break;
        }
    }

    // Reserve the measured unit at the far edge, including room for italic overhang.
    private void cellReading(Cell cell, float left, float right, float y, float unitY,
                             int face, float size, float spacing, int ink,
                             int unitFace, float unitSize, int unitInk) {
        float span = right - left;
        float unitCap = span * .43f;
        float room = span;
        if (!cell.unit.isEmpty()) {
            room -= Math.min(unitCap, width(unitFace, cell.unit, unitSize, 0))
                    + (face == ITALIC ? 11 : 7);
        }
        text(face, left, y, cell.value, size, ink, LEFT, spacing, room);
        text(unitFace, right, unitY, cell.unit, unitSize, unitInk, RIGHT, 0, unitCap);
    }

    // Apex GT ---------------------------------------------------------------

    private final class ApexInk {
        final Matrix transform = new Matrix();
        final LinearGradient dial, turbo, rule;
        final Path outline = new Path(), needle = new Path(), core = new Path();

        ApexInk() {
            int[] ice = { color(0x328bfd), color(0x5bc1ff), color(0xbdf6ff) };
            dial = new LinearGradient(0, 0, 1, 0, ice, null, Shader.TileMode.CLAMP);
            turbo = new LinearGradient(0, 0, 1, 0, ice, null, Shader.TileMode.CLAMP);
            int fade = color(0x67c4ff) & 0xffffff;
            rule = new LinearGradient(841, 474, 1079, 474,
                    new int[] { fade, color(0xbb81dcff), fade }, null, Shader.TileMode.CLAMP);
            outline.moveTo(-10, -260);
            outline.lineTo(-4, -326);
            outline.lineTo(4, -326);
            outline.lineTo(10, -260);
            outline.lineTo(0, -247);
            outline.close();
            needle.moveTo(-8, -259);
            needle.lineTo(-3, -326);
            needle.lineTo(3, -326);
            needle.lineTo(8, -259);
            needle.lineTo(0, -249);
            needle.close();
            core.moveTo(-6, -259);
            core.lineTo(0, -304);
            core.lineTo(6, -259);
            core.lineTo(0, -251);
            core.close();
        }
    }

    private void paintApex() {
        if (boostVisible) apexTurbo();
        boolean longGear = gear.length() > 1;
        selectorText(OX, 489, longGear ? 301 : 311, gear, longGear ? 111 : 139, BLUE, -3, 180);
        text(UIB, 489, 394, kindCaps, 22, MIST, MID, 1.2f, 240);
        if (forceVisible) {
            plot(1719, 266, 136, BLUE, 0x59809f, 0x88e2ff, false);
            text(UIB, 1719, 431, "G FORCE / 1 G", 22, MIST, MID, 1.4f, 290);
            apexAxis(176, "LONG.", lon, lonUnit);
            apexAxis(319, "LAT.", lat, latUnit);
        }
        apexWings();
        apexDial();
    }

    private void apexAxis(float y, String label, String value, String unit) {
        boolean inG = "g".equals(unit);
        text(UIB, 1437, y, label, 24, MIST, MID, 1.8f, 208);
        text(OX, inG ? 1430 : 1414, y + 64, value, 60, INK, MID, -2, inG ? 168 : 156);
        text(UI, 1531, y + 60, unit, 29, BLUE, MID, 0, inG ? 20 : 68);
    }

    private void apexWings() {
        int sideCount = aux.length / 2;
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            if (cell.empty) continue;
            int slot = i % sideCount;
            float x = (i < sideCount ? 35 : 1311) + 143.5f + (slot % 2) * 287;
            float y = 447 + (slot / 2) * 122;
            int length = cell.value.length();
            int size = track ? (length > 4 ? 65 : length > 2 ? 86 : 103) : (length > 4 ? 52 : 58);
            icon(cell.icon, x - 104, y + (track ? 53 : 36), track ? 40 : 30, BLUE);
            text(UI, x - 76, y + (track ? 62 : 44), cell.title, track ? 29 : 25, MIST, LEFT, 0, 206);
            cellReading(cell, x - 117, x + 116, y + (track ? 171 : 104), y + (track ? 171 : 102),
                    OX, size, -1.5f, INK, UI, track ? 26 : 24, BLUE);
        }
    }

    private void apexTurbo() {
        dot(200, 278, 149, 0x081322);
        arc(200, 278, 147, -125, 125, 0x364c63, 2);
        arc(200, 278, 137, -125, 125, 0x304359, 11);
        if (!Float.isNaN(rawBoost)) {
            float last = -125 + 250 * clamp(rawBoost / 30);
            iceSweep(apex.turbo, 200, 278, 137, -125, last, 11);
            tick(200, 278, last, 105, 151, INK, 5);
        }
        for (int i = 0; i <= 30; i++) {
            boolean major = i % 5 == 0;
            tick(200, 278, -125 + 250f * i / 30, major ? 107 : 115, 125,
                    major ? INK : 0x8298b3, major ? 3.2f : 1.75f);
        }
        text(UIB, 200, 235, "BOOST", 23, BLUE, MID, 2.5f, 166);
        text(OX, 200, 310, boost, 82, INK, MID, -3, 198);
        text(UI, 200, 349, boostUnit, 27, MIST, MID, 0, 146);
        text(UI, 86, 393, boostScale[0], 22, MIST, MID, 0, 90);
        text(UI, 314, 393, boostScale[3], 22, MIST, MID, 0, 90);
        text(UI, 200, 425, boostPeakLabel, 23, MIST, MID, 0, 314);
    }

    // Both sweeps start west of -90 degrees. The SVG gradient spans the *lit arc's*
    // horizontal bounds, not the whole face and not the angular distance travelled.
    private void iceSweep(LinearGradient gradient, float x, float y, float r,
                          float start, float end, float thickness) {
        if (end <= start) return;
        float last = px(x, r, end);
        float left = end >= -90 ? x - r : last;
        float right = end >= 90 ? x + r : Math.max(px(x, r, start), last);
        apex.transform.setScale(Math.max(.001f, right - left), 1);
        apex.transform.postTranslate(left, 0);
        gradient.setLocalMatrix(apex.transform);
        bounds.set(x - r, y - r, x + r, y + r);
        stroke(0xffffff, thickness);
        brush.setShader(gradient);
        c.drawArc(bounds, start - 90, end - start, false, brush);
        brush.setShader(null);
    }

    private void apexDial() {
        final float x = 960, y = 359;
        float hot = -128 + 256 * hotRpm / MAX_RPM;
        boolean valid = !Float.isNaN(rawRpm);
        float angle = valid ? -128 + 256 * clamp(rawRpm / MAX_RPM) : -128;
        arc(x, y, 303, -128, 128, 0x233348, 18);
        arc(x, y, 303, hot, 128, 0x762339, 18);
        arc(x, y, 313, hot, 128, RED, 4);
        arc(x, y, 292, hot, 128, 0xff5671, 2.4f);
        if (valid) {
            float coldEnd = Math.min(angle, hot);
            iceSweep(apex.dial, x, y, 303, -128, coldEnd, 18);
            arc(x, y, 313, -128, coldEnd, 0xcff8ff, 3);
            arc(x, y, 303, hot, angle, RED, 18);
        }
        if (hotRpm != STOCK_RED) {
            tick(x, y, hot, 289, 332, 0x060e19, 8);
            tick(x, y, hot, 289, 332, INK, 3);
        }
        for (int i = 0; i <= 80; i++) {
            boolean major = i % 10 == 0, half = i % 5 == 0;
            tick(x, y, -128 + 3.2f * i, major ? 253 : half ? 262 : 274, 287,
                    i * 100 >= hotRpm ? 0xff6375 : major ? INK : 0x96afc7,
                    major ? 5 : half ? 3 : 2);
        }
        for (int i = 0; i <= 8; i++) {
            float a = -128 + 32 * i;
            float cap = perSecond ? (i == 4 ? 90 : i == 3 || i == 5 ? 50 : 38) : 54;
            text(OX, px(x, 225, a), py(y, 225, a) + (perSecond ? 10 : 15), rpmScale[i],
                    perSecond ? 30 : 43, i * 1000 >= hotRpm ? 0xff667d : INK, MID, -1, cap);
        }
        if (valid) {
            c.save();
            c.translate(x, y);
            c.rotate(angle);
            fill(0x060e19);
            c.drawPath(apex.outline, brush);
            stroke(0x060e19, 3);
            c.drawPath(apex.outline, brush);
            fill(0xffffff);
            c.drawPath(apex.needle, brush);
            fill(angle >= hot ? 0xff425b : 0x30b5ff);
            c.drawPath(apex.core, brush);
            c.restore();
        }
        text(UIB, x, 230, perSecond ? rpmUnit : "RPM × 1000", 22, BLUE, MID, 2.4f, 230);
        text(OX, x, track ? 381 : 396, track ? rpm : speed, track ? 119 : 177,
                INK, MID, track ? -4 : -8, track ? 344 : 332);
        text(UI, x, track ? 430 : 446, track ? rpmUnit : speedUnit, track ? 30 : 34, BLUE, MID, 2, 218);
        stroke(0xffffff, 2);
        brush.setShader(apex.rule);
        c.drawLine(841, 474, 1079, 474, brush);
        brush.setShader(null);
        text(OX, x, track ? 558 : 545, track ? speed : rpm, track ? 89 : 66,
                track ? INK : BLUE, MID, -2, 248);
        text(UI, x, track ? 599 : 588, track ? speedUnit : rpmUnit, track ? 28 : 23, MIST, MID, 2, 214);
    }

    // Splitline --------------------------------------------------------------

    private void paintSplitline() {
        splitTach();
        float edge = track ? 365 : 300;
        selectorText(ITALIC, edge / 2 + 5, 471, gear, gear.length() > 1 ? 199 : 233,
                0x111512, -3, edge - 77);
        text(COND, edge / 2 - 10, 514, kindCaps, 27, 0x111512, MID, 2, edge - 76);
        scaleText(ITALIC, track ? 653 : 559, 490, speed, track ? 272 : 256,
                INK, MID, -6, track ? 380 : 324, .83f);
        text(ITALIC, track ? 938 : 828, 483, speedUnit, track ? 44 : 40, LIME, RIGHT, 0, track ? 98 : 92);
        if (track) {
            text(COND, 1382, 307, rpmPeakCaps, 23, 0xa7b3b7, RIGHT, 1, 170);
            text(COND, 1200, 349, perSecond ? "ENGINE rev/s" : "ENGINE RPM", 37, LIME, MID, 2.7f, 308);
            text(ITALIC, 1195, 493, rpm, 164, INK, MID, -3, 376);
        } else {
            text(COND, 937, 349, rpmUnit, 35, SLATE, LEFT, 1.2f, 130);
            text(ITALIC, 1361, 386, rpm, 116, INK, RIGHT, -1, 282);
            text(COND, 937, 381, rpmPeakCaps, 23, 0xa7b3b7, LEFT, 1, 130);
            if (boostVisible) {
                float end = Math.min(1295, 1356 - Math.min(90, width(COND, boostUnit, 39, 0)));
                text(COND, 937, 476, "BOOST", 35, SLATE, LEFT, 1.2f, 148);
                text(ITALIC, end, 498, boost, 96, INK, RIGHT, -1, end - 1095);
                text(COND, 1366, 495, boostUnit, 39, LIME, RIGHT, 0, 90);
                text(COND, 937, 511, boostPeakCaps, 23, 0xa7b3b7, LEFT, 1, 148);
            }
        }
        if (forceVisible) {
            plot(1561, 406, 107, LIME, 0x656e74, LIME, false);
            text(COND, 1775, 322, "G FORCE / 1 g", 27, SLATE, MID, 1.5f, 206);
            splitAxis(390, "LONG", lon, lonUnit);
            splitAxis(478, "LAT", lat, latUnit);
        }
        splitFooter();
    }

    private void splitAxis(float y, String title, String value, String unit) {
        text(COND, 1690, y, title, 25, SLATE, LEFT, 0, 54);
        if (!"g".equals(unit)) text(COND, 1690, y - 21, unit, 20, LIME, LEFT, 0, 54);
        text(ITALIC, 1879, y + 5, value, 58, INK, RIGHT, 0, 130);
    }

    private void splitTach() {
        boolean valid = !Float.isNaN(rawRpm);
        float position = valid ? Math.max(0, Math.min(80, rawRpm / 100)) : 0;
        float limit = hotRpm / 100;
        for (int i = 0; i < 80; i++) {
            float x = SPLIT_X + i * PITCH, top = 189 - 40f * i / 79;
            float lit = clamp(position - i), cold = clamp(limit - i);
            splitSlice(x, top, 0, cold, 0x32383b);
            splitSlice(x, top, cold, 1, 0x86262c);
            splitSlice(x, top, 0, Math.min(lit, cold), LIME);
            splitSlice(x, top, cold, lit, 0xff5662);
        }
        for (int i = 0; i <= 8; i++) {
            float x = SPLIT_X + i * PITCH * 10;
            boolean hot = i * 1000 >= hotRpm;
            text(ITALIC, x + 13, 174 - 5 * i, rpmScale[i], 45, hot ? 0xff5b68 : INK, MID, 0, 106);
            line(x - 3, 251, x - 3, 261, hot ? RED : 0x7b848a, 2.5f);
        }
        float boundary = SPLIT_X + limit * PITCH;
        line(boundary, 256, SPLIT_X + 80 * PITCH, 256, 0xff4854, 5);
        if (hotRpm != STOCK_RED) {
            float top = 189 - 40 * Math.min(limit, 79) / 79;
            line(boundary, 245, boundary + 18, top, 0x111512, 8);
            line(boundary, 245, boundary + 18, top, INK, 3);
        }
        if (valid) {
            float p = SPLIT_X + position * PITCH;
            tri(p - 13, 271, p, 254, p + 13, 271, INK);
        }
    }

    private void splitSlice(float x, float top, float from, float to, int rgb) {
        if (to <= from) return;
        float a = x + (PITCH - 4) * from, b = x + (PITCH - 4) * to;
        quad(a, 245, b, 245, b + 18, top, a + 18, top, rgb);
    }

    private void splitFooter() {
        float w = 1872f / aux.length;
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            if (cell.empty || (track && i == 2 && !boostVisible)) continue;
            float x = 24 + w * i;
            text(COND, x + 21, 590, cell.caps, track ? 33 : 28, SLATE, LEFT, 1.3f, w - (track ? 104 : 38));
            if (track) icon(cell.icon, x + w - 54, 582, 41, LIME);
            int length = cell.value.length();
            int size = track ? 105 : length > 4 ? 64 : length == 4 ? 80 : 91;
            cellReading(cell, x + 15, x + w - 18, 685, 681,
                    ITALIC, size, -1.5f, INK, COND, track ? 42 : 30, LIME);
        }
    }

    // Nightshift '86 ---------------------------------------------------------

    private void paintNightshift() {
        if (boostVisible) nightTurbo();
        nightTach();
        text(MONO, 678, 508, kindCaps, 24, MINT, MID, .5f, 248);
        selectorText(MONO, 676, 456, gear, 103, MINT, -4, 164);
        if (track) {
            segments(1016, 409, rpm, 142, AMBER, 4, 0x302419, 390);
            text(MONO, 1016, 525, rpmUnit, 30, HONEY, MID, 3.5f, 298);
            segments(1342, 398, speed, 95, MINT, 3, 0x1e372b, 224);
            text(MONO, 1342, 494, speedUnit, 29, MINT, MID, 3, 220);
        } else {
            segments(1005, 400, speed, 174, AMBER, 3, 0x302419, 382);
            text(MONO, 1010, 526, speedUnit, 29, HONEY, MID, 3, 298);
            segments(1341, 392, rpm, 81, MINT, 4, 0x1e372b, 230);
            text(MONO, 1341, 489, rpmUnit, 27, MINT, MID, 3.3f, 220);
        }
        if (forceVisible) {
            text(MONO, 1705, 148, "G FORCE / 1 g", 25, MINT, MID, 1.5f, 338);
            plot(1705, 287, 115, MINT, 0x4e927b, AMBER, true);
            text(MONO, 1558, 455, "LONG.", 25, MINT, LEFT, 1.2f, 86);
            text(MONO, 1558, 513, "LAT.", 25, MINT, LEFT, 1.2f, 86);
            text(MONO, 1854, 456, "g".equals(lonUnit) ? lon : lonWithUnit, 43, HONEY, RIGHT, 0, 202);
            text(MONO, 1854, 514, "g".equals(latUnit) ? lat : latWithUnit, 43, HONEY, RIGHT, 0, 202);
        }
        nightFooter();
    }

    private void nightTurbo() {
        text(MONO, 212, 148, "TURBO BOOST", 28, MINT, MID, 2, 330);
        segments(207, 235, boost, 99, AMBER, 0, 0x302419, 330);
        text(MONO, 212, 330, boostUnit, 31, HONEY, MID, 1.3f, 280);
        for (int i = 0; i < 30; i++) {
            float x = 60 + 10.4f * i;
            fill(rawBoost > i ? MINT : 0x233b31);
            bounds.set(x, 367, x + 7.6f, 418);
            c.drawRoundRect(bounds, .4f, .4f, brush);
        }
        for (int i = 0; i < 4; i++) {
            text(MONO, 62 + 103 * i, 451, boostScale[i], 23, MINT, MID, 1, i == 3 ? 52 : 84);
        }
        text(MONO, 209, 513, boostPeakCaps, 26, HONEY, MID, 0, 336);
    }

    private static float ladderTop(float i) {
        float row = i < 6 ? i * 1.48f : i < 13 ? 8.88f + (i - 6) * .84f
                : 14.76f + Math.min(i - 13, 5) * .08f;
        return 454 - row * 17;
    }

    private void nightTach() {
        c.save();
        c.clipPath(gearCutout, Region.Op.DIFFERENCE);
        for (int i = 0; i < 40; i++) {
            float top = ladderTop(i), x = LADDER_X + STEP * i;
            boolean hot = i * 200 >= hotRpm;
            int active = hot ? 0xff5c45 : i < 22 ? MINT : AMBER;
            fill(i * 200 < rawRpm ? active : hot ? 0x713126 : 0x27362e);
            for (int j = 0; j < 5; j++) {
                float y = top + 11 * j;
                bounds.set(x, y, x + 21.3f, y + 8.4f);
                c.drawRoundRect(bounds, 1.8f, 1.8f, brush);
            }
            if (i % 5 == 0) line(x + 2, top - 12, x + 2, top - 2, hot ? 0xff6743 : HONEY, 2.6f);
        }
        nightRedBand();
        c.restore();
        for (int i = 0; i <= 8; i++) {
            text(MONO, LADDER_X + STEP * i * 5 + 2, ladderTop(i * 5) - 21, rpmScale[i],
                    33, i * 1000 >= hotRpm ? 0xff6647 : HONEY, MID, 0, i == 8 ? 78 : 96);
        }
        text(MONO, 454, 139, perSecond ? rpmUnit : "RPM ×1000", 26, MINT, LEFT, 2.8f, 300);
        line(455, 157, 644, 157, 0x34624e, 2);
        line(644, 157, 674, 182, 0x34624e, 2);
        line(956, 284, 1459, 284, 0x3b3830, 2);
    }

    private void nightRedBand() {
        float index = hotRpm / 200;
        float x = LADDER_X + STEP * index, y = ladderTop(index);
        if (hotRpm != STOCK_RED) {
            line(x, y - 3, x, y + 59, 0x0b100e, 8);
            line(x, y - 3, x, y + 59, HONEY, 3);
        }
        // If a saved threshold precedes the shelf, follow the bends below the cells.
        while (index < 18) {
            index = index < 6 ? 6 : index < 13 ? 13 : 18;
            float nx = LADDER_X + STEP * index, ny = ladderTop(index);
            line(x, y + 59, nx, ny + 59, 0xff4f36, 5);
            x = nx;
            y = ny;
        }
        float end = LADDER_X + STEP * 40 - 4;
        if (x < end) line(x, y + 59, end, y + 59, 0xff4f36, 5);
    }

    private void nightFooter() {
        float w = 1856f / aux.length;
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            if (cell.empty) continue;
            float x = 32 + w * i;
            if (track) {
                icon(cell.icon, x + 49, 623, 44, MINT);
                text(MONO, x + 93, 599, cell.caps, 28, MINT, LEFT, 2, w - 118);
                cellReading(cell, x + 88, x + w - 42, 675, 671, MONO, 78, -4, HONEY, MONO, 31, AMBER);
            } else {
                text(MONO, x + 22, 602, cell.caps, 25, MINT, LEFT, .7f, w - 38);
                cellReading(cell, x + 18, x + w - 20, 670, 669,
                        MONO, cell.value.length() > 4 ? 52 : 59, -3, HONEY, MONO, 24, AMBER);
            }
        }
    }
}

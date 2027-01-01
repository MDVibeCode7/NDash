// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Paperwhite, Pulse Lab and Night Flight, in the original 1920 × 720 design coordinates. */
final class StudioData extends StudioScene {
    private static final int BLACK = 0x121513, GREY = 0x48504f, HAIR = 0xabb0ad;
    private static final int ORANGE = 0xff5e28, WARN = 0xb91a11;
    private static final int INK = 0xf8fafc, MUTED = 0xa1b7c2, GRID = 0x30414a;
    private static final int TEAL = 0x4eead2, GOLD = 0xffc163, COBALT = 0x70b6ff;
    private static final int PHOSPHOR = 0xa1ffab, RADAR = 0x5ddc94, GLASS = 0x367c59, COLD = 0xe2ffe8;
    private final Scope velocity, engine, pressure;
    private final Tapes tapes;
    private final boolean markLimit;

    StudioData(Context context, DashStyle style, boolean track) {
        super(context, style, track);
        markLimit = !signature || Math.round(redline) != RpmRedline.DEFAULT_RPM;
        boolean pulse = look == InstrumentStyle.PULSE;
        velocity = pulse ? new Scope(track ? 1 : 0, Metric.SPEED, "SPEED", TEAL, 160) : null;
        engine = pulse ? new Scope(track ? 0 : 1, Metric.RPM, "ENGINE", GOLD, 8000) : null;
        pressure = pulse ? new Scope(2, Metric.BOOST, "BOOST", COBALT, 30) : null;
        tapes = look == InstrumentStyle.FLIGHT ? new Tapes() : null;
    }

    @Override void paint() {
        switch (look) {
            case PAPER: paper(); break;
            case PULSE: pulse(); break;
            case FLIGHT: flight(); break;
        }
    }

    private static boolean present(float v) { return !Float.isNaN(v) && !Float.isInfinite(v); }

    private void paper() {
        if (!signature) dot(826, 253, 112, ORANGE);
        selectorText(GROB, 826, track ? 298 : 301, gear, gear.length() > 1 ? 109 : 138, BLACK, -4, 200);
        text(UIB, 826, 412, kindCaps, 24, BLACK, MID, 1.2f, 262);
        String large = track ? rpm : speed, small = track ? speed : rpm;
        String largeUnit = track ? rpmUnit : speedUnit;
        int n = large.length(), m = small.length();
        float unitX = track ? (n > 3 ? 619 : n > 1 ? 508 : 452) : (n >= 3 ? 612 : n == 2 ? 534 : 457);
        float smallX = m > 4 ? 288 : m == 4 ? 251 : m == 3 ? 218 : m == 2 ? 174 : 150;
        float room = Math.min(550, 2 * (unitX - 304) - width(GRO, largeUnit, 38, -1));
        text(GROB, 292, 346, large, track ? 188 : 267, BLACK, MID, track ? -10 : -13, room);
        text(GRO, unitX, 346, largeUnit, 38, GREY, MID, -1, 140);
        text(GRO, 61, 541, small, 77, BLACK, LEFT, -3, smallX - 69);
        text(GRO, smallX, 539, track ? speedUnit : perSecond ? rpmUnit : "rpm", 32, GREY, LEFT, 0, 180);
        text(MONO, 1000, 536, perSecond ? rpmUnit : "RPM × 1000", 25, GREY, RIGHT, 1.4f, 320);
        paperTach();

        if (boostVisible) {
            text(GRO, 1096, 150, "Turbo boost", 34, GREY, LEFT, 0, 290);
            text(GRO, 1094, 263, boost, 110, BLACK, LEFT, -5, 276 - width(GRO, boostUnit, 31, 0));
            text(GRO, 1380, 262, boostUnit, 31, GREY, RIGHT, 0, 80);
            if (present(rawBoost)) box(1100, 298, 277 * clamp(rawBoost / 30), 8, ORANGE);
        }
        if (forceVisible) {
            plot(1564, 218, 99, BLACK, 0x7f8682, ORANGE, false);
            paperForce(159, "Long.", lon, lonUnit);
            paperForce(257, "Lateral", lat, latUnit);
        }
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            float x = 1096 + 421 * (i % 2), y = 345 + (track ? 167 : 84) * (i / 2);
            if (i >= 2) line(x, y, x + 361, y, HAIR, 1.7f);
            if (cell.empty) continue;
            if (track) {
                text(GRO, x, y + 48, cell.title, 30, GREY, LEFT, 0, 361);
                text(GRO, x - 3, y + 132, cell.value, 78, BLACK, LEFT, -3, 256);
                text(GRO, x + 360, y + 129, cell.unit, 30, GREY, RIGHT, 0, 98);
            } else {
                float nameWidth = 286 - Math.min(154, width(GROB, cell.value, 44, -1.9f));
                text(GRO, x, y + 51, cell.title, 27, GREY, LEFT, -.5f, nameWidth);
                text(GROB, x + 296, y + 55, cell.value, 44, BLACK, RIGHT, -1.9f, 154);
                text(GRO, x + 361, y + 53, cell.unit, 23, GREY, RIGHT, 0, 58);
            }
        }
    }

    private void paperForce(float y, String label, String value, String unit) {
        boolean g = "g".equals(unit);
        text(GRO, 1712, y, label, 26, GREY, LEFT, 0, g ? 155 : 94);
        text(GRO, 1709, y + 47, value, 49, BLACK, LEFT, -2, g ? 139 : 164);
        text(GRO, 1873, g ? y + 43 : y, unit, g ? 26 : 23, GREY, RIGHT, 0, g ? 19 : 60);
    }

    private void paperTach() {
        float hot = 942 * clamp(redline / 8000), boundary = 61 + hot;
        box(boundary, 567, 942 - hot, 15, 0xedb8ab);
        if (present(rawRpm)) {
            float lit = 942 * clamp(rawRpm / 8000);
            box(61, 567, Math.min(lit, hot), 15, BLACK);
            if (lit > hot) box(boundary, 567, lit - hot, 15, WARN);
            line(61 + lit, 552, 61 + lit, 592, ORANGE, 7);
        }
        if (markLimit) tri(boundary - 8, 553, boundary + 8, 553, boundary, 565, WARN);
        for (int i = 0; i <= 80; i++) {
            float x = 61 + 942 * i / 80f;
            int ink = i * 100 >= Math.round(redline) ? WARN : BLACK;
            boolean major = i % 10 == 0;
            line(x, 595, x, 595 + (major ? 29 : i % 5 == 0 ? 18 : 9), ink, major ? 4 : 1.8f);
            if (major) text(GRO, x, 670, rpmScale[i / 10], 36, ink, MID, 0, 94);
        }
    }

    private void pulse() {
        velocity.draw(speed, speedUnit, rawSpeed);
        engine.draw(rpm, perSecond ? rpmUnit : "rpm", rawRpm);
        if (boostVisible) pressure.draw(boost, boostUnit, rawBoost);
        if (history != null) timeAxis(history.windowMs);
        selectorText(GROB, 1339, 253, gear, gear.length() > 1 ? 111 : 151, TEAL, -4, 220);
        text(MONO, 1339, 307, kindCaps, 24, MUTED, MID, 1, 230);
        if (forceVisible) {
            plot(1605, 218, 102, TEAL, 0x45666e, TEAL, false);
            text(MONO, 1750, 146, "G FORCE", 22, MUTED, LEFT, 1.5f, 135);
            pulseForce(199, "LONG", lon, lonUnit);
            pulseForce(274, "LAT", lat, latUnit);
        }
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            float x = 1235 + 342 * (i % 2), y = 365 + (track ? 159 : 79) * (i / 2);
            if (i >= 2) line(x, y, x + 298, y, GRID, 1.5f);
            if (cell.empty) continue;
            if (track) {
                text(MONO, x, y + 47, cell.caps, 26, MUTED, LEFT, .6f, 298);
                text(GRO, x, y + 127, cell.value, 73, INK, LEFT, -3, 208);
                text(MONO, x + 298, y + 123, cell.unit, 24, TEAL, RIGHT, 0, 82);
            } else {
                float nameWidth = 227 - Math.min(129, width(GRO, cell.value, 40, -1.7f));
                text(COND, x, y + 49, cell.caps, 24, MUTED, LEFT, .6f, nameWidth);
                text(GRO, x + 236, y + 52, cell.value, 40, INK, RIGHT, -1.7f, 129);
                text(MONO, x + 303, y + 50, cell.unit, 19, TEAL, RIGHT, 0, 60);
            }
        }
    }

    private void pulseForce(float y, String label, String value, String unit) {
        text(MONO, 1751, y, label, 21, MUTED, LEFT, 0, 55);
        if (!"g".equals(unit)) text(MONO, 1872, y, unit, 21, MUTED, RIGHT, 0, 60);
        text(MONO, 1872, y + 36, value, 40, INK, RIGHT, -1.2f, 140);
    }

    // Negative age, not replay time. The 20 s history labels every third grid line;
    // the longer graph presets label every other line, with zero always at the right.
    private static final int[] STEPS = {1, 2, 5, 10, 20, 50, 100, 150, 300};
    private static final String[][] AGES = new String[STEPS.length][7];
    static {
        for (int i = 0; i < STEPS.length; i++) {
            AGES[i][0] = "0 s";
            for (int j = 1; j <= 6; j++) AGES[i][j] = "−" + (STEPS[i] * j) + " s";
        }
    }

    private void timeAxis(int span) {
        if (span <= 0) return;
        int scale = 0;
        while (scale + 1 < STEPS.length && STEPS[scale] * 6000 < span) scale++;
        for (int i = 0; i <= 6; i++) {
            int age = STEPS[scale] * 1000 * i;
            if (age > span) break;
            text(MONO, 1140 - 780f * age / span, 677, AGES[scale][i], 22, MUTED, MID, 0, 105);
        }
    }

    private final class Scope {
        private final Metric metric;
        private final String label;
        private final int ink;
        private final float top, bottom, maximum;
        private final Path trace = new Path(), area = new Path();
        private final LinearGradient fade;
        private final Matrix stretch = new Matrix();

        Scope(int row, Metric metric, String label, int ink, float maximum) {
            this.metric = metric;
            this.label = label;
            this.ink = ink;
            this.maximum = maximum;
            top = 125 + row * 174;
            bottom = top + 148;
            int rgb = color(ink) & 0xffffff;
            fade = new LinearGradient(0, 0, 0, 1, 0x46000000 | rgb, 0x04000000 | rgb, Shader.TileMode.CLAMP);
        }

        private float x(long at) { return 1140 - 780f * (now - at) / history.windowMs; }
        private float y(float value) { return bottom - 4 - 140 * clamp(value / maximum); }

        void draw(String number, String unit, float current) {
            text(MONO, 43, top + 44, label, 26, ink, LEFT, 1.4f, 270);
            float room = 273 - width(MONO, unit, 28, 0);
            text(GROB, 40, top + 124, number, number.length() >= 5 ? 74 : 89, INK, LEFT, -3, room);
            text(MONO, 323, top + 121, unit, 28, MUTED, RIGHT, 0, 112);
            if (metric == Metric.RPM) {
                float limit = y(redline);
                for (int x = 360; x < 1140; x += 15) line(x, limit, x + 8, limit, 0xde4651, 1.6f);
                if (markLimit) tri(343, limit - 6, 358, limit, 343, limit + 6, 0xde4651);
            }
            if (history != null && history.windowMs > 0) samples();
            // The latest live frame can be newer than the last sample. Never extend a stale run to it.
            if (present(current)) {
                float cy = y(current);
                line(1140, top - 4, 1140, bottom + 4, 0xdffafa, 2.3f);
                dot(1140, cy, 10, ink);
                ring(1140, cy, 10, 0x101920, 4);
                dot(1140, cy, 3, 0xffffff);
            }
        }

        // Limit each continuous run to ordered column extrema plus its exact endpoints.
        // A missing value or a timestamp break closes both the stroke and its own shaded area,
        // even when readings on either side of the gap land in the same pixel column.
        private void samples() {
            int end = history.upperBound(now);
            long previous = 0, tolerance = Math.max(Timeline.BREAK_MS, 2L * history.intervalMs);
            int first = -1, column = -1, low = -1, high = -1;
            float min = 0, max = 0, peak = 0;
            for (int i = history.lowerBound(now - history.windowMs); i <= end; i++) {
                long at = i < end ? history.timeAt(i) : now;
                float value = i < end ? history.valueAt(i, metric) : Float.NaN;
                boolean data = present(value);
                boolean gap = !data || at - previous > tolerance;
                int next = data ? Math.round(x(at)) : -1;
                if (first >= 0 && (gap || next != column)) {
                    int a = Math.min(low, high), b = Math.max(low, high);
                    if (a > first) append(a);
                    if (b != a) append(b);
                    if (gap) {
                        if (i - 1 > b) append(i - 1);
                        finish(first, i - 1, peak);
                        first = -1;
                    }
                    low = high = -1;
                }
                if (!data) continue;
                if (first < 0) {
                    first = i;
                    peak = value;
                    trace.rewind();
                    trace.moveTo(x(at), y(value));
                }
                if (low < 0 || value < min) { low = i; min = value; }
                if (high < 0 || value > max) { high = i; max = value; }
                peak = Math.max(peak, value);
                column = next;
                previous = at;
            }
        }

        private void append(int i) {
            trace.lineTo(x(history.timeAt(i)), y(history.valueAt(i, metric)));
        }

        private void finish(int first, int last, float peak) {
            float start = x(history.timeAt(first)), crest = y(peak);
            if (first == last) {
                dot(start, crest, 2.35f, ink);
                return;
            }
            area.rewind();
            area.addPath(trace);
            area.lineTo(x(history.timeAt(last)), bottom);
            area.lineTo(start, bottom);
            area.close();
            stretch.setScale(1, bottom - crest);
            stretch.postTranslate(0, crest);
            fade.setLocalMatrix(stretch);
            fill(ink);
            brush.setShader(fade);
            c.drawPath(area, brush);
            stroke(ink, 4.7f);
            Paint.Join join = brush.getStrokeJoin();
            brush.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(trace, brush);
            brush.setStrokeJoin(join);
        }
    }

    private void flight() {
        tape(true, rawRpm, rpm);
        if (boostVisible) tape(false, rawBoost, boost);
        text(MONO, 642, 131, "L", 23, RADAR, MID, 0, 34);
        text(MONO, 1278, 131, "R", 23, RADAR, MID, 0, 34);
        if (style.steeringDirection != 0 && present(rawSteer)) {
            float x = 960 + 3.2f * style.steeringDirection * Math.max(-90, Math.min(90, rawSteer));
            tri(x, 135, x - 11, 154, x + 11, 154, PHOSPHOR);
        }
        text(MONO, 960, 192, steerLabel, 26, RADAR, MID, 1.2f, 532);
        text(OX, 960, 395, speed, track ? 229 : 206, COLD, MID, -7, 450);
        text(MONO, 960, 453, speedUnit, 35, PHOSPHOR, MID, 2, 260);
        selectorText(MONO, 717, 612, gear, track ? 112 : 98, PHOSPHOR, -5, 231);
        text(MONO, 717, 666, kindCaps, 23, RADAR, MID, 1.4f, 243);
        if (forceVisible) {
            plot(960, 579, 97, PHOSPHOR, GLASS, COLD, false);
            text(MONO, 1110, 547, "LONG", 22, RADAR, LEFT, 1.5f, 61);
            text(MONO, 1110, 628, "LAT", 22, RADAR, LEFT, 1.5f, 61);
            text(MONO, 1326, 554, lonWithUnit, 33, COLD, RIGHT, -1, 148);
            text(MONO, 1326, 635, latWithUnit, 33, COLD, RIGHT, -1, 148);
        }
        int rows = aux.length / 2;
        for (int i = 0; i < aux.length; i++) {
            Cell cell = aux[i];
            if (cell.empty) continue;
            float x = i >= rows ? 1786 : 134, y = 119 + (i % rows) * (track ? 271 : 141);
            text(MONO, x, y + (track ? 59 : 31), cell.caps, track ? 23 : 21, RADAR, MID, 1.1f, 220);
            int size = track ? (cell.value.length() > 4 ? 60 : 82) : 51;
            text(MONO, x, y + (track ? 165 : 86), cell.value, size, PHOSPHOR, MID, -1.1f, 234);
            text(MONO, x, y + (track ? 215 : 121), cell.unit, track ? 30 : 22, RADAR, MID, 0, 202);
        }
    }

    /** Tick positions stay in physical units; only the printed graduations are converted. */
    private static final class Tapes {
        static final String[] THOUSANDS = new String[17], RPS = new String[17];
        static final String[] PSI = new String[31], KPA = new String[31], BAR = new String[31];
        static {
            for (int i = 0; i < THOUSANDS.length; i++) {
                THOUSANDS[i] = (i / 2) + (i % 2 == 0 ? ".0" : ".5");
                RPS[i] = Unit.RPS.display(i * 500);
            }
            for (int i = 0; i < PSI.length; i++) {
                PSI[i] = Integer.toString(i);
                KPA[i] = Unit.KPA.display(i);
                BAR[i] = Unit.BAR.display(i);
            }
        }
        final Path left = pointer(378, 1), right = pointer(1542, -1);

        private static Path pointer(int x, int dir) {
            Path p = new Path();
            p.moveTo(x, 378);
            p.lineTo(x + dir * 38, 330);
            p.lineTo(x + dir * 248, 330);
            p.lineTo(x + dir * 248, 426);
            p.lineTo(x + dir * 38, 426);
            p.close();
            return p;
        }
    }

    private void tape(boolean left, float reading, String number) {
        int x = left ? 378 : 1542, dir = left ? 1 : -1;
        if (present(reading)) {
            int count = left ? 80 : 120, stride = left ? 5 : 4;
            float step = left ? 100 : .25f, gap = left ? 11.9f : 11.6f;
            String[] labels = left ? (perSecond ? Tapes.RPS : Tapes.THOUSANDS)
                    : Unit.KPA.label.equals(boostUnit) ? Tapes.KPA : Unit.BAR.label.equals(boostUnit) ? Tapes.BAR : Tapes.PSI;
            c.save();
            c.clipRect(x - 110, 171, x + 110, 585);
            for (int i = 0; i <= count; i++) {
                float y = 378 + (reading - i * step) * gap / step;
                if (y < 143 || y > 613) continue;
                boolean major = i % stride == 0, hot = left && i * step >= Math.round(redline);
                int ink = hot ? 0xff8c63 : major ? PHOSPHOR : RADAR;
                line(x, y, x - dir * (major ? 31 : 14), y, ink, major ? 3 : 2);
                if (major && y > 181 && y < 576) {
                    text(MONO, x - dir * 42, y + 9, labels[i / stride], 28, ink, left ? RIGHT : LEFT, 0, 66);
                }
            }
            if (left && markLimit) {
                float y = 378 + (reading - redline) * gap / step;
                tri(x - 3, y - 5, x - 3, y + 5, x - 18, y, 0xff8c63);
            }
            c.restore();
            Path pointer = left ? tapes.left : tapes.right;
            fill(0x0a2015);
            c.drawPath(pointer, brush);
            stroke(left && reading >= redline ? 0xff936e : PHOSPHOR, 3);
            c.drawPath(pointer, brush);
        }
        text(MONO, x + dir * 137, 399, number, 63, COLD, MID, -2, 196);
        text(MONO, x + dir * 140, 298, left ? (perSecond ? "ENGINE" : "RPM") : "BOOST", 27, RADAR, MID, 2.4f, 219);
        text(MONO, x + dir * 140, 477, left ? (perSecond ? rpmUnit : "× 1000") : boostUnit, 27, RADAR, MID, 1.2f, 219);
    }
}

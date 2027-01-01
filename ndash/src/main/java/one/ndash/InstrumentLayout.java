// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

/** Shared by the actual instruments and the Settings photograph. Edges in thousandths
 * of the available viewport, not dp. Only the bodies reflow: tabs and gestures stay native. */
final class InstrumentLayout {
    static final int RPM = 0, SPEED = 1, GEAR = 2, CENTRE = 3, FEATURE = 4, FIRST = 5, PEAKS = 13;
    private final int[][] cells;
    private final boolean track;

    static int[][] slots(InstrumentStyle style, boolean track) {
        return new InstrumentLayout(style, track).cells;
    }

    private InstrumentLayout(InstrumentStyle style, boolean track) {
        this.track = track;
        cells = new int[track ? 9 : 14][4];
        switch (style) {
            case TWIN:
                put(RPM, 0, 0, 300, 1000);
                put(SPEED, 700, 0, 1000, 1000);
                put(GEAR, 300, 0, 410, 370);
                put(CENTRE, 410, 0, 565, 370);
                featured(565, 0, 700, 370);
                tiles(300, 370, 700, 1000, 2);
                break;
            case APEX:
                put(SPEED, 315, 0, 685, 600);
                put(RPM, 315, 600, 685, 1000);
                put(GEAR, 190, 0, 315, 560);
                put(CENTRE, 685, 0, 1000, 560);
                featured(0, 0, 190, 560);
                banks(315, 560);
                break;
            case FLIGHT:
            case VECTOR:
                banks(165, 0);
                if (style == InstrumentStyle.FLIGHT) {
                    put(RPM, 165, 0, 365, 1000);
                    put(SPEED, 365, 0, 635, 580);
                    put(GEAR, 365, 580, 475, 1000);
                    put(CENTRE, 475, 580, 635, 1000);
                    featured(635, 0, 835, 1000);
                } else {
                    put(RPM, 165, 0, 835, 360);
                    put(SPEED, 165, 360, 505, 735);
                    put(GEAR, 505, 360, 835, 735);
                    featured(165, 735, 525, 1000);
                    put(CENTRE, 525, 735, 835, 1000);
                }
                break;
            case SPLIT:
            case PIT:
                put(RPM, 0, 0, 1000, style == InstrumentStyle.PIT ? 265 : 320);
                int y = cells[RPM][3];
                put(GEAR, 0, y, 155, 730);
                put(SPEED, 155, y, 550, 730);
                featured(550, y, 770, 730);
                put(CENTRE, 770, y, 1000, 730);
                tiles(0, 730, 1000, 1000, track ? 4 : 8);
                break;
            case PAPER:
            case PULSE:
                int a = track ? RPM : SPEED, b = track ? SPEED : RPM;
                if (style == InstrumentStyle.PULSE) {
                    put(a, 0, 0, 550, 335);
                    put(b, 0, 335, 550, 670);
                    featured(0, 670, 550, 1000);
                    put(GEAR, 550, 0, 710, 380);
                    put(CENTRE, 710, 0, 1000, 380);
                } else {
                    put(a, 0, 0, 355, 570);
                    put(GEAR, 355, 0, 550, 570);
                    put(b, 0, 570, 550, 1000);
                    featured(550, 0, 770, 380);
                    put(CENTRE, 770, 0, 1000, 380);
                }
                tiles(550, 380, 1000, 1000, 2);
                break;
            case GLOW:
            case ATTACK:
                put(RPM, 0, 0, 235, 730);
                put(GEAR, 235, 0, 365, 730);
                put(SPEED, 365, 0, 790, 730);
                featured(790, 0, 1000, 395);
                put(CENTRE, 790, 395, 1000, 730);
                tiles(0, 730, 1000, 1000, track ? 4 : 8);
                break;
            case NIGHTSHIFT:
            case ENDURANCE:
                featured(0, 0, 205, 740);
                put(RPM, 205, 0, 795, 330);
                put(GEAR, 205, 330, 357, 740);
                put(SPEED, 357, 330, 795, 740);
                put(CENTRE, 795, 0, 1000, 740);
                tiles(0, 740, 1000, 1000, track ? 4 : 8);
                break;
            default: // Classic, small landscape. Two rows of four like the wide version.
                put(RPM, 0, 0, 265, 555);
                put(GEAR, 265, 0, 390, 555);
                put(SPEED, 390, 0, 635, 555);
                put(CENTRE, 635, 0, 818, 555);
                featured(818, 0, 1000, 555);
                tiles(0, 555, 1000, 1000, 4);
        }
    }

    private void featured(int x, int y, int r, int b) {
        int split = b - Math.max(125, (b - y) / 4);
        if (!track && b - y < 300) {
            put(FEATURE, x, y, r - 110, b);
            put(PEAKS, r - 110, y, r, b);
        } else {
            put(FEATURE, x, y, r, track ? b : split);
            if (!track) put(PEAKS, x, split, r, b);
        }
    }

    private void banks(int w, int top) {
        int n = track ? 2 : 4, cols = top == 0 ? 1 : 2;
        tilesHalf(FIRST, 0, top, w, 1000, n, cols);
        tilesHalf(FIRST + n, 1000 - w, top, 1000, 1000, n, cols);
    }

    private void tiles(int l, int t, int r, int b, int columns) {
        tilesHalf(FIRST, l, t, r, b, track ? 4 : 8, columns);
    }

    private void tilesHalf(int offset, int l, int t, int r, int b, int count, int columns) {
        int rows = count / columns;
        for (int i = 0; i < count; i++) {
            int x = i % columns, y = i / columns;
            put(offset + i, l + (r - l) * x / columns, t + (b - t) * y / rows,
                    l + (r - l) * (x + 1) / columns, t + (b - t) * (y + 1) / rows);
        }
    }

    private void put(int slot, int l, int t, int r, int b) {
        int[] box = cells[slot];
        box[0] = l; box[1] = t; box[2] = r; box[3] = b;
    }
}

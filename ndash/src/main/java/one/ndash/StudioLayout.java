// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import static one.ndash.InstrumentLayout.*;

/** Touch and accessibility bounds in the same 1920 x 720 coordinates as the instruments.
 * Slots 0..4 remain RPM, speed, selector, G and boost even when the artwork swaps them. */
final class StudioLayout {
    static int[][] targets(InstrumentStyle style, boolean track) {
        int n = track ? 4 : DashboardLayout.SLOTS;
        int[][] r = new int[FIRST + n + (track ? 0 : 1)][];
        if (!track) r[PEAKS] = rect(1260, 2, 1500, 78);
        switch (style) {
            case APEX:
                r[track ? RPM : SPEED] = rect(621, 92, 1299, 472);
                r[track ? SPEED : RPM] = rect(621, 472, 1299, 720);
                r[GEAR] = rect(367, 124, 612, 426);
                r[CENTRE] = rect(1310, 96, 1895, 447);
                r[FEATURE] = rect(33, 96, 367, 447);
                if (!track) r[PEAKS] = rect(1334, 3, 1536, 86);
                for (int i = 0; i < n; ++i) {
                    int x = (i < n/2 ? 35 : 1311) + (i % 2) * 287;
                    int h = track ? 244 : 122, y = 447 + i % (n/2) / 2 * h;
                    r[FIRST+i] = rect(x, y, x+287, y+h);
                }
                break;
            case SPLIT:
                r[GEAR] = rect(0, 274, track ? 365 : 300, 534);
                r[SPEED] = rect(r[GEAR][2], 274, track ? 991 : 886, 534);
                r[RPM] = rect(r[SPEED][2], 274, 1402, track ? 534 : 408);
                r[CENTRE] = rect(1410, 287, 1900, 528);
                footer(r, n, 24, 543);
                if (track) {
                    r[FEATURE] = r[FIRST+2];
                    r[FIRST+2] = rect(1000, 274, 1398, 352);
                    r[RPM][1] = 352;
                } else r[FEATURE] = rect(909, 408, 1390, 531);
                break;
            case NIGHTSHIFT:
                r[FEATURE] = rect(36, 108, 418, 535);
                r[GEAR] = rect(552, 350, 804, 535);
                r[track ? RPM : SPEED] = rect(804, 286, 1230, 538);
                r[track ? SPEED : RPM] = rect(1230, 286, 1478, 538);
                r[CENTRE] = rect(1518, 103, 1887, 535);
                footer(r, n, 32, 550);
                break;
            case TWIN:
                r[RPM] = rect(12, 93, 645, 710);
                r[SPEED] = rect(1275, 93, 1908, 710);
                r[GEAR] = rect(667, 129, 854, 353);
                r[CENTRE] = rect(854, 129, 1066, 353);
                r[FEATURE] = rect(1066, 129, 1254, 353);
                grid(r, n, 672, 366, 288, track ? 148 : 74);
                break;
            case GLOW:
                r[track ? RPM : SPEED] = rect(748, 286, 1153, 542);
                r[track ? FEATURE : RPM] = rect(15, 313, 439, 542);
                r[track ? SPEED : FEATURE] = rect(1153, 309, 1466, 542);
                r[GEAR] = rect(487, 306, 748, 535);
                r[CENTRE] = rect(1495, 87, 1903, 533);
                footer(r, n, 20, 552);
                break;
            case VECTOR:
                r[SPEED] = rect(443, 253, 824, 525);
                r[RPM] = rect(1096, 253, 1477, 525);
                r[GEAR] = rect(824, 181, 1096, 471);
                r[FEATURE] = rect(508, 533, 850, 664);
                r[CENTRE] = rect(864, 526, 1415, 672);
                columns(r, n, 25, 96, 360, 600 / (n/2));
                break;
            case PAPER:
                r[track ? RPM : SPEED] = rect(39, 96, 694, 449);
                r[track ? SPEED : RPM] = rect(39, 460, 1019, track ? 558 : 690);
                r[GEAR] = rect(694, 96, 1000, 449);
                r[FEATURE] = rect(1081, 105, 1416, 327);
                r[CENTRE] = rect(1420, 105, 1890, 327);
                grid(r, n, 1074, 345, 419, track ? 167 : 84);
                break;
            case PULSE:
                r[track ? RPM : SPEED] = rect(28, 118, 1172, 286);
                r[track ? SPEED : RPM] = rect(28, 286, 1172, 460);
                r[FEATURE] = rect(28, 460, 1172, 638);
                r[GEAR] = rect(1217, 105, 1467, 340);
                r[CENTRE] = rect(1472, 105, 1896, 340);
                grid(r, n, 1219, 365, 343, track ? 159 : 79);
                break;
            case FLIGHT:
                r[RPM] = rect(265, 152, 639, 482);
                r[SPEED] = rect(652, 208, 1268, 470);
                r[GEAR] = rect(585, 483, 848, 686);
                r[FEATURE] = rect(1281, 152, 1655, 475);
                r[CENTRE] = rect(850, 480, 1335, 687);
                columns(r, n, 21, 112, 225, track ? 271 : 141);
                break;
            default: throw new IllegalArgumentException(style.name());
        }
        return r;
    }

    private static void grid(int[][] r, int n, int left, int top, int width, int height) {
        for (int i = 0; i < n; ++i) {
            int x = left + (i%2) * width, y = top + (i/2) * height;
            r[FIRST+i] = rect(x,y,x+width,y+height);
        }
    }

    private static void columns(int[][] r, int n, int inset, int top, int width, int height) {
        for (int i = 0; i < n; ++i) {
            int x = i < n/2 ? inset : 1920 - inset - width, y = top + i % (n/2) * height;
            r[FIRST+i] = rect(x,y,x+width,y+height);
        }
    }

    private static void footer(int[][] r, int n, int inset, int top) {
        int width = (1920 - 2*inset) / n;
        for (int i = 0; i < n; ++i) r[FIRST+i] = rect(inset+i*width, top, inset+(i+1)*width, 710);
    }

    private static int[] rect(int x, int y, int right, int bottom) { return new int[]{x,y,right,bottom}; }
    private StudioLayout() { }
}

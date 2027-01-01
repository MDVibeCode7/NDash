// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.graphics.Path;
import one.ndash.PerformanceTelemetry.Metric;

/** Original 32-unit line art, with SVG arcs converted to cubic Beziers for API 19. */
final class StudioIcons {
    private static final Path[] ICONS = create();

    static int index(Metric metric, boolean peak) {
        if (peak) return 2;
        switch (metric) {
            case OIL_TEMP: return 0;
            case COOLANT_TEMP: return 1;
            case STEERING_ANGLE: return 3;
            case PEDAL_INPUT: return 4;
            case BRAKE_INPUT: return 5;
            case POWER: return 6;
            case TORQUE: return 7;
            case BOOST: return 8;
            default: return 9;
        }
    }

    static Path get(int index) { return ICONS[index]; }

    private static Path[] create() {
        Path[] icons = new Path[11];
        Path p;
        p = icons[0] = new Path(); // oil
        p.moveTo(2, 13);
        p.lineTo(7, 13);
        p.lineTo(11, 17);
        p.lineTo(19, 17);
        p.lineTo(28, 11);
        p.lineTo(30, 14);
        p.lineTo(22, 20);
        p.lineTo(19, 25);
        p.lineTo(7, 25);
        p.lineTo(2, 17);
        p.lineTo(2, 13);
        p.close();
        p.moveTo(14, 17);
        p.lineTo(14, 10);
        p.moveTo(9, 10);
        p.lineTo(19, 10);
        p.moveTo(27, 23);
        p.quadTo(29, 18, 31, 23);
        p.cubicTo(31, 24.105f, 30.105f, 25, 29, 25);
        p.cubicTo(27.895f, 25, 27, 24.105f, 27, 23);
        p.close();
        p = icons[1] = new Path(); // temp
        p.moveTo(13, 20);
        p.lineTo(13, 6);
        p.cubicTo(13, 4.343f, 14.343f, 3, 16, 3);
        p.cubicTo(17.657f, 3, 19, 4.343f, 19, 5);
        p.lineTo(19, 20);
        p.moveTo(19, 8);
        p.lineTo(24, 8);
        p.moveTo(19, 13);
        p.lineTo(23, 13);
        p.moveTo(3, 22);
        p.quadTo(6, 19, 10, 22);
        p.quadTo(14, 25, 17, 22);
        p.quadTo(20, 19, 24, 22);
        p.quadTo(28, 25, 31, 22);
        p.moveTo(3, 28);
        p.quadTo(6, 25, 10, 28);
        p.quadTo(14, 31, 17, 28);
        p.quadTo(20, 25, 24, 28);
        p.quadTo(28, 31, 31, 28);
        p = icons[2] = new Path(); // peak
        p.moveTo(3, 24);
        p.lineTo(12, 15);
        p.lineTo(17, 19);
        p.lineTo(29, 7);
        p.lineTo(20, 7);
        p.moveTo(29, 7);
        p.lineTo(29, 16);
        p = icons[3] = new Path(); // wheel
        p.moveTo(30, 16);
        p.cubicTo(30, 23.732f, 23.732f, 30, 16, 30);
        p.cubicTo(8.268f, 30, 2, 23.732f, 1, 16);
        p.cubicTo(1, 8.268f, 8.268f, 2, 15, 1);
        p.cubicTo(23.732f, 1, 30, 8.268f, 30, 15);
        p.moveTo(3, 13);
        p.quadTo(16, 8, 29, 13);
        p.moveTo(3, 15);
        p.quadTo(13, 16, 14, 29);
        p.moveTo(29, 15);
        p.quadTo(19, 16, 18, 29);
        p.moveTo(18, 15);
        p.cubicTo(18, 16.105f, 17.105f, 17, 16, 17);
        p.cubicTo(14.895f, 17, 14, 16.105f, 14, 15);
        p.cubicTo(14, 13.895f, 14.895f, 13, 16, 13);
        p.cubicTo(17.105f, 13, 18, 13.895f, 18, 15);
        p = icons[4] = new Path(); // pedal
        p.moveTo(14, 4);
        p.lineTo(23, 4);
        p.lineTo(20, 28);
        p.lineTo(7, 28);
        p.lineTo(14, 4);
        p.close();
        p.moveTo(17, 9);
        p.lineTo(13, 22);
        p.moveTo(26, 14);
        p.lineTo(29, 17);
        p.lineTo(25, 20);
        p = icons[5] = new Path(); // brake
        p.moveTo(26, 16);
        p.cubicTo(26, 21.523f, 21.523f, 26, 16, 26);
        p.cubicTo(10.477f, 26, 6, 21.523f, 6, 16);
        p.cubicTo(6, 10.477f, 10.477f, 6, 15, 6);
        p.cubicTo(21.523f, 6, 26, 10.477f, 26, 15);
        p.moveTo(5, 7);
        p.quadTo(-2, 16, 5, 25);
        p.moveTo(27, 7);
        p.quadTo(34, 16, 27, 25);
        p.moveTo(16, 10);
        p.lineTo(16, 17);
        p.moveTo(16, 21);
        p.lineTo(16, 22);
        p = icons[6] = new Path(); // power
        p.moveTo(4, 25);
        p.cubicTo(0.469f, 19.124f, 1.712f, 11.554f, 6.939f, 7.117f);
        p.cubicTo(12.165f, 2.680f, 19.835f, 2.680f, 25.061f, 7.117f);
        p.cubicTo(30.288f, 11.554f, 31.531f, 19.124f, 28, 24);
        p.lineTo(4, 25);
        p.close();
        p.moveTo(16, 21);
        p.lineTo(23, 10);
        p.moveTo(7, 16);
        p.lineTo(8, 16);
        p.moveTo(16, 6);
        p.lineTo(16, 8);
        p = icons[7] = new Path(); // torque
        p.moveTo(6, 23);
        p.cubicTo(2.795f, 18.234f, 3.416f, 11.865f, 7.482f, 7.808f);
        p.cubicTo(11.548f, 3.751f, 17.918f, 3.145f, 22.677f, 6.361f);
        p.cubicTo(27.436f, 9.577f, 29.248f, 15.715f, 27, 21);
        p.moveTo(3, 16);
        p.lineTo(6, 23);
        p.lineTo(13, 20);
        p.moveTo(16, 11);
        p.lineTo(21, 14);
        p.lineTo(21, 20);
        p.lineTo(16, 23);
        p.lineTo(11, 20);
        p.lineTo(11, 14);
        p.lineTo(16, 11);
        p.close();
        p = icons[8] = new Path(); // boost
        p.moveTo(28, 18);
        p.cubicTo(28.403f, 12.987f, 25.637f, 8.254f, 21.072f, 6.145f);
        p.cubicTo(16.506f, 4.036f, 11.110f, 4.997f, 7.553f, 8.553f);
        p.cubicTo(3.997f, 12.110f, 3.036f, 17.506f, 5.145f, 22.072f);
        p.cubicTo(7.254f, 26.637f, 11.987f, 29.403f, 16, 29);
        p.lineTo(29, 29);
        p.lineTo(29, 22);
        p.lineTo(16, 22);
        p.cubicTo(13.239f, 22, 11, 19.761f, 11, 17);
        p.cubicTo(11, 14.239f, 13.239f, 12, 16, 12);
        p.cubicTo(18.761f, 12, 21, 14.239f, 21, 17);
        p.lineTo(21, 18);
        p.lineTo(28, 18);
        p.close();
        p.moveTo(14, 28);
        p.lineTo(5, 28);
        p.moveTo(13, 6);
        p.lineTo(13, 2);
        p.lineTo(23, 2);
        p.lineTo(23, 8);
        p = icons[9] = new Path(); // chart
        p.moveTo(3, 18);
        p.lineTo(9, 18);
        p.lineTo(13, 4);
        p.lineTo(19, 28);
        p.lineTo(23, 14);
        p.lineTo(29, 14);
        p = icons[10] = new Path(); // settings
        p.moveTo(14, 2);
        p.lineTo(18, 2);
        p.lineTo(19.300f, 6);
        p.lineTo(22, 7.200f);
        p.lineTo(26, 5.600f);
        p.lineTo(28.800f, 9);
        p.lineTo(26.700f, 12.500f);
        p.lineTo(27.500f, 15.200f);
        p.lineTo(31, 17);
        p.lineTo(30, 21);
        p.lineTo(26, 21.500f);
        p.lineTo(24, 24);
        p.lineTo(24.400f, 28);
        p.lineTo(20.500f, 29.800f);
        p.lineTo(17.500f, 27);
        p.lineTo(14.500f, 27);
        p.lineTo(11.500f, 29.800f);
        p.lineTo(7.600f, 28);
        p.lineTo(8, 24);
        p.lineTo(6, 21.500f);
        p.lineTo(2, 21);
        p.lineTo(1, 17);
        p.lineTo(4.500f, 15.200f);
        p.lineTo(5.300f, 12.500f);
        p.lineTo(3.200f, 9);
        p.lineTo(6, 5.600f);
        p.lineTo(10, 7.200f);
        p.lineTo(12.700f, 6);
        p.lineTo(14, 2);
        p.close();
        p.moveTo(21.500f, 16);
        p.cubicTo(21.500f, 12.962f, 19.038f, 10.500f, 16, 10.500f);
        p.cubicTo(12.962f, 10.500f, 10.500f, 12.962f, 10.500f, 16);
        p.cubicTo(10.500f, 19.038f, 12.962f, 21.500f, 16, 21.500f);
        p.cubicTo(19.038f, 21.500f, 21.500f, 19.038f, 21.500f, 16);
        p.close();
        return icons;
    }

    private StudioIcons() { }
}

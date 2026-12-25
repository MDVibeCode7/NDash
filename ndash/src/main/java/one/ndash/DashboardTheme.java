// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Original NDash palettes; the tach treatment and contrast change with each theme. */
enum DashboardTheme {
    CARBON("N Carbon", "Carbon weave · red segmented sweep", true, true,
            0xff0c0c0f, 0xff151416, 0xff373135, 0xfffff7f7, 0xffbfafb2, 0xffff364b, 0xff4b252c),
    ORIGINAL("N Original", "Blue-grey · continuous ice-blue sweep", false, false,
            0xff141f2a, 0xff1c2b39, 0xff3a5165, 0xfff2f9ff, 0xffb3c9dc, 0xff8fe1ff, 0xff3d556a),
    ARCTIC("Arctic White", "Light panels · continuous steel-blue sweep", false, false,
            0xffe7edf2, 0xfffdfefe, 0xffb7c5d1, 0xff172638, 0xff4f6578, 0xff1f648f, 0xffcbd8e2),
    PURE("Pure Black", "Black field · white sweep", false, false,
            0xff000000, 0xff0d0d0d, 0xff333333, 0xfff5f5f5, 0xffb3b3b3, 0xfff5f5f5, 0xff353535),
    ICE("N Black Ice", "Black field · segmented blue accents", false, true,
            0xff020406, 0xff0b1117, 0xff2b3947, 0xfff2f8ff, 0xffabc0d6, 0xffa4d4ff, 0xff273a4d),
    N_MODE_INSPIRED("N Circuit", "Cyan sweep · red tip", false, false,
            0xff070a11, 0xff101722, 0xff536e8a, 0xfff2f8ff, 0xffb8cadc, 0xff37d4ff, 0xff24344a),
    N_SLATE("N Inspired", "Dark slate · red selector", false, false,
            0xff0e1119, 0xff1b222c, 0xff687684, 0xfff5f7fa, 0xffbdc9d4, 0xffa2c9e5, 0xff2e3a48);

    static final int N_MODE_PANEL_EDGE = 0xff132236;
    static final int N_MODE_FIELD_BAND = 0xff0d1c30;
    static final int N_MODE_FIELD_RAIL = 0xff10223c;
    static final int SLATE_PANEL_TOP = 0xff222a35;
    private static final int SLATE_SELECTOR_RED = 0xffff6357;

    final String title, description;
    final boolean carbon, segmented;
    final int background, panel, border, text, dim, accent, track;

    DashboardTheme(String title, String description, boolean carbon, boolean segmented,
                   int background, int panel, int border, int text, int dim, int accent, int track) {
        this.title = title;
        this.description = description;
        this.carbon = carbon;
        this.segmented = segmented;
        this.background = background;
        this.panel = panel;
        this.border = border;
        this.text = text;
        this.dim = dim;
        this.accent = accent;
        this.track = track;
    }

    int recording() {
        if (this == ARCTIC) return 0xffa81f35;
        return this == N_SLATE ? 0xffffa498 : 0xffff7080;
    }

    DashboardTheme headerPalette() { return this == ARCTIC ? ORIGINAL : this; }

    int selectorInk(boolean available) { return this == N_SLATE ? (available ? SLATE_SELECTOR_RED : dim) : accent; }

    /** Uniform cells on the existing display scale; no limiter or shift-light semantics. */
    static final class RpmStripe {
        static final int CELLS = 24;
        static final int BLUE = 0xff3d87ff;
        static final int RED_GUIDE = 0xffff6576;

        static float fill(float rpm, int cell) {
            if (Float.isNaN(rpm) || Float.isInfinite(rpm)) return 0;
            return Math.max(0, Math.min(1, rpm * CELLS / PerformanceTelemetry.RPM_SCALE - cell));
        }

        static int color(int cell) {
            int cyan = N_MODE_INSPIRED.accent;
            float fraction = Math.max(0, Math.min(1, cell / 19f));
            return 0xff000000 | (mix(BLUE >> 16, cyan >> 16, fraction) << 16)
                    | (mix(BLUE >> 8, cyan >> 8, fraction) << 8) | mix(BLUE, cyan, fraction);
        }

        private static int mix(int from, int to, float fraction) {
            int start = from & 0xff;
            return Math.round(start + ((to & 0xff) - start) * fraction);
        }

        private RpmStripe() {}
    }

    /** Ink on the existing scale, independent of the shift cue and the engine limiter. */
    static final class SlateDial {
        static final int STEEL = 0xff739bb9;
        static final int STEEL_RIM = 0xff90b3cc;
        static final int STEEL_INSET = 0xff436681;
        static final int RED_TRACK = 0xffe76258;
        static final int RED_RIM = 0xffff8e7a;
        static final int RED_INSET = 0xff743332;
        static final int RED_FILL = 0xffff8a77;
        static final int NOTCH = 0xff263644;
        static final int TICK = 0xffaabcca;
        static final int POINTER = 0xffe8f6ff;

        /** A missing reading has no pointer; real zero still has one. */
        static float progress(float rpm) {
            if (rpm < 0 || Float.isNaN(rpm) || Float.isInfinite(rpm)) return -1;
            return Math.min(1, rpm / PerformanceTelemetry.RPM_SCALE);
        }

        private SlateDial() {}
    }

    static DashboardTheme restore(String id) {
        for (DashboardTheme value : values()) if (value.name().equals(id)) return value;
        return CARBON;
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.CustomLook.Channel;

/** Resolved once per view rebuild, not per telemetry sample. Presets keep their original ink. */
final class DashboardPalette {
    private static final int WHITE = 0xffffffff;
    private static final int BLACK = 0xff000000;
    private static final double MIN_TEXT_CONTRAST = 4.5;
    private static final double[] LINEAR = new double[256];
    static {
        for (int i = 0; i < LINEAR.length; i++) {
            double srgb = i / 255.0;
            LINEAR[i] = srgb <= .04045 ? srgb / 12.92 : Math.pow((srgb + .055) / 1.055, 2.4);
        }
    }

    final DashboardTheme preset;
    final boolean custom, segmented;
    final int background, panel, border, text, dim, accent, track;
    private final int recordingInk, selectorInk;

    private DashboardPalette(DashboardTheme base, CustomLook draft) {
        preset = base;
        segmented = base.segmented;
        custom = draft != null && draft.hasOverrides();
        if (!custom) {
            background = base.background; panel = base.panel; accent = base.accent; track = base.track;
            text = base.text; dim = base.dim; border = base.border;
            recordingInk = base.recording(); selectorInk = base.selectorInk(true);
            return;
        }
        background = draft.requested(Channel.BACKGROUND);
        text = preferredText(background);
        int requestedPanel = draft.overridden(Channel.PANEL) || !draft.overridden(Channel.BACKGROUND)
                ? draft.requested(Channel.PANEL) : mix(background, text, 34);
        // Adjust an opposite-tone custom panel only as much as needed for the shared text.
        panel = readable(requestedPanel, background, text, text);
        accent = readable(draft.requested(Channel.ACCENT), text, background, panel);
        dim = readable(mix(panel, text, 172), text, background, panel);
        border = mix(panel, text, 100);
        track = mix(panel, text, 65);
        recordingInk = readable(base.recording(), text, background, panel);
        selectorInk = base == DashboardTheme.N_SLATE ? readable(base.selectorInk(true), text, background, panel) : accent;
    }

    static DashboardPalette preset(DashboardTheme theme) { return new DashboardPalette(theme, null); }
    static DashboardPalette forLook(CustomLook look) { return new DashboardPalette(look.preset, look); }
    DashboardPalette headerPalette() { return custom || preset.headerPalette() == preset ? this : preset(preset.headerPalette()); }
    int recording() { return recordingInk; }
    int selectorInk(boolean available) { return custom ? (available ? selectorInk : dim) : preset.selectorInk(available); }
    int stripeInk(int cell) {
        return custom ? accent : DashboardTheme.RpmStripe.color(cell);
    }

    // Unlike shared theme ink, a My Dash tile's text only sits on the solid custom panel.
    int tileText(int requested) { return readable(requested, text, panel, panel); }

    static int preferredText(int background) {
        double y = luminance(background);
        return ratio(0, y) >= ratio(1, y) ? BLACK : WHITE;
    }

    static boolean hasSignalContrast(int color, int surface) {
        return ratio(luminance(color), luminance(surface)) >= 3;
    }

    private static int readable(int requested, int anchor, int surfaceA, int surfaceB) {
        double a = luminance(surfaceA), b = luminance(surfaceB);
        if (passes(requested, a, b)) return requested;
        int low = 0, high = 256; // The neutral anchor has sufficient contrast by construction.
        while (high - low > 1) {
            int mid = (low + high) / 2;
            if (passes(mix(requested, anchor, mid), a, b)) high = mid;
            else low = mid;
        }
        return mix(requested, anchor, high);
    }

    private static boolean passes(int color, double a, double b) {
        double y = luminance(color);
        return ratio(y, a) >= MIN_TEXT_CONTRAST && ratio(y, b) >= MIN_TEXT_CONTRAST;
    }

    private static double luminance(int rgb) {
        return .2126 * LINEAR[rgb >>> 16 & 255] + .7152 * LINEAR[rgb >>> 8 & 255] + .0722 * LINEAR[rgb & 255];
    }
    private static double ratio(double a, double b) { return (Math.max(a, b) + .05) / (Math.min(a, b) + .05); }

    private static int mix(int a, int b, int weight) {
        return 0xff000000 | (channel(a >>> 16, b >>> 16, weight) << 16)
                | (channel(a >>> 8, b >>> 8, weight) << 8) | channel(a, b, weight);
    }
    private static int channel(int a, int b, int weight) {
        return ((a & 255) * (256 - weight) + (b & 255) * weight + 128) / 256;
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Locale;

/** One opt-in local slot. Draft changes return a new value; colors have no alpha channel. */
final class CustomLook {
    static final int AUTO = -1;
    static final int RGB = 0xffffff;
    static final String PREF_LOOK = "look.custom.v1";
    static final String PREF_ACTIVE = "look.custom.active";
    enum Channel { BACKGROUND, ACCENT, PANEL }

    final DashboardTheme preset;
    private final int background, accent, panel;

    private CustomLook(DashboardTheme preset, int background, int accent, int panel) {
        this.preset = preset;
        this.background = background;
        this.accent = accent;
        this.panel = panel;
    }

    static CustomLook defaults(DashboardTheme preset) { return new CustomLook(preset, AUTO, AUTO, AUTO); }
    CustomLook withBase(DashboardTheme next) { return next == preset ? this : new CustomLook(next, background, accent, panel); }
    boolean hasOverrides() { return background != AUTO || accent != AUTO || panel != AUTO; }

    boolean overridden(Channel channel) { return raw(channel) != AUTO; }

    private int raw(Channel channel) {
        switch (channel) {
            case BACKGROUND: return background;
            case ACCENT: return accent;
            default: return panel;
        }
    }

    int requested(Channel channel) {
        int raw = raw(channel);
        if (raw != AUTO) return 0xff000000 | raw;
        switch (channel) {
            case BACKGROUND: return preset.background;
            case ACCENT: return preset.accent;
            default: return preset.panel;
        }
    }

    CustomLook with(Channel channel, int rgb) {
        if (rgb < AUTO || rgb > RGB) throw new IllegalArgumentException("Expected an opaque RGB color or Auto");
        if (raw(channel) == rgb) return this;
        return new CustomLook(preset, channel == Channel.BACKGROUND ? rgb : background,
                channel == Channel.ACCENT ? rgb : accent, channel == Channel.PANEL ? rgb : panel);
    }

    DashboardPalette palette() { return DashboardPalette.forLook(this); }

    String encode() {
        return "v1:" + preset.name() + ":" + token(background) + ":" + token(accent) + ":" + token(panel);
    }

    static CustomLook restore(String value) {
        if (value == null || value.length() > 45) return null;
        String[] fields = value.split(":", -1);
        if (fields.length != 5 || !"v1".equals(fields[0])) return null;
        try {
            DashboardTheme preset = DashboardTheme.valueOf(fields[1]);
            return new CustomLook(preset, read(fields[2]), read(fields[3]), read(fields[4]));
        } catch (IllegalArgumentException invalid) { return null; }
    }

    private static int read(String token) {
        if ("-".equals(token)) return AUTO;
        if (!token.matches("[0-9A-Fa-f]{6}")) throw new IllegalArgumentException("Invalid stored color");
        return Integer.parseInt(token, 16);
    }

    static String hex(int color) { return String.format(Locale.ROOT, "%06X", color & RGB); }
    private static String token(int color) { return color == AUTO ? "-" : hex(color); }
}

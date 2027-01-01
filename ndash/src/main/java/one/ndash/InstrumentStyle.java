// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

/** Geometry is independent of the existing color preferences, Garage and user canvas. */
enum InstrumentStyle {
    CLASSIC("Classic NDash", "Original instruments", 0, 0, 0),
    APEX("Apex GT", "Centre dial", 0x081522, 0x102439, 0x82dbff),
    SPLIT("Splitline", "Slanted rev strip", 0x0d0f11, 0x191c20, 0xd5ff32),
    NIGHTSHIFT("Nightshift ’86", "Amber LED", 0x110f0b, 0x191610, 0xffbf68),
    TWIN("Twin Spark", "Ivory dials", 0x071c16, 0x102a24, 0xefd299),
    GLOW("Afterglow", "Sunset grid", 0x0d0821, 0x160e2c, 0x64f1ed),
    VECTOR("Vector R", "Twin rev banks", 0x100f11, 0x221619, 0xff6844),
    PAPER("Paperwhite", "Daylight ruler", 0xf2f2eb, 0xfcfcf6, 0xc5350c),
    PULSE("Pulse Lab", "Live traces", 0x071115, 0x0c1b22, 0x50ebcd),
    FLIGHT("Night Flight", "Green HUD", 0x010904, 0x031109, 0x8dfca7),
    PIT("Pit Lane", "Pit board", 0x101113, 0x202126, 0xffd019),
    ENDURANCE("Endurance", "Stint instruments", 0x031422, 0x07283a, 0xffa45a),
    ATTACK("Time Attack", "Rising shift ladder", 0x110e18, 0x201727, 0xff4976);

    static final String KEY = "dashboard.style.v1";
    static final String COLORS = "dashboard.style.colors";
    static final String FACES = "mydash.style.faces";
    final String title, detail;
    final CustomLook signatureLook;
    private final DashboardPalette signature;

    InstrumentStyle(String title, String detail, int field, int panel, int accent) {
        this.title = title;
        this.detail = detail;
        signatureLook = CustomLook.defaults(DashboardTheme.CARBON)
                .with(CustomLook.Channel.BACKGROUND, field)
                .with(CustomLook.Channel.PANEL, panel)
                .with(CustomLook.Channel.ACCENT, accent);
        signature = signatureLook.palette();
    }

    DashboardPalette colors(DashboardPalette saved, boolean signatureColors) {
        return this != CLASSIC && signatureColors ? signature : saved;
    }

    boolean original() {
        switch (this) {
            case APEX: case SPLIT: case NIGHTSHIFT: case TWIN: case GLOW:
            case VECTOR: case PAPER: case PULSE: case FLIGHT: return true;
            default: return false;
        }
    }

    DashboardPalette signaturePalette() { return signature; }
    boolean signature(DashboardPalette palette) { return signature == palette; }

    static InstrumentStyle restore(String id) {
        for (InstrumentStyle style : values()) if (style.name().equals(id)) return style;
        return CLASSIC;
    }
}

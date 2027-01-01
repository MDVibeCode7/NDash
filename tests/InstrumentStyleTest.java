// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

public final class InstrumentStyleTest {
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    private static void checkThemes() {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (AppTheme choice : AppTheme.CHOICES) {
            check(names.add(choice.title), "duplicate theme: " + choice.title);
            check(choice.colors == choice.palette(null), "manual colors must reach every page");
            check(choice.palette(DashboardTheme.ICE).accent == DashboardTheme.ICE.accent, "automatic override");
        }
        check(names.size() == 19, "seven classics and twelve instrument designs");
        CustomLook rgb = CustomLook.defaults(DashboardTheme.ICE).with(CustomLook.Channel.ACCENT, 0x23cd88);
        for (DashboardTheme preset : DashboardTheme.values()) {
            AppTheme original = AppTheme.resolve(InstrumentStyle.CLASSIC, true, preset, null);
            check(names.contains(preset.title) && original.title.equals(preset.title)
                    && original.colors.preset == preset && !original.colors.custom, "original " + preset);
            for (InstrumentStyle style : InstrumentStyle.values()) {
                AppTheme saved = AppTheme.resolve(style, false, preset, null);
                check(saved.style == style && saved.colors.preset == preset && !saved.colors.custom, "saved mix");
                AppTheme custom = AppTheme.resolve(style, false, preset, rgb);
                check(custom.style == style && custom.colors.accent == rgb.palette().accent, "custom RGB");
                if (style == InstrumentStyle.CLASSIC) continue;
                AppTheme named = AppTheme.resolve(style, true, preset, rgb);
                CustomLook exported = named.savedColors(rgb);
                check(exported == style.signatureLook && custom.savedColors(rgb) == rgb && saved.savedColors(null) == null,
                        "profile and sharing colors");
                check(names.contains(style.title) && named.title.equals(style.title)
                        && style.signature(named.colors), "style restores its own colors: " + style);
            }
        }
        System.out.println("PASS: one theme catalog, original colors, named themes, saved mixes and overrides");
    }

    public static void main(String[] args) throws Exception {
        check(InstrumentStyle.restore(null) == InstrumentStyle.CLASSIC && InstrumentStyle.restore("?") == InstrumentStyle.CLASSIC, "older saves");
        String[] expected = {"Classic NDash", "Apex GT", "Splitline", "Nightshift ’86", "Twin Spark", "Afterglow", "Vector R",
                "Paperwhite", "Pulse Lab", "Night Flight", "Pit Lane", "Endurance", "Time Attack"};
        InstrumentStyle[] all = InstrumentStyle.values();
        check(all.length == expected.length, "catalog size");
        for (int i = 0; i < all.length; i++) {
            check(expected[i].equals(all[i].title), "name " + i);
            check(InstrumentStyle.restore(all[i].name()) == all[i], "persist " + i);
        }
        DashboardPalette manual = CustomLook.defaults(DashboardTheme.ICE).with(CustomLook.Channel.PANEL, 0x33333a).palette();
        for (InstrumentStyle style : all) {
            check(style.colors(manual, false) == manual, "custom colors remain available");
            DashboardPalette ink = style.colors(manual, true);
            check((ink == manual) == (style == InstrumentStyle.CLASSIC), "independent signature");
            check(DashboardPalette.hasSignalContrast(ink.accent, ink.panel), "accent contrast");
            java.util.Map<String,Object> prefs = new java.util.HashMap<>();
            prefs.put(InstrumentStyle.KEY, style.name());
            prefs.put(InstrumentStyle.FACES, true);
            prefs.put(InstrumentStyle.COLORS, false);
            prefs.put("mydash.layout.v1", MyDashLayout.preset(MyDashLayout.Preset.PIT_WALL).encode());
            check(RadioSnapshot.read(RadioSnapshot.write(prefs)).equals(prefs), "style backup must leave canvas intact");
        }
        for (InstrumentStyle style : all) for (boolean track : new boolean[]{false, true}) {
            int[][] cells = InstrumentLayout.slots(style, track);
            if (style == InstrumentStyle.APEX) {
                int[] speed = cells[InstrumentLayout.SPEED], rpm = cells[InstrumentLayout.RPM];
                check(speed[0] == rpm[0] && speed[2] == rpm[2] && speed[1] == 0 && speed[3] == rpm[1]
                        && rpm[3] == 1000 && speed[3] >= 580, "Apex: speed above rpm in the center tach");
            }
            check(cells.length == (track ? 9 : 14), "retain gauges, selector, auxiliary and peaks");
            for (int i = 0; i < cells.length; i++) {
                int[] r = cells[i];
                check(r[0] >= 0 && r[1] >= 0 && r[2] <= 1000 && r[3] <= 1000 && r[2]-r[0]>=100 && r[3]-r[1]>=125, "bounds " + style + i);
                for (int m = 0; m < i; m++) {
                    int[] s = cells[m];
                    check(r[2] <= s[0] || s[2] <= r[0] || r[3] <= s[1] || s[3] <= r[1], "overlap " + style + i + ":" + m);
                }
            }
        }
        int original = 0;
        for (InstrumentStyle style : all) if (style.original()) {
            original++;
            check(style.signature(style.colors(manual, true)) && !style.signature(manual), "signature choice");
            for (boolean track : new boolean[]{false, true}) {
                int[][] hit = StudioLayout.targets(style, track);
                check(hit.length == (track ? 9 : 14), "all original actions");
                for (int i = 0; i < hit.length; ++i) {
                    int[] r = hit[i];
                    check(r[0] >= 0 && r[1] >= 0 && r[2] <= 1920 && r[3] <= 720
                            && r[2] - r[0] >= 120 && r[3] - r[1] >= 70, "studio target " + style + i);
                    for (int m = 0; m < i; ++m) {
                        int[] p = hit[m];
                        check(r[2] <= p[0] || p[2] <= r[0] || r[3] <= p[1] || p[3] <= r[1], "studio overlap: " + style + i + "/" + m);
                    }
                }
                if (style == InstrumentStyle.APEX) {
                    int[] main = hit[track ? InstrumentLayout.RPM : InstrumentLayout.SPEED];
                    check(main[0] < 960 && main[1] < 250 && main[2] > 960 && main[3] >= 446, "Apex primary graph");
                }
            }
        }
        check(original == 9, "exactly the original nine");
        checkThemes();
        System.out.println("PASS: independent instrument styles, colors, layout bounds and backup");
    }
}

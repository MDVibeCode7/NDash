package one.ndash;

import java.util.Random;

public final class CustomLookTest {
    public static void main(String[] args) {
        for (DashboardTheme preset : DashboardTheme.values()) {
            DashboardPalette original = CustomLook.defaults(preset).palette();
            require(!original.custom && original.preset == preset && original.background == preset.background
                    && original.panel == preset.panel && original.accent == preset.accent && original.dim == preset.dim
                    && original.border == preset.border && original.track == preset.track && original.text == preset.text
                    && original.selectorInk(true) == preset.selectorInk(true)
                    && original.recording() == preset.recording(), "reset preserves all original colors and preset identity");
            require(original.headerPalette().preset == preset.headerPalette(), "preserve the original header rule");
            for (int i = 0; i < DashboardTheme.RpmStripe.CELLS; i++) {
                require(original.stripeInk(i) == DashboardTheme.RpmStripe.color(i), "keep the original stripe on presets");
            }
        }
        CustomLook defaults = CustomLook.defaults(DashboardTheme.N_SLATE);
        CustomLook changed = defaults.with(CustomLook.Channel.BACKGROUND, 0x171125)
                .with(CustomLook.Channel.ACCENT, 0x00ffaa).with(CustomLook.Channel.PANEL, 0x302546);
        require(!defaults.hasOverrides() && changed.hasOverrides(), "preview editing never changes the original draft");
        require(changed.requested(CustomLook.Channel.BACKGROUND) == 0xff171125, "arbitrary opaque background is retained exactly");
        require(changed.palette().panel == 0xff302546 && changed.palette().accent == 0xff00ffaa, "preserve safe, requested colors");
        CustomLook restored = CustomLook.restore(changed.encode());
        require(restored != null && restored.encode().equals(changed.encode()), "slot round trip retains all three requested colors and the preset");
        CustomLook switched = changed.withBase(DashboardTheme.N_MODE_INSPIRED);
        require("v1:N_MODE_INSPIRED:171125:00FFAA:302546".equals(switched.encode()), "changing the layout's base keeps each explicit color");
        require(DashboardTheme.N_MODE_INSPIRED.accent == defaults.withBase(DashboardTheme.N_MODE_INSPIRED)
                .requested(CustomLook.Channel.ACCENT), "unmodified colors follow the new base");
        require(changed.with(CustomLook.Channel.PANEL, CustomLook.AUTO).palette().panel != changed.palette().panel, "automatic panels are derived again");
        require(changed.with(CustomLook.Channel.PANEL, CustomLook.AUTO).encode().endsWith(":-"), "auto panel is an independent persisted choice");
        for (String invalid : new String[]{null,"", "v2:N_SLATE:171125:00FFAA:302546", "v1:SLATE:171125:00FFAA:302546",
                "v1:N_SLATE:FF171125:00FFAA:302546", "v1:N_SLATE:171125:00FFAG:302546", "v1:N_SLATE:171125:00FFAA:-:extra"}) {
            require(CustomLook.restore(invalid) == null, "invalid stored input must not become an active palette: " + invalid);
        }
        require(CustomLook.restore("v1:PURE:FFFFFF:000000:-").requested(CustomLook.Channel.BACKGROUND) == 0xffffffff,
                "white is a real color, not the auto sentinel");
        DashboardPalette cyan = CustomLook.defaults(DashboardTheme.N_MODE_INSPIRED).with(CustomLook.Channel.ACCENT, 0xffaa00).palette();
        require(cyan.preset == DashboardTheme.N_MODE_INSPIRED && cyan.stripeInk(0) == cyan.accent
                && cyan.stripeInk(DashboardTheme.RpmStripe.CELLS - 1) == cyan.accent,
                "the custom low ink is independent of the separately drawn high-RPM band");
        require(cyan.headerPalette() == cyan, "custom header gets the same legible colors as the body");
        checkTileText(defaults);
        int[] extremes = {0, 0xffffff, 0x777777, 0x7f7f7f, 0xff0000, 0xff00ff, 0x0000ff, 0xffff00, 0x00ffff};
        for (int bg : extremes) for (int panel : extremes) for (int accent : extremes) checkContrast(bg, panel, accent);
        Random r = new Random(40);
        for (int i = 0; i < 1800; i++) checkContrast(r.nextInt(1 << 24), r.nextInt(1 << 24), r.nextInt(1 << 24));
        System.out.println("PASS: custom palette preserves presets/alert roles, exact local save/reset, arbitrary colors and readable tile accents on light/dark extremes.");
    }

    private static void checkTileText(CustomLook defaults) {
        CustomLook dark = defaults.with(CustomLook.Channel.BACKGROUND, 0);
        CustomLook light = defaults.with(CustomLook.Channel.BACKGROUND, 0xffffff);
        DashboardPalette black = dark.with(CustomLook.Channel.PANEL, 0).palette();
        DashboardPalette white = light.with(CustomLook.Channel.PANEL, 0xffffff).palette();
        require(black.tileText(0xffa4d4ff) == 0xffa4d4ff && black.tileText(0xffffc264) == 0xffffc264,
                "keep Ice and Amber distinct on black instead of replacing both with white");
        require(white.tileText(0xff145987) == 0xff145987 && white.tileText(0xff875004) == 0xff875004,
                "keep Ice and Amber distinct on white instead of replacing both with black");
        // First passing blends toward white and black, even when the original fails 3:1.
        require(dark.with(CustomLook.Channel.PANEL, 0x404040).palette().tileText(0xffff364b) == 0xffff8793,
                "lighten red only enough to read the peak on the dark panel");
        require(light.with(CustomLook.Channel.PANEL, 0x909090).palette().tileText(0xff145987) == 0xff0a2c43,
                "darken Ice only enough to read the digits on the light panel");
    }

    private static void checkContrast(int bg, int panel, int accent) {
        DashboardPalette p = CustomLook.defaults(DashboardTheme.N_SLATE).with(CustomLook.Channel.BACKGROUND, bg)
                .with(CustomLook.Channel.PANEL, panel).with(CustomLook.Channel.ACCENT, accent).palette();
        require(p.custom && p.background == (0xff000000 | bg), "background must remain as chosen");
        int requested = 0xff000000 | accent;
        int tile = p.tileText(requested);
        require(contrast(tile, p.panel) >= 4.5, "tile text must contrast with the resolved panel");
        require(contrast(requested, p.panel) < 4.5 || tile == requested, "keep readable tile ink verbatim");
        for (int surface : new int[]{p.background, p.panel}) {
            for (int ink : new int[]{p.text, p.dim, p.accent, p.recording(), p.selectorInk(true), p.selectorInk(false)}) {
                require(contrast(ink, surface) >= 4.5 - 1e-8, "unreadable foreground/surface: " + Integer.toHexString(ink) + "/" + Integer.toHexString(surface));
            }
        }
    }

    // Independently calculate visible contrast; don't assert using the production helper.
    private static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }
    private static double luminance(int c) {
        return linear(c >>> 16) * .2126 + linear(c >>> 8) * .7152 + linear(c) * .0722;
    }
    private static double linear(int c) {
        double v = (c & 255) / 255.0;
        return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4);
    }
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}

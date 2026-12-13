package one.ndash;

import one.ndash.DashboardTheme.RpmStripe;
import one.ndash.DashboardTheme.SlateDial;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

final class NDashSettingsTest {
    public static void main(String[] args) {
        DashboardUnits units = new DashboardUnits();
        require(units.get(Metric.BOOST) == Unit.PSI, "Canada boost default");
        require(units.set(Metric.SPEED, "MPH"), "Speed can be set separately");
        require(units.set(Metric.OIL_TEMP, "FAHRENHEIT"), "Oil can be set separately");
        require(units.set(Metric.BOOST, "BAR"), "Boost also supports bar");
        require(units.get(Metric.COOLANT_TEMP) == Unit.CELSIUS, "Changing oil does not change coolant");
        require(units.get(Metric.SPEED).displayWithUnit(100).equals("62 mph"), "Conversion keeps canonical data unchanged");
        require(units.get(Metric.BOOST).displayWithUnit(14.503774f).equals("1.00 bar"), "Gauge pressure conversion");
        require(!units.set(Metric.BRAKE_INPUT, "BAR"), "Uncalibrated input cannot masquerade as physical pressure");
        require(!units.set(Metric.SPEED, "not-a-unit") && units.get(Metric.SPEED) == Unit.MPH,
                "An invalid preference leaves the selected unit unchanged");
        require(DashboardUnits.options(Metric.BATTERY_CHARGE).length == 2, "Charge supports percent or fraction");
        require(DashboardUnits.options(Metric.GEAR_SELECTOR).length == 1, "Gear position is categorical");
        themeChoices();
        inspiredPalette();
        inspiredContrast();
        slatePalette();
        slateDialScale();
        stripeProgress();
        stripeColors();
        require(DashboardTheme.ARCTIC.text != DashboardTheme.CARBON.text
                && DashboardTheme.ORIGINAL.segmented != DashboardTheme.CARBON.segmented,
                "Themes should change contrast and tachometer style");
        System.out.println("NDash unit settings and theme checks passed.");
    }

    private static void themeChoices() {
        String[] ids = {"CARBON", "ORIGINAL", "ARCTIC", "PURE", "ICE", "N_MODE_INSPIRED", "N_SLATE"};
        String[] titles = {"N Carbon", "N Original", "Arctic White", "Pure Black", "N Black Ice", "N Circuit", "N Inspired"};
        DashboardTheme[] choices = DashboardTheme.values();
        require(choices.length == ids.length, "N Inspired must be a seventh choice, not replace an existing theme");
        for (int i = 0; i < ids.length; i++) {
            require(choices[i].name().equals(ids[i]) && choices[i].title.equals(titles[i]),
                    "Keep the expected picker order and label for " + ids[i]);
            require(DashboardTheme.restore(ids[i]) == choices[i], "Restore saved theme " + ids[i]);
        }
        require(DashboardTheme.restore(null) == DashboardTheme.CARBON
                && DashboardTheme.restore("") == DashboardTheme.CARBON
                && DashboardTheme.restore("invalid") == DashboardTheme.CARBON, "Carbon remains the default theme");
    }

    private static void inspiredPalette() {
        DashboardTheme theme = DashboardTheme.N_MODE_INSPIRED;
        require(luminance(theme.background) <= .01 && luminance(theme.panel) <= .025,
                "N Mode Inspired uses a near-black field and dark panels");
        require((theme.accent >> 16 & 0xff) < 90 && (theme.accent >> 8 & 0xff) >= 180
                && (theme.accent & 0xff) >= 240, "N Mode Inspired uses saturated cyan, not pastel blue");
    }

    private static void inspiredContrast() {
        DashboardTheme theme = DashboardTheme.N_MODE_INSPIRED;
        int[] surfaces = {theme.background, theme.panel, theme.track, DashboardTheme.N_MODE_PANEL_EDGE,
                DashboardTheme.N_MODE_FIELD_BAND, DashboardTheme.N_MODE_FIELD_RAIL};
        int[] labels = {theme.text, theme.dim, theme.accent, theme.recording()};
        for (int surface : surfaces) {
            for (int label : labels) requireContrast(label, surface, 4.5);
            // Pressed controls use the bright accent outline rather than the normal border.
            requireContrast(surface == theme.track ? theme.accent : theme.border, surface, 3);
        }
    }

    private static void slatePalette() {
        DashboardTheme theme = DashboardTheme.restore("N_SLATE");
        require(!theme.carbon && !theme.segmented && luminance(theme.panel) > luminance(theme.background),
                "N Inspired has a darker surround and smooth, lighter panels");
        require(luminance(theme.background) <= .007 && luminance(theme.panel) <= .018
                        && luminance(DashboardTheme.SLATE_PANEL_TOP) <= .024,
                "N Inspired needs the darker photo-style surround and panels");
        require((theme.accent & 0xff) > (theme.accent >> 8 & 0xff) && (theme.accent >> 16 & 0xff) >= 140,
                "Use a light, desaturated blue, not the N Mode cyan");
        for (int surface : new int[]{theme.background, theme.panel, DashboardTheme.SLATE_PANEL_TOP, theme.track}) {
            for (int label : new int[]{theme.text, theme.dim, theme.accent, theme.recording()}) {
                requireContrast(label, surface, 4.5);
            }
            // The fitted selector is a large instrument value even at the compact width.
            requireContrast(theme.selectorInk(true), surface, 3);
            requireContrast(surface == theme.track ? theme.accent : theme.border, surface, 3);
        }
        require(theme.selectorInk(false) == theme.dim, "Unavailable Slate gear data is neutral");
        for (DashboardTheme choice : DashboardTheme.values()) {
            if (choice != theme) require(choice.selectorInk(true) == choice.accent && choice.selectorInk(false) == choice.accent,
                    "Do not recolor another theme's gear selector");
        }
    }

    private static void slateDialScale() {
        for (float invalid : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -1}) {
            require(SlateDial.progress(invalid) < 0, "Invalid RPM has no pointer");
        }
        require(SlateDial.progress(0) == 0 && SlateDial.progress(4000) == .5f
                        && SlateDial.progress(8000) == 1 && SlateDial.progress(8500) == 1,
                "Preserve the existing RPM scale and saturate only the drawing");

    }

    private static void stripeProgress() {
        require(RpmStripe.fill(Float.NaN, 0) == 0 && RpmStripe.fill(Float.POSITIVE_INFINITY, 0) == 0,
                "Unavailable RPM leaves the stripe unlit");
        require(RpmStripe.fill(-500, 0) == 0 && RpmStripe.fill(0, 0) == 0, "Stripe starts empty at zero RPM");
        require(RpmStripe.fill(4000, 11) == 1 && RpmStripe.fill(4000, 12) == 0,
                "4,000 RPM fills exactly half of the 8,000 RPM stripe");
        require(Math.abs(RpmStripe.fill(4150, 12) - .45f) < .001f, "The leading stripe cell fills proportionally");
        require(RpmStripe.fill(8000, 23) == 1 && RpmStripe.fill(10000, 23) == 1,
                "The last stripe cell saturates at the existing scale maximum");
    }

    private static void stripeColors() {
        DashboardTheme theme = DashboardTheme.N_MODE_INSPIRED;
        int blue = RpmStripe.color(0);
        require((blue & 0xff) >= 240 && (blue >> 8 & 0xff) < 160 && RpmStripe.color(19) == theme.accent,
                "The normal RPM sweep runs from electric blue to cyan");
        for (int cell = 0; cell < 24; cell++) {
            int ink = RpmStripe.color(cell);
            boolean red = (ink >> 16 & 0xff) > (ink >> 8 & 0xff) && (ink >> 16 & 0xff) > (ink & 0xff);
            require(!red, "The low sweep must not set the independent redline position: " + cell);
            requireContrast(ink, theme.track, 3);
        }
    }

    private static void requireContrast(int foreground, int background, double minimum) {
        double a = luminance(foreground);
        double b = luminance(background);
        double ratio = (Math.max(a, b) + .05) / (Math.min(a, b) + .05);
        require(ratio >= minimum, "Contrast #" + Integer.toHexString(foreground) + " on #"
                + Integer.toHexString(background) + " is " + ratio + "; expected at least " + minimum);
    }

    private static double luminance(int argb) {
        return .2126 * linear(argb >> 16) + .7152 * linear(argb >> 8) + .0722 * linear(argb);
    }

    private static double linear(int channel) {
        double s = (channel & 0xff) / 255.0;
        return s <= .04045 ? s / 12.92 : Math.pow((s + .055) / 1.055, 2.4);
    }

    static void require(boolean value, String description) {
        if (!value) throw new AssertionError(description);
    }
}

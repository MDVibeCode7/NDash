package one.ndash;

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
        require(DashboardTheme.values().length == 5 && DashboardTheme.restore("CARBON") == DashboardTheme.CARBON,
                "Five stable theme choices");
        require(DashboardTheme.restore("invalid") == DashboardTheme.CARBON, "Unknown themes fall back safely");
        require(DashboardTheme.ARCTIC.text != DashboardTheme.CARBON.text
                && DashboardTheme.ORIGINAL.segmented != DashboardTheme.CARBON.segmented,
                "Themes should change contrast and tachometer style");
        System.out.println("NDash unit settings and theme checks passed.");
    }

    static void require(boolean value, String description) {
        if (!value) throw new AssertionError(description);
    }
}

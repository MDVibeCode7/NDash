package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

import static one.ndash.NDashSettingsTest.require;

final class GForceTest {
    public static void main(String[] args) {
        GForceSignal signal = new GForceSignal();
        require(!signal.readings(100).hasReadings(), "no G-force without a factory sample");
        signal.accept(packet(0x8499, 0, 0x78a5), 100);
        Frame corner = signal.readings(200);
        near(corner.get(Metric.G_LATERAL), .15, "lateral is signed and in g");
        near(corner.get(Metric.G_LONGITUDINAL), .24, "longitudinal has the OEM sign and g scale");
        require(Unit.ACCELERATION_SI.displayWithUnit(corner.get(Metric.G_LONGITUDINAL)).equals("2.35 m/s²"),
                "optional acceleration unit converts independently");
        require(!signal.readings(1700).hasReadings(), "stale readings disappear");

        signal.accept(packet(0x745b, 0x01, 0x8ff0), 2000);
        Frame partial = signal.readings(2000);
        require(Float.isNaN(partial.get(Metric.G_LATERAL)), "lateral status flag invalidates only lateral");
        near(partial.get(Metric.G_LONGITUDINAL), -.52, "negative longitudinal is retained");
        require(GForceSignal.project(partial.get(Metric.G_LATERAL), partial.get(Metric.G_LONGITUDINAL)) == null,
                "missing axis must not create a false dot");
        signal.accept(packet(0x8499, 0x20, 0x78a5), 2200);
        require(Float.isNaN(signal.readings(2200).get(Metric.G_LONGITUDINAL)), "high nibble is longitudinal validity");
        near(signal.readings(2200).get(Metric.G_LATERAL), .15, "longitudinal status does not affect lateral");
        signal.accept(packet(0xffff, 0, 0xffff), 2300);
        require(!signal.readings(2300).hasReadings(), "all-ones sentinels do not become max G");
        signal.accept(new byte[8], 2400);
        require(!signal.readings(2400).hasReadings(), "all-zero padding is not a live sample");
        signal.accept(packet(0x8000, 0, 0x8000), 2500);
        Frame still = signal.readings(2500);
        require(still.hasReadings() && still.get(Metric.G_LONGITUDINAL) == 0 && still.get(Metric.G_LATERAL) == 0,
                "valid zero places the ball at center");
        signal.accept(new byte[7], 2600);
        require(!signal.readings(2600).hasReadings(), "malformed packet clears a previous reading");
        signal.accept(null, 2700);
        require(!signal.readings(2700).hasReadings(), "null does not produce a reading");

        GForceSignal.Dot first = GForceSignal.project(.15f, .24f);
        near(first.x, .15, "right is positive lateral");
        near(first.y, .24, "down is positive longitudinal");
        GForceSignal.Dot beyond = GForceSignal.project(1.16f, -1.31f);
        require(beyond.x > 0 && beyond.y < 0, "clamping preserves quadrant");
        near(Math.hypot(beyond.x, beyond.y), 1, "values outside 1 g clamp to the ring without distortion");
        require(GForceSignal.project(Float.POSITIVE_INFINITY, 0) == null, "non-finite points do not draw");
        DashboardUnits units = new DashboardUnits();
        require(units.set(Metric.G_LONGITUDINAL, "ACCELERATION_SI") && units.get(Metric.G_LATERAL) == Unit.G,
                "acceleration units can be chosen per axis");
        System.out.println("NDash G-force packet, freshness, axis units and dot projection checks passed.");
    }

    private static byte[] packet(int lat, int flags, int lon) {
        return new byte[]{(byte) (lat >>> 8), (byte) lat, (byte) flags, 16, (byte) (lon >>> 8), (byte) lon, 0, 0};
    }

    private static void near(double actual, double expected, String reason) {
        require(Math.abs(actual - expected) < .00015, reason + ": got " + actual);
    }
}

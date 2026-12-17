package one.ndash;

import java.util.Collections;
import java.util.EnumMap;
import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.NModeOutput;
import one.ndash.PerformanceTelemetry.Unit;

final class PerformanceTelemetryTest {
    public static void main(String[] args) {
        Frame missing = PerformanceTelemetry.vehicleUnavailable();
        for (Metric metric : Metric.values()) {
            check(Float.isNaN(missing.get(metric)), metric + " unavailable in vehicle mode");
            for (Unit unit : metric.units()) {
                check(unit.display(missing.get(metric)).equals("—"), metric + " missing value format");
            }
        }
        check(Unit.PSI.display(14.5f).equals("14.5"), "Boost in psi");
        check(Unit.KPA.display(14.5f).equals("100"), "Boost in kPa");
        check(Unit.PSI.displayWithUnit(9.9f).equals("9.9 psi"), "Single digit boost with unit");
        check(Unit.PSI.displayWithUnit(10).equals("10.0 psi"), "Double digit boost with unit");
        check(Unit.KPA.displayWithUnit(30).equals("207 kPa"), "Boost with metric unit");
        check(Unit.MPH.display(100).equals("62"), "Speed in mph");
        check(Unit.FAHRENHEIT.display(100).equals("212"), "Temperature in Fahrenheit");
        check(Unit.RAW.display(0).equals("0.0"), "Zero brake is a reading");
        check(Unit.RPM.display(6500).equals("6,500"), "RPM grouping");
        check(Unit.PSI.display(Float.POSITIVE_INFINITY).equals("—"), "Invalid values display as missing");

        float parked = speedOnly(0).get(Metric.SPEED);
        check(Unit.KMH.displayWithUnit(parked).equals("0 km/h"), "Parked speed shows zero with unit");
        check(Unit.MPH.displayWithUnit(100).equals("62 mph"), "Live speed follows the selected units");
        check(Unit.KMH.displayWithUnit(missing.get(Metric.SPEED)).equals("—"), "Unavailable factory speed stays blank");
        Frame live = speedOnly(100);
        check(live.get(Metric.SPEED) == 100, "Factory speed remains in km/h");
        for (Metric metric : Metric.values()) {
            if (metric != Metric.SPEED) {
                check(Float.isNaN(live.get(metric)), metric + " stays blank with only a speed feed");
            }
        }
        for (float invalid : new float[] {Float.NaN, Float.POSITIVE_INFINITY, -1, 65535}) {
            check(Float.isNaN(speedOnly(invalid).get(Metric.SPEED)),
                    "Invalid factory speed stays blank");
        }

        EnumMap<FactoryChannel, Float> raw = new EnumMap<>(FactoryChannel.class);
        raw.put(FactoryChannel.PEDAL, 34.5f);
        raw.put(FactoryChannel.BRAKE, 0f);
        raw.put(FactoryChannel.STEERING, 65511f);
        raw.put(FactoryChannel.BATTERY, 78f);
        raw.put(FactoryChannel.SELECTOR, 7f);
        Frame factory = PerformanceTelemetry.factoryReadings(2, raw);
        check(factory.get(Metric.SPEED) == 2, "Optional getters preserve live speed");
        check(Unit.RAW.displayWithUnit(factory.get(Metric.PEDAL_INPUT)).equals("34.5 raw"), "Pedal keeps its raw units");
        check(factory.get(Metric.BRAKE_INPUT) == 0, "Released brake remains a reading");
        check(factory.get(Metric.STEERING_ANGLE) == -2.5f, "Unsigned steering wraps to its signed angle");
        check(factory.get(Metric.BATTERY_CHARGE) == 78, "Battery charge in percent");
        check(Unit.SELECTOR.display(factory.get(Metric.GEAR_SELECTOR)).equals("R"), "Legacy reverse selector");
        testFactoryCharge();
        check(Float.isNaN(FactoryChannel.SELECTOR.displayValue(4)), "Unknown selector stays blank");
        raw.put(FactoryChannel.SELECTOR, 0f);
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(24, raw).get(Metric.GEAR_SELECTOR)),
                "An unconfirmed zero must not show Park while moving");
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(0, raw).get(Metric.GEAR_SELECTOR)),
                "Stopping does not confirm Park when a getter is stuck at zero");
        check(PerformanceTelemetry.factoryReadings(0, raw, 1).get(Metric.GEAR_SELECTOR) == 0,
                "Only a stopped observation with independent Park confirmation may show P");
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(0, raw, 0).get(Metric.GEAR_SELECTOR)),
                "Not Park cannot distinguish D, R or N");
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(8, raw, 1).get(Metric.GEAR_SELECTOR)),
                "Do not show Park even when the Park flag disagrees with movement");
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(Float.NaN, raw, 1).get(Metric.GEAR_SELECTOR)),
                "Missing speed is not evidence of a stop");
        raw.put(FactoryChannel.SELECTOR, 5f);
        check(PerformanceTelemetry.factoryReadings(0, raw, 0).get(Metric.GEAR_SELECTOR) == 3,
                "A supported explicit drive code still displays D at a stop");
        check(Float.isNaN(PerformanceTelemetry.factoryReadings(0, raw, 1).get(Metric.GEAR_SELECTOR)),
                "Contradictory Park and Drive inputs cannot establish a gear");
        raw.put(FactoryChannel.SELECTOR, 15f);
        raw.put(FactoryChannel.BATTERY, 255f);
        Frame unsupported = PerformanceTelemetry.factoryReadings(0, raw);
        check(Float.isNaN(unsupported.get(Metric.GEAR_SELECTOR)) && Float.isNaN(unsupported.get(Metric.BATTERY_CHARGE)),
                "Unknown gearbox codes and invalid SoC are never presented as measured values");

        Frame engine = PerformanceTelemetry.nModePower(nModePacket(9600, 25, 1500));
        check(engine.get(Metric.RPM) == 2400, "N Mode engine speed scale");
        check(Unit.PSI.displayWithUnit(engine.get(Metric.BOOST)).equals("14.7 psi"), "N Mode boost is gauge pressure");
        check(PerformanceTelemetry.nModePower(nModePacket(3200, 25, 720)).get(Metric.BOOST) == 0,
                "Valid vacuum-sized difference displays zero boost");
        check(!PerformanceTelemetry.nModePower(new byte[7]).hasReadings(), "Unknown N Mode packet stays blank");
        check(!PerformanceTelemetry.nModePower(nModePacket(65535, 25, 1500)).hasReadings(), "Invalid RPM packet stays blank");
        check(Float.isNaN(PerformanceTelemetry.nModePower(nModePacket(9600, 25, 4095)).get(Metric.BOOST)),
                "Invalid boost field stays blank");

        Frame temps = PerformanceTelemetry.nModeTemperatures(new byte[] {(byte) 176, (byte) 184});
        Frame combined = factory.withReadingsFrom(engine).withReadingsFrom(temps);
        check(combined.get(Metric.SPEED) == 2 && combined.get(Metric.RPM) == 2400, "Both live feeds survive merging");
        check(combined.get(Metric.OIL_TEMP) == 92 && combined.get(Metric.COOLANT_TEMP) == 90, "N Mode temperature units");

        check(Float.isNaN(PerformanceTelemetry.nModeTemperatures(new byte[] {-1, 100}).get(Metric.OIL_TEMP)),
                "Unavailable temperature sentinel stays blank");
        testEngineOutput();
        testHistory();
        System.out.println("Performance telemetry checks passed.");
    }

    private static void testFactoryCharge() {
        EnumMap<FactoryChannel, Float> raw = new EnumMap<>(FactoryChannel.class);
        raw.put(FactoryChannel.BATTERY, 0f);
        Frame unsupported = PerformanceTelemetry.factoryReadings(Float.NaN, raw);
        check(!unsupported.hasReadings() && Float.isNaN(unsupported.get(Metric.BATTERY_CHARGE)),
                "A factory charge of zero is unavailable, not evidence of a live 12V reading");
        for (Unit unit : Metric.BATTERY_CHARGE.units()) {
            check(unit.displayWithUnit(unsupported.get(Metric.BATTERY_CHARGE)).equals("—"),
                    "Unavailable charge shows no value or units");
        }
        for (float invalid : new float[]{-0f, -1, 100.1f, 255, Float.NaN, Float.POSITIVE_INFINITY}) {
            check(Float.isNaN(FactoryChannel.BATTERY.displayValue(invalid)), "Invalid battery reading stays blank");
        }
        for (float percent : new float[]{0.25f, 1, 78.5f, 100}) {
            check(FactoryChannel.BATTERY.displayValue(percent) == percent, "Keep positive battery percentages unscaled");
        }
        check(Unit.FRACTION.display(FactoryChannel.BATTERY.displayValue(78)).equals("0.78"),
                "Charge converts to a fraction only for display");
        raw.put(FactoryChannel.PEDAL, 0f);
        raw.put(FactoryChannel.BRAKE, 0f);
        raw.put(FactoryChannel.STEERING, 0f);
        Frame stopped = PerformanceTelemetry.factoryReadings(0, raw, 1);
        check(stopped.get(Metric.SPEED) == 0 && stopped.get(Metric.PEDAL_INPUT) == 0
                && stopped.get(Metric.BRAKE_INPUT) == 0 && stopped.get(Metric.STEERING_ANGLE) == 0
                && stopped.get(Metric.GEAR_SELECTOR) == 0 && Float.isNaN(stopped.get(Metric.BATTERY_CHARGE)),
                "Rejecting factory charge zero must not suppress real zeros in the same poll");
    }

    private static void testEngineOutput() {
        NModeOutput output = new NModeOutput();
        byte[] power = nModePacket(21008, 25, 1500);
        power[0] = (byte) 208;
        power[4] |= 3;
        power[6] |= 10; // Reference code 40 corresponds to 400 N·m.
        byte[] friction = new byte[8];
        friction[3] = 16;

        output.acceptPower(power, PerformanceTelemetry.nModePower(power).get(Metric.RPM), 100);
        check(!output.readings(100).hasReadings(), "Output waits for friction");
        output.acceptFriction(friction, 150);
        Frame measured = output.readings(150);
        check(Unit.NM.displayWithUnit(measured.get(Metric.TORQUE)).equals("300 N·m"), "Torque uses net ECU fraction");
        check(Unit.HP.displayWithUnit(measured.get(Metric.POWER)).equals("221 hp"), "Power derives from torque and RPM");
        check(Unit.KW.displayWithUnit(measured.get(Metric.POWER)).equals("165 kW"), "Power unit conversion");

        byte[] ordinary = power.clone();
        ordinary[4] &= ~3;
        ordinary[0] = (byte) 144;
        output.acceptPower(ordinary, 4500, 300);
        Frame current = output.readings(300);
        check(Unit.NM.display(current.get(Metric.TORQUE)).equals("200"), "A non-reference page keeps the valid reference");
        check(output.peakPower() == measured.get(Metric.POWER), "A newer lower sample preserves the power peak");
        check(output.peakTorque() == measured.get(Metric.TORQUE), "A newer lower sample preserves the torque peak");
        check(output.expiryDelayMs(2649) == 1 && !output.readings(2650).hasReadings(),
                "Output expires with the older friction sample");

        output.acceptFriction(friction, 2670);
        check(output.readings(2670).hasReadings(), "Fresh friction restores output");
        output.acceptPower(ordinary, 0, 2700);
        check(output.readings(2700).get(Metric.POWER) == 0, "Stopped engine shows zero with valid inputs");
        output.acceptFriction(new byte[7], 2701);
        check(!output.readings(2701).hasReadings(), "Malformed friction does not hold an old value");

        output.acceptFriction(friction, 60100);
        output.acceptPower(ordinary, 4500, 60100);
        check(!output.readings(60100).hasReadings(), "Expired reference does not return an estimate");
        NModeOutput newConnection = new NModeOutput();
        newConnection.acceptFriction(friction, 60101);
        newConnection.acceptPower(ordinary, 4500, 60101);
        check(!newConnection.readings(60101).hasReadings(), "A new connection waits for its own reference");
    }

    private static void testHistory() {
        PerformanceHistory history = new PerformanceHistory();
        Frame missing = PerformanceTelemetry.vehicleUnavailable();
        history.add(100, speedOnly(2));
        history.add(225, missing);
        check(history.timeAt(0) == 100 && history.valueAt(0, Metric.SPEED) == 2, "History keeps timestamps and values");
        check(Float.isNaN(history.valueAt(1, Metric.SPEED)), "Missing samples stay missing in the graph");
        for (int i = 2; i < 400; i++) history.add(100 + 125L * i, speedOnly(4));
        check(history.size() < 400 && history.timeAt(0) > 100, "History rolls without unbounded storage");
        check(history.timeAt(history.size() - 1) == 49975, "The newest sample survives the wrap");
        history.clear();
        check(history.size() == 0, "A mode change drops old graph samples");
    }

    private static Frame speedOnly(float kmh) {
        return PerformanceTelemetry.factoryReadings(kmh, Collections.<FactoryChannel, Float>emptyMap());
    }

    private static byte[] nModePacket(int rpmCode, int ambientCode, int pressureCode) {
        return new byte[] {0, (byte) (rpmCode >>> 8), (byte) rpmCode, 0,
                (byte) (ambientCode << 2), (byte) (pressureCode >>> 4), (byte) (pressureCode << 4), 0};
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}

package one.ndash;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.SignalHealth.State;
import static one.ndash.NDashSettingsTest.require;

final class TemperatureSamplesTest {
    public static void main(String[] args) {
        TemperatureSamples unknown = TemperatureSamples.EMPTY;
        require(unknown.oil.state(1000) == State.UNSEEN && Float.isNaN(unknown.coolant.display(1000)), "no manufactured temperatures on launch");
        TemperatureSamples first = receive(unknown, 1000, 160, 180);
        require(first.oil.display(1000) == 80 && first.coolant.display(1000) == 87, "both incoming readings decode as before");
        TemperatureSamples oneMissing = receive(first, 1100, 255, 184);
        require(oneMissing.oil.display(1100) == 80 && oneMissing.oil.state(1100) == State.HELD && oneMissing.oil.seenAt == 1000,
                "bad oil does not erase the recent readout or refresh its age");
        require(oneMissing.coolant.display(1100) == 90 && oneMissing.coolant.state(1100) == State.LIVE, "coolant updates independently");
        require(Float.isNaN(oneMissing.freshFrame(1100).get(Metric.OIL_TEMP)) && oneMissing.freshFrame(1100).get(Metric.COOLANT_TEMP) == 90,
                "held oil is not written to logs as a new sample");
        require(first.oil.state(10999) == State.LIVE && first.oil.state(11000) == State.HELD, "silence has a visible last-known state after freshness expires");
        TemperatureSamples malformed = oneMissing.accept(PerformanceTelemetry.nModeTemperatures(new byte[]{1}), 29000);
        require(malformed.oil.display(30999) == 80 && malformed.coolant.display(30999) == 90, "malformed packets hold only the original samples");
        require(Float.isNaN(malformed.oil.display(31000)) && malformed.oil.state(31000) == State.STALE && malformed.coolant.display(31000) == 90,
                "oil expires independently; invalid packets cannot prolong its display");
        require(Float.isNaN(malformed.coolant.display(31100)) && !malformed.freshFrame(31100).hasReadings(), "both expired channels are unavailable");
        TemperatureSamples resumed = receive(malformed, 32000, 164, 255);
        require(resumed.oil.display(32000) == 83 && resumed.oil.state(32000) == State.LIVE
                && Float.isNaN(resumed.coolant.display(32000)), "a resumed oil packet does not resurrect expired coolant");
        require(receive(resumed, 31999, 165, 185) == resumed, "older observations cannot replace the latest snapshot");
        testColdOil();
        System.out.println("NDash temperature retention, logging gaps, expiry, recovery and cold oil checks passed.");
    }

    private static void testColdOil() {
        TemperatureSamples cold = receive(TemperatureSamples.EMPTY, 1000, 133, 255);
        require(cold.oil.display(1000) == 59.75f && cold.freshFrame(1000).hasColdOil(),
                "Use unrounded oil Celsius even when coolant is unavailable");
        require(!cold.freshFrame(999).hasColdOil() && cold.freshFrame(10999).hasColdOil()
                && !cold.freshFrame(11000).hasColdOil() && !cold.freshFrame(31000).hasColdOil(),
                "Only live oil qualifies, never a future, held or stale value");
        TemperatureSamples missing = receive(cold, 1100, 255, 100);
        require(missing.oil.state(1100) == State.HELD && !missing.freshFrame(1100).hasColdOil(),
                "A held oil value and a fresh cold coolant reading cannot trigger the reminder");
        require(!cold.accept(PerformanceTelemetry.nModeTemperatures(new byte[]{1}), 1100).freshFrame(1100).hasColdOil()
                && !TemperatureSamples.EMPTY.freshFrame(1100).hasColdOil(), "Malformed and new sessions clear the reminder");
        require(receive(missing, 1200, 40, 184).freshFrame(1200).hasColdOil(),
                "Fresh subzero oil restores the reminder independently of hot coolant");
        require(!receive(cold, 1200, 134, 100).freshFrame(1200).hasColdOil(), "Oil above the threshold clears the reminder");
        for (float invalidOrWarm : new float[]{60, Float.NaN, Float.NEGATIVE_INFINITY, -41}) {
            PerformanceTelemetry.Frame sample = PerformanceTelemetry.Frame.fromValues(
                    new Metric[]{Metric.OIL_TEMP}, new float[]{invalidOrWarm});
            require(!sample.hasColdOil(), "At 60 °C or with invalid oil, stay silent");
        }
    }

    private static TemperatureSamples receive(TemperatureSamples prior, long at, int oil, int coolant) {
        return prior.accept(PerformanceTelemetry.nModeTemperatures(new byte[]{(byte) oil, (byte) coolant}), at);
    }
}

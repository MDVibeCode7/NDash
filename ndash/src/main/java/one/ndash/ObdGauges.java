// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Only shared units and meanings reach existing gauges. Input has already passed its individual lease. */
final class ObdGauges {
    private static final Metric[] CHANNELS = {Metric.SPEED, Metric.RPM, Metric.OIL_TEMP, Metric.COOLANT_TEMP, Metric.BOOST};
    static final ObdGauges EMPTY = new ObdGauges();
    final Frame frame;
    final TemperatureSamples temperatures;

    private ObdGauges() {
        frame = PerformanceTelemetry.vehicleUnavailable();
        temperatures = TemperatureSamples.EMPTY;
    }

    ObdGauges(float speed, float rpm, float oil, float coolant, float map, float baro, long oilAt, long coolantAt) {
        // The existing boost dial shows positive gauge pressure, not vacuum or manifold absolute pressure.
        float boost = map > 0 && baro > 0 ? Math.max(0, map - baro) / PerformanceTelemetry.KPA_PER_PSI : Float.NaN;
        frame = Frame.fromValues(CHANNELS, new float[]{speed, rpm, oil, coolant, boost});
        temperatures = TemperatureSamples.fromAdapter(oil, oilAt, coolant, coolantAt);
    }
}

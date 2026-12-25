// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.EnumMap;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

final class DashboardUnits {
    private final EnumMap<Metric, Unit> selections = new EnumMap<>(Metric.class);

    Unit get(Metric metric) {
        Unit value = selections.get(metric);
        return value == null ? metric.defaultUnit() : value;
    }

    boolean set(Metric metric, String id) {
        for (Unit candidate : options(metric)) {
            if (candidate.name().equals(id)) {
                selections.put(metric, candidate);
                return true;
            }
        }
        return false;
    }

    static Unit[] options(Metric metric) { return metric.units(); }
}

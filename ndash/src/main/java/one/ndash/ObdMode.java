// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

/** The display policy is separate from vehicle permissions, logs and the timing clock. */
enum ObdMode {
    FACTORY("Factory Data", "Use the radio’s built-in readings. No adapter needed."),
    ASSIST("Factory Data + OBD Assist", "Keep factory readings. Fill gaps from your adapter."),
    ONLY("OBD Data Only", "Use the adapter for gauges. No fallback if it disconnects.");

    PerformanceTelemetry.Frame select(PerformanceTelemetry.Frame factory, ObdGauges adapter) {
        if (this == ONLY) return adapter.frame;
        return this == ASSIST ? adapter.frame.withReadingsFrom(factory) : factory;
    }

    TemperatureSamples temperatures(TemperatureSamples factory, ObdGauges adapter, long now) {
        if (this == ONLY) return adapter.temperatures;
        return this == ASSIST ? factory.fillMissing(adapter.temperatures, now) : factory;
    }

    final String label, hint;
    ObdMode(String label, String hint) { this.label = label; this.hint = hint; }
}

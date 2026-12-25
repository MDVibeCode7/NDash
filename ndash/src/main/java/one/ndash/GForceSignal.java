// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Two axes from the existing, read-only factory N Mode G-force callback. */
final class GForceSignal {
    static final long MAX_AGE_MS = 1500;
    private static final int NEUTRAL_CODE = 0x8000;
    private static final double G_PER_COUNT = 0.000127465;
    private static final Metric[] AXES = {Metric.G_LATERAL, Metric.G_LONGITUDINAL};
    private Frame latest = PerformanceTelemetry.vehicleUnavailable();
    private long expiresAt;

    void accept(byte[] packet, long now) {
        latest = decode(packet);
        expiresAt = now + MAX_AGE_MS;
    }

    Frame readings(long now) {
        return now < expiresAt ? latest : PerformanceTelemetry.vehicleUnavailable();
    }

    private static Frame decode(byte[] bytes) {
        if (bytes == null || bytes.length != 8) return PerformanceTelemetry.vehicleUnavailable();
        // Layout observed on the Veloster N N Mode callback; see docs/references.md.
        int lat = unsignedWord(bytes, 0);
        int lon = unsignedWord(bytes, 4);
        if (lat == 0 && lon == 0) return PerformanceTelemetry.vehicleUnavailable(); // Padding, not neutral.
        int flags = bytes[2] & 0xff;
        float lateral = axis(lat, flags & 0xf, +1);
        float longitudinal = axis(lon, flags >>> 4, -1);
        if (Float.isNaN(lateral) && Float.isNaN(longitudinal)) return PerformanceTelemetry.vehicleUnavailable();
        return Frame.fromValues(AXES, new float[] {lateral, longitudinal});
    }

    private static int unsignedWord(byte[] bytes, int base) {
        return (bytes[base] & 0xff) * 256 + (bytes[base + 1] & 0xff);
    }

    private static float axis(int code, int status, int direction) {
        if (status != 0 || code == 0xffff) return Float.NaN;
        return (float) ((code - NEUTRAL_CODE) * direction * G_PER_COUNT);
    }

    static Dot project(float lateral, float longitudinal) {
        if (Float.isNaN(lateral) || Float.isInfinite(lateral)
                || Float.isNaN(longitudinal) || Float.isInfinite(longitudinal)) return null;
        double reach = Math.max(1, Math.hypot(lateral, longitudinal));
        return new Dot((float) (lateral / reach), (float) (longitudinal / reach));
    }

    static final class Dot {
        final float x, y;
        Dot(float x, float y) { this.x = x; this.y = y; }
    }
}

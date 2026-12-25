// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Dimensionless illustration geometry, not a steering ratio or vehicle path model. */
final class SteeringVisual {
    private static final float MAX_TIP_OFFSET = .60f;
    private static final float DEGREES_FOR_HALF_DEFLECTION = 120f;
    private static final float NEAR_HALF_LANE = .40f;
    private static final float FAR_HALF_LANE = .23f;

    static int directionOrUnset(int direction) {
        return direction == 1 || direction == -1 ? direction : 0;
    }

    /** Positive offsets point right. NaN keeps missing and uncalibrated distinct from live zero. */
    static float tipOffset(float degrees, int direction) {
        int sign = directionOrUnset(direction);
        if (sign == 0 || Float.isNaN(degrees) || Float.isInfinite(degrees)) return Float.NaN;
        if (degrees == 0) return 0;
        return sign * MAX_TIP_OFFSET * (degrees / (DEGREES_FOR_HALF_DEFLECTION + Math.abs(degrees)));
    }

    /** Progress runs from the car (0) to the far edge (1); edge is left (-1), center (0) or right (+1). */
    static float laneX(float tipOffset, float progress, int edge) {
        float halfLane = NEAR_HALF_LANE + (FAR_HALF_LANE - NEAR_HALF_LANE) * progress;
        return tipOffset * progress * progress + edge * halfLane;
    }

    private SteeringVisual() {}
}

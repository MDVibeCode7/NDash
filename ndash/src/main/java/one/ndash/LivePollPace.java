// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Main-thread, per connection. These are pauses after delivery, never deadlines to catch up to. */
final class LivePollPace {
    private static final int ORDINARY_MS = 125, QUICK_MS = 64;
    private static final int MAX_WORK_MS = 16, MAX_TURN_MS = 40, CLEAN_ROUNDS = 4;
    private static final int LIGHT_WORK_MS = 6, LIGHT_TURN_MS = 12, LIGHT_ROUNDS = 12;
    private int clean, light;
    private boolean interrupted;

    // A short interruption can begin and end before either the next request or its reply.
    void interrupt() { interrupted = true; }

    // Restore the *remaining* pause if focus, freshness or the dashboard workload changed
    // after posting. Even an overdue dispatch must discard the old qualification.
    long dispatchDelay(boolean liveDashboard, long sinceDeliveryMs, boolean displayOnly) {
        if (interrupted || !liveDashboard) {
            interrupted = false;
            boolean wasQuick = clean == CLEAN_ROUNDS;
            clean = light = 0;
            return wasQuick ? Math.max(0L, ORDINARY_MS - sinceDeliveryMs) : 0;
        }
        // A busy main queue can delay dispatch before the request-to-delivery clock even starts.
        int basePause = clean == CLEAN_ROUNDS ? QUICK_MS : ORDINARY_MS;
        if (!displayOnly || sinceDeliveryMs > basePause + LIGHT_TURN_MS) {
            boolean wasLight = light == LIGHT_ROUNDS;
            light = 0;
            return wasLight ? Math.max(0L, QUICK_MS - sinceDeliveryMs) : 0;
        }
        return 0;
    }

    int nextDelay(boolean liveDashboard, boolean validSpeed, long workMs, long requestToDeliveryMs,
                  long workAfterSpeedMs, boolean displayOnly) {
        if (interrupted || !liveDashboard || !validSpeed || workMs < 0 || workMs > MAX_WORK_MS
                || requestToDeliveryMs < workMs || requestToDeliveryMs > MAX_TURN_MS
                || workAfterSpeedMs < 0 || workAfterSpeedMs > workMs) {
            interrupted = false;
            clean = light = 0;
            return ORDINARY_MS;
        }
        if (clean < CLEAN_ROUNDS) clean++;
        if (!displayOnly || workMs > LIGHT_WORK_MS || requestToDeliveryMs > LIGHT_TURN_MS) light = 0;
        else if (light < LIGHT_ROUNDS) light++;
        // Only count the trailing work already paid after observing speed. Never subtract
        // queue time or the speed getter: both requests and speed observations stay >=64 ms apart.
        if (light == LIGHT_ROUNDS) return QUICK_MS - (int) workAfterSpeedMs;
        return clean == CLEAN_ROUNDS ? QUICK_MS : ORDINARY_MS;
    }
}

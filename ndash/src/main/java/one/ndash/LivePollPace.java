// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Main-thread, per connection. These are pauses after delivery, never deadlines to catch up to. */
final class LivePollPace {
    private static final int ORDINARY_MS = 125, QUICK_MS = 64;
    private static final int MAX_WORK_MS = 16, MAX_TURN_MS = 40, CLEAN_ROUNDS = 4;
    private int clean;

    // A queued quick poll can lose focus. Revoke it even if the ordinary pause has elapsed.
    long dispatchDelay(boolean liveDashboard, long sinceDeliveryMs) {
        if (liveDashboard) return 0;
        boolean wasQuick = clean == CLEAN_ROUNDS;
        clean = 0;
        return wasQuick ? Math.max(0L, ORDINARY_MS - sinceDeliveryMs) : 0;
    }

    int nextDelay(boolean liveDashboard, boolean validSpeed, long workMs, long requestToDeliveryMs) {
        if (!liveDashboard || !validSpeed || workMs < 0 || workMs > MAX_WORK_MS
                || requestToDeliveryMs < workMs || requestToDeliveryMs > MAX_TURN_MS) {
            clean = 0;
        } else if (clean < CLEAN_ROUNDS) {
            clean++;
        }
        return clean == CLEAN_ROUNDS ? QUICK_MS : ORDINARY_MS;
    }
}

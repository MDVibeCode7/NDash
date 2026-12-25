// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Session-local policy. All transitions happen under Session's lock; no timers, I/O or factory calls here. */
final class FeedRecovery {
    enum State { OPENING, REGISTERED, REFRESHING, RETRYABLE, DENIED, UNAVAILABLE, DETACH_FAILED }
    enum Reason { CONNECT, FIRST_TEMP, TEMP_GAP, SILENT }
    private static final long WAIT = 10_000;
    private long opened, next, thermal = -1, running = -1;
    private int streak, attempts;
    private boolean coldProbe, queued;
    private long evidenceAt = -1;
    private Reason pending;
    State state = State.OPENING;

    void opened(long now) {
        opened = now;
        next = now + WAIT;
    }

    void rpm(long at, float rpm) {
        if (at <= running || !(rpm > 0)) return;
        running = at;
    }

    boolean temperature(long at, boolean valid) {
        if (at < thermal) return false;
        // Invalid packets are still deliveries: re-registering cannot fix a missing sensor.
        thermal = at;
        if (!valid) return false;
        streak = 0;
        next = at + WAIT;
        return true;
    }

    private Reason reason(long now) {
        if (now < next || attempts >= 5 || streak >= 3) return null;
        if (state == State.RETRYABLE) return Reason.CONNECT;
        if (state != State.REGISTERED || now - Math.max(thermal, opened) < WAIT) return null;
        if (running >= 0 && now >= running && now - running < 1500)
            return thermal < 0 ? Reason.FIRST_TEMP : Reason.TEMP_GAP;
        if (evidenceAt < 0 || now < evidenceAt || now - evidenceAt >= 500) return null;
        if (running < 0 && thermal < 0 && coldProbe) return null;
        return Reason.SILENT;
    }

    boolean queue(long now, long motionAt) {
        // Recheck the original speed receipt on the worker, not the time it was queued.
        evidenceAt = motionAt <= now ? motionAt : -1;
        if (queued || reason(now) == null) return false;
        return queued = true;
    }

    Reason begin(long now) {
        queued = false;
        Reason cause = reason(now);
        if (cause == null) return null;
        if (cause == Reason.SILENT && running < 0 && thermal < 0) coldProbe = true;
        attempts++;
        next = now + (WAIT << ++streak);
        state = State.REFRESHING;
        return pending = cause;
    }

    boolean recovered() {
        if (pending == null) return false;
        pending = null;
        return true;
    }

    int attemptsUsed() { return attempts; }

    String caption() {
        if (state == State.REFRESHING) return "Refreshing listener";
        if (state == State.RETRYABLE) return "Connection failed";
        if (state == State.DETACH_FAILED) return "Refresh paused";
        if (attempts == 0) return "";
        return "Retries: " + attempts + (pending != null ? " · awaiting temps" : " · temps returned");
    }
}

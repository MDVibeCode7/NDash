// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** One foreground display session. Only the last mode and its timing may cross a Home visit. */
final class DriveModeLink {
    static final String BADGE = "driveModeBadge", AUTO = "driveModeTheme";
    static final String SAVED = "SAVED";
    // Limit time away from the feed, not the length of an unchanged drive.
    private static final long RETURN_WINDOW_MS = 300_000L;
    private static final long SILENCE_MS = PerformanceTelemetry.ENGINE_SAMPLE_MAX_AGE_MS;

    enum Mode {
        NORMAL(0, "Normal", DashboardTheme.ORIGINAL), SPORT(1, "Sport", DashboardTheme.CARBON),
        ECO(2, "Eco", DashboardTheme.PURE), N(6, "N", DashboardTheme.N_MODE_INSPIRED),
        CUSTOM_1(4, "N Custom 1", DashboardTheme.ICE), CUSTOM_2(13, "N Custom 2", DashboardTheme.N_SLATE);

        final int code;
        final String title, key;
        final DashboardTheme initial;
        Mode(int code, String title, DashboardTheme initial) {
            this.code = code; this.title = title; this.initial = initial;
            key = "driveModeLook." + name();
        }

        static Mode decode(int raw) {
            for (Mode mode : values()) if (mode.code == raw) return mode;
            return null;
        }

        // Null means leave the active manual / Garage palette untouched.
        DashboardTheme theme(String setting) {
            if (setting == null) return initial;
            for (DashboardTheme theme : DashboardTheme.values()) if (theme.name().equals(setting)) return theme;
            return null;
        }
    }

    static final class Last {
        final Mode mode;
        final long receiptNs;
        final long pausedAtMs;
        private Last(Mode mode, long receiptNs, long pausedAtMs) {
            this.mode = mode;
            this.receiptNs = receiptNs;
            this.pausedAtMs = pausedAtMs;
        }
    }

    private final long enabledNs;
    private long newestNs, receiptNs = -1, aliveAt = -1;
    private Last pending;
    private Mode mode;

    DriveModeLink(long enabledNs) { this(enabledNs, null); }
    DriveModeLink(long enabledNs, Last last) {
        this.enabledNs = newestNs = enabledNs;
        if (last != null && last.receiptNs < enabledNs && last.pausedAtMs <= enabledNs / 1_000_000L) pending = last;
    }

    synchronized Last remember(long now) {
        if (current(now) != null) return new Last(mode, receiptNs, now);
        // Another pause before first RPM: pass the same handoff on, not a new lease.
        if (pending == null || now < enabledNs / 1_000_000L || now - pending.pausedAtMs >= RETURN_WINDOW_MS) return null;
        return pending;
    }

    // A radio can be registering before it has a profile. Give it one more chance
    // with a live engine feed, even if the badge is showing a previous session's mode.
    private enum Retry { AVAILABLE, QUEUED, DISPATCHED }
    private Retry retry = Retry.AVAILABLE;
    synchronized boolean reserveRetry(long now, long rpmNs) {
        if (retry != Retry.AVAILABLE || rpmNs < enabledNs || now - enabledNs / 1_000_000L < 500 || !needsRead()) return false;
        retry = Retry.QUEUED;
        return true;
    }

    // A queued task prevents duplicate posts. Only starting a reader spends the retry.
    synchronized void finishRetry(boolean dispatched) {
        if (retry == Retry.QUEUED) retry = dispatched ? Retry.DISPATCHED : Retry.AVAILABLE;
    }

    synchronized boolean needsRead() { return receiptNs < enabledNs; }

    // A startup read is display-only. Never advance the ordering fence for real callbacks:
    // an event received just before the read can still be waiting on the session lock.
    synchronized void snapshot(int raw, long startedNs, long now) {
        long started = startedNs / 1_000_000L;
        if (startedNs < enabledNs || receiptNs >= enabledNs || now < started || now - started >= 500) return;
        Mode next = Mode.decode(raw);
        if (next == null) return;
        pending = null;
        mode = next;
        receiptNs = startedNs;
        aliveAt = started;
    }

    synchronized void report(int raw, long ns) {
        if (ns < 0 || ns <= newestNs) return;
        newestNs = ns;
        // A placeholder orders callbacks but is neither a mode change nor a heartbeat.
        Mode next = Mode.decode(raw);
        if (next == null) return;
        pending = null;
        receiptNs = ns;
        mode = next;
        aliveAt = ns / 1_000_000L;
    }

    // RPM only establishes feed continuity. It never changes the mode's original receipt time.
    synchronized void heartbeat(long at) {
        if (pending != null) {
            long sinceStart = at - enabledNs / 1_000_000L;
            if (sinceStart < 0) return;
            if (sinceStart < SILENCE_MS && at - pending.pausedAtMs < RETURN_WINDOW_MS) {
                mode = pending.mode;
                receiptNs = pending.receiptNs;
                aliveAt = at;
            }
            pending = null;
            return;
        }
        if (mode == null || at <= aliveAt) return;
        if (at - aliveAt >= SILENCE_MS) mode = null;
        aliveAt = at;
    }

    synchronized Mode current(long now) {
        if (pending != null && now - enabledNs / 1_000_000L >= SILENCE_MS) pending = null;
        if (mode == null || now < receiptNs / 1_000_000L) return null;
        if (now - aliveAt >= SILENCE_MS) mode = null;
        return mode;
    }
}

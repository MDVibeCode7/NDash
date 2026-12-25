// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.os.Handler;
import android.os.SystemClock;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import one.ndash.FactoryGetter.Status;
import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Unit;

/** One foreground session. Never modify a factory round or use charge to infer vehicle state. */
final class BatteryCharge {
    private static final long PERIOD_MS = 1000, READ_LIMIT_MS = 500, MAX_AGE_MS = 1500;
    // A blocked vendor call cannot queue follow-ups or occupy the speed, mode or lamp worker.
    private static final Executor WORKER = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>());
    private final BcmChargeReader reader;
    private final Handler main;
    private final Executor worker;
    private volatile Object pending;
    private boolean fallback;
    private long nextRead;
    private Reading latest;

    static final class Reading {
        final float percent;
        final long at;
        final String source;
        Reading(float percent, long at, String source) {
            this.percent = percent;
            this.at = at;
            this.source = source;
        }
        static Reading missing(long at, String reason) { return new Reading(Float.NaN, at, reason); }
    }

    BatteryCharge(ClassLoader loader, Handler main) { this(loader, main, WORKER); }
    BatteryCharge(ClassLoader loader, Handler main, Executor worker) {
        this.reader = new BcmChargeReader(loader);
        this.main = main;
        this.worker = worker;
    }

    void stop() {
        fallback = false;
        pending = null;
        latest = null;
    }

    void observe(FactoryGetter.Sample sample, long at, long now) {
        if (sample == null) stop();
        else observe(sample.status, sample.raw, sample.nonFinite, at, now);
    }

    // Legacy raw callers use (NaN, -1) for an absent service. Never pass a sanitized frame here.
    void observe(float raw, long at, long now) {
        Status status = Float.isNaN(raw) && at == -1 ? Status.NO_SERVICE : Status.VALUE;
        observe(status, raw, false, at, now);
    }

    // Only confirmed absence, a null reply or an exact placeholder permits BCM.
    private void observe(Status status, float raw, boolean nonFinite, long at, long now) {
        boolean absent = status == Status.NO_SERVICE && at == -1;
        if (!absent && !fresh(at, now)) {
            stop();
            return;
        }
        if (absent || status == Status.NOT_EXPOSED || (status == Status.NO_VALUE && !nonFinite)
                || (status == Status.VALUE && (raw == 0 || raw == -1))) {
            if (!fallback) latest = null;
            fallback = true;
            return;
        }
        stop();
        float percent = status == Status.VALUE ? FactoryChannel.BATTERY.displayValue(raw) : Float.NaN;
        if (Float.isNaN(percent)) {
            latest = Reading.missing(at, nonFinite || status == Status.VALUE ? "Invalid HSCAN charge" : status.label);
        } else latest = new Reading(percent, at, "HSCAN");
    }

    // Called from the existing sample tick. The deadline includes dispatch and UI delay.
    void refresh(long now) {
        if (!fallback || pending != null || now < nextRead) return;
        nextRead = now + PERIOD_MS;
        Object ticket = new Object();
        pending = ticket;
        try {
            worker.execute(() -> {
                BcmChargeReader.Request request = () -> pending == ticket && timely(now);
                if (pending != ticket) return;
                Reading result = request.active() ? reader.read(now, request) : null;
                main.post(() -> {
                    if (pending != ticket) return;
                    pending = null;
                    latest = result != null && timely(now) ? result : Reading.missing(now, "BCM read timed out");
                });
            });
        } catch (RejectedExecutionException busy) {
            pending = null;
            latest = Reading.missing(now, "BCM reader busy");
        }
    }

    private static boolean timely(long at) {
        long now = SystemClock.elapsedRealtime();
        return now >= at && now - at < READ_LIMIT_MS;
    }

    private static boolean fresh(long at, long now) {
        return at >= 0 && now >= at && now - at < MAX_AGE_MS;
    }

    Reading current(long now) {
        return latest != null && fresh(latest.at, now) && !Float.isNaN(latest.percent) ? latest : null;
    }

    Frame apply(Frame frame, long now) {
        Reading selected = current(now);
        if (selected == null) return frame.withCharge(Float.NaN);
        // Never reinsert primary data into a frame whose HSCAN lease has already expired.
        return fallback ? frame.withCharge(selected.percent) : frame;
    }

    String describe(long now) {
        Reading selected = current(now);
        if (selected != null) return "12V estimate: " + Unit.PERCENT.displayWithUnit(selected.percent)
                + " · " + selected.source + " · read " + (now - selected.at) + " ms ago";
        if (latest != null && fresh(latest.at, now)) return "12V estimate: — · " + latest.source;
        return "12V estimate: — · " + (pending != null ? "Waiting for BCM" : "No recent reading");
    }
}

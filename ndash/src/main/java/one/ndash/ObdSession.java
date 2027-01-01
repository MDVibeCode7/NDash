// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import one.ndash.ObdProtocol.Pid;

/** One foreground connection. The UI reads only the active run's immutable publication. */
final class ObdSession {
    interface Factory { ObdLink create(ObdTarget target) throws IOException; }
    // Bond enumeration and RFCOMM socket creation can block *before* a socket
    // exists to close. Limit the vendor service to one call, without queuing
    // abandoned requests or tying up the Wi-Fi or recording workers.
    private static final ThreadPoolExecutor CLASSIC = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>(), r -> { Thread t = new Thread(r, "NDash pairing"); t.setDaemon(true); return t; });
    private final Factory factory;
    private final ObdProtocol.Clock clock;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(1), r -> new Thread(r, "NDash OBD"));
    private volatile Run active;

    ObdSession(Factory factory, ObdProtocol.Clock clock) {
        this.factory = factory;
        this.clock = clock;
        worker.allowCoreThreadTimeOut(true);
    }

    // Only the activity thread starts or stops a run. Replacing it detaches all outstanding results first.
    void start(ObdTarget target, boolean test) {
        stop();
        if (target == null || worker.isShutdown()) return;
        Run next = new Run(target, test);
        active = next;
        worker.execute(next);
    }

    void stop() {
        Run last = active;
        active = null;
        worker.getQueue().clear();
        if (last == null) return;
        Binding pending = last.pending;
        if (pending != null) pending.cancel();
        ObdLink socket = last.link;
        if (socket != null) socket.close();
    }

    boolean lookup(Runnable request) {
        stop();
        return !worker.isShutdown() && submitClassic(request);
    }

    private static boolean submitClassic(Runnable task) {
        try { CLASSIC.execute(task); return true; }
        catch (RejectedExecutionException busy) { return false; }
    }

    /** Exactly one owner: hand a prepared socket to the run or close it on cancellation. */
    private static final class Binding implements Runnable {
        final Factory factory;
        final ObdTarget target;
        final CountDownLatch done = new CountDownLatch(1);
        private volatile boolean cancelled;
        private ObdLink prepared;

        Binding(Factory factory, ObdTarget target) { this.factory = factory; this.target = target; }

        @Override public void run() {
            try {
                if (cancelled) return;
                ObdLink result = factory.create(target);
                synchronized (this) {
                    if (cancelled) result.close();
                    else prepared = result;
                }
            } catch (IOException | RuntimeException | LinkageError unavailable) {
                // No transport identifiers or platform details in UI errors.
            } finally { done.countDown(); }
        }

        synchronized ObdLink take() throws IOException {
            if (prepared == null || cancelled) throw new IOException("Bluetooth unavailable");
            ObdLink result = prepared;
            prepared = null;
            return result;
        }

        synchronized void cancel() {
            cancelled = true;
            if (prepared != null) prepared.close();
            prepared = null;
            done.countDown();
        }
    }

    void close() { stop(); worker.shutdownNow(); }
    ObdSample latest() {
        Run current = active;
        return current == null ? ObdSample.OFF : current.sample;
    }

    private final class Run implements Runnable {
        final ObdTarget target;
        final boolean test;
        volatile Binding pending;
        volatile ObdLink link;
        volatile ObdSample sample = new ObdSample("Connecting to adapter…");
        Run(ObdTarget target, boolean test) { this.target = target; this.test = test; }

        private ObdLink createLink() throws IOException {
            if (!target.classic) return factory.create(target);
            Binding attempt = new Binding(factory, target);
            pending = attempt;
            try {
                if (active != this || !submitClassic(attempt) || !attempt.done.await(5, TimeUnit.SECONDS))
                    throw new IOException("Bluetooth unavailable");
                return attempt.take();
            } catch (InterruptedException ended) {
                Thread.currentThread().interrupt();
                throw new IOException("Bluetooth cancelled");
            } finally { attempt.cancel(); pending = null; }
        }

        @Override public void run() {
            int failures = 0;
            while (active == this) {
                String issue = target.classic ? "Check pairing and Classic serial access." : "Check the adapter network, IP and port.";
                try {
                    sample = new ObdSample("Connecting to adapter…");
                    link = createLink();
                    if (active != this) return;
                    link.open();
                    if (active != this) return;
                    issue = "No usable OBD reply. Check ignition, ELM compatibility and CAN support.";
                    sample = new ObdSample("Adapter open · checking car support…");
                    ObdProtocol protocol = new ObdProtocol((command, timeout) -> {
                        if (active != this) throw new IOException();
                        return link.exchange(command, timeout);
                    }, clock);
                    protocol.discover();
                    long began = clock.now(), lastGood = -1;
                    int attempted = 0;
                    sample = new ObdSample(protocol, attempted, lastGood);
                    while (active == this) {
                        long start = clock.now();
                        if (test && start - began >= 60000) {
                            sample = new ObdSample("Test ended · test again to apply"); return;
                        }
                        Pid p = protocol.poll();
                        if (active != this) return;
                        attempted |= 1 << p.ordinal();
                        if (!Float.isNaN(protocol.value(p)) && protocol.sampledAt(p) >= 0) {
                            lastGood = protocol.sampledAt(p);
                            issue = "OBD disconnected";
                            failures = 0;
                        }
                        if (clock.now() - (lastGood < 0 ? began : lastGood) >= (lastGood < 0 ? 12000 : 5000)) break;
                        sample = new ObdSample(protocol, attempted, lastGood);
                        if (!delay(Math.max(15, 90 - (clock.now() - start)))) return;
                    }
                } catch (IOException | RuntimeException unavailable) {
                    // Do not put addresses, stack traces or raw responses on screen or into reports.
                } finally {
                    if (link != null) link.close();
                    link = null;
                }
                if (active != this) return;
                if (test || ++failures > 3) { sample = new ObdSample(issue); return; }
                sample = new ObdSample("OBD disconnected · retrying…");
                if (!delay(3000L << (failures - 1))) return;
            }
        }

        private boolean delay(long millis) {
            try {
                // A cancelled retry must not hold a subsequent user test behind the full backoff.
                while (active == this && millis > 0) {
                    long slice = Math.min(100, millis);
                    Thread.sleep(slice); millis -= slice;
                }
                return active == this;
            } catch (InterruptedException ended) { Thread.currentThread().interrupt(); return false; }
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import one.ndash.PerformanceTelemetry.Frame;

/** One bounded worker per foreground recording. The dashboard thread never writes to disk. */
final class Recording {
    private static final int MAX_PENDING = 128;

    interface Listener { void complete(Result result); }

    static final class Result {
        final SessionLog.Entry entry;
        final IOException error;
        Result(SessionLog.Entry entry, IOException error) { this.entry = entry; this.error = error; }
    }

    private final File directory;
    private final long startedAt;
    private final Listener listener;
    private final ArrayDeque<SessionLog.Sample> pending = new ArrayDeque<>();
    private boolean finished;
    private long previousTime = -1;

    Recording(File directory, long startedAt, Listener listener) {
        this.directory = directory;
        this.startedAt = startedAt;
        this.listener = listener;
        new Thread(this::write, "NDash recording").start();
    }

    synchronized boolean offer(long elapsed, Frame sample) {
        if (finished || elapsed <= previousTime || elapsed > SessionLog.MAX_DURATION_MS || pending.size() >= MAX_PENDING) {
            return false;
        }
        previousTime = elapsed;
        pending.add(new SessionLog.Sample(elapsed, sample));
        notifyAll();
        return true;
    }

    synchronized void finish() {
        finished = true;
        notifyAll();
    }

    private synchronized SessionLog.Sample next() throws InterruptedException {
        while (!finished && pending.isEmpty()) wait();
        return pending.poll();
    }

    private void write() {
        SessionLog.Writer writer = null;
        IOException error = null;
        int rows = 0;
        try {
            SessionLog.Sample item;
            while ((item = next()) != null) {
                if (writer == null) {
                    if (!item.values.hasReadings()) continue;
                    writer = new SessionLog.Writer(directory, startedAt);
                }
                writer.append(item);
                rows++;
            }
        } catch (IOException failure) {
            error = failure;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            error = new IOException("Recording interrupted", stopped);
        } finally {
            synchronized (this) {
                finished = true;
                pending.clear();
            }
        }
        SessionLog.Entry entry = null;
        if (writer != null) {
            try { writer.close(); }
            catch (IOException closeFailed) { if (error == null) error = closeFailed; }
            if (rows == 0) SessionLog.delete(directory, writer.entry);
            else entry = writer.entry;
        }
        listener.complete(new Result(entry, error));
    }
}

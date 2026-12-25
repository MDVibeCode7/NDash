// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/** One factory connection. Display only: never supply a sample to Park or the editor. */
final class ParkingBrakeLamp {
    private final Executor worker, main;
    private FactoryGetter getter; // Worker only; do not share the editor's retry state.
    private Object pending;
    private long appliedAt = -1;
    private Runnable listener;

    ParkingBrakeLamp(Executor worker, Executor main) {
        this.worker = worker;
        this.main = main;
    }

    boolean visible(long now) {
        return DctSelectorPreview.freshAt(appliedAt, now);
    }

    long deadline() {
        return appliedAt < 0 ? -1 : appliedAt + ConfirmedDctSelector.DISPLAY_AGE_MS;
    }

    void setListener(Runnable listener) {
        this.listener = listener;
    }

    void clear() {
        publish(-1);
    }

    // Called on the UI thread after a live dashboard poll. Bound freshness by the start
    // of that reading, not by the time the optional getter or UI queue finishes.
    void observe(long at, FactoryGetter.Sample lever, Class<?> api, Object service) {
        if (lever.status != FactoryGetter.Status.SKIPPED) {
            // The editor already checked this round. Even a failure supersedes a late read.
            accept(at, lever);
            return;
        }
        if (api == null || service == null) {
            clear();
            return;
        }
        if (pending != null) return;
        Object request = new Object();
        pending = request;
        try {
            worker.execute(() -> {
                if (getter == null) getter = FactoryGetter.bindHandbrake(api);
                FactoryGetter.Sample sample = getter.read(service, at);
                main.execute(() -> {
                    if (pending == request) accept(at, sample);
                });
            });
        } catch (RejectedExecutionException busy) {
            clear();
        }
    }

    private void accept(long at, FactoryGetter.Sample lever) {
        publish(lever.status == FactoryGetter.Status.VALUE && lever.raw == 1 ? at : -1);
    }

    // UI thread only. A second positive sample changes the deadline even if the icon stays lit.
    private void publish(long at) {
        pending = null;
        if (appliedAt == at) return;
        appliedAt = at;
        if (listener != null) listener.run();
    }
}

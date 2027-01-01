// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import one.ndash.ListenerEvidence.Feed;
import one.ndash.ListenerEvidence.State;

/** One consent-bound extension. N Mode and HSCAN stay owned by the live dashboard. */
final class DiagSurvey {
    // Both operations must return without a Binder call or waiting for the worker.
    interface Subscription {
        void start(ClassLoader loader);
        void close();
    }

    final ListenerEvidence evidence;
    private final DiagReport.Purpose purpose;
    private final VehicleProfile vehicle;
    private Subscription bcm;
    private boolean closed;

    DiagSurvey(long at, DiagReport.Purpose purpose, VehicleProfile vehicle) {
        evidence = new ListenerEvidence(at);
        this.purpose = purpose;
        this.vehicle = vehicle;
    }

    synchronized void open(ClassLoader loader, Subscription receiver) {
        if (closed || bcm != null) return;
        bcm = receiver;
        bcm.start(loader);
    }

    // Run on the existing names-only inventory worker; do not enqueue a second discovery pass.
    void declarations(ClassLoader loader) {
        evidence.state(Feed.CLUSTER, declared(loader, "com.hkmc.cluster.IClusterListener"));
        evidence.state(Feed.MICOM, declared(loader, "com.hkmc.micom.IMicomDataCallback"));
    }

    void busy() {
        evidence.state(Feed.CLUSTER, State.BUSY);
        evidence.state(Feed.MICOM, State.BUSY);
    }

    void hscan(State state, long pairedAt) {
        evidence.state(Feed.HSCAN, state);
        if (pairedAt >= 0) evidence.receive(Feed.HSCAN, "factoryRound", pairedAt, null, null);
    }

    void nMode(FeedRecovery.State state) {
        State outcome;
        switch (state) {
            case REGISTERED: outcome = State.LISTENING; break;
            case OPENING: case REFRESHING: outcome = State.OPENING; break;
            case DENIED: outcome = State.DENIED; break;
            case UNAVAILABLE: outcome = State.UNAVAILABLE; break;
            default: outcome = State.FAILED;
        }
        evidence.state(Feed.N_MODE, outcome);
    }

    // Pause/row-limit revocation cannot wait on a receiver or the log's monitor.
    synchronized void close() {
        if (closed) return;
        closed = true;
        evidence.close();
        if (bcm != null) bcm.close();
        bcm = null;
    }

    String finish(StringBuilder core, long now) {
        close();
        return DiagReport.finish(core, evidence.seal(now), purpose.id, vehicle);
    }

    private static State declared(ClassLoader loader, String name) {
        try { Class.forName(name, false, loader); return State.DISCOVERED_ONLY; }
        catch (SecurityException denied) { return State.DENIED; }
        catch (ClassNotFoundException absent) { return State.UNAVAILABLE; }
        catch (LinkageError incompatible) { return State.INCOMPATIBLE; }
        catch (RuntimeException failure) { return State.FAILED; }
    }
}

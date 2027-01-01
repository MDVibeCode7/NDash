// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.hkmc.micom.DriveMode;
import com.hkmc.micom.NModeListener;
import com.hkmc.micom.NModeManager;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.NModeOutput;

import static one.ndash.PerformanceTelemetry.ENGINE_SAMPLE_MAX_AGE_MS;

/** Subscribes to the factory N Mode receive callbacks under the app's own UID. */
final class FactoryNModeFeed {

    // A stuck OEM getter must not block listener teardown or queue reads across sessions.
    private static final AtomicBoolean MODE_READ_BUSY = new AtomicBoolean();

    private final Context context;
    private final Handler main;
    private final Runnable onUpdate;
    private final GearFeedback feedback;
    private final FeedHealth disconnected = new FeedHealth();
    FeedHealth feeds() { return session == null ? disconnected : session.feeds; }

    private HandlerThread thread;
    private Handler worker;
    private Session session;
    // Only the foreground lifecycle may hand off an immutable pair. Never persisted.
    private TemperatureSamples pausedTemperatures = TemperatureSamples.EMPTY;

    FactoryNModeFeed(Context context, Handler main, Runnable onUpdate, GearFeedback feedback) {
        this.context = context.getApplicationContext();
        this.main = main;
        this.onUpdate = onUpdate;
        this.feedback = feedback;
    }

    private boolean followMode;
    private volatile boolean manualGearEnabled, manualFallbackEnabled;

    static boolean manualGearNativeProfile() {
        return ManualGearPreview.supported(Build.PRODUCT, Build.VERSION.INCREMENTAL);
    }

    // Positive evidence only. No N Mode listener is required to edit a manual car.
    boolean automaticDetected() {
        Session s = session;
        if (s == null) return false;
        synchronized (s) { return s.automaticProfileSeen || s.automaticDetected(); }
    }

    boolean manualGearEnabled() { return manualGearEnabled; }
    boolean manualFallbackEnabled() { return manualFallbackEnabled; }

    void setManualGearEnabled(boolean enabled) {
        Session s = session;
        synchronized (s == null ? this : s) {
            if (manualGearEnabled == enabled) return;
            manualGearEnabled = enabled;
            if (!enabled) manualFallbackEnabled = false;
            if (s != null) s.resetManualGear();
        }
    }

    void setManualFallbackEnabled(boolean enabled) {
        Session s = session;
        synchronized (s == null ? this : s) {
            boolean next = enabled && manualGearEnabled && manualGearNativeProfile();
            if (next == manualFallbackEnabled) return;
            manualFallbackEnabled = next;
            if (s != null) s.resetManualEstimate();
        }
    }

    void manualGearPoll(long now, long at, float speed, float rawSelector, float rawPark) {
        Session s = session;
        if (s == null) return;
        synchronized (s) {
            if (manualGearEnabled) s.pollManual(now, at, speed, rawSelector, rawPark, manualFallbackEnabled);
        }
    }

    // Immutable, display-only. A null label leaves the ordinary selector alone.
    static final class ManualReading {
        final String label;
        final boolean estimated;
        final String reason;
        private final String nativeReason, estimateReason;

        private ManualReading(String label, boolean estimated, String nativeReason, String estimateReason) {
            this.label = label;
            this.estimated = estimated;
            this.nativeReason = nativeReason;
            this.estimateReason = estimateReason;
            if (label == null && estimateReason == null) reason = nativeReason;
            else if (estimateReason == null) reason = "N Mode: " + nativeReason;
            else if (nativeReason.equals(estimateReason)) reason = "N Mode + Estimate: " + nativeReason;
            else reason = "N Mode: " + nativeReason + " · Estimate: " + estimateReason;
        }
    }

    private static final String UNKNOWN_LAYOUT = "layout not recognized";
    private static final ManualReading MANUAL_OFF = new ManualReading(null, false, "6MT off", null);
    private static final ManualReading ESTIMATE_OFF = new ManualReading(null, false, UNKNOWN_LAYOUT, "off");
    private static final ManualReading NO_SESSION = new ManualReading(null, false, "No N Mode session", null);

    ManualReading manualReading(long now) {
        Session s = session;
        if (s == null) return manualGearEnabled ? NO_SESSION : manualGearNativeProfile() ? MANUAL_OFF : ESTIMATE_OFF;
        synchronized (s) {
            if (!manualGearEnabled) return s.nativeManualLayout ? MANUAL_OFF : ESTIMATE_OFF;
            return s.manualReading(now, manualFallbackEnabled);
        }
    }

    String manualGear(long now) { return manualReading(now).label; }

    void followDriveMode(boolean enabled) {
        followMode = enabled;
        Session active = session;
        if (active == null) return;
        DriveModeLink previous = active.driveLink;
        active.follow(enabled);
        DriveModeLink link = active.driveLink;
        if (link != null && link != previous && worker != null) worker.post(() -> active.readInitialMode(link));
    }

    DriveModeLink.Mode driveMode() {
        Session s = session;
        DriveModeLink link = s == null || s.closed ? null : s.driveLink;
        return link == null ? null : link.current(SystemClock.elapsedRealtime());
    }

    void start() { start(null); }

    void restart(DriveModeLink.Last last, boolean manual) {
        // A resume follows pause(), which already retired the old callback. Manual reconnect starts clean.
        if (manual || session != null) stop();
        AdvancedLog log = manual ? feedback.advancedScope() : null;
        if (log != null) log.listener(SystemClock.elapsedRealtime(), "MANUAL", false);
        start(last);
    }

    void start(DriveModeLink.Last last) {
        if (session != null) return;
        if (thread == null) {
            thread = new HandlerThread("NDash N Mode");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        final Session opening = new Session(main, onUpdate, feedback);
        opening.temperatures = pausedTemperatures.forResume(SystemClock.elapsedRealtime());
        pausedTemperatures = TemperatureSamples.EMPTY;
        if (followMode) opening.driveLink = new DriveModeLink(SystemClock.elapsedRealtimeNanos(), last);
        session = opening;
        DriveModeLink initial = opening.driveLink;
        worker.post(() -> {
            opening.open(context);
            opening.readInitialMode(initial);
        });
    }

    // Called by the existing foreground sample tick, never from a draw or an extra polling loop.
    void maintain(long now, long motionAt) {
        final Session active = session;
        if (active == null) return;
        synchronized (active) {
            if (!active.recoveryEligible) return;
            DriveModeLink link = active.driveLink;
            if (link != null && !MODE_READ_BUSY.get() && active.freshModePower(now)
                    && link.reserveRetry(now, active.power.receivedNs)) {
                if (!worker.post(() -> active.retryMode(link))) link.finishRetry(false);
            }
            if (!active.recovery.queue(now, motionAt)) return;
        }
        worker.post(() -> active.refresh(context));
    }

    void noteListener(AdvancedLog log) {
        if (session != null) synchronized (session) {
            log.initialListener(session.recovery.state, session.recovery.attemptsUsed());
            if (log.survey != null) log.survey.nMode(session.recovery.state);
        }
    }

    String recoveryStatus() {
        if (session == null) return "";
        synchronized (session) { return session.recovery.caption(); }
    }

    // Revoke immediately, even if a callback or worker holds Session during pause cleanup.
    void suspendRecovery() {
        Session active = session;
        if (active != null) active.recoveryEligible = false;
    }

    void stop() { disconnect(false); }

    DriveModeLink.Last pause() { return disconnect(true); }

    private DriveModeLink.Last disconnect(boolean rememberForResume) {
        suspendRecovery();
        feedback.factoryObservation.clear();
        pausedTemperatures = TemperatureSamples.EMPTY;
        final Session closing = session;
        session = null;
        if (closing == null) return null;
        DriveModeLink.Last last = closing.detach(rememberForResume);
        if (rememberForResume) pausedTemperatures = closing.temperatures;
        worker.post(new Runnable() {
            @Override public void run() { closing.unregister(); }
        });
        return last;
    }

    void close() {
        stop();
        if (thread != null) thread.quitSafely();
    }

    Frame readings(long now) {
        if (session == null) return PerformanceTelemetry.vehicleUnavailable();
        return session.readings(now);
    }

    long lastValidAt(Metric metric) { return session == null ? -1 : session.lastValidAt(metric); }

    ConfirmedDctSelector.Readout displaySelector(long now, float legacy, boolean parkConfirmed,
                                                 ConfirmedDctSelector.Receipt receipt) {
        boolean fresh = !Float.isNaN(legacy);
        return session == null ? ConfirmedDctSelector.Readout.position(ConfirmedDctSelector.legacySelector(legacy, fresh, parkConfirmed))
                : session.selector.dashboardReadout(now, legacy, fresh, parkConfirmed, receipt);
    }

    private void rejectDrive() {
        AdvancedLog log = feedback.advancedScope();
        if (log != null) log.rejectDrive();
    }

    void stopDctPreview() {
        Session current = session;
        if (current != null) synchronized (current) {
            current.dctPreview.stop();
            rejectDrive();
        }
    }

    DctSelectorPreview.Sample dctPreview(long now, float legacy, ConfirmedDctSelector.Receipt receipt) {
        Session current = session;
        if (current == null) return DctSelectorPreview.Sample.OFF;
        synchronized (current) {
            if (current.closed) return DctSelectorPreview.Sample.OFF;
            if (current.dctPreview.retireNewConflict(now, legacy)) rejectDrive();
            return current.dctPreview.sample(now, legacy, receipt);
        }
    }

    void updateDctPreview(long now, long parkObservedAt, float legacy) {
        Session current = session;
        long at = feedback.factoryObservation.take(now, legacy);
        if (current == null) return;
        // Same lock order as gear and renewal. A later Drive cannot slip between the
        // live cancellation and the refusal of a cached diagnostic candidate.
        synchronized (current) {
            if (current.closed) return;
            if (!current.manualEstimateParkSeen && DctSelectorPreview.freshAt(parkObservedAt, now)) {
                // A verified transmission Park rules out the estimate for this connection,
                // even if subsequent rounds cannot read the ordinary selector or Park.
                current.manualEstimateParkSeen = true;
                current.manualEstimate.clear();
            }
            current.dctPreview.poll(now, at, parkObservedAt, legacy);
            current.selector.delivered(current.dctPreview.parkSnapshot(), now);
            AdvancedLog log = feedback.advancedScope();
            if (log != null) log.deliveredRange(parkObservedAt >= 0, DctSelectorPreview.freshAt(at, now) ? legacy : Float.NaN);
        }
    }

    // Split delivery: do not publish a transient loss of Park ahead of the pending range.
    void updateDctPreviewPark(long parkObservedAt) {
        long now = SystemClock.elapsedRealtime();
        if (parkObservedAt < 0 && feedback.factoryObservation.deferToRange()) return;
        updateDctPreview(now, parkObservedAt, Float.NaN);
    }

    void retireDctPreviewConflict(float legacy) {
        if (legacy != 0) updateDctPreview(SystemClock.elapsedRealtime(), -1, legacy);
    }

    void observePark(long now) { if (session != null) session.selector.observePark(now); }

    ConfirmedDctSelector.Detection selectorDetection() {
        if (session != null) return session.selector.detection();
        return ConfirmedDctSelector.matchesFirmware(Build.PRODUCT, Build.VERSION.INCREMENTAL)
                ? ConfirmedDctSelector.Detection.WAITING : ConfirmedDctSelector.Detection.UNSUPPORTED;
    }

    String selectorStatus(long now) {
        Session current = session;
        if (current != null) {
            synchronized (current) {
                FeedRecovery.State state = current.recovery.state;
                if (current.closed || state == FeedRecovery.State.DENIED || state == FeedRecovery.State.UNAVAILABLE
                        || (state == FeedRecovery.State.DETACH_FAILED && current.activeListener == null))
                    return "Factory gear data unavailable · " + current.status;
            }
            if (current.dctPreview.detected()) return "DCT detected · selector uses fresh readings only";
            return current.selector.compatibilityStatus(now);
        }
        ConfirmedDctSelector.Detection detection = selectorDetection();
        return detection == ConfirmedDctSelector.Detection.UNSUPPORTED ? ConfirmedDctSelector.UNKNOWN_WATCHING : detection.caption;
    }

    void sampleFeedback(long now, float rawSelector, float rawPark, float kmh, Frame extra, float legacy, boolean parkConfirmed) {
        TimedFrame observation = session == null ? null : session.power;
        float rpm = observation == null ? Float.NaN : observation.frame.get(Metric.RPM);
        long age = observation == null ? -1 : now - observation.timestamp;
        ConfirmedDctSelector.Diagnostic diagnostic = session == null || extra == null ? null
                : session.selector.diagnostic(now, legacy, !Float.isNaN(legacy), parkConfirmed);
        feedback.poll(now, rawSelector, rawPark, kmh, rpm, age, extra, diagnostic);
    }

    void sampleOctane(long now, Frame hscan, long hscanAt) {
        Session current = session;
        TimedFrame observation = current == null || current.closed ? null : current.power;
        feedback.pollOctane(now, hscan, hscanAt,
                observation == null ? PerformanceTelemetry.vehicleUnavailable() : observation.frame,
                observation == null ? -1 : observation.timestamp);
    }

    OctaneEvidence.LiveSample octaneContext(Frame hscan, long hscanAt) {
        Session current = session;
        TimedFrame observation = current == null || current.closed ? null : current.power;
        // Read the immutable pair before stamping the UI snapshot; a callback can arrive during drawing.
        return new OctaneEvidence.LiveSample(SystemClock.elapsedRealtime(), hscan, hscanAt,
                observation == null ? PerformanceTelemetry.vehicleUnavailable() : observation.frame,
                observation == null ? -1 : observation.timestamp);
    }

    void sampleManual(long now, float kmh, long speedAt) {
        Session current = session;
        TimedFrame observation = current == null || current.closed ? null : current.power;
        feedback.pollManual(now, kmh, speedAt, observation == null ? Float.NaN : observation.frame.get(Metric.RPM),
                observation == null ? -1 : observation.timestamp);
    }

    DashboardFrame dashboard(boolean enabled, ShiftPattern pattern) {
        Session current = session;
        return current == null ? noDashboard(pattern, SystemClock.elapsedRealtime()) : current.dashboard(enabled, pattern);
    }

    static final class DashboardFrame {
        final long at;
        final Frame readings;
        // Same instant as readings, including the display-only LAST state for each gauge.
        final TemperatureSamples temperatures;
        final ShiftPattern.Cue cue;

        final long rpmAt;
        final long tributeNs;

        DashboardFrame(long at, Frame readings, TemperatureSamples temperatures, ShiftPattern.Cue cue,
                       long rpmAt, long tributeNs) {
            this.temperatures = temperatures;
            this.rpmAt = rpmAt;
            this.tributeNs = tributeNs;
            this.at = at;
            this.readings = readings;
            this.cue = cue;
        }
    }

    private static DashboardFrame noDashboard(ShiftPattern pattern, long now) {
        pattern.reset();
        return new DashboardFrame(now, PerformanceTelemetry.vehicleUnavailable(), TemperatureSamples.EMPTY,
                ShiftPattern.Cue.NORMAL, -1, -1);
    }

    TemperatureSamples temperatureSamples() { return session == null ? TemperatureSamples.EMPTY : session.temperatures; }

    float peakBoost() {
        return session == null ? Float.NaN : session.peakBoost;
    }

    float peakOutput(Metric metric) {
        return session == null ? Float.NaN : session.peakOutput(metric);
    }


    String status(Frame readings, long now) {
        if (session == null) return "N Mode feed paused";
        if (!Float.isNaN(readings.get(Metric.BOOST))) {
            return "N Mode  ·  Boost live";
        }
        TimedFrame power = session.power;
        if (power != null && !power.frame.hasReadings()
                && remaining(power, now, ENGINE_SAMPLE_MAX_AGE_MS) > 0) {
            return "N Mode  ·  Boost unavailable (" + power.packetLength + "-byte packet)";
        }
        if (readings.hasReadings()) return "N Mode  ·  Awaiting boost";
        return session.status;
    }

    private static Frame recent(TimedFrame reading, long now, long maxAge) {
        return remaining(reading, now, maxAge) > 0 ? reading.frame : PerformanceTelemetry.vehicleUnavailable();
    }

    private static long remaining(TimedFrame reading, long now, long maxAge) {
        return reading == null || reading.timestamp > now ? -1 : reading.timestamp + maxAge - now;
    }


    private static final class TimedFrame {
        final Frame frame;
        final int packetLength;
        final long timestamp, receivedNs;

        TimedFrame(Frame frame, byte[] packet, long receivedNs) {
            this.frame = frame;
            this.receivedNs = receivedNs;
            this.timestamp = receivedNs / 1_000_000L;
            packetLength = packet == null ? 0 : packet.length;
        }
    }

    // One bounded summary per registration. Publish order and negative evidence together
    // before even the receipt clock can yield. Never retain a packet or a capture here.
    private static final class SelectorOrder {
        static final class Arrival {
            final long ordinal, lastBreak, lastUnsafeHandoff;

            Arrival(long ordinal, long lastBreak, long lastUnsafeHandoff) {
                this.ordinal = ordinal;
                this.lastBreak = lastBreak;
                this.lastUnsafeHandoff = lastUnsafeHandoff;
            }
        }

        private final AtomicReference<Arrival> latest = new AtomicReference<>(new Arrival(0, 0, 0));
        private long claimed;
        long applied, lastCompatible, retiredThrough; // Only accessed under Session.

        Arrival enter(byte[] packet) {
            int code = DctSelectorPreview.confirmedCode(packet);
            boolean compatible = code == 5 || code == DctSelectorPreview.PADDLE_CODE;
            boolean disagreement = code == DctSelectorPreview.PADDLE_CODE && ConfirmedDctSelector.agreedTarget(packet) == 0;
            for (;;) {
                Arrival prior = latest.get();
                if (prior == null) return null; // Retired, including while unregister is in progress.
                long n = prior.ordinal + 1;
                Arrival next = new Arrival(n, compatible ? prior.lastBreak : n,
                        compatible && !disagreement ? prior.lastUnsafeHandoff : n);
                if (latest.compareAndSet(prior, next)) return next;
            }
        }

        // A newer claim can overtake an earlier clock read. Keep the monitor short:
        // no calls out, clock reads, or acquisition of Session while holding it.
        synchronized boolean claim(Arrival entry) {
            if (entry.ordinal <= claimed) return false;
            claimed = entry.ordinal;
            return true;
        }

        synchronized boolean retire() {
            // A later callback can overtake a bad pair but itself be superseded by
            // a poll. Only a genuinely accepted compatible receipt can recover.
            Arrival last = latest.getAndSet(null);
            claimed = applied = retiredThrough = last.ordinal;
            return last.lastUnsafeHandoff > lastCompatible;
        }

        void restore() {
            latest.set(new Arrival(retiredThrough, 0, 0));
        }
    }

    private static final class Session {
        volatile boolean recoveryEligible = true; // Only a new foreground session can restore this.
        volatile boolean closed;
        volatile DriveModeLink driveLink;

        synchronized void follow(boolean enabled) {
            if (!enabled || closed) driveLink = null;
            else if (driveLink == null) driveLink = new DriveModeLink(SystemClock.elapsedRealtimeNanos());
        }
        volatile String status = "Checking N Mode feed";
        volatile TimedFrame power;
        volatile TemperatureSamples temperatures = TemperatureSamples.EMPTY;
        volatile float peakBoost = Float.NaN;
        private final NModeOutput output = new NModeOutput();
        private final RpmTribute.Receipts tribute = new RpmTribute.Receipts();
        private final GForceSignal acceleration = new GForceSignal();
        private final SignalHealth health = new SignalHealth();
        private final FeedHealth feeds = new FeedHealth();
        private Registration registration;
        private final FeedRecovery recovery = new FeedRecovery();
        private Object activeListener;
        private final Handler main;
        private final GearFeedback feedback;
        private final ConfirmedDctSelector selector = new ConfirmedDctSelector(
                ConfirmedDctSelector.matchesFirmware(Build.PRODUCT, Build.VERSION.INCREMENTAL));
        private final DctSelectorPreview dctPreview = new DctSelectorPreview();
        private final boolean nativeManualLayout = manualGearNativeProfile();
        private volatile ManualGearPreview manualGear;
        private final ManualGearEstimate manualEstimate = new ManualGearEstimate();
        private String manualPollIssue = "missing speed";
        private ManualReading lastManual;
        private long estimateAfterNs;
        private boolean manualEstimateParkSeen, manualEstimateDctSeen;
        // A car may supply power but never send a gear callback. Once any such callback
        // arrives, a later gap, listener retry or opt-in change is NOT a silent layout.
        private boolean gearStreamObserved;
        private boolean automaticProfileSeen;

        private String manualBlock() {
            if (closed || !recoveryEligible) return "N Mode paused";
            if (activeListener == null) {
                if (recovery.state == FeedRecovery.State.DENIED || recovery.state == FeedRecovery.State.UNAVAILABLE)
                    return status;
                return "N Mode listener unavailable";
            }
            if (manualEstimateParkSeen) return "Factory Park detected";
            if (manualEstimateDctSeen || automaticDetected()) return "DCT evidence";
            return null;
        }

        private boolean blocksManualReading() { return automaticProfileSeen || manualBlock() != null; }

        private void pollManual(long now, long at, float speed, float rawSelector, float rawPark, boolean fallback) {
            String veto = ManualGearPreview.pollVeto(manualGear, nativeManualLayout, now, at, speed, rawSelector, rawPark);
            if (veto != null || blocksManualReading()) {
                resetManualGear(); // Retire queued callbacks and fence even a cached, unpaired RPM.
                if (veto != null) manualPollIssue = veto;
                return;
            }
            manualPollIssue = null;
            if (nativeManualLayout) {
                manualGear = ManualGearPreview.clearPoll(manualGear, now, at);
                if (!fallback) return;
                // With no gear stream, fresh factory speed/RPM can qualify on their own.
                // Otherwise only clear packets without a number can sustain an estimate.
                if (gearStreamObserved && !manualGear.permitsEstimate(now)) manualEstimate.clear();
            }
            TimedFrame rpm = power;
            boolean eligible = rpm != null && rpm.receivedNs > estimateAfterNs;
            manualEstimate.poll(now, at, speed, eligible ? rpm.timestamp : -1, eligible ? rpm.frame.get(Metric.RPM) : Float.NaN);
        }

        private ManualReading result(String label, boolean estimated, String nativeReason, String estimateReason) {
            // Labels and individual reasons are constants. Join only on a transition, not every redraw.
            if (lastManual == null || lastManual.label != label || lastManual.estimated != estimated
                    || lastManual.nativeReason != nativeReason || lastManual.estimateReason != estimateReason)
                lastManual = new ManualReading(label, estimated, nativeReason, estimateReason);
            return lastManual;
        }

        private ManualReading manualReading(long now, boolean fallback) {
            String block = manualBlock();
            String why = UNKNOWN_LAYOUT;
            if (block != null) return nativeManualLayout ? result(null, false, block, null) : result(null, false, why, block);
            if (nativeManualLayout) {
                // Availability can change with drive mode, but the transmission cannot.
                // Keep the session veto ahead of both native agreement and fallback consent.
                if (automaticProfileSeen) return result(PerformanceTelemetry.UNAVAILABLE, false,
                        "DCT profile seen", fallback ? "DCT profile seen" : "off");
                ManualGearPreview trial = manualGear;
                ManualGearPreview.State state = trial == null ? null : trial.state(now);
                why = state == null ? manualPollIssue : state.reason;
                if (state == ManualGearPreview.State.AGREED)
                    return result(trial.label(now), false, why, null);
                if (!fallback) return result(PerformanceTelemetry.UNAVAILABLE, false, why, "off");
                if (state == ManualGearPreview.State.WAITING && !gearStreamObserved) {
                    String label = manualEstimate.label(now);
                    return result(label, !PerformanceTelemetry.UNAVAILABLE.equals(label), why, manualEstimate.reason(now));
                }
                if (state != ManualGearPreview.State.NO_NUMBER) {
                    boolean pending = state == ManualGearPreview.State.SINGLE || state == ManualGearPreview.State.CHANGING
                            || state == ManualGearPreview.State.DUPLICATE;
                    return result(PerformanceTelemetry.UNAVAILABLE, false, why, pending ? "held for N Mode" : why);
                }
            }
            String label = manualEstimate.label(now);
            String detail = manualPollIssue != null ? manualPollIssue : manualEstimate.reason(now);
            return result(label, true, why, detail);
        }

        private void resetManualGear() {
            manualGear = null;
            manualPollIssue = "missing speed";
            resetManualEstimate();
        }

        private void resetManualEstimate() {
            manualEstimate.clear();
            estimateAfterNs = SystemClock.elapsedRealtimeNanos();
        }

        private boolean vetoManualEstimateForDct(byte[] packet, long receivedAt, long now) {
            if (manualEstimateDctSeen || !DctSelectorPreview.freshAt(receivedAt, now)) return false;
            int code = DctSelectorPreview.confirmedCode(packet);
            boolean target = (code == DctSelectorPreview.PADDLE_CODE || code == ConfirmedDctSelector.M_MODE_CANDIDATE)
                    && ConfirmedDctSelector.agreedTarget(packet) > 0;
            if (!(code >= 5 && code <= 7) && !target) return false;
            // Refuse the estimate on compatible automatic evidence even when DCT display
            // still needs a Drive receipt. This latch is not evidence for any other consumer.
            manualEstimateDctSeen = true;
            boolean wasShowing = !PerformanceTelemetry.UNAVAILABLE.equals(manualEstimate.label(now));
            resetManualEstimate();
            return wasShowing;
        }

        private boolean automaticDetected() {
            ConfirmedDctSelector.Detection detection = selector.detection();
            return dctPreview.detected()
                    || detection == ConfirmedDctSelector.Detection.FACTORY_PROFILE
                    || detection == ConfirmedDctSelector.Detection.CONFIRMED_PARK;
        }
        private Runnable onUpdate;
        private boolean notificationPending;
        private final Runnable notification = new Runnable() {
            @Override public void run() {
                Runnable update;
                synchronized (Session.this) {
                    notificationPending = false;
                    update = onUpdate;
                }
                if (update != null) update.run();
            }
        };

        Session(Handler main, Runnable onUpdate, GearFeedback feedback) {
            this.main = main;
            this.onUpdate = onUpdate;
            this.feedback = feedback;
        }

        // Called under the live listener's existing admission lock, using its original receipt stamp.
        private void note(AdvancedLog log, String name, long at) {
            if (recoveryEligible && log != null && log.survey != null) {
                log.survey.evidence.receive(ListenerEvidence.Feed.N_MODE, name, at, null, null);
            }
        }

        private void acceptPower(byte[] packet, Object source) {
            AdvancedLog log = feedback.advancedScope();
            ManualGearEstimate.Speed atReceipt = manualEstimate.latestSpeed();
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            synchronized (this) {
                if (closed || source != activeListener) return;
                note(log, "onPowerTorqueTurboBoostReceived", receivedNs / 1_000_000L);
                // Compare receipt order before rounding, including callbacks in the same displayed millisecond.
                boolean newest = power == null || receivedNs > power.receivedNs;
                boolean publish = newest || NModeOutput.referencePage(packet);
                if (!publish && atReceipt == null) return;
                long now = SystemClock.elapsedRealtime();
                Frame readings = PerformanceTelemetry.nModePower(packet);
                float rpm = readings.get(Metric.RPM);
                // Overtaken and tied receipts can only veto the estimate. They cannot
                // contribute a pair, replace live RPM or alter reference-page ordering.
                boolean vetoed = recoveryEligible && receivedNs > estimateAfterNs
                        && manualEstimate.onRpm(atReceipt, receivedNs / 1_000_000L, rpm, newest);
                if (!newest && vetoed) {
                    estimateAfterNs = SystemClock.elapsedRealtimeNanos(); // Fence the cached winner and queued RPM.
                    notifyChanged();
                }
                if (!publish) return;
                boolean outputChanged = output.acceptPower(packet, rpm, newest, receivedNs, now);
                tribute.observe(rpm, newest, receivedNs);
                if (log != null) log.powerNs(receivedNs, readings, packet, newest, now);
                if (newest) {
                    TimedFrame observation = new TimedFrame(readings, packet, receivedNs);
                    health.observe(readings, observation.timestamp);
                    if (!Float.isNaN(rpm)) feeds.observe(FeedHealth.Feed.POWER, observation.timestamp);
                    recovery.rpm(observation.timestamp, rpm);
                    peakBoost = PerformanceTelemetry.retainPeak(peakBoost, readings.get(Metric.BOOST));
                    power = observation;
                    if (recoveryEligible && driveLink != null && !Float.isNaN(rpm)) {
                        driveLink.heartbeat(observation.timestamp);
                    }
                }
                if (outputChanged) health.observe(output.readings(now), now);
                if (newest || outputChanged) notifyChanged();
            }
        }

        private void acceptFriction(byte[] packet, Object source) {
            AdvancedLog log = feedback.advancedScope();
            long at = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed || source != activeListener) return;
                long now = SystemClock.elapsedRealtime();
                note(log, "onGForceDataReceived", at);
                output.acceptFriction(packet, now);
                acceleration.accept(packet, now);
                health.observe(output.readings(now), now);
                Frame axes = acceleration.readings(now);
                health.observe(axes, now);
                if (axes.hasReadings()) feeds.observe(FeedHealth.Feed.CHASSIS, at);
                if (log != null) log.chassis(at, axes, packet == null ? -1 : packet.length, packet);
                notifyChanged();
            }
        }

        private void acceptTemperatures(byte[] packet, Object source) {
            AdvancedLog log = feedback.advancedScope();
            long at = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed || !recoveryEligible || source != activeListener) return;
                note(log, "onOilCoolantTemperature", at);
                Frame frame = PerformanceTelemetry.nModeTemperatures(packet);
                temperatures = temperatures.accept(frame, at);
                if (recovery.temperature(at, frame.hasReadings())) recovery.recovered();
                if (frame.hasReadings()) feeds.observe(FeedHealth.Feed.TEMPERATURE, at);
                if (log != null) log.temperature(at, frame, packet == null ? -1 : packet.length, packet);
                notifyChanged();
            }
        }

        private void acceptSelector(byte[] packet, Object source, SelectorOrder order) {
            final ManualGearPreview trial = manualGear;
            final GearFeedback.SelectorScope owner = feedback.selectorScope();
            final DctSelectorPreview.ParkSnapshot parkAtReceive = dctPreview.parkSnapshot();
            final SelectorOrder.Arrival entry = order.enter(packet);
            final long receivedAt = SystemClock.elapsedRealtime();
            boolean claimed = entry != null && order.claim(entry);
            // Stamp processing only after admission, not before a possible wait on
            // Session. Recheck the registration at publication if the clock yields.
            synchronized (this) {
                if (closed || source != activeListener || entry == null || entry.ordinal <= order.retiredThrough) return;
                gearStreamObserved = true;
                if (owner != null) note(owner.log, "onNAddInfoReceived", receivedAt);
                if (packet != null && packet.length == 41) feeds.observe(FeedHealth.Feed.GEAR, receivedAt);
            }
            long now = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed || source != activeListener || entry.ordinal <= order.retiredThrough) return;
                boolean newest = claimed && entry.ordinal > order.applied;
                boolean interrupted = newest && entry.lastBreak > order.applied;
                boolean changed = vetoManualEstimateForDct(packet, receivedAt, now);
                DctSelectorPreview.Veto veto = DctSelectorPreview.Veto.SUPERSEDED;
                if (newest) {
                    boolean skipped = entry.ordinal != order.applied + 1;
                    order.applied = entry.ordinal;
                    // A blocked callback must not seed a later opt-in or outlive an opposing poll.
                    if (trial != null && trial == manualGear) {
                        changed |= trial.receive(packet, entry.ordinal, receivedAt, now);
                        if (skipped || !trial.permitsEstimate(now)) resetManualEstimate();
                    }
                    ConfirmedDctSelector.Receipt.Owner tag = owner == null
                            ? ConfirmedDctSelector.Receipt.LIVE_ONLY : owner.receiptOwner;
                    DctSelectorPreview.Decision decision = dctPreview.receive(packet, receivedAt, parkAtReceive, now, interrupted, tag);
                    changed |= decision.changed;
                    veto = decision.veto;
                    // A publication fence applies to both caches, even before automatic
                    // detection. An opposing Drive veto can still be a valid matching R/N.
                    if (veto != DctSelectorPreview.Veto.SUPERSEDED) {
                        // An expired winner replaces the main reading with no usable value.
                        // Keep the real packet and stamp separate for consented history below.
                        byte[] reading = veto == DctSelectorPreview.Veto.EXPIRED ? null : packet;
                        changed |= selector.receive(reading, receivedAt, tag, parkAtReceive);
                    }
                    if (decision.handoffEligible) order.lastCompatible = entry.ordinal;
                    if (blocksManualReading()) manualEstimate.clear();
                }
                if (owner != null) {
                    if (owner.log != null) owner.log.gear(receivedAt, packet, newest, veto, interrupted);
                    else feedback.selectorPacket(owner, now, receivedAt, packet);
                }
                if (changed) notifyChanged();
            }
        }

        GearFeedback.ModeScope modeScope(long now) {
            return closed ? null : feedback.modeScope(now);
        }

        synchronized void acceptDriveProfile(int valid, byte[] deviceOnStatus, GearFeedback.ModeScope scope,
                                             int modeRaw, long receivedNs, DriveModeLink link, Object source) {
            if (closed || source != activeListener) return;
            long now = SystemClock.elapsedRealtime();
            ConfirmedDctSelector.ProfileEvent profile;
            if (selector.supportsFirmware()) {
                profile = selector.acceptProfile(valid, deviceOnStatus, now);
                // Keep the My Dash edit veto even if another profile arrives before redraw.
                if (profile != null && selector.detection() == ConfirmedDctSelector.Detection.FACTORY_PROFILE)
                    automaticProfileSeen = true;
                // A later mode change must not revive digits from before a positive DCT profile.
                if (manualGear != null && manualBlock() != null) resetManualGear();
                if (blocksManualReading()) manualEstimate.clear();
            } else {
                if (link == null && scope == null) return;
                profile = ConfirmedDctSelector.modeOnly(valid, deviceOnStatus, now);
            }
            if (recoveryEligible && link != null && link == driveLink) {
                link.report(profile == null ? -1 : modeRaw, receivedNs);
                notifyChanged();
            }
            if (profile == null) {
                if (scope != null) feedback.rejectedProfile(scope, receivedNs / 1_000_000L);
                return;
            }
            feeds.observe(FeedHealth.Feed.MODE, receivedNs / 1_000_000L);
            if (scope != null) feedback.recordModeNs(scope, profile, modeRaw, receivedNs);
            if (profile.qualificationChanged) notifyChanged();
        }

        synchronized long lastValidAt(Metric metric) { return health.last(metric); }

        synchronized Frame readings(long now) { return mergeReadings(now); }

        synchronized DashboardFrame dashboard(boolean enabled, ShiftPattern pattern) {
            // Capture time inside the existing read lock. Reception cannot change RPM between the tach and cue.
            long nowNs = SystemClock.elapsedRealtimeNanos();
            long now = nowNs / 1_000_000L;
            if (closed) return noDashboard(pattern, now);
            Frame readings = mergeReadings(now);
            ShiftPattern.Cue cue = pattern.step(enabled, readings.get(Metric.RPM), power == null ? -1 : power.timestamp, now);
            return new DashboardFrame(now, readings, temperatures, cue,
                    power == null ? -1 : power.timestamp, tribute.freshAt(nowNs));
        }

        private Frame mergeReadings(long now) {
            return recent(power, now, ENGINE_SAMPLE_MAX_AGE_MS)
                    .withReadingsFrom(output.readings(now))
                    .withReadingsFrom(temperatures.freshFrame(now))
                    .withReadingsFrom(acceleration.readings(now));
        }

        synchronized float peakOutput(Metric metric) {
            return metric == Metric.POWER ? output.peakPower() : output.peakTorque();
        }


        synchronized DriveModeLink.Last detach(boolean rememberMode) {
            DriveModeLink.Last last = rememberMode && !closed && driveLink != null
                    ? driveLink.remember(SystemClock.elapsedRealtime()) : null;
            closed = true;
            activeListener = null;
            driveLink = null;
            dctPreview.stop();
            onUpdate = null;
            main.removeCallbacks(notification);
            return last;
        }

        private synchronized void notifyChanged() {
            if (onUpdate == null || notificationPending) return;
            notificationPending = main.post(notification);
        }

        // Check both at scheduling and execution; a busy worker must not turn stale
        // power or an old registration into a request for the new dashboard.
        private boolean freshModePower(long now) {
            TimedFrame p = power;
            return p != null && now >= p.timestamp && now - p.timestamp < ENGINE_SAMPLE_MAX_AGE_MS
                    && !Float.isNaN(p.frame.get(Metric.RPM));
        }

        void retryMode(DriveModeLink expected) {
            boolean dispatched = freshModePower(SystemClock.elapsedRealtime()) && readInitialMode(expected);
            expected.finishRetry(dispatched);
        }

        // Capture the registration on its worker; only the dedicated thread calls the getter.
        // Report dispatch, not the result: even an unsupported or denied read counts.
        boolean readInitialMode(DriveModeLink expected) {
            final Registration current = registration;
            if (expected == null || !recoveryEligible || expected != driveLink || current == null
                    || !expected.needsRead()) return false;
            if (!MODE_READ_BUSY.compareAndSet(false, true)) return false;
            try {
                Thread reader = new Thread(() -> {
                    try {
                        current.readMode(expected);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                        // Optional or denied on this radio. Keep the registered listener and all base gauges.
                    } finally {
                        MODE_READ_BUSY.set(false);
                    }
                }, "NDash drive mode snapshot");
                reader.setDaemon(true);
                reader.start();
                return true;
            } catch (RuntimeException | LinkageError | OutOfMemoryError startFailed) {
                MODE_READ_BUSY.set(false);
                return false;
            }
        }

        synchronized void initialMode(DriveModeLink expected, int raw, long startedNs, Object source) {
            if (closed || !recoveryEligible || source != activeListener || driveLink != expected) return;
            expected.snapshot(raw, startedNs, SystemClock.elapsedRealtime());
            notifyChanged();
        }

        // Only the listener worker changes registrations. No OEM call holds the receive lock.
        void open(Context context) {
            synchronized (this) {
                if (!recoveryEligible) return;
                recovery.opened(SystemClock.elapsedRealtime());
                noteSurveyState();
            }
            connect(context, null);
        }

        void refresh(Context context) {
            Registration old;
            synchronized (this) {
                if (!recoveryEligible) return;
                long now = SystemClock.elapsedRealtime();
                FeedRecovery.Reason cause = recovery.begin(now);
                if (cause == null) return; // Data returned while queued.
                noteSurveyState();
                old = registration;
                boolean interrupted = old != null && old.listener.selectorOrder.retire();
                boolean manualVisible = manualGear != null || !PerformanceTelemetry.UNAVAILABLE.equals(manualEstimate.label(now));
                resetManualGear();
                if (manualVisible) notifyChanged();
                if (dctPreview.renew(now, !interrupted && cause == FeedRecovery.Reason.TEMP_GAP)) notifyChanged();
                AdvancedLog log = feedback.advancedScope();
                if (log != null) log.listener(now, cause.name(), true, interrupted);
                if (!recoveryEligible) return;
                activeListener = null;
            }
            if (!recoveryEligible) return; // Leave teardown to pause().
            if (!release(old)) {
                synchronized (this) {
                    if (!closed && old != null) {
                        activeListener = old.listener;
                        old.listener.selectorOrder.restore();
                    }
                    recovery.state = FeedRecovery.State.DETACH_FAILED;
                    noteSurveyState();
                    if (!closed) event(recovery.state.name());
                }
                return; // Never risk two active listeners.
            }
            registration = null;
            connect(context, old);
        }

        private void noteSurveyState() {
            AdvancedLog log = feedback.advancedScope();
            if (!closed && recoveryEligible && log != null && log.survey != null) log.survey.nMode(recovery.state);
        }

        private void event(String name) {
            AdvancedLog log = feedback.advancedScope();
            if (log != null) log.listener(SystemClock.elapsedRealtime(), name, false);
        }

        private void connect(Context context, Registration old) {
            if (!recoveryEligible) return;
            FeedRecovery.State result;
            try {
                ClassLoader loader = context.getClassLoader();
                Class.forName("com.hkmc.micom.NModeManager", false, loader);
                Class.forName("com.hkmc.micom.NModeListener", false, loader);
                if (!recoveryEligible) return;
                registration = new Registration(context, this);
                if (!subscribe(registration)) return;
                result = FeedRecovery.State.REGISTERED;
            } catch (ClassNotFoundException | LinkageError missing) {
                result = FeedRecovery.State.UNAVAILABLE;
            } catch (SecurityException denied) {
                result = FeedRecovery.State.DENIED;
            } catch (RuntimeException failed) {
                result = FeedRecovery.State.RETRYABLE;
            }
            if (result != FeedRecovery.State.REGISTERED) {
                synchronized (this) { activeListener = null; }
                if (!release(registration)) result = FeedRecovery.State.DETACH_FAILED;
                else registration = null;
                if (old != null && recoveryEligible && result == FeedRecovery.State.RETRYABLE) {
                    event("RESTORE_ATTEMPT");
                    if (!recoveryEligible) return;
                    // Replacement registration failed. Restore the previous subscription if possible.
                    try {
                        // Reuse the known manager, never the retired callback identity.
                        registration = old.replacement(context, this);
                        if (!subscribe(registration)) return;
                        result = FeedRecovery.State.REGISTERED;
                    } catch (RuntimeException | LinkageError failed) {
                        synchronized (this) { activeListener = null; }
                        if (!release(registration)) result = FeedRecovery.State.DETACH_FAILED;
                        else {
                            registration = null;
                            if (failed instanceof SecurityException) result = FeedRecovery.State.DENIED;
                            if (failed instanceof LinkageError) result = FeedRecovery.State.UNAVAILABLE;
                        }
                    }
                }
            }
            synchronized (this) {
                if (!recoveryEligible) return;
                recovery.state = result;
                noteSurveyState();
                event(result.name());
                switch (result) {
                    case REGISTERED: status = "Waiting for N Mode boost"; break;
                    case DENIED: status = "N Mode access denied"; break;
                    case UNAVAILABLE: status = "N Mode interface unavailable"; break;
                    default: status = "N Mode connection failed";
                }
                notifyChanged();
            }
        }

        private boolean subscribe(Registration next) {
            synchronized (this) {
                if (!recoveryEligible) { registration = null; return false; }
                activeListener = next.listener;
                resetManualGear();
            }
            if (!recoveryEligible) { registration = null; return false; }
            next.register();
            return true;
        }

        private boolean release(Registration old) {
            if (old == null) return true;
            try { old.unregister(); return true; }
            catch (RuntimeException | LinkageError unavailable) { return false; }
        }

        void unregister() {
            release(registration);
            registration = null;
        }
    }

    /** Kept separate so generic Android devices can open the dashboard without the optional library. */
    private static final class Registration {
        private final NModeManager manager;
        private final ReadListener listener;

        Registration(Context context, final Session session) {
            this(context, session, new NModeManager(context));
        }

        Registration replacement(Context context, Session session) {
            return new Registration(context, session, manager);
        }

        private Registration(Context context, Session session, NModeManager owner) {
            manager = owner;
            ReadListener profile = profileListener(context, session);
            listener = profile != null ? profile : new ReadListener(session);
        }

        private static ReadListener profileListener(Context context, Session session) {
            try {
                Class<?> mode = Class.forName("com.hkmc.micom.DriveMode", false, context.getClassLoader());
                java.lang.reflect.Method callback = NModeListener.class.getMethod("onIndividualDriveModeChanged", mode);
                if (Modifier.isPublic(mode.getModifiers()) && callback.getReturnType() == void.class
                        && !Modifier.isStatic(callback.getModifiers()) && !Modifier.isFinal(callback.getModifiers())
                        && instanceField(mode, "mIsValid", byte.class) != null
                        && instanceField(mode, "mDeviceOnStatus", byte[].class) != null) {
                    Field raw = instanceField(mode, "mCurrentDrviceMode", byte.class); // Literal OEM spelling.
                    // Preserve DCT profile support on the original receiver even if only its availability bits exist.
                    if (raw != null || session.selector.supportsFirmware()) return new ProfileListener(session, raw);
                }
            } catch (ReflectiveOperationException | SecurityException | LinkageError missing) {
                // Only the extra receive event is optional. Keep the normal gauges and Park fallback.
            }
            return null;
        }

        private static Field instanceField(Class<?> driveMode, String name, Class<?> type) {
            try {
                Field field = driveMode.getField(name);
                return field.getType() == type && !Modifier.isStatic(field.getModifiers())
                        && Modifier.isPublic(field.getDeclaringClass().getModifiers()) ? field : null;
            } catch (NoSuchFieldException | SecurityException | LinkageError unavailable) { return null; }
        }

        void readMode(DriveModeLink expected) throws ReflectiveOperationException {
            listener.readMode(manager, expected);
        }
        void register() { manager.registerNModeListener(listener); }
        void unregister() { manager.unregisterNModeListener(listener); }
    }

    private static class ReadListener extends NModeListener {
        final Session session;
        private final SelectorOrder selectorOrder = new SelectorOrder();
        ReadListener(Session session) { this.session = session; }
        void readMode(NModeManager manager, DriveModeLink expected) throws ReflectiveOperationException { }

        @Override public void onPowerTorqueTurboBoostReceived(byte[] packet) { session.acceptPower(packet, this); }
        @Override public void onOilCoolantTemperature(byte[] packet) { session.acceptTemperatures(packet, this); }
        @Override public void onGForceDataReceived(byte[] packet) { session.acceptFriction(packet, this); }
        @Override public void onNAddInfoReceived(byte[] packet) { session.acceptSelector(packet, this, selectorOrder); }

        // The survey never asks for another registration, or reads these payloads.
        final void metadata(String name, long at) {
            AdvancedLog log = session.feedback.advancedScope();
            if (log == null || log.survey == null) return;
            synchronized (session) {
                if (!session.closed && session.activeListener == this) session.note(log, name, at);
            }
        }
        @Override public void onSpeedTempUnitTempReceived(byte[] packet) { metadata("onSpeedTempUnitTempReceived", SystemClock.elapsedRealtime()); }
        @Override public void onNModeZeroSpeedChanged(byte[] packet) { metadata("onNModeZeroSpeedChanged", SystemClock.elapsedRealtime()); }
        @Override public void onNewMyDriveModeReceived(byte[] packet) { metadata("onNewMyDriveModeReceived", SystemClock.elapsedRealtime()); }
    }

    /** Only resolved when the drive-profile callback has a compatible public payload. */
    private static final class ProfileListener extends ReadListener {
        private final Field modeField;
        ProfileListener(Session session, Field modeField) { super(session); this.modeField = modeField; }

        @Override void readMode(NModeManager manager, DriveModeLink expected) throws ReflectiveOperationException {
            if (modeField == null) return;
            java.lang.reflect.Method getter = NModeManager.class.getMethod("getIndividualDriveMode");
            if (Modifier.isStatic(getter.getModifiers()) || getter.getReturnType() != DriveMode.class
                    || session.closed || !session.recoveryEligible || session.driveLink != expected
                    || !expected.needsRead()) return;
            long startedNs = SystemClock.elapsedRealtimeNanos();
            DriveMode value = (DriveMode) getter.invoke(manager);
            if (value == null || ConfirmedDctSelector.modeOnly(value.mIsValid, value.mDeviceOnStatus,
                    SystemClock.elapsedRealtime()) == null) return;
            // Do not route a read through the DCT, Park, or volunteer report callbacks.
            session.initialMode(expected, modeField.getByte(value) & 255, startedNs, this);
        }

        @Override public void onIndividualDriveModeChanged(DriveMode mode) {
            // Log receipt before either the capture or session lock can delay profile validation.
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            if (session.closed) return;
            metadata("onIndividualDriveModeChanged", receivedNs / 1_000_000L);
            DriveModeLink link = session.driveLink;
            GearFeedback.ModeScope scope = modeField == null ? null : session.modeScope(receivedNs / 1_000_000L);
            if (mode == null) {
                if (link != null || scope != null) session.acceptDriveProfile(0, null, scope, -1, receivedNs, link, this);
                return;
            }
            int raw = -1;
            if (modeField != null && (scope != null || link != null)) {
                try { raw = modeField.getByte(mode) & 255; }
                catch (IllegalAccessException | IllegalArgumentException unavailable) { /* Keep profile evidence without the code. */ }
            }
            session.acceptDriveProfile(mode.mIsValid, mode.mDeviceOnStatus, scope, raw, receivedNs, link, this);
        }
    }
}

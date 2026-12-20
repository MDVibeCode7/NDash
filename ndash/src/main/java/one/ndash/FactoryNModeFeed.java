package one.ndash;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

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
            if (!active.recoveryEligible || !active.recovery.queue(now, motionAt)) return;
        }
        worker.post(() -> active.refresh(context));
    }

    void noteListener(AdvancedLog log) {
        if (session != null) synchronized (session) {
            log.initialListener(session.recovery.state, session.recovery.attemptsUsed());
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

    void stopDctPreview() { if (session != null) session.dctPreview.stop(); }

    DctSelectorPreview.Sample dctPreview(long now, float legacy, ConfirmedDctSelector.Receipt receipt) {
        Session current = session;
        if (current == null || current.closed) return DctSelectorPreview.Sample.OFF;
        return current.dctPreview.sample(now, legacy, receipt);
    }

    void updateDctPreviewPark(long parkObservedAt) {
        Session current = session;
        if (current != null && !current.closed) current.dctPreview.updatePark(parkObservedAt);
    }

    void retireDctPreviewConflict(float legacy) {
        Session current = session;
        if (current != null && !current.closed) current.dctPreview.retireConflict(legacy);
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
            return "N Mode  ·  Boost scale unverified";
        }
        TimedFrame power = session.power;
        if (power != null && !power.frame.hasReadings()
                && remaining(power, now, ENGINE_SAMPLE_MAX_AGE_MS) > 0) {
            return "N Mode  ·  Unverified " + power.packetLength + "-byte boost packet";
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

        private void acceptPower(byte[] packet, Object source) {
            AdvancedLog log = feedback.advancedScope();
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            synchronized (this) {
                if (closed || source != activeListener) return;
                // Compare receipt order before rounding, including callbacks in the same displayed millisecond.
                boolean newest = power == null || receivedNs > power.receivedNs;
                if (!newest && !NModeOutput.referencePage(packet)) return;
                long now = SystemClock.elapsedRealtime();
                Frame readings = PerformanceTelemetry.nModePower(packet);
                float rpm = readings.get(Metric.RPM);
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
                    if (driveLink != null && !Float.isNaN(rpm)) {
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
                Frame frame = PerformanceTelemetry.nModeTemperatures(packet);
                temperatures = temperatures.accept(frame, at);
                if (recovery.temperature(at, frame.hasReadings())) recovery.recovered();
                if (frame.hasReadings()) feeds.observe(FeedHealth.Feed.TEMPERATURE, at);
                if (log != null) log.temperature(at, frame, packet == null ? -1 : packet.length);
                notifyChanged();
            }
        }

        private void acceptSelector(byte[] packet, Object source) {
            // Snapshot the consent scope and cached poll before waiting behind another receive event.
            AdvancedLog log = feedback.advancedScope();
            ManualGearCapture manualScope = feedback.manualTestScope();
            DctSelectorPreview.ParkSnapshot parkAtReceive = dctPreview.parkSnapshot();
            long receivedAt = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed || source != activeListener) return;
                long now = SystemClock.elapsedRealtime();
                if (packet != null && packet.length == 41) feeds.observe(FeedHealth.Feed.GEAR, receivedAt);
                boolean changed = selector.accept(packet, receivedAt);
                if (dctPreview.accept(packet, receivedAt, parkAtReceive, now)) changed = true;
                if (log != null) log.gear(receivedAt, packet);
                else if (feedback.active()) feedback.packet(now, receivedAt, packet, manualScope);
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
            } else {
                if (link == null && scope == null) return;
                profile = ConfirmedDctSelector.modeOnly(valid, deviceOnStatus, now);
            }
            if (link != null && link == driveLink) {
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

        // Capture the registration on its worker; only the dedicated thread calls the getter.
        void readInitialMode(DriveModeLink expected) {
            final Registration current = registration;
            if (expected == null || !recoveryEligible || expected != driveLink || current == null) return;
            if (!MODE_READ_BUSY.compareAndSet(false, true)) return;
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
            } catch (RuntimeException | LinkageError | OutOfMemoryError startFailed) {
                MODE_READ_BUSY.set(false);
            }
        }

        synchronized void initialMode(DriveModeLink expected, int raw, long startedNs, Object source) {
            if (closed || source != activeListener || driveLink != expected) return;
            expected.snapshot(raw, startedNs, SystemClock.elapsedRealtime());
            notifyChanged();
        }

        // Only the listener worker changes registrations. No OEM call holds the receive lock.
        void open(Context context) {
            synchronized (this) {
                if (!recoveryEligible) return;
                recovery.opened(SystemClock.elapsedRealtime());
            }
            connect(context, null);
        }

        void refresh(Context context) {
            Registration old;
            synchronized (this) {
                if (!recoveryEligible) return;
                FeedRecovery.Reason cause = recovery.begin(SystemClock.elapsedRealtime());
                if (cause == null) return; // Data returned while queued.
                AdvancedLog log = feedback.advancedScope();
                if (log != null) log.listener(SystemClock.elapsedRealtime(), cause.name(), true);
                if (!recoveryEligible) return;
                old = registration;
                activeListener = null;
            }
            if (!recoveryEligible) return; // Leave teardown to pause().
            if (!release(old)) {
                synchronized (this) {
                    if (!closed && old != null) activeListener = old.listener;
                    recovery.state = FeedRecovery.State.DETACH_FAILED;
                    if (!closed) event(recovery.state.name());
                }
                return; // Never risk two active listeners.
            }
            registration = null;
            connect(context, old);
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
        ReadListener(Session session) { this.session = session; }
        void readMode(NModeManager manager, DriveModeLink expected) throws ReflectiveOperationException { }

        @Override public void onPowerTorqueTurboBoostReceived(byte[] packet) { session.acceptPower(packet, this); }
        @Override public void onOilCoolantTemperature(byte[] packet) { session.acceptTemperatures(packet, this); }
        @Override public void onGForceDataReceived(byte[] packet) { session.acceptFriction(packet, this); }
        @Override public void onNAddInfoReceived(byte[] packet) { session.acceptSelector(packet, this); }
    }

    /** Only resolved when the drive-profile callback has a compatible public payload. */
    private static final class ProfileListener extends ReadListener {
        private final Field modeField;
        ProfileListener(Session session, Field modeField) { super(session); this.modeField = modeField; }

        @Override void readMode(NModeManager manager, DriveModeLink expected) throws ReflectiveOperationException {
            if (modeField == null) return;
            java.lang.reflect.Method getter = NModeManager.class.getMethod("getIndividualDriveMode");
            if (Modifier.isStatic(getter.getModifiers()) || getter.getReturnType() != DriveMode.class
                    || session.closed || session.driveLink != expected) return;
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
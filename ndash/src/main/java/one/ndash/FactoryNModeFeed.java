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

    void start(DriveModeLink.Last last) {
        if (session != null) return;
        if (thread == null) {
            thread = new HandlerThread("NDash N Mode");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        final Session opening = new Session(main, onUpdate, feedback);
        if (followMode) opening.driveLink = new DriveModeLink(SystemClock.elapsedRealtimeNanos(), last);
        session = opening;
        DriveModeLink initial = opening.driveLink;
        worker.post(() -> {
            opening.open(context);
            opening.readInitialMode(initial);
        });
    }

    void stop() { disconnect(false); }

    DriveModeLink.Last pause() { return disconnect(true); }

    private DriveModeLink.Last disconnect(boolean rememberMode) {
        final Session closing = session;
        session = null;
        if (closing == null) return null;
        DriveModeLink.Last last = closing.detach(rememberMode);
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
            if (current.closed) return "Factory gear data unavailable · " + current.status;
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
        final ShiftPattern.Cue cue;

        final long rpmAt;
        final long tributeNs;

        DashboardFrame(long at, Frame readings, ShiftPattern.Cue cue, long rpmAt, long tributeNs) {
            this.rpmAt = rpmAt;
            this.tributeNs = tributeNs;
            this.at = at;
            this.readings = readings;
            this.cue = cue;
        }
    }

    private static DashboardFrame noDashboard(ShiftPattern pattern, long now) {
        pattern.reset();
        return new DashboardFrame(now, PerformanceTelemetry.vehicleUnavailable(), ShiftPattern.Cue.NORMAL, -1, -1);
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

        void acceptPower(byte[] packet) {
            AdvancedLog log = feedback.advancedScope();
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            synchronized (this) {
                if (closed) return;
                // Compare receipt order before rounding, including callbacks in the same displayed millisecond.
                boolean newest = power == null || receivedNs > power.receivedNs;
                if (!newest && !NModeOutput.referencePage(packet)) return;
                long now = SystemClock.elapsedRealtime();
                Frame readings = PerformanceTelemetry.nModePower(packet);
                float rpm = readings.get(Metric.RPM);
                boolean outputChanged = output.acceptPower(packet, rpm, newest, receivedNs, now);
                tribute.observe(rpm, newest, receivedNs);
                if (newest) {
                    TimedFrame observation = new TimedFrame(readings, packet, receivedNs);
                    health.observe(readings, observation.timestamp);
                    if (!Float.isNaN(rpm)) feeds.observe(FeedHealth.Feed.POWER, observation.timestamp);
                    peakBoost = PerformanceTelemetry.retainPeak(peakBoost, readings.get(Metric.BOOST));
                    power = observation;
                    if (driveLink != null && !Float.isNaN(rpm)) {
                        driveLink.heartbeat(observation.timestamp);
                    }
                    if (log != null) log.power(observation.timestamp, readings, packet);
                }
                if (outputChanged) health.observe(output.readings(now), now);
                if (newest || outputChanged) notifyChanged();
            }
        }

        void acceptFriction(byte[] packet) {
            AdvancedLog log = feedback.advancedScope();
            long at = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed) return;
                long now = SystemClock.elapsedRealtime();
                output.acceptFriction(packet, now);
                acceleration.accept(packet, now);
                health.observe(output.readings(now), now);
                Frame axes = acceleration.readings(now);
                health.observe(axes, now);
                if (axes.hasReadings()) feeds.observe(FeedHealth.Feed.CHASSIS, at);
                if (log != null) log.chassis(at, axes);
                notifyChanged();
            }
        }

        void acceptTemperatures(byte[] packet) {
            AdvancedLog log = feedback.advancedScope();
            long at = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed) return;
                Frame frame = PerformanceTelemetry.nModeTemperatures(packet);
                temperatures = temperatures.accept(frame, SystemClock.elapsedRealtime());
                if (frame.hasReadings()) feeds.observe(FeedHealth.Feed.TEMPERATURE, at);
                if (log != null) log.temperature(at, frame);
                notifyChanged();
            }
        }

        void acceptSelector(byte[] packet) {
            // Snapshot the consent scope and cached poll before waiting behind another receive event.
            AdvancedLog log = feedback.advancedScope();
            ManualGearCapture manualScope = feedback.manualTestScope();
            DctSelectorPreview.ParkSnapshot parkAtReceive = dctPreview.parkSnapshot();
            long receivedAt = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed) return;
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
                                             int modeRaw, long receivedNs, DriveModeLink link) {
            if (closed) return;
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
            if (profile == null) return;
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
            return new DashboardFrame(now, readings, cue, power == null ? -1 : power.timestamp, tribute.freshAt(nowNs));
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
            if (expected == null || closed || expected != driveLink || current == null) return;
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

        synchronized void initialMode(DriveModeLink expected, int raw, long startedNs) {
            if (closed || driveLink != expected) return;
            expected.snapshot(raw, startedNs, SystemClock.elapsedRealtime());
            notifyChanged();
        }

        void open(Context context) {
            if (closed) return;
            try {
                ClassLoader loader = context.getClassLoader();
                Class.forName("com.hkmc.micom.NModeManager", false, loader);
                Class.forName("com.hkmc.micom.NModeListener", false, loader);
                registration = new Registration(context, this);
                registration.register();
                status = "Waiting for N Mode boost";
            } catch (ClassNotFoundException | LinkageError missing) {
                status = "N Mode interface unavailable";
                unregister();
            } catch (SecurityException denied) {
                status = "N Mode access denied";
                unregister();
            } catch (RuntimeException failed) {
                status = "N Mode connection failed";
                unregister();
            }
            notifyChanged();
        }

        void unregister() {
            synchronized (this) {
                closed = true;
                dctPreview.stop();
            }
            if (registration == null) return;
            try {
                registration.unregister();
            } catch (RuntimeException | LinkageError unavailable) {
                // A late callback is dropped when the session has closed.
            }
            registration = null;
        }
    }

    /** Kept separate so generic Android devices can open the dashboard without the optional library. */
    private static final class Registration {
        private final NModeManager manager;
        private final ReadListener listener;

        Registration(Context context, final Session session) {
            manager = new NModeManager(context);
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

        @Override public void onPowerTorqueTurboBoostReceived(byte[] packet) { session.acceptPower(packet); }
        @Override public void onOilCoolantTemperature(byte[] packet) { session.acceptTemperatures(packet); }
        @Override public void onGForceDataReceived(byte[] packet) { session.acceptFriction(packet); }
        @Override public void onNAddInfoReceived(byte[] packet) { session.acceptSelector(packet); }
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
            session.initialMode(expected, modeField.getByte(value) & 255, startedNs);
        }

        @Override public void onIndividualDriveModeChanged(DriveMode mode) {
            // Log receipt before either the capture or session lock can delay profile validation.
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            if (session.closed) return;
            DriveModeLink link = session.driveLink;
            if (mode == null) {
                if (link != null) session.acceptDriveProfile(0, null, null, -1, receivedNs, link);
                return;
            }
            GearFeedback.ModeScope scope = modeField == null ? null : session.modeScope(receivedNs / 1_000_000L);
            int raw = -1;
            if (modeField != null && (scope != null || link != null)) {
                try { raw = modeField.getByte(mode) & 255; }
                catch (IllegalAccessException | IllegalArgumentException unavailable) { /* Keep profile evidence without the code. */ }
            }
            session.acceptDriveProfile(mode.mIsValid, mode.mDeviceOnStatus, scope, raw, receivedNs, link);
        }
    }
}
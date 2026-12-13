package one.ndash;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.lang.reflect.Field;

import com.hkmc.micom.DriveMode;
import com.hkmc.micom.NModeListener;
import com.hkmc.micom.NModeManager;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.NModeOutput;

import static one.ndash.PerformanceTelemetry.ENGINE_SAMPLE_MAX_AGE_MS;

/** Subscribes to the factory N Mode receive callbacks under the app's own UID. */
final class FactoryNModeFeed {

    private final Context context;
    private final Handler main;
    private final Runnable onUpdate;
    private final GearFeedback feedback;
    private HandlerThread thread;
    private Handler worker;
    private Session session;

    FactoryNModeFeed(Context context, Handler main, Runnable onUpdate, GearFeedback feedback) {
        this.context = context.getApplicationContext();
        this.main = main;
        this.onUpdate = onUpdate;
        this.feedback = feedback;
    }

    void start() {
        if (session != null) return;
        if (thread == null) {
            thread = new HandlerThread("NDash N Mode");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        final Session opening = new Session(main, onUpdate, feedback);
        session = opening;
        worker.post(new Runnable() {
            @Override public void run() { opening.open(context); }
        });
    }

    void stop() {
        final Session closing = session;
        session = null;
        if (closing == null) return;
        closing.detach();
        worker.post(new Runnable() {
            @Override public void run() { closing.unregister(); }
        });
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

    ConfirmedDctSelector.Readout displaySelector(long now, float legacy, boolean parkConfirmed) {
        boolean fresh = !Float.isNaN(legacy);
        return session == null ? ConfirmedDctSelector.Readout.position(ConfirmedDctSelector.legacySelector(legacy, fresh, parkConfirmed))
                : session.selector.dashboardReadout(now, legacy, fresh, parkConfirmed);
    }

    void stopDctPreview() { if (session != null) session.dctPreview.stop(); }

    DctSelectorPreview.Sample dctPreview(long now, float legacy) {
        Session current = session;
        if (current == null || current.closed || current.selector.supportsFirmware()) return DctSelectorPreview.Sample.OFF;
        return current.dctPreview.sample(now, legacy);
    }

    void updateDctPreviewPark(long parkObservedAt) {
        Session current = session;
        if (current != null && !current.closed && !current.selector.supportsFirmware()) current.dctPreview.updatePark(parkObservedAt);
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

    void sampleManual(long now, float kmh, long speedAt) {
        Session current = session;
        TimedFrame observation = current == null || current.closed ? null : current.manualPower;
        feedback.pollManual(now, kmh, speedAt, observation == null ? Float.NaN : observation.frame.get(Metric.RPM),
                observation == null ? -1 : observation.receivedNs / 1_000_000L);
    }

    ShiftPattern.Cue shiftCue(ShiftLight setting, ShiftPattern pattern, long now) {
        // Capture one immutable packet: the RPM and its time must describe the same observation.
        TimedFrame observation = session == null ? null : session.power;
        return pattern.step(setting.enabled, observation == null ? Float.NaN : observation.frame.get(Metric.RPM),
                observation == null ? -1 : observation.timestamp, now);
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
        return reading == null ? -1 : reading.timestamp + maxAge - now;
    }


    private static final class TimedFrame {
        final Frame frame;
        final int packetLength;
        final long timestamp, receivedNs;

        TimedFrame(Frame frame, byte[] packet, long timestamp, long receivedNs) {
            this.frame = frame;
            this.timestamp = timestamp;
            this.receivedNs = receivedNs;
            packetLength = packet == null ? 0 : packet.length;
        }
    }

    private static final class Session {
        volatile boolean closed;
        volatile String status = "Checking N Mode feed";
        volatile TimedFrame power;
        private volatile TimedFrame manualPower;
        volatile TemperatureSamples temperatures = TemperatureSamples.EMPTY;
        volatile float peakBoost = Float.NaN;
        private final NModeOutput output = new NModeOutput();
        private final GForceSignal acceleration = new GForceSignal();
        private final SignalHealth health = new SignalHealth();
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
            long receivedNs = SystemClock.elapsedRealtimeNanos();
            synchronized (this) {
                if (closed) return;
                long now = SystemClock.elapsedRealtime();
                Frame readings = PerformanceTelemetry.nModePower(packet);
                output.acceptPower(packet, readings.get(Metric.RPM), now);
                health.observe(readings, now);
                health.observe(output.readings(now), now);
                peakBoost = PerformanceTelemetry.retainPeak(peakBoost, readings.get(Metric.BOOST));
                TimedFrame observation = new TimedFrame(readings, packet, now, receivedNs);
                power = observation;
                // For the 6MT sampler only: a newer malformed observation is still a gap, not a held RPM.
                TimedFrame previous = manualPower;
                // Compare before rounding; an older callback can complete last within the same report millisecond.
                if (previous == null || receivedNs > previous.receivedNs) manualPower = observation;
                notifyChanged();
            }
        }

        synchronized void acceptFriction(byte[] packet) {
            if (closed) return;
            long now = SystemClock.elapsedRealtime();
            output.acceptFriction(packet, now);
            acceleration.accept(packet, now);
            health.observe(output.readings(now), now);
            health.observe(acceleration.readings(now), now);
            notifyChanged();
        }

        synchronized void acceptTemperatures(byte[] packet) {
            if (closed) return;
            temperatures = temperatures.accept(PerformanceTelemetry.nModeTemperatures(packet), SystemClock.elapsedRealtime());
            notifyChanged();
        }

        void acceptSelector(byte[] packet) {
            // Snapshot the consent scope and cached poll before waiting behind another receive event.
            ManualGearCapture manualScope = feedback.manualTestScope();
            DctSelectorPreview.ParkSnapshot parkAtReceive = dctPreview.parkSnapshot();
            long receivedAt = SystemClock.elapsedRealtime();
            synchronized (this) {
                if (closed) return;
                long now = SystemClock.elapsedRealtime();
                boolean changed = selector.accept(packet, now);
                if (!selector.supportsFirmware() && dctPreview.accept(packet, receivedAt, parkAtReceive, now)) changed = true;
                if (feedback.active()) feedback.packet(now, receivedAt, packet, manualScope);
                if (changed) notifyChanged();
            }
        }

        GearFeedback.ModeScope modeScope(long now) {
            return !closed && selector.supportsFirmware() ? feedback.modeScope(now) : null;
        }

        synchronized void acceptDriveProfile(int valid, byte[] deviceOnStatus, GearFeedback.ModeScope scope, int modeRaw) {
            if (closed) return;
            ConfirmedDctSelector.ProfileEvent profile = selector.acceptProfile(valid, deviceOnStatus, SystemClock.elapsedRealtime());
            if (profile == null) return;
            if (scope != null) feedback.recordMode(scope, profile, modeRaw);
            if (profile.qualificationChanged) notifyChanged();
        }

        synchronized long lastValidAt(Metric metric) { return health.last(metric); }

        synchronized Frame readings(long now) {
            return recent(power, now, ENGINE_SAMPLE_MAX_AGE_MS)
                    .withReadingsFrom(output.readings(now))
                    .withReadingsFrom(temperatures.freshFrame(now))
                    .withReadingsFrom(acceleration.readings(now));
        }

        synchronized float peakOutput(Metric metric) {
            return metric == Metric.POWER ? output.peakPower() : output.peakTorque();
        }


        synchronized void detach() {
            closed = true;
            dctPreview.stop();
            onUpdate = null;
            main.removeCallbacks(notification);
        }

        private synchronized void notifyChanged() {
            if (onUpdate == null || notificationPending) return;
            notificationPending = main.post(notification);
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
        private final NModeListener listener;

        Registration(Context context, final Session session) {
            manager = new NModeManager(context);
            NModeListener profile = session.selector.supportsFirmware() ? profileListener(context, session) : null;
            listener = profile != null ? profile : new ReadListener(session);
        }

        private static NModeListener profileListener(Context context, Session session) {
            try {
                Class<?> mode = Class.forName("com.hkmc.micom.DriveMode", false, context.getClassLoader());
                if (mode.getField("mIsValid").getType() == byte.class && mode.getField("mDeviceOnStatus").getType() == byte[].class
                        && NModeListener.class.getMethod("onIndividualDriveModeChanged", mode).getReturnType() == void.class) {
                    return new ProfileListener(session, modeField(mode));
                }
            } catch (ReflectiveOperationException | SecurityException | LinkageError missing) {
                // Only the extra receive event is optional. Keep the normal gauges and Park fallback.
            }
            return null;
        }

        private static Field modeField(Class<?> driveMode) {
            try {
                Field field = driveMode.getField("mCurrentDrviceMode"); // Exact stock field name on the supported build.
                return field.getType() == byte.class ? field : null;
            } catch (NoSuchFieldException | SecurityException | LinkageError unavailable) { return null; }
        }

        void register() { manager.registerNModeListener(listener); }
        void unregister() { manager.unregisterNModeListener(listener); }
    }

    private static class ReadListener extends NModeListener {
        final Session session;
        ReadListener(Session session) { this.session = session; }

        @Override public void onPowerTorqueTurboBoostReceived(byte[] packet) { session.acceptPower(packet); }
        @Override public void onOilCoolantTemperature(byte[] packet) { session.acceptTemperatures(packet); }
        @Override public void onGForceDataReceived(byte[] packet) { session.acceptFriction(packet); }
        @Override public void onNAddInfoReceived(byte[] packet) { session.acceptSelector(packet); }
    }

    /** Never resolved for other builds; this only receives an existing factory event. */
    private static final class ProfileListener extends ReadListener {
        private final Field modeField;
        ProfileListener(Session session, Field modeField) { super(session); this.modeField = modeField; }

        @Override public void onIndividualDriveModeChanged(DriveMode mode) {
            if (mode == null || session.closed) return;
            GearFeedback.ModeScope scope = modeField == null ? null : session.modeScope(SystemClock.elapsedRealtime());
            int raw = -1;
            if (scope != null) {
                try { raw = modeField.getByte(mode) & 255; }
                catch (IllegalAccessException | IllegalArgumentException unavailable) { /* Keep profile evidence without the code. */ }
            }
            session.acceptDriveProfile(mode.mIsValid, mode.mDeviceOnStatus, scope, raw);
        }
    }
}

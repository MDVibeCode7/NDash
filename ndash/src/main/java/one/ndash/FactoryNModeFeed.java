package one.ndash;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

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
    private HandlerThread thread;
    private Handler worker;
    private Session session;

    FactoryNModeFeed(Context context, Handler main, Runnable onUpdate) {
        this.context = context.getApplicationContext();
        this.main = main;
        this.onUpdate = onUpdate;
    }

    void start() {
        if (session != null) return;
        if (thread == null) {
            thread = new HandlerThread("NDash N Mode");
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        final Session opening = new Session(main, onUpdate);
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
        final long timestamp;

        TimedFrame(Frame frame, byte[] packet, long timestamp) {
            this.frame = frame;
            this.timestamp = timestamp;
            packetLength = packet == null ? 0 : packet.length;
        }
    }

    private static final class Session {
        volatile boolean closed;
        volatile String status = "Checking N Mode feed";
        volatile TimedFrame power;
        volatile TemperatureSamples temperatures = TemperatureSamples.EMPTY;
        volatile float peakBoost = Float.NaN;
        private final NModeOutput output = new NModeOutput();
        private final GForceSignal acceleration = new GForceSignal();
        private final SignalHealth health = new SignalHealth();
        private Registration registration;
        private final Handler main;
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

        Session(Handler main, Runnable onUpdate) {
            this.main = main;
            this.onUpdate = onUpdate;
        }

        synchronized void acceptPower(byte[] packet) {
            if (closed) return;
            long now = SystemClock.elapsedRealtime();
            Frame readings = PerformanceTelemetry.nModePower(packet);
            output.acceptPower(packet, readings.get(Metric.RPM), now);
            health.observe(readings, now);
            health.observe(output.readings(now), now);
            peakBoost = PerformanceTelemetry.retainPeak(peakBoost, readings.get(Metric.BOOST));
            power = new TimedFrame(readings, packet, now);
            notifyChanged();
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
            closed = true;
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
            listener = new NModeListener() {
                @Override public void onPowerTorqueTurboBoostReceived(byte[] packet) {
                    session.acceptPower(packet);
                }

                @Override public void onOilCoolantTemperature(byte[] packet) {
                    session.acceptTemperatures(packet);
                }

                @Override public void onGForceDataReceived(byte[] packet) {
                    session.acceptFriction(packet);
                }
            };
        }

        void register() { manager.registerNModeListener(listener); }
        void unregister() { manager.unregisterNModeListener(listener); }
    }
}

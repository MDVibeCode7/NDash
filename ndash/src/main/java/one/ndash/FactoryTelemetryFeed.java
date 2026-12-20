package one.ndash;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Reads vehicle values through the OEM's registered HSCAN service. */
final class FactoryTelemetryFeed {
    private static final String LIBRARY = "com.hkmc.ext.hcan";
    private static final String SERVICE = "tm_hscan_service";
    private static final String SPEED_API = "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService";
    interface Dashboard { boolean active(); }
    private static final long TIMEOUT_MS = 1500;
    private static final int SELECTOR_HISTORY_LIMIT = 6;

    // A stuck vendor call must not accumulate queued reads, even if the page is reopened.
    private static final Executor WORKER = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>());

    enum Status {
        CHECKING("CHECKING FACTORY DATA"),
        LIVE("FACTORY DATA"),
        WAITING("AWAITING FACTORY SAMPLE"),
        NO_LIBRARY("FACTORY LIBRARY UNAVAILABLE"),
        NO_SERVICE("FACTORY SERVICE UNAVAILABLE"),
        INCOMPATIBLE("FACTORY API UNAVAILABLE"),
        DENIED("FACTORY ACCESS DENIED"),
        READ_FAILED("FACTORY READ FAILED"),
        TIMED_OUT("FACTORY READ TIMED OUT"),
        BUSY("FACTORY READER BUSY");

        final String label;

        Status(String label) {
            this.label = label;
        }
    }

    interface Listener {
        void onReading(Status status, Frame readings, long speedObservedAt);
    }

    private final Context context;
    private final Handler main;
    private final Listener listener;
    private final Dashboard dashboard;
    private Poll poll;
    private SelectorBatteryDetails latestDetails;
    private final ArrayList<SelectorBatteryDetails> recentSelectors = new ArrayList<>(SELECTOR_HISTORY_LIMIT);

    FactoryTelemetryFeed(Context context, Handler main, Listener listener, Dashboard dashboard) {
        this.dashboard = dashboard;
        this.context = context.getApplicationContext();
        this.main = main;
        this.listener = listener;
    }

    void start() {
        stop();
        poll = new Poll();
        listener.onReading(Status.CHECKING, PerformanceTelemetry.vehicleUnavailable(), -1);
        poll.request.run();
    }

    boolean isRunning() {
        return poll != null;
    }

    SelectorBatteryDetails selectorBatteryDetails(long now) {
        return latestDetails != null && now >= latestDetails.observedAt && now - latestDetails.observedAt < TIMEOUT_MS
                ? latestDetails : null;
    }

    String selectorHistory() {
        if (recentSelectors.isEmpty()) return "";
        StringBuilder report = new StringBuilder("\n\nRecent selector states (latest first)");
        for (SelectorBatteryDetails seen : recentSelectors) report.append('\n').append(seen.selectorLine());
        return report.toString();
    }

    private void rememberSelector(SelectorBatteryDetails details) {
        // Only read what the normal poll has already returned. Keep distinct states in memory, not a trace on disk.
        for (int i = 0; i < recentSelectors.size(); i++) {
            if (details.sameSelector(recentSelectors.get(i))) {
                if (i == 0) return;
                recentSelectors.remove(i);
                break;
            }
        }
        if (recentSelectors.size() == SELECTOR_HISTORY_LIMIT) recentSelectors.remove(SELECTOR_HISTORY_LIMIT - 1);
        recentSelectors.add(0, details);
    }

    void stop() {
        latestDetails = null;
        if (poll == null) return;
        main.removeCallbacks(poll.request);
        main.removeCallbacks(poll.timeout);
        poll = null;
    }

    private final class Poll {
        private Reader reader;
        private final LivePollPace pace = new LivePollPace();
        private long requestedAt, deliveredAt;

        final Runnable timeout = new Runnable() {
            @Override public void run() { report(Status.TIMED_OUT, null, -1); }
        };

        final Runnable request = new Runnable() {
            @Override public void run() {
                if (poll != Poll.this) return;
                boolean active = dashboard.active();
                long now = SystemClock.elapsedRealtime();
                long remaining = pace.dispatchDelay(active, now - deliveredAt);
                if (remaining > 0) {
                    main.postDelayed(this, remaining);
                    return;
                }
                requestedAt = now;
                main.postDelayed(timeout, TIMEOUT_MS);
                try {
                    WORKER.execute(new Runnable() {
                        @Override public void run() { read(); }
                    });
                } catch (RejectedExecutionException busy) {
                    report(Status.BUSY, null, -1);
                }
            }
        };

        private void read() {
            long started = SystemClock.elapsedRealtime();
            Status status;
            Observation readings = null;
            try {
                if (reader == null) reader = Reader.open(context);
                readings = reader.read();
                status = readings.frame.hasReadings() ? Status.LIVE : Status.WAITING;
            } catch (Unavailable failure) {
                status = failure.status;
            }
            final long workMs = SystemClock.elapsedRealtime() - started;
            final Status readingStatus = status;
            final Observation reading = readings;
            main.post(new Runnable() {
                @Override public void run() { report(readingStatus, reading, workMs); }
            });
        }

        private void report(Status status, Observation readings, long workMs) {
            if (poll != this) return;
            main.removeCallbacks(timeout);
            if (status == Status.LIVE || status == Status.WAITING) {
                // Include worker dispatch, all getters and UI queue time. Keep the original
                // speed timestamp and the rest of its round together, including Park.
                boolean speed = status == Status.LIVE && PerformanceTelemetry.isSpeedSample(readings.frame.get(Metric.SPEED));
                boolean active = dashboard.active();
                deliveredAt = SystemClock.elapsedRealtime();
                main.postDelayed(request, pace.nextDelay(active, speed, workMs, deliveredAt - requestedAt));
            } else {
                stop();
            }
            if (readings == null) listener.onReading(status, PerformanceTelemetry.vehicleUnavailable(), -1);
            else {
                latestDetails = readings.details;
                rememberSelector(latestDetails);
                listener.onReading(status, readings.frame, readings.speedObservedAt);
            }
        }
    }

    static final class SelectorBatteryDetails {
        final long observedAt;
        final Frame frame;
        final FactoryGetter.Sample selector, park, battery;
        final FactoryGetter.Status pedal, brake, steering;

        SelectorBatteryDetails(long observedAt, Frame frame, FactoryGetter.Sample selector, FactoryGetter.Sample park,
                               FactoryGetter.Sample battery) {
            this(observedAt,frame,selector,park,battery,FactoryGetter.Status.NOT_SEEN,
                    FactoryGetter.Status.NOT_SEEN,FactoryGetter.Status.NOT_SEEN);
        }
        SelectorBatteryDetails(long observedAt, Frame frame, FactoryGetter.Sample selector, FactoryGetter.Sample park,
                               FactoryGetter.Sample battery, FactoryGetter.Status pedal, FactoryGetter.Status brake,
                               FactoryGetter.Status steering) {
            this.pedal = pedal;
            this.brake = brake;
            this.steering = steering;
            this.observedAt = observedAt;
            this.frame = frame;
            this.selector = selector;
            this.park = park;
            this.battery = battery;
        }

        String describe() {
            float position = frame.get(Metric.GEAR_SELECTOR);
            String chargeNote = battery.raw == 0 ? "unavailable (possible factory default)"
                    : Float.isNaN(frame.get(Metric.BATTERY_CHARGE)) ? "out of range" : null;
            return "Selector: " + describe(selector, Float.isNaN(position) ? "not confirmed" : null)
                    + "\nPark confirmation: " + describe(park, null)
                    + "\nShown position: " + PerformanceTelemetry.Unit.SELECTOR.display(position)
                    + "\n\n12V charge: " + describe(battery, chargeNote);
        }

        String selectorLine() {
            String parkReading = park.status == FactoryGetter.Status.SKIPPED ? "—" : describe(park, null);
            return "Selector " + describe(selector, null) + " · Park " + parkReading
                    + " → " + PerformanceTelemetry.Unit.SELECTOR.display(frame.get(Metric.GEAR_SELECTOR));
        }

        boolean sameSelector(SelectorBatteryDetails other) {
            return sameSample(selector, other.selector) && sameSample(park, other.park)
                    && Float.compare(frame.get(Metric.GEAR_SELECTOR), other.frame.get(Metric.GEAR_SELECTOR)) == 0;
        }

        private static boolean sameSample(FactoryGetter.Sample first, FactoryGetter.Sample second) {
            return first.status == second.status && Float.compare(first.raw, second.raw) == 0;
        }

        private static String describe(FactoryGetter.Sample sample, String note) {
            if (sample.status != FactoryGetter.Status.VALUE) return sample.status.label;
            String raw = sample.raw == (long) sample.raw ? Long.toString((long) sample.raw) : Float.toString(sample.raw);
            return "raw " + raw + (note == null ? "" : " · " + note);
        }
    }

    private static final class Observation {
        final Frame frame;
        final long speedObservedAt;
        final SelectorBatteryDetails details;

        Observation(Frame frame, long speedObservedAt, SelectorBatteryDetails details) {
            this.frame = frame;
            this.speedObservedAt = speedObservedAt;
            this.details = details;
        }
    }

    /** An independent, optional read-only Park indication. No OEM modification or elevated caller. */
    private static final class ParkReader {
        private static final String SERVICE_NAME = "com.hkmc.micom.system";
        private static final String INTERFACE_NAME = "com.hkmc.micom.ISystemService";
        private final Object service;
        private final FactoryGetter getter;

        private ParkReader(Object service, Class<?> api) {
            this(service, FactoryGetter.bind(api, "getGearPStatus", true));
        }

        private ParkReader(Object service, FactoryGetter getter) {
            this.service = service;
            this.getter = getter;
        }

        static ParkReader unavailable(FactoryGetter.Status status) {
            return new ParkReader(null, FactoryGetter.unavailable(status));
        }

        static ParkReader open(ClassLoader loader, Method checkService) {
            try {
                Class<?> api = Class.forName(INTERFACE_NAME, false, loader);
                IBinder binder = (IBinder) checkService.invoke(null, SERVICE_NAME);
                if (binder == null) return unavailable(FactoryGetter.Status.NO_SERVICE);
                if (!INTERFACE_NAME.equals(binder.getInterfaceDescriptor())) return unavailable(FactoryGetter.Status.NOT_EXPOSED);
                Class<?> stub = Class.forName(INTERFACE_NAME + "$Stub", false, loader);
                Object source = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
                return api.isInstance(source) ? new ParkReader(source, api) : unavailable(FactoryGetter.Status.NOT_EXPOSED);
            } catch (SecurityException denied) {
                return unavailable(FactoryGetter.Status.DENIED);
            } catch (InvocationTargetException failure) {
                return unavailable(failure.getCause() instanceof SecurityException
                        ? FactoryGetter.Status.DENIED : FactoryGetter.Status.NO_SERVICE);
            } catch (ReflectiveOperationException | LinkageError absent) {
                return unavailable(FactoryGetter.Status.NOT_EXPOSED);
            } catch (RemoteException | RuntimeException failure) {
                return unavailable(FactoryGetter.Status.NO_SERVICE);
            }
        }

        FactoryGetter.Sample read(long now) { return getter.read(service, now); }
    }

    private static final class Reader {
        private static final FactoryGetter.Sample NOT_CHECKED = FactoryGetter.Sample.only(FactoryGetter.Status.NOT_SEEN);
        private static final FactoryGetter.Sample SKIPPED = FactoryGetter.Sample.only(FactoryGetter.Status.SKIPPED);
        private final IBinder binder;
        private final Object service;
        private final Method getCarSpeed;
        private final ParkReader park;
        private final EnumMap<FactoryChannel, FactoryGetter> extraGetters = new EnumMap<>(FactoryChannel.class);

        private Reader(IBinder binder, Object service, Method getCarSpeed, Class<?> api, ParkReader park) {
            this.binder = binder;
            this.service = service;
            this.getCarSpeed = getCarSpeed;
            this.park = park;
            for (FactoryChannel channel : FactoryChannel.values()) {
                extraGetters.put(channel, FactoryGetter.bind(api, channel.getter, false));
            }
        }

        static Reader open(Context context) throws Unavailable {
            try {
                String[] libraries = context.getPackageManager().getSystemSharedLibraryNames();
                if (libraries == null || !Arrays.asList(libraries).contains(LIBRARY)) {
                    throw new Unavailable(Status.NO_LIBRARY);
                }
                ClassLoader loader = context.getClassLoader();
                Class<?> api = Class.forName(SPEED_API, false, loader);
                Method read = api.getMethod("getCarSpeed", byte.class);
                if (read.getReturnType() != float.class) throw new Unavailable(Status.INCOMPATIBLE);

                // The service lookup and getter run with the installed app's UID.
                Class<?> manager = Class.forName("android.os.ServiceManager");
                Method checkService = manager.getMethod("checkService", String.class);
                IBinder binder = (IBinder) checkService.invoke(null, SERVICE);
                if (binder == null) throw new Unavailable(Status.NO_SERVICE);
                if (!SPEED_API.equals(binder.getInterfaceDescriptor())) {
                    throw new Unavailable(Status.INCOMPATIBLE);
                }
                Class<?> stub = Class.forName(SPEED_API + "$Stub", false, loader);
                Object service = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
                if (!api.isInstance(service)) throw new Unavailable(Status.INCOMPATIBLE);
                return new Reader(binder, service, read, api, ParkReader.open(loader, checkService));
            } catch (SecurityException denied) {
                throw new Unavailable(Status.DENIED);
            } catch (InvocationTargetException failure) {
                throw new Unavailable(callStatus(failure));
            } catch (RemoteException failure) {
                throw new Unavailable(Status.NO_SERVICE);
            } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | LinkageError failure) {
                throw new Unavailable(Status.INCOMPATIBLE);
            } catch (RuntimeException failure) {
                throw new Unavailable(Status.READ_FAILED);
            }
        }

        Observation read() throws Unavailable {
            float speed = readKmh();
            // Local observation time, not a sensor timestamp. Do not count time
            // spent on the optional getters or on delivering the reading to the UI.
            long observedAt = SystemClock.elapsedRealtime();
            EnumMap<FactoryChannel, Float> data = new EnumMap<>(FactoryChannel.class);
            FactoryGetter.Sample selector = NOT_CHECKED, battery = NOT_CHECKED;
            FactoryGetter.Status pedal = FactoryGetter.Status.NOT_SEEN, brake = pedal, steering = pedal;
            for (Map.Entry<FactoryChannel, FactoryGetter> entry : extraGetters.entrySet()) {
                FactoryChannel channel = entry.getKey();
                FactoryGetter.Sample sample = entry.getValue().read(service, observedAt);
                if (sample.status == FactoryGetter.Status.VALUE) data.put(channel, sample.raw);
                if (channel == FactoryChannel.SELECTOR) selector = sample;
                if (channel == FactoryChannel.BATTERY) battery = sample;
                if (channel == FactoryChannel.PEDAL) pedal = sample.status;
                if (channel == FactoryChannel.BRAKE) brake = sample.status;
                if (channel == FactoryChannel.STEERING) steering = sample.status;
            }
            FactoryGetter.Sample verifiedPark = PerformanceTelemetry.canConfirmPark(speed, FactoryChannel.SELECTOR.displayValue(selector.raw))
                    ? park.read(observedAt) : SKIPPED;
            Frame frame = PerformanceTelemetry.factoryReadings(speed, data, verifiedPark.raw);
            SelectorBatteryDetails details = new SelectorBatteryDetails(observedAt, frame, selector, verifiedPark, battery,
                    pedal, brake, steering);
            return new Observation(frame, observedAt, details);
        }

        private float readKmh() throws Unavailable {
            try {
                if (!binder.isBinderAlive()) throw new Unavailable(Status.NO_SERVICE);
                return (Float) getCarSpeed.invoke(service, (byte) 0);
            } catch (SecurityException denied) {
                throw new Unavailable(Status.DENIED);
            } catch (InvocationTargetException failure) {
                throw new Unavailable(callStatus(failure));
            } catch (IllegalAccessException | LinkageError failure) {
                throw new Unavailable(Status.INCOMPATIBLE);
            } catch (RuntimeException failure) {
                throw new Unavailable(Status.READ_FAILED);
            }
        }

        private static Status callStatus(InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException) return Status.DENIED;
            if (cause instanceof RemoteException) return Status.NO_SERVICE;
            return Status.READ_FAILED;
        }
    }

    private static final class Unavailable extends Exception {
        final Status status;

        Unavailable(Status status) {
            this.status = status;
        }
    }
}

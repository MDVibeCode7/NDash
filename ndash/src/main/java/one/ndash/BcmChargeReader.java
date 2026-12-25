// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.os.IBinder;
import android.os.RemoteException;
import java.lang.reflect.InvocationTargetException;
import one.ndash.FactoryGetter.Sample;
import one.ndash.FactoryGetter.Status;

/** Worker only. Read named methods on the normal app-visible service, never raw transactions. */
final class BcmChargeReader {
    private static final String SERVICE = "com.hkmc.micom.bcm";
    private static final String API = SignalInventory.BCM_INTERFACE;
    private final ClassLoader loader;
    private IBinder binder;
    private Object service;
    private FactoryGetter control, bus;
    private Status unavailable;

    BcmChargeReader(ClassLoader loader) { this.loader = loader; }

    private Status connect() {
        if (unavailable != null) return unavailable;
        try {
            if (binder != null && binder.isBinderAlive()) return null;
            Class<?> api = Class.forName(API, false, loader);
            Class<?> manager = Class.forName("android.os.ServiceManager");
            IBinder candidate = (IBinder) manager.getMethod("checkService", String.class).invoke(null, SERVICE);
            if (candidate == null || !candidate.isBinderAlive()) return Status.NO_SERVICE;
            if (!API.equals(candidate.getInterfaceDescriptor())) return unavailable = Status.NOT_EXPOSED;
            Class<?> stub = Class.forName(API + "$Stub", false, loader);
            Object target = stub.getMethod("asInterface", IBinder.class).invoke(null, candidate);
            if (!api.isInstance(target)) return unavailable = Status.NOT_EXPOSED;
            control = FactoryGetter.bindInt(api, "getBatSoc_M");
            bus = FactoryGetter.bindInt(api, "getSocStatus");
            service = target;
            binder = candidate;
            return null;
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof SecurityException) return unavailable = Status.DENIED;
            return Status.NO_SERVICE;
        } catch (SecurityException denied) {
            return unavailable = Status.DENIED;
        } catch (ReflectiveOperationException | LinkageError missing) {
            return unavailable = Status.NOT_EXPOSED;
        } catch (RemoteException | RuntimeException failed) {
            return Status.NO_SERVICE;
        }
    }

    interface Request { boolean active(); }

    BatteryCharge.Reading read(long at, Request request) {
        Status status = connect();
        if (status != null) return BatteryCharge.Reading.missing(at, status.label);
        if (!request.active()) return null;
        if (!alive()) return BatteryCharge.Reading.missing(at, Status.NO_SERVICE.label);
        Sample first = control.read(service, at);
        if (!alive()) return BatteryCharge.Reading.missing(at, Status.NO_SERVICE.label);
        if (valid(first)) return new BatteryCharge.Reading(first.raw, at, "BCM");
        if (!request.active()) return null;
        Sample second = bus.read(service, at);
        if (!alive()) return BatteryCharge.Reading.missing(at, Status.NO_SERVICE.label);
        if (valid(second)) return new BatteryCharge.Reading(second.raw, at, "BCM status");
        return BatteryCharge.Reading.missing(at, "BCM: " + issue(first) + " · BCM status: " + issue(second));
    }

    private boolean alive() {
        try { return binder.isBinderAlive(); }
        catch (RuntimeException | LinkageError failed) { return false; }
    }

    private static boolean valid(Sample sample) {
        return sample.status == Status.VALUE && sample.raw >= 1 && sample.raw <= 100;
    }

    private static String issue(Sample sample) {
        return sample.status == Status.VALUE ? "No valid charge" : sample.status.label;
    }
}

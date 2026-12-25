// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** A single allowlisted, zero-argument factory getter and its per-connection retry state. */
final class FactoryGetter {
    private static final long RETRY_MS = 1000;
    private static final String CHARGE_GETTER = "getBatSoc";

    enum Status {
        NOT_SEEN("Not checked"), SKIPPED("Not needed this poll"), NOT_EXPOSED("Not exposed"),
        NO_SERVICE("Service unavailable"), UNSUPPORTED_TYPE("Unsupported return type"), NO_VALUE("No numeric value"),
        DENIED("Access denied"), FAILED("Read failed · retrying"), VALUE("Raw");
        final String label;
        Status(String label) { this.label = label; }
    }

    static final class Sample {
        final Status status;
        final float raw;
        // NO_VALUE with no safe finite raw representation is distinct from an absent reply.
        final boolean nonFinite;
        private Sample(Status status, float raw, boolean nonFinite) {
            this.status = status;
            this.raw = raw;
            this.nonFinite = nonFinite;
        }
        static Sample only(Status status) { return new Sample(status, Float.NaN, false); }
    }

    private final Method getter;
    private final boolean allowBoolean;
    private final boolean primaryCharge;
    private Sample issue;
    private long retryAt;
    private boolean disabled;

    private FactoryGetter(Method getter, boolean allowBoolean, Status status) {
        this.getter = getter;
        this.allowBoolean = allowBoolean;
        primaryCharge = getter != null && CHARGE_GETTER.equals(getter.getName());
        issue = Sample.only(status);
        disabled = getter == null;
    }

    static FactoryGetter unavailable(Status status) { return new FactoryGetter(null, false, status); }

    static FactoryGetter bindHandbrake(Class<?> api) {
        return bindInt(api, "getParkingBrakeStatus");
    }

    static FactoryGetter bindInt(Class<?> api, String name) {
        FactoryGetter result = bind(api, name, false);
        if (result.getter != null && (result.getter.getReturnType() != int.class
                || java.lang.reflect.Modifier.isStatic(result.getter.getModifiers()))) {
            return unavailable(Status.UNSUPPORTED_TYPE);
        }
        return result;
    }

    static FactoryGetter bind(Class<?> api, String name, boolean allowBoolean) {
        try {
            Method method = api.getMethod(name);
            Class<?> type = method.getReturnType();
            if (type == byte.class || type == short.class || type == int.class || type == long.class
                    || type == float.class || type == double.class || Number.class.isAssignableFrom(type)
                    || (allowBoolean && (type == boolean.class || type == Boolean.class))) {
                return new FactoryGetter(method, allowBoolean, Status.NOT_SEEN);
            }
            return unavailable(Status.UNSUPPORTED_TYPE);
        } catch (NoSuchMethodException absent) {
            return unavailable(Status.NOT_EXPOSED);
        } catch (LinkageError unresolved) {
            // Only a missing method establishes that HSCAN does not expose charge.
            return unavailable(CHARGE_GETTER.equals(name) ? Status.FAILED : Status.NOT_EXPOSED);
        } catch (SecurityException denied) {
            return unavailable(Status.DENIED);
        }
    }

    Sample read(Object service, long now) {
        if (disabled || now < retryAt) return issue;
        try {
            Object value = getter.invoke(service);
            float raw;
            if (primaryCharge && value instanceof Number) {
                try { raw = chargeRaw((Number) value); }
                catch (RuntimeException | LinkageError unusable) { raw = Float.NaN; }
            } else raw = value instanceof Number ? ((Number) value).floatValue()
                    : allowBoolean && value instanceof Boolean ? ((Boolean) value ? 1 : 0) : Float.NaN;
            if (Float.isNaN(raw) || Float.isInfinite(raw)) {
                return new Sample(Status.NO_VALUE, Float.NaN, value instanceof Number);
            }
            return new Sample(Status.VALUE, raw, false);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException) return stop(Status.DENIED);
            if (cause instanceof LinkageError && !primaryCharge) return stop(Status.NOT_EXPOSED);
            return retry(now);
        } catch (IllegalAccessException | SecurityException denied) {
            return stop(Status.DENIED);
        } catch (LinkageError failed) {
            return primaryCharge ? retry(now) : stop(Status.NOT_EXPOSED);
        } catch (RuntimeException failed) {
            return retry(now);
        }
    }

    // Both the factory frame and BCM selection use raw. Narrowing must not create a
    // placeholder or percentage, but preserve ordinary out-of-range diagnostics (e.g. 255).
    private static float chargeRaw(Number value) {
        Class<?> type = value.getClass();
        // Floats and whole numbers cannot cross these boundaries on conversion to float.
        if (value instanceof Float || value instanceof Integer || value instanceof Long
                || value instanceof Byte || value instanceof Short || type == BigInteger.class
                || type == AtomicInteger.class || type == AtomicLong.class) return value.floatValue();

        boolean placeholder, percent;
        float raw;
        if (type == BigDecimal.class) {
            BigDecimal n = (BigDecimal) value;
            placeholder = n.signum() == 0 || n.compareTo(BigDecimal.valueOf(-1)) == 0;
            percent = n.signum() > 0 && n.compareTo(BigDecimal.valueOf(100)) <= 0;
            raw = n.floatValue();
        } else {
            // Unknown Number conversions cannot prove exact equality at a boundary.
            double n = value.doubleValue();
            placeholder = type == Double.class && (n == 0 || n == -1);
            percent = n > 0 && (n < 100 || (type == Double.class && n == 100));
            raw = (float) n;
            if (type != Double.class && raw != value.floatValue()) return Float.NaN;
        }
        if (raw == 0 || raw == -1) return placeholder ? raw : Float.NaN;
        if (raw > 0 && raw <= 100 && !percent) return Float.NaN;
        return raw;
    }

    private Sample stop(Status status) {
        disabled = true;
        return issue = Sample.only(status);
    }

    private Sample retry(long now) {
        retryAt = now + RETRY_MS;
        return issue = Sample.only(Status.FAILED);
    }
}

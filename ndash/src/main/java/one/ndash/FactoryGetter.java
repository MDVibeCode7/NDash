package one.ndash;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** A single allowlisted, zero-argument factory getter and its per-connection retry state. */
final class FactoryGetter {
    private static final long RETRY_MS = 1000;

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
        private Sample(Status status, float raw) { this.status = status; this.raw = raw; }
        static Sample only(Status status) { return new Sample(status, Float.NaN); }
    }

    private final Method getter;
    private final boolean allowBoolean;
    private Sample issue;
    private long retryAt;
    private boolean disabled;

    private FactoryGetter(Method getter, boolean allowBoolean, Status status) {
        this.getter = getter;
        this.allowBoolean = allowBoolean;
        issue = Sample.only(status);
        disabled = getter == null;
    }

    static FactoryGetter unavailable(Status status) { return new FactoryGetter(null, false, status); }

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
        } catch (NoSuchMethodException | LinkageError absent) {
            return unavailable(Status.NOT_EXPOSED);
        } catch (SecurityException denied) {
            return unavailable(Status.DENIED);
        }
    }

    Sample read(Object service, long now) {
        if (disabled || now < retryAt) return issue;
        try {
            Object value = getter.invoke(service);
            float raw = value instanceof Number ? ((Number) value).floatValue()
                    : allowBoolean && value instanceof Boolean ? ((Boolean) value ? 1 : 0) : Float.NaN;
            return Float.isNaN(raw) || Float.isInfinite(raw) ? Sample.only(Status.NO_VALUE) : new Sample(Status.VALUE, raw);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException) return stop(Status.DENIED);
            if (cause instanceof LinkageError) return stop(Status.NOT_EXPOSED);
            return retry(now);
        } catch (IllegalAccessException | SecurityException denied) {
            return stop(Status.DENIED);
        } catch (LinkageError absent) {
            return stop(Status.NOT_EXPOSED);
        } catch (RuntimeException failed) {
            return retry(now);
        }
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

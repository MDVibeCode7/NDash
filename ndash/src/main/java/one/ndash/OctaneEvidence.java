// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Read-only context for one baseline drive, never an ECU learning-state decoder. */
final class OctaneEvidence {
    static final String HEADER = "NDash Octane Test v1\n";
    static final String POLL_COLUMNS = "# poll,elapsed_ms,speed_kmh_x10,pedal_raw_x1000,hscan_round_age_ms,rpm,boost_est_psi_x1000,power_age_ms";
    static final long CADENCE_MS = 500;
    private static final long FRESH_MS = 500;
    private static final String[][] APIS = {
            {"HSCAN", "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService"},
            {"NModeListener", "com.hkmc.micom.NModeListener"},
            {"NModeManager", "com.hkmc.micom.NModeManager"},
            {"VehicleInfo", "com.hkmc.VehicleInfoManager"}
    };
    private static final Pattern RELEVANT = Pattern.compile("octane|knock|retard|ignition|spark|"
            + "learn(?:ing|ed)?(?:status|state|progress|stage|step)|fuel(?:level|quality|grade)|refuel|"
            + "facadknk|requestedboost|boostrequest|targetboost|boosttarget|boostsetpoint");

    enum Phase {
        UNMARKED("unmarked", "Not marked"),
        BEFORE_REFUEL("before_refuel", "Before refuel"),
        AFTER_REFUEL("after_refuel", "After refuel");

        final String id, label;
        Phase(String id, String label) { this.id = id; this.label = label; }
        @Override public String toString() { return label; }
    }

    enum DriveModeNote {
        UNKNOWN("unknown", "Unknown"), NORMAL("normal", "Normal"), ECO("eco", "Eco"), SPORT("sport", "Sport"),
        N("n", "N"), N_CUSTOM("n_custom", "N Custom"), MIXED("mixed", "Mixed or other");

        final String id, label;
        DriveModeNote(String id, String label) { this.id = id; this.label = label; }
        @Override public String toString() { return label; }
    }

    enum CalibrationNote {
        UNKNOWN("unknown", "Unknown"), STOCK("stock", "Factory (stock)"), TUNED("tuned", "Tuned");

        final String id, label;
        CalibrationNote(String id, String label) { this.id = id; this.label = label; }
        @Override public String toString() { return label; }
    }

    private final Phase phase;
    private final DriveModeNote driveMode;
    private final CalibrationNote calibration;
    String inventory;

    OctaneEvidence(Phase phase, DriveModeNote driveMode, CalibrationNote calibration) {
        this.phase = phase;
        this.driveMode = driveMode;
        this.calibration = calibration;
    }

    static boolean isReport(String text) { return text != null && text.startsWith(HEADER); }

    /** Two existing observations, each with its own receipt time and the recorder's freshness limit. */
    static final class LiveSample {
        private final long now, hscanAt, powerAt;
        private final Frame hscan, power;

        LiveSample(long now, Frame hscan, long hscanAt, Frame power, long powerAt) {
            this.now = now;
            this.hscan = hscan;
            this.hscanAt = hscanAt;
            this.power = power;
            this.powerAt = powerAt;
        }

        float value(Metric metric) {
            return recent(now, observedAt(metric)) ? observedValue(metric) : Float.NaN;
        }

        boolean expired(Metric metric) {
            long at = observedAt(metric);
            return at >= 0 && at <= now && now - at >= FRESH_MS && !Float.isNaN(observedValue(metric));
        }

        private long observedAt(Metric metric) {
            return metric == Metric.SPEED || metric == Metric.PEDAL_INPUT ? hscanAt : powerAt;
        }

        private float observedValue(Metric metric) {
            switch (metric) {
                case SPEED: case PEDAL_INPUT: return hscan.get(metric);
                case RPM: case BOOST: return power.get(metric);
                default: return Float.NaN;
            }
        }
    }

    static boolean freshPark(long now, Frame delivered, long deliveredAt, Frame polled, long pollAt, FactoryGetter.Sample park) {
        // The normal HSCAN publication supplies the same immutable frame to the Activity and details cache.
        return delivered == polled && deliveredAt == pollAt && recent(now, pollAt)
                && park.status == FactoryGetter.Status.VALUE && park.raw == 1
                && polled.get(Metric.GEAR_SELECTOR) == 0
                && PerformanceTelemetry.canConfirmPark(polled.get(Metric.SPEED), Float.NaN);
    }

    static String inventory(ClassLoader loader) {
        StringBuilder out = new StringBuilder();
        for (String[] api : APIS) out.append(api[0]).append('=').append(inspectApi(loader, api[1])).append('\n');
        return out.toString();
    }

    static String inspectApi(ClassLoader loader, String name) {
        try {
            // Metadata only: no class initialization, binder acquisition, invocation or subscription.
            Class<?> api = Class.forName(name, false, loader);
            TreeSet<String> matches = new TreeSet<>();
            for (Method method : api.getMethods()) {
                String candidate = method.getName();
                if (!(candidate.startsWith("get") || candidate.startsWith("is") || candidate.startsWith("has")
                        || candidate.startsWith("on")) || !candidate.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) continue;
                String key = candidate.replace("_", "").toLowerCase(Locale.ROOT);
                if (RELEVANT.matcher(key).find()) matches.add(candidate);
                if (matches.size() > 16) matches.pollLast();
            }
            if (matches.isEmpty()) return "no_matching_names";
            StringBuilder names = new StringBuilder();
            for (String match : matches) {
                if (names.length() > 0) names.append(',');
                names.append(match);
            }
            return names.toString();
        } catch (ClassNotFoundException notVisible) {
            return "not_visible";
        } catch (SecurityException denied) {
            return "metadata_denied";
        } catch (LinkageError | RuntimeException unresolved) {
            return "metadata_unresolved";
        }
    }

    static void appendPoll(StringBuilder out, long start, long now, Frame hscan, long hscanAt, Frame power, long powerAt) {
        out.append("poll,").append(now - start);
        boolean currentHscan = fresh(start, now, hscanAt);
        float speed = currentHscan ? hscan.get(Metric.SPEED) : Float.NaN;
        float pedal = currentHscan ? hscan.get(Metric.PEDAL_INPUT) : Float.NaN;
        boolean hasSpeed = value(out, speed, 10), hasPedal = value(out, pedal, 1000);
        out.append(',');
        if (hasSpeed || hasPedal) out.append(now - hscanAt);
        boolean currentPower = fresh(start, now, powerAt);
        float rpm = currentPower ? power.get(Metric.RPM) : Float.NaN;
        float boost = currentPower ? power.get(Metric.BOOST) : Float.NaN;
        boolean hasRpm = value(out, rpm, 1), hasBoost = value(out, boost, 1000);
        out.append(',');
        if (hasRpm || hasBoost) out.append(now - powerAt);
        out.append('\n');
    }

    private static boolean fresh(long start, long now, long observed) {
        return observed > start && recent(now, observed);
    }

    private static boolean recent(long now, long observed) {
        return observed >= 0 && observed <= now && now - observed < FRESH_MS;
    }

    private static boolean value(StringBuilder out, float number, int scale) {
        out.append(',');
        if (Float.isNaN(number) || Float.isInfinite(number)) return false;
        out.append(Math.round(number * scale));
        return true;
    }

    String report(String product, String build, long duration, GearFeedback.End end, int rows, StringBuilder body) {
        return HEADER + "app_version=" + GearFeedback.APP_VERSION + "\nproduct=" + product + "\nfirmware=" + build
                + "\nrefuel_context=" + phase.id + "\ntester_drive_mode=" + driveMode.id + "\ntester_calibration=" + calibration.id
                + "\necu_learning_status=unavailable\n"
                + "duration_ms=" + duration + "\nstop=" + end.id + "\nrows=" + rows
                + "\napi_inventory=" + (inventory == null ? "not_completed\n" : "names_only\n" + inventory)
                + "# Refuel context, drive mode and calibration are user-entered notes. Method names are leads, not verified readings.\n"
                + "# No fuel-level, ignition, knock, boost-target or learning-state getter was called. Empty fields are unavailable.\n"
                + "# Ages are local receive times for the HSCAN round or N Mode callback, not sensor time.\n"
                + "# Boost is the existing NDash estimate; pedal is raw, not percent.\n"
                + POLL_COLUMNS + "\n"
                + body;
    }
}

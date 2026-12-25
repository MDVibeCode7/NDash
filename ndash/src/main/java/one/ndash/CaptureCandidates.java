// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Exact declaration checks only. Visibility is not service access, and nothing here calls a getter. */
final class CaptureCandidates {
    static final String HEADER = "# candidate,signal,api,method,expected_signature,declaration_status,read_status\n";
    private enum Outcome {
        not_checked, interface_not_visible, metadata_denied, metadata_unresolved,
        not_declared, signature_mismatch, declared
    }

    private static final class Spec {
        final String label, method, api;
        final Class<?> result;
        final Class<?>[] params;
        Spec(String label, String api, String method, Class<?> result, Class<?>... params) {
            this.label = label;
            this.api = api;
            this.method = method;
            this.result = result;
            this.params = params;
        }
        String signature() {
            return (params.length == 0 ? "()" : "(" + params[0].getName() + ")") + ":" + result.getName();
        }
    }

    private static final Spec[] SPECS = {
        new Spec("engine_running_time", "HSCAN", "getEngineRunningTime", long.class),
        new Spec("range_to_empty", "HSCAN", "getDistanceEmptyInfo", int.class),
        new Spec("fuel_level", "HSCAN", "getFuelLevel", int.class),
        new Spec("fuel_display_level", "HSCAN", "getFuelDispLvl", int.class),
        new Spec("fuel_economy_10s", "HSCAN", "get10sFuelEconomy", double.class, byte.class),
        new Spec("fuel_economy_current", "HSCAN", "getCurrentFuelEconomy", float.class, byte.class),
        new Spec("fuel_average", "HSCAN", "getAvgFuel", float.class),
        new Spec("oil_status", "HSCAN", "getEngineOilStatus", byte.class),
        new Spec("aux_battery_option", "HSCAN", "get_BAT_AuxBattOpt", byte.class),
        new Spec("tire_status_front_left", "HSCAN", "getFrontLeftTirePressureStatus", byte.class),
        new Spec("tire_status_front_right", "HSCAN", "getFrontRightTirePressureStatus", byte.class),
        new Spec("tire_status_rear_left", "HSCAN", "getRearLeftTirePressureStatus", byte.class),
        new Spec("tire_status_rear_right", "HSCAN", "getRearRightTirePressureStatus", byte.class),
        new Spec("key_fob_battery_status", "BCM", "getFOBBatteryStatusInfo", int.class)
    };
    private final Outcome[] outcomes = new Outcome[SPECS.length];
    private CaptureCandidates() { Arrays.fill(outcomes, Outcome.not_checked); }

    static CaptureCandidates scan(ClassLoader loader) {
        return scan(loader, SignalInventory.HSCAN_INTERFACE, SignalInventory.BCM_INTERFACE);
    }

    static CaptureCandidates scan(ClassLoader loader, String hscan, String bcm) {
        CaptureCandidates scan = new CaptureCandidates();
        scan.inspect(loader, "HSCAN", hscan);
        scan.inspect(loader, "BCM", bcm);
        return scan;
    }

    private void inspect(ClassLoader loader, String api, String type) {
        try {
            Method[] methods = Class.forName(type, false, loader).getMethods();
            for (int i = 0; i < SPECS.length; i++) {
                Spec spec = SPECS[i];
                if (!api.equals(spec.api)) continue;
                outcomes[i] = Outcome.not_declared;
                for (Method method : methods) {
                    if (!method.getName().equals(spec.method)) continue;
                    outcomes[i] = Outcome.signature_mismatch;
                    if (!Modifier.isStatic(method.getModifiers()) && method.getReturnType() == spec.result
                            && Arrays.equals(method.getParameterTypes(), spec.params)) {
                        outcomes[i] = Outcome.declared;
                        break;
                    }
                }
            }
        } catch (ClassNotFoundException unavailable) { mark(api, Outcome.interface_not_visible); }
        catch (SecurityException denied) { mark(api, Outcome.metadata_denied); }
        catch (RuntimeException | LinkageError unresolved) { mark(api, Outcome.metadata_unresolved); }
    }

    private void mark(String api, Outcome outcome) {
        for (int i = 0; i < SPECS.length; i++) if (api.equals(SPECS[i].api)) outcomes[i] = outcome;
    }

    static void appendTo(StringBuilder out, CaptureCandidates scan) {
        out.append("# Candidate methods are declarations, not sampled values. Access, units and physical meaning are unverified.\n");
        out.append(HEADER);
        for (int i = 0; i < SPECS.length; i++) {
            Spec spec = SPECS[i];
            out.append("candidate,").append(spec.label).append(',').append(spec.api).append(',').append(spec.method)
                    .append(',').append(spec.signature()).append(',')
                    .append(scan == null ? Outcome.not_checked : scan.outcomes[i]).append(",not_invoked\n");
        }
    }
}

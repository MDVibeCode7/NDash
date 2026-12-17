package one.ndash;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** One opt-in pass over known factory API declarations. Never bind, subscribe or call a candidate. */
final class SignalInventory {
    private static final String[][] SURFACES = {
        {"HSCAN", "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService"},
        {"NModeListener", "com.hkmc.micom.NModeListener"},
        {"NModeManager", "com.hkmc.micom.NModeManager"},
        {"VehicleInfo", "com.hkmc.VehicleInfoManager"},
        {"System", "com.hkmc.micom.ISystemService"},
        {"Cluster", "com.hkmc.cluster.IClusterService"},
        {"BCM", "com.hkmc.bcm.IBCMService"},
        {"BCMListener", "com.hkmc.bcm.IBCMListener"}
    };
    private static final String READ = "^(?:get|is|has|on|read)";
    private static final Pattern NAME = Pattern.compile(READ + "[A-Za-z0-9_]{1,60}");
    private static final Pattern OMIT = Pattern.compile("(?:clear|reset|request|write|erase|send|command|delete|setdata|"
            + READ + "defaultcode|" // Both inventories would otherwise see the substring 'faultcode'.
            + "(?:^get|^on|^is|^has|and|obd(?:ii|2)?|pid)set|"
            + "pidcontrol|pidgain|pidloop|security|unlock|auth|key|seed|secret|credential|passcode|password|token|"
            + "serial|deviceid|gps|latitude|longitude|location|address|phone|vehicleid|account|contact|odometer|^getvin|^onvin|vin(?!g))");
    private static final Pattern FAULT = Pattern.compile("dtc|troublecode|fault|diagnos|diagnostic|checkengine|malfunction|errorcode|warninglamp|(?:get|has|is|on)mil(?:$|on|lamp|status|state)");
    // Whole names only: a bare PID can be a process ID or a controller, and AppId also contains 'pid'.
    private static final String OBD_SOURCE = "(?:obd(?:ii|2)?(?:(?:mode|service)0?1)?|(?:mode|service)01)";
    private static final Pattern OBD = Pattern.compile(READ + "(?:"
            + OBD_SOURCE + "(?:(?:current|live)?data(?:access|bypid)?|access|pids?|pidlist|pidresponse)"
            + "|" + OBD_SOURCE + "?(?:supportedpid(?:s|list)|pid(?:data|value|0[67f](?:data|value)?))"
            + "|(?:obd(?:ii|2)?)?(?:mode|service)01response)(?:changed|received|updated|available|supported)?$");
    // Do not let a rejected OBD name or a new read* prefix fall through to broad logger keywords.
    private static final Pattern SPECIFIC_ONLY = Pattern.compile("^(?:read|(?:get|is|has|on)(?:obd|mode01|service01|pid))");
    private static final Pattern LTFT = channel("ltft|longft|longterm(?:fuel)?trim|longfueltrim");
    private static final Pattern STFT = channel("stft|sho?rtft|shortterm(?:fuel)?trim|shortfueltrim");
    private static final Pattern IAT = channel("(?:(?:intake|inlet)(?:air)?|airintake)temp(?:erature)?|iat(?:temp|sensor)?");

    private static Pattern channel(String aliases) {
        return Pattern.compile(READ + OBD_SOURCE + "?(?:engine|ecu|current)?(?:bank[12])?(?:" + aliases + ")"
                + "(?:(?:bank|b)?[12])?(?:val(?:ue)?|data|percent|pct|c)?(?:changed|updated|received)?$");
    }
    private static final Pattern SIGNAL = Pattern.compile("octane|knock|knk|ignition|spark|timing|refuel|fuel|learn|retard|boost|"
            + "turbo|lambda|airfuel|afr|intake|ltft|stft|inletair|airtemp|(?:get|on)iat(?:$|[12]|temp|val|changed|sensor)|pressure|prsr|torque|rpm|engine|oiltemp|coolant|throttle|clutch|gear|dct|tcu|tcm|"
            + "attemp|transmission|shift|drivemode|warning|cluster|steer|sasangle|tpms|tire|tyre|wheel|brake|pedal|pdl|battery|batsoc|volt");

    static String collect(ClassLoader loader) {
        StringBuilder out = new StringBuilder();
        for (String[] api : SURFACES) out.append("api.").append(api[0]).append('=')
                .append(inspect(loader, api[1], null, api[0])).append('\n');
        return out.toString();
    }

    // Limit signatures to existing telemetry interfaces, no vendor types, values or calls.
    private static final String[][] EXTRA = {
        {"HSCAN", "getFuelLevel", "getFuelDispLvl"},
        {"HSCAN", "getCurrentFuelEconomy", "get10sFuelEconomy", "getAvgFuel"},
        {"HSCAN", "getEngineRunningTime"}, {"HSCAN", "getEngineOilStatus"},
        {"BCM", "getBatSoc_M", "getBatSocSegment"}
    };
    private static String declaration(Method m) {
        int args = m.getParameterTypes().length;
        Class<?> type = m.getReturnType();
        return m.getName() + (args == 0 ? "()" : "(args:" + args + ")") + ":"
                + (type.isPrimitive() ? type.getName() : "other");
    }

    // Metadata only. Match a literal channel name, never a warning lamp, fuel level or outside temperature.
    static final class EngineNames {
        private static final Pattern[] MATCH = {
            LTFT, STFT, IAT,
            Pattern.compile("^(?:get|is|has|on).*(?:dtc|troublecode|faultcode)"),
            OBD
        };
        private final java.util.List<TreeSet<String>> names = new java.util.ArrayList<>();
        EngineNames() {
            for (int i = 0; i < MATCH.length + EXTRA.length; i++) names.add(new TreeSet<String>());
        }
        private void shape(int row, String signature) {
            names.get(MATCH.length + row).add(EXTRA[row][0] + "." + signature);
        }
        int visible;

        private void accept(String api, String key, String candidate) {
            for (int i = 0; i < MATCH.length; i++) {
                if (!MATCH[i].matcher(key).find()) continue;
                names.get(i).add(api + "." + candidate);
            }
        }

        String result(int i) {
            if (visible == 0) return "No interface visible";
            if (names.get(i).isEmpty()) return "No matching name";
            StringBuilder result = new StringBuilder("Candidate: ");
            int n = 0;
            for (String name : names.get(i)) {
                if (n == 3) { result.append(" …"); break; }
                if (n++ > 0) result.append(", ");
                result.append(name);
            }
            return result.toString();
        }

        String summary() { return visible + " of " + SURFACES.length + " interfaces visible"; }
    }

    static EngineNames engineNames(ClassLoader loader) {
        EngineNames result = new EngineNames();
        for (String[] api : SURFACES) inspect(loader, api[1], result, api[0]);
        return result;
    }

    static String inspect(ClassLoader loader, String name) {
        return inspect(loader, name, null, null);
    }

    static String inspect(ClassLoader loader, String name, EngineNames engine, String api) {
        try {
            Method[] methods = Class.forName(name, false, loader).getMethods();
            if (engine != null) engine.visible++;
            TreeSet<String> faults = new TreeSet<>(), signals = new TreeSet<>(), obd = new TreeSet<>();
            TreeSet<String> shapes = new TreeSet<>();
            for (Method method : methods) {
                String candidate = method.getName();
                if (!NAME.matcher(candidate).matches()) continue;
                String key = candidate.replace("_", "").toLowerCase(Locale.ROOT);
                if (OMIT.matcher(key).find()) continue;
                for (int row = 0; row < EXTRA.length; row++) {
                    if (!EXTRA[row][0].equals(api)) continue;
                    for (int j = 1; j < EXTRA[row].length; j++) {
                        if (!candidate.equals(EXTRA[row][j])) continue;
                        String signature = declaration(method);
                        if (engine != null) engine.shape(row, signature);
                        else shapes.add(signature);
                    }
                }
                if (engine != null) { engine.accept(api, key, candidate); continue; }
                if (OBD.matcher(key).matches()) obd.add(candidate);
                else if (!key.startsWith("read") && FAULT.matcher(key).find()) faults.add(candidate);
                else if (LTFT.matcher(key).matches() || STFT.matcher(key).matches() || IAT.matcher(key).matches()
                        || (!SPECIFIC_ONLY.matcher(key).find() && SIGNAL.matcher(key).find())) signals.add(candidate);
            }
            return "checked:" + methods.length + ";fault_names:" + list(faults) + ";signal_names:" + list(signals)
                    + ";obd_names:" + list(obd) + (shapes.isEmpty() ? "" : ";declarations:" + list(shapes));
        } catch (ClassNotFoundException missing) { return "not_visible"; }
        catch (SecurityException denied) { return "metadata_denied"; }
        catch (RuntimeException | LinkageError broken) { return "metadata_unresolved"; }
    }

    private static String list(TreeSet<String> names) {
        if (names.isEmpty()) return "none";
        StringBuilder out = new StringBuilder();
        int count = 0;
        for (String name : names) {
            if (count++ == 32) { out.append(",truncated"); break; }
            if (out.length() != 0) out.append(',');
            out.append(name);
        }
        return out.toString();
    }
}

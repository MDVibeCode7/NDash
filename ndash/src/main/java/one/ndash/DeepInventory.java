// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Opt-in public factory declarations only. No values and no calls. */
final class DeepInventory {
    private static final String ADAPTER = "com.hkmc.telematics.hscan.tm_interface.TM_HSCANAdapter";
    private static final String[] CLASSES = {
        ADAPTER + "$CAN_SIGNAL_TYPE", ADAPTER, SignalInventory.HSCAN_INTERFACE,
        "com.hkmc.micom.NModeListener", "com.hkmc.hscan.IHscanMicomListener",
        "com.hkmc.micom.IMicomDataCallback", "com.hkmc.cluster.IClusterListener",
        "com.hkmc.micom.NModeManager", "com.hkmc.VehicleInfoManager", "com.hkmc.micom.ISystemService",
        "com.hkmc.cluster.IClusterService", SignalInventory.BCM_INTERFACE, "com.hkmc.bcm.IBCMListener"
    };
    private static final String SOURCES = "# deep_surface,api,state,public_members,matched,retained\n";
    private static final String MEMBERS = "# deep_member,api,kind,family,name,parameters,type\n";

    private DeepInventory() { }

    private static String api(int index) {
        String name = CLASSES[index];
        return name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('$')) + 1);
    }

    private static final Pattern ANCHOR = Pattern.compile(
            "CAN_GET_(?:RPM|ENGINE_SPEED|BOOST(?:_PRESSURE)?|MAP|BARO|FUEL_RAIL_PRESSURE)");
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{1,63}");
    private static final Pattern NUMBER = Pattern.compile("byte|short|int|long|float|double");
    private static final Pattern FIELD = Pattern.compile("(?:HS)?CAN_(?:GET_|SIGNAL_)?");
    private static final Pattern READ = Pattern.compile("(?:(?:navi|can|hscan)_)?(?:get|read|is|has|on)");
    private static final String TYPE = "(?:boolean|byte|char|short|int|long|float|double|other)(?:\\[\\])?";
    private static final Pattern RESULT = Pattern.compile("void|" + TYPE);
    private static final Pattern PARAMS = Pattern.compile("\\((?:" + TYPE + "(?:\\|" + TYPE + "){0,7}"
            + "|args:(?:9|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-4]))?\\)");
    private static final Pattern PACKET = Pattern.compile("(?:receive)?(?:hscan|can|cluster|nmode)?(?:micom)?"
            + "(?:packet|frame|event|data|dataevent|signal|signalvalue|info)?(?:received|changed|updated|callback)?"
            + "|powertorqueturboboostreceived|oilcoolanttemperature|gforcedatareceived|naddinforeceived"
            + "|newmydrivemodereceived|individualdrivemodechanged");
    private static final Pattern QUALIFIER = Pattern.compile("actual|measured|current|act(?=pr)");
    private static final Pattern TARGET = Pattern.compile("target|desired|specified|demand|tgt|^tar|tar(?=pr|$)");
    private static final Pattern STATUS = Pattern.compile("warn(?:ing)?|flag|status|state|limit|available|valid|lamp|threshold");
    private static final Pattern SUFFIX = Pattern.compile("(?:sensor)?(?:bank[12]|b[12]|[0-9]{1,3})?"
            + "(?:val(?:ue)?|data|info|pct|kpa|bar|psi|mpa)?(?:changed|received|updated)?$");
    private static final String PRESS = "(?:press(?:ure)?|prsr|prs|pres|prssr)";
    private static final String TRANS = "(?:automatictransmission|transmission|trans|dct|tcu|tcm|gearbox|clutch|atf|at|cvt)";
    private static final Pattern RPM = Pattern.compile("(?:ems|ecu)?(?:(?:engine|eng|tacho)?rpm|"
            + "(?:engine|eng|crankshaft)(?:speed|spd|rev(?:olutions?)?(?:speed)?)|tachometer)");
    private static final Pattern BOOST = Pattern.compile("(?:turbo(?:charger)?)?boost(?:" + PRESS + ")?|map(?:" + PRESS + ")?"
            + "|(?:turbo(?:charger)?|chargeair|intake(?:manifold)?|manifold)(?:absolute|abs)?" + PRESS);
    private static final Pattern BARO = Pattern.compile("baro|(?:baro(?:metric)?|atmospheric|atm|ambient(?:air)?)" + PRESS);
    private static final Pattern RAIL = Pattern.compile("(?:(?:gdi|fuel)?rail(?:fuel)?(?:" + PRESS + "|p)|" + PRESS + "(?:fuel)?rail)");
    private static final Pattern IAT = Pattern.compile("iat(?:temp)?|(?:(?:intake|inlet|charge)(?:air)?|airintake)temp(?:erature)?");
    private static final Pattern GEAR = Pattern.compile(TRANS + "?(?:gear(?:position|pos|stage|number|ratio|status|type)?|shiftlever(?:position|pos)?)");
    private static final Pattern FLUID = Pattern.compile("(?:" + TRANS + "(?:oil|fluid|clutch)?|gearoil)temp(?:erature)?");
    private static final Pattern TRANSMISSION = Pattern.compile(TRANS + "(?:type|speed|slip|position|inputspeed|outputspeed|torque|status)");
    private static final Pattern AWD = Pattern.compile("(?:awd|4wd|allwheeldrive)(?:status|mode|torque(?:split|distribution|ratio)?|ratio)?");
    private static final Pattern MIXTURE = Pattern.compile("(?:wideband)?(?:lambda|afr|airfuel(?:ratio)?|(?:equivalence|eq)ratio)");
    private static final Pattern IGNITION = Pattern.compile("(?:ignition|ign|spark)(?:advance|angle|timing|retard)|(?:knock|knk)(?:retard|correction)");
    private static final Pattern CAN = Pattern.compile("(?:(?:vehicle|veh|car|wheel)?(?:speed|spd)|vss|acceleration|yawrate|"
            + "(?:engine|eng)?(?:torque|load|power|status)|(?:coolant|oil|engineoil|ambient|air|outsideair|exhaustgas)temp(?:erature)?|"
            + "fuel(?:level|displvl|rate|economy|consumption|type)|throttle(?:position)?|cylprsr|"
            + "(?:brake|accel|accelerator|clutch)(?:pedal|pdl)(?:position)?|"
            + "steering(?:wheel)?angle|sasangle|(?:drive|driving)(?:mode|type)|(?:bat|battery)(?:voltage|soc)|"
            + "(?:tpms|tire|tyre)(?:temp|pressure|press)|fanrpm|brakepressure)(?:fl|fr|rl|rr)?");

    // Match whole signal names, not substrings such as RPM in fan RPM, MAP in a map version,
    // or pressure in a brake reading. Qualifiers never promote targets or flags to readings.
    private static String channel(String key) {
        if (RPM.matcher(key).matches()) return "engine_rpm";
        if (BOOST.matcher(key).matches()) return "boost_map";
        if (BARO.matcher(key).matches()) return "baro";
        if (RAIL.matcher(key).matches()) return "fuel_rail";
        if (key.equals("frp") || key.equals("frps")) return "rail_alias";
        if (IAT.matcher(key).matches()) return "iat";
        if (FLUID.matcher(key).matches()) return "transmission_temp";
        if (TRANSMISSION.matcher(key).matches()) return "transmission";
        if (AWD.matcher(key).matches()) return "awd";
        if (GEAR.matcher(key).matches()) return "gear";
        if (MIXTURE.matcher(key).matches()) return "afr_lambda";
        if (IGNITION.matcher(key).matches()) return "ignition";
        return null;
    }

    // Only this one setter-shaped signature is in scope, and only as metadata.
    private static String family(String api, String kind, String name, String params, String type) {
        if (!NAME.matcher(name).matches()) return null;
        if (kind.equals("metadata_not_callable")) {
            return (api.equals("ITM_HSCANService") || api.equals("TM_HSCANAdapter"))
                    && name.equals("setCanSignalValue") && params.equals("(int|int)") && type.equals("float")
                    ? "selector" : null;
        }
        boolean field = kind.equals("constant");
        boolean callback = name.startsWith("on");
        String key;
        if (field) {
            if (!params.equals("-") || !NUMBER.matcher(type).matches() || !FIELD.matcher(name).lookingAt()) return null;
            key = FIELD.matcher(name).replaceFirst("");
        } else {
            if (!kind.equals("method") || !READ.matcher(name).lookingAt()
                    || !PARAMS.matcher(params).matches() || !RESULT.matcher(type).matches()) return null;
            key = READ.matcher(name).replaceFirst("");
        }
        key = key.replace("_", "").toLowerCase(Locale.ROOT).replace("requested", "target")
                .replace("commanded", "target").replace("setpoint", "target");
        if (key.isEmpty() || SignalInventory.omit(key)) return null;
        if (callback && (api.endsWith("Listener") || api.equals("IMicomDataCallback"))
                && PACKET.matcher(key).matches()) return "packet";
        if (name.equals("getCanSignalValue") && (api.equals("ITM_HSCANService") || api.equals("TM_HSCANAdapter")))
            return "can_signal";
        key = QUALIFIER.matcher(SUFFIX.matcher(key).replaceFirst("")).replaceFirst("");
        String base = TARGET.matcher(key).replaceFirst("");
        String signal = channel(base);
        if (signal == null) {
            if (channel(STATUS.matcher(base).replaceFirst("")) != null) return "status";
            return field && CAN.matcher(key).matches() ? "can_signal" : null;
        }
        if (!base.equals(key)) return "target";
        boolean payload = callback && type.equals("void") && NUMBER.matcher(params).find();
        if ((!payload && !NUMBER.matcher(type).matches()) || name.startsWith("is") || name.startsWith("has")) return "status";
        return signal;
    }

    private static String row(String api, String kind, String name, String params, String type) {
        String family = family(api, kind, name, params, type);
        if (family == null) return null;
        char rank = family.equals("selector") ? '0' : ANCHOR.matcher(name).matches() ? '1'
                : family.equals("engine_rpm") ? '2' : family.equals("boost_map") ? '3'
                : family.equals("baro") ? '4' : family.equals("fuel_rail") ? '5'
                : family.equals("packet") ? '7'
                : family.equals("can_signal") || family.equals("status") || family.equals("target") ? '8' : '6';
        return rank + "deep_member," + api + ',' + kind + ',' + family + ',' + name + ',' + params + ',' + type;
    }

    private static String type(Class<?> t) {
        if (!t.isArray()) return t.isPrimitive() ? t.getName() : "other";
        Class<?> component = t.getComponentType();
        return (component.isPrimitive() ? component.getName() : "other") + "[]";
    }

    private static String parameters(Class<?>[] types) {
        if (types.length > 8) return "(args:" + types.length + ")";
        StringBuilder out = new StringBuilder("(");
        for (Class<?> t : types) {
            if (out.length() > 1) out.append('|');
            out.append(type(t));
        }
        return out.append(')').toString();
    }

    // The fixed metadata and 13 surface rows take less than 2 KiB. Keep one overflow
    // row as a fence so a shorter, lower-priority entry cannot backfill a gap.
    private static final int BUDGET = 30 * 1024;
    private static final class Rows {
        final TreeSet<String> entries = new TreeSet<>();
        int bytes, matches;

        void add(String ranked) {
            if (ranked == null) return;
            matches++; // Include overloads that collapse to the same redacted signature.
            if (!entries.add(ranked)) return;
            bytes += ranked.length(); // The rank prefix takes the place of the exported newline.
            while (bytes - entries.last().length() >= BUDGET) bytes -= entries.pollLast().length();
        }
    }

    private final Rows rows = new Rows();
    private final int[] matched = new int[CLASSES.length];
    private final int[] retained = new int[CLASSES.length];
    private final String[] state = new String[CLASSES.length];
    private final int[] seen = new int[CLASSES.length];

    static String pending() { return new DeepInventory().render(); }

    static String collect(ClassLoader loader) {
        DeepInventory scan = new DeepInventory();
        for (int i = 0; i < CLASSES.length; i++) {
            try {
                scan.inspect(i, Class.forName(CLASSES[i], false, loader));
            } catch (ClassNotFoundException missing) { scan.state[i] = "not_visible"; }
            catch (SecurityException denied) { scan.state[i] = "metadata_denied"; }
            catch (RuntimeException | LinkageError unresolved) { scan.state[i] = "metadata_unresolved"; }
        }
        if (scan.rows.bytes > BUDGET) scan.rows.bytes -= scan.rows.entries.pollLast().length();
        for (String entry : scan.rows.entries) scan.retained[source(entry.split(",", 3)[1])]++;
        return scan.render();
    }

    private static int source(String name) {
        for (int i = 0; i < CLASSES.length; i++) if (api(i).equals(name)) return i;
        return -1;
    }

    private void inspect(int i, Class<?> surface) {
        String source = api(i);
        Field[] fields = surface.getFields();
        Method[] methods = surface.getMethods();
        Rows found = new Rows(); // Commit a surface only after all its types resolve.
        for (Field field : fields) {
            int m = field.getModifiers();
            if (!Modifier.isStatic(m) || !Modifier.isFinal(m) || field.isSynthetic()) continue;
            found.add(row(source, "constant", field.getName(), "-", type(field.getType())));
        }
        for (Method method : methods) {
            if (Modifier.isStatic(method.getModifiers()) || method.isSynthetic() || method.getDeclaringClass() == Object.class) continue;
            String name = method.getName();
            String kind = name.equals("setCanSignalValue") ? "metadata_not_callable" : "method";
            found.add(row(source, kind, name, parameters(method.getParameterTypes()), type(method.getReturnType())));
        }
        state[i] = "visible";
        seen[i] = fields.length + methods.length;
        matched[i] = found.matches;
        for (String entry : found.entries) rows.add(entry);
    }

    private int count(String family) {
        String token = "," + family + ",";
        int n = 0;
        for (String row : rows.entries) if (row.contains(token)) n++;
        return n;
    }

    private int omitted() {
        int total = 0;
        for (int n : matched) total += n;
        return total - rows.entries.size();
    }

    private String visibility() {
        int visible = 0;
        for (String s : state) if ("visible".equals(s)) visible++;
        return visible + "/" + (state[0] == null ? 0 : state.length);
    }

    private String render() {
        StringBuilder out = new StringBuilder("deep_state=").append(state[0] == null ? "not_run" : "checked")
                .append("\ndeep_scope=public_names_only_no_values_or_calls\ndeep_visible=").append(visibility())
                .append("\ndeep_priority=selector>can_anchors>engine_rpm>boost_map>baro>fuel_rail>other_candidates>packet>other")
                .append("\ndeep_rpm_names=").append(count("engine_rpm")).append("\ndeep_boost_map_names=").append(count("boost_map"))
                .append("\ndeep_baro_names=").append(count("baro")).append("\ndeep_fuel_rail_names=").append(count("fuel_rail"))
                .append("\ndeep_rows=").append(rows.entries.size()).append("\ndeep_omitted=").append(omitted())
                .append('\n').append(SOURCES);
        for (int i = 0; i < state.length; i++) {
            out.append("deep_surface,").append(api(i)).append(',').append(state[i] == null ? "not_run" : state[i])
                    .append(',').append(seen[i]).append(',').append(matched[i]).append(',').append(retained[i]).append('\n');
        }
        out.append(MEMBERS);
        for (String row : rows.entries) out.append(row, 1, row.length()).append('\n');
        return out.toString();
    }

    // Reconstruct the canonical block; never look up a class named in a saved report.
    private static DeepInventory parse(String block) {
        if (block == null || block.length() > 32 * 1024 || !block.endsWith("\n")) return null;
        DeepInventory scan = new DeepInventory();
        if (block.equals(scan.render())) return scan;
        int start = block.indexOf(SOURCES);
        if (start < 0) return null;
        String[] lines = block.substring(start + SOURCES.length()).split("\n", -1);
        if (lines.length < CLASSES.length + 2) return null;
        for (int i = 0; i < CLASSES.length; i++) {
            String[] cols = lines[i].split(",", -1);
            if (cols.length != 6 || !cols[2].matches("visible|not_visible|metadata_denied|metadata_unresolved")
                    || !cols[3].matches("[0-9]{1,6}") || !cols[4].matches("[0-9]{1,6}")) return null;
            scan.state[i] = cols[2];
            scan.seen[i] = Integer.parseInt(cols[3]);
            scan.matched[i] = Integer.parseInt(cols[4]);
            if (scan.matched[i] > scan.seen[i] || !cols[2].equals("visible") && scan.seen[i] != 0) return null;
        }
        for (int i = CLASSES.length + 1; i < lines.length - 1; i++) {
            String[] cols = lines[i].split(",", -1);
            if (cols.length != 7) return null;
            int source = source(cols[1]);
            if (source < 0 || ++scan.retained[source] > scan.matched[source]) return null;
            String entry = row(cols[1], cols[2], cols[4], cols[5], cols[6]);
            if (entry == null) return null;
            scan.rows.add(entry);
            if (scan.rows.bytes > BUDGET) return null;
        }
        // Each row fits in 256 bytes (64-char name, <=8 typed arguments; longer lists use arity).
        // With that much room, redaction can collapse overloads but cannot erase a whole surface.
        if (scan.rows.bytes < BUDGET - 256) {
            for (int i = 0; i < scan.retained.length; i++) if (scan.retained[i] == 0 && scan.matched[i] != 0) return null;
        }
        return block.equals(scan.render()) ? scan : null;
    }

    static boolean valid(String block) { return parse(block) != null; }

    static String summary(String block) {
        DeepInventory scan = parse(block);
        if (scan == null) return "Deep inventory invalid";
        if (scan.state[0] == null) return "Deep inventory not run";
        return scan.visibility() + " surfaces visible; " + scan.omitted() + " omitted; names only\n"
                + "RPM " + scan.count("engine_rpm") + "; pressure: boost/MAP " + scan.count("boost_map")
                + ", baro " + scan.count("baro") + ", rail " + scan.count("fuel_rail");
    }
}

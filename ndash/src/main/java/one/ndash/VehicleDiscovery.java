// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Metadata only, built once on the inventory worker. No service object, binder or invocation. */
final class VehicleDiscovery {
    static final String HEADER = "# discovery,api,family,method,parameters,returns\n";
    private static final int BUDGET = 48 * 1024;
    private static final Pattern READ = Pattern.compile("(?:[a-zA-Z][a-zA-Z0-9]*_)?(?:get|is|has|on|read)[a-zA-Z0-9_]{1,80}");
    private static final Pattern EXCLUDE = Pattern.compile("(?:activate|disable|enable|actuat|control|adjust|calibrat|coding|reprogram|"
            + "register|subscribe|command|trigger|toggle|reboot|erase|remove|override|injecttest|diagnosticsession|testmode|"
            + "bluetooth|wifi|wlan|macaddr|ssid|imei|imsi|positionhistory|triplog|route|destination|coordinate|user|owner|"
            + "license|registration|identifier|uuid|guid|photo|camera|microphone|password|pin[cC]ode|email|message|calllog|"
            + "debug|file|binder|cookie|fingerprint|certificate|pairing|nonce|provision|private|policy|signature|remote)");
    private static final String TARGET_WORDS = "target|desired|cmd|setpoint|demand|specified|requested|commanded";
    private static final Pattern SETPOINT = Pattern.compile("(^get|^on|^is|^has|pressure)setpoint");
    private static final Pattern RAIL = Pattern.compile("rail(?:fuel)?(?:actual|measured|current|act|tar|" + TARGET_WORDS
            + ")?(?:press|prsr|pres|prs|p$)|(?:press|prsr|pres)(?:ure)?(?:fuel)?rail");
    // Restrict the abbreviation to a rail/pressure qualifier; e.g. Start also contains 'tar'.
    private static final Pattern TARGET = Pattern.compile(TARGET_WORDS + "|(?:rail(?:fuel)?|press(?:ure)?|pres|prsr|prss?)tar|(?:get|on|read)tar(?:fuel)?rail");
    private static final Pattern STATE = Pattern.compile("warn|alert|flag|fault|status|error|available|support|state|limit|alarm|low$|high$|valid|switch|lamp|threshold|failure|malfunction");
    private static final Pattern POSSIBLE = Pattern.compile("(?:get|read|on)(?:ecu|engine|obd)?(?:frp|frps|frpressure|frprsr|hpfp|gdirail)(?:bar|kpa|mpa|psi|val|sensor|data|changed|received|pressure|prsr)*$");
    private static final String[][] FAMILIES = {
            {"fuel_pressure", "fuel(?:pump|line|supply|tank|low|high)?(?:pres|prsr)|highpressurefuel|lowpressurefuel|hpfp|lpfp|gdi.*press"},
            {"mixture", "lambda|wideband|airfuel|afr|o2sensor|oxygen|trim|ltft|stft|longft|shrtft|eqratio"},
            {"ignition", "knock|knk|retard|octane|spark|misfire|ignition|timing|detonat"},
            {"induction", "boost|turbo|wastegate|intake|manifold|airflow|airmass|inletair|intercool|baro|thrott|(?:get|on)(?:iat|map|maf)(?:$|sensor|temp|press|val)"},
            {"fuel", "fuel|inject|refuel|tank|rangeempty|distanceempty|economy|dte|consumption"},
            {"exhaust", "exhaust|emission|catalyst|dpf|egr|nox|soot|egt|urea"},
            {"thermal", "coolant|oil|temperature|temp|fanrpm|thermostat|radiator|ambient"},
            {"transmission", "clutch|gear|shift|dct|transmi|gearbox|tcu|tcm|cvt|trqconv|torqueconverter"},
            {"electrified", "regen|hybrid|inverter|tractionmotor|evrange|evsoc|motor(speed|rpm|torque)|bms|electricdrive|highvoltage|phev|fuelcell"},
            {"electrical", "battery|batsoc|battsoc|charge|volt|currentdraw|alternator|auxbatt"},
            {"tires", "tire|tyre|tpms"},
            {"chassis", "wheel|brake|steer|sasangle|suspension|traction|damper|slip|yaw|gforce|lateral|longitudinal|absstatus|escstatus|awd|4wd|diff(erential)?lock"},
            {"engine", "rpm|engine|torque|power|cylinder|camshaft|crank|vvt|valve|loadpct"},
            {"motion", "speed|accel|pedal|pdl|drivemode|drivingmode|slope|gradient|drivetrain|launch|naddinfo|decel|cruise"},
            {"diagnostic_name", "obd|fault|dtc|malfunction|warning|diagnostic|troublecode|supportedpid|checkengine"},
            {"body", "door|hood|trunk|tailgate|seatbelt|lamp|headlight|wiper|defrost|hvac|compressor|climate|blowerspeed"},
            {"sensor", "sensor|pressure|prsr|cluster|warning|indicator|status|level|torq|valve"}
    };
    private static final Pattern[] MATCH = new Pattern[FAMILIES.length];
    static { for (int i=0; i<MATCH.length; i++) MATCH[i]=Pattern.compile(FAMILIES[i][1]); }

    private final StringBuilder sources = new StringBuilder();
    // Retain the priority prefix of a stable ordering regardless of vendor reflection order.
    private final TreeSet<String> entries = new TreeSet<>();
    private String firstExcluded;
    private int bytes, visible, checked, leads;

    private static int priority(String family) {
        if (family.equals("fuel_rail_pressure")) return 0;
        if (family.equals("rail_possible")) return 1;
        if (family.equals("rail_target")) return 2;
        if (family.equals("rail_status")) return 3;
        return family.equals("unclassified") ? 5 : 4;
    }

    private void retain(String entry) {
        leads++; // Include overloads that collapse to the same simplified declaration.
        // Never backfill a gap with a shorter, lower-ranked row. The cutoff can only move earlier.
        if (firstExcluded != null && entry.compareTo(firstExcluded) >= 0) return;
        if (!entries.add(entry)) return;
        bytes += entry.length() - 1; // All fields are ASCII; the rank is not exported.
        while (bytes > BUDGET) {
            firstExcluded = entries.pollLast();
            bytes -= firstExcluded.length() - 1;
        }
    }

    static boolean excluded(Method method, String key) {
        return skip(method) || excludedName(key);
    }
    private static boolean skip(Method method) {
        return method.getDeclaringClass()==Object.class || Modifier.isStatic(method.getModifiers()) || method.isSynthetic();
    }
    private static boolean excludedName(String key) {
        // Passive target qualifiers are distinct from request/command verbs. Never invoke either.
        // A leading SetPoint noun or Pressure + SetPoint is not AndSet, Reset or ResetPoint.
        String check = key;
        if (RAIL.matcher(key).find()) {
            check = key.replace("requested", "target").replace("commanded", "target");
            if (check.contains("setpoint")) check = SETPOINT.matcher(check).replaceAll("$1target");
        }
        return SignalInventory.omit(check) || EXCLUDE.matcher(check).find() || check.startsWith("getclass")
                || check.replace("driving", "").contains("vin");
    }

    private static String family(String api, String name) {
        if (name.length()>88 || !READ.matcher(name).matches()) return null;
        String key = name.replace("_", "").toLowerCase(Locale.ROOT);
        if (excludedName(key)) return null;
        if (RAIL.matcher(key).find()) {
            if (STATE.matcher(key).find()) return "rail_status";
            if (TARGET.matcher(key).find()) return "rail_target";
            return "fuel_rail_pressure";
        }
        if (POSSIBLE.matcher(key).find()) return "rail_possible";
        for (int i=0; i<MATCH.length; i++) if (MATCH[i].matcher(key).find()) return FAMILIES[i][0];
        // Retain unfamiliar safe read names on the dedicated vehicle bus interface, not generic system APIs.
        return api.equals("HSCAN") ? "unclassified" : null;
    }
    private static String shaped(String family, String params, String returns, boolean boxedFlag) {
        if ("fuel_rail_pressure".equals(family) && (boxedFlag || returns.equals("boolean")
                || returns.equals("void") && (params.equals("()") || params.equals("(boolean)")))) return "rail_status";
        return family;
    }
    private static String type(Class<?> t) {
        if (t.isArray()) return t.getComponentType().isPrimitive() ? t.getComponentType().getName() + "[]" : "other[]";
        return t.isPrimitive() ? t.getName() : "other";
    }
    private static String parameters(Class<?>[] p) {
        if (p.length > 8) return "(args:" + p.length + ")";
        StringBuilder s = new StringBuilder("(");
        for (int i=0; i<p.length; i++) { if (i>0) s.append('|'); s.append(type(p[i])); }
        return s.append(')').toString();
    }
    void inspect(String api, Method[] methods) {
        checked++; visible++;
        int before = leads;
        for (Method m : methods) {
            if (skip(m)) continue;
            String name=m.getName();
            String family=family(api,name);
            if (family==null) continue;
            Class<?>[] p = m.getParameterTypes();
            Class<?> r = m.getReturnType();
            String params = parameters(p), returns = type(r);
            family = shaped(family, params, returns, r==Boolean.class || r==void.class && p.length==1 && p[0]==Boolean.class);
            retain(priority(family) + "discovery," + api + ',' + family + ',' + name + ',' + params + ',' + returns + '\n');
        }
        sources.append("discovery_api.").append(api).append("=visible;methods:").append(methods.length)
                .append(";leads:").append(leads-before).append('\n');
    }
    void unavailable(String api, String reason) {
        checked++;
        sources.append("discovery_api.").append(api).append('=').append(reason).append('\n');
    }
    String rows() {
        StringBuilder out=new StringBuilder(bytes);
        for (String entry : entries) out.append(entry,1,entry.length());
        return out.toString();
    }
    private static String state(int visible, int checked) {
        return checked==0 ? "not_checked" : visible==0 ? "not_visible" : visible<checked ? "partial" : "visible";
    }
    private static String pressure(int visible, int checked, int best) {
        if (visible==0) return state(visible, checked);
        return best==0 ? "name_only" : best==1 ? "possible_alias" : best==2 ? "target_only"
                : best==3 ? "status_only" : "no_visible_match";
    }
    String summary() {
        String state = state(visible, checked);
        String pressure = pressure(visible, checked, entries.isEmpty() ? -1 : entries.first().charAt(0) - '0');
        return "discovery_state=" + state + "\ndiscovery_interfaces=" + visible + "/" + checked
                + "\ndiscovery_rows=" + entries.size() + "\ndiscovery_omitted=" + (leads-entries.size())
                + "\nfuel_rail_pressure=" + pressure + "\nrail_pressure_sampled=no\n" + sources;
    }

    /** Validate saved V7 metadata in the table reader's single pass, without resolving any classes. */
    static final class Validation {
        private static final Pattern SOURCE = Pattern.compile("discovery_api\\.([A-Za-z]+)=(?:not_visible|metadata_denied|metadata_unresolved"
                + "|visible;methods:(0|[1-9][0-9]{0,5});leads:(0|[1-9][0-9]{0,5}))");
        private static final String TYPE = "(?:boolean|byte|char|short|int|long|float|double|other)(?:\\[\\])?";
        private static final Pattern RETURN = Pattern.compile("void|" + TYPE);
        private static final Pattern PARAMS = Pattern.compile("\\((?:" + TYPE + "(?:\\|" + TYPE + "){0,7}"
                + "|args:(?:9|[1-9][0-9]|1[0-9]{2}|2[0-4][0-9]|25[0-4]))?\\)");
        private final HashMap<String,String> claims = new HashMap<>();
        private final HashMap<String,Integer> remaining = new HashMap<>();
        private int visible, leads, bytes, best = -1;
        private String previous;

        boolean metadata(String report, int at, int key, int end) {
            if (!report.startsWith("discovery_", at) && !report.startsWith("fuel_rail_pressure=", at)
                    && !report.startsWith("rail_pressure_sampled=", at)) return true;
            if (end-at > 80) return false;
            if (!report.startsWith("discovery_api", at)) return claims.size()<6
                    && claims.put(report.substring(at,key), report.substring(key+1,end))==null;
            Matcher source = SOURCE.matcher(report.substring(at,end));
            if (!source.matches() || !SignalInventory.knownApi(source.group(1))) return false;
            int count = 0;
            if (source.group(2)!=null) {
                count = Integer.parseInt(source.group(3));
                if (count > Integer.parseInt(source.group(2))) return false;
                visible++;
                leads += count;
            }
            return remaining.put(source.group(1), count)==null;
        }

        boolean row(String row) {
            bytes += row.length()+1;
            if (bytes>BUDGET) return false;
            String[] f = row.split(",", -1);
            if (f.length!=6 || !PARAMS.matcher(f[4]).matches() || !RETURN.matcher(f[5]).matches()) return false;
            Integer left = remaining.get(f[1]);
            if (left==null || left==0) return false;
            remaining.put(f[1], left-1);
            // Boolean.class is intentionally redacted to 'other', like all object types.
            boolean boxedFlag = f[2].equals("rail_status") && (f[5].equals("other")
                    || f[5].equals("void") && f[4].equals("(other)"));
            if (!f[2].equals(shaped(family(f[1], f[3]), f[4], f[5], boxedFlag))) return false;
            int rank = priority(f[2]);
            String entry = rank + row;
            if (previous==null) best = rank;
            else if (previous.compareTo(entry)>=0) return false;
            previous = entry;
            return true;
        }

        boolean complete(int rows) {
            int checked = remaining.size();
            return (rows>0 || leads==0) && state(visible, checked).equals(claims.get("discovery_state"))
                    && (visible + "/" + checked).equals(claims.get("discovery_interfaces"))
                    && Integer.toString(rows).equals(claims.get("discovery_rows"))
                    && Integer.toString(leads-rows).equals(claims.get("discovery_omitted"))
                    && pressure(visible, checked, best).equals(claims.get("fuel_rail_pressure"))
                    && "no".equals(claims.get("rail_pressure_sampled"));
        }
    }
}

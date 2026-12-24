package one.ndash;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import javax.tools.*;

/** Host-only stand-ins. No app dependencies and no real vehicle data. */
public final class DeepInventoryTest {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void contains(String text, String... parts) {
        for (String part : parts) check(text.contains(part), "missing: " + part);
    }

    private static void pending() {
        String block = DeepInventory.pending();
        contains(block, "deep_state=not_run\n", "deep_rows=0\n", "deep_omitted=0\n",
                "# deep_surface,", "deep_surface,CAN_SIGNAL_TYPE,not_run,0,0,0\n", "# deep_member,");
        check(block.endsWith("\n") && DeepInventory.valid(block), "complete pending block");
        contains(DeepInventory.summary(block), "not run");
        check(!DeepInventory.valid(block + "\n") && !DeepInventory.valid(null), "not a pending block");
    }

    private static final String ADAPTER = "com.hkmc.telematics.hscan.tm_interface.TM_HSCANAdapter";
    private static final String HSCAN = "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService";
    private static final String CAN = ADAPTER + "$CAN_SIGNAL_TYPE";
    private static final String NMODE = "com.hkmc.micom.NModeListener";
    private static final String MICOM = "com.hkmc.micom.IMicomDataCallback";
    private static final String BUS = "com.hkmc.hscan.IHscanMicomListener";
    private static final String CLUSTER = "com.hkmc.cluster.IClusterListener";

    private static void unavailable() {
        final Set<String> expected = new HashSet<>(Arrays.asList(
                CAN, ADAPTER, HSCAN, NMODE, MICOM, BUS, CLUSTER, "com.hkmc.micom.NModeManager",
                "com.hkmc.VehicleInfoManager", "com.hkmc.micom.ISystemService", "com.hkmc.cluster.IClusterService",
                "com.hkmc.bcm.IBCMService", "com.hkmc.bcm.IBCMListener"));
        ClassLoader loader = new ClassLoader(null) {
            @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
                check(expected.remove(name), "unexpected or repeated surface: " + name);
                if (name.equals(CAN)) throw new SecurityException("sensitive");
                if (name.equals(ADAPTER)) throw new NoClassDefFoundError("sensitive");
                if (name.equals(MICOM)) throw new IllegalArgumentException("sensitive");
                throw new ClassNotFoundException("sensitive");
            }
        };
        String block = DeepInventory.collect(loader);
        check(expected.isEmpty() && DeepInventory.valid(block), "all surfaces attempted, valid block");
        contains(block, "deep_state=checked\n", "deep_visible=0/13\n", "CAN_SIGNAL_TYPE,metadata_denied,0,0",
                "TM_HSCANAdapter,metadata_unresolved,0,0", "IMicomDataCallback,metadata_unresolved,0,0",
                "ITM_HSCANService,not_visible,0,0");
        check(!block.contains("sensitive"), "do not emit error details");
        contains(DeepInventory.summary(block), "0/13", "visible");
        check(DeepInventory.valid(DeepInventory.collect(null)), "no vendor loader required");
    }

    // Compile actual binary names in memory so the test goes through collect(), including Class.forName.
    static ClassLoader fixtures(String... pairs) throws IOException {
        final Map<String, ByteArrayOutputStream> bytes = new HashMap<>();
        List<JavaFileObject> sources = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            String name = pairs[i];
            int split = name.lastIndexOf('.');
            String simple = name.substring(split + 1);
            final String code = "package " + name.substring(0, split) + "; public class " + simple + " {"
                    + "static { fail(); } static void fail(){throw new AssertionError(\"initialized\");}"
                    + "public " + simple + "(){throw new AssertionError(\"constructed\");}" + pairs[i+1] + "}";
            sources.add(new SimpleJavaFileObject(URI.create("mem:///" + simple + ".java"), JavaFileObject.Kind.SOURCE) {
                @Override public CharSequence getCharContent(boolean ignore) { return code; }
            });
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null)) {
            JavaFileManager output = new ForwardingJavaFileManager<JavaFileManager>(files) {
                @Override public JavaFileObject getJavaFileForOutput(Location loc, final String name,
                        JavaFileObject.Kind kind, FileObject sibling) {
                    return new SimpleJavaFileObject(URI.create("mem:///" + name + ".class"), kind) {
                        @Override public ByteArrayOutputStream openOutputStream() {
                            ByteArrayOutputStream out = new ByteArrayOutputStream();
                            bytes.put(name, out);
                            return out;
                        }
                    };
                }
            };
            check(compiler.getTask(null, output, null, Arrays.asList("-proc:none"), null, sources).call(), "fixtures");
        }
        return new ClassLoader(null) {
            @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (!bytes.containsKey(name)) throw new ClassNotFoundException();
                byte[] data = bytes.get(name).toByteArray();
                return defineClass(name, data, 0, data.length);
            }
        };
    }

    private static final String SELECTOR = "public float setCanSignalValue(int a,int b){throw new AssertionError();}";
    private static final String METHOD = "{throw new AssertionError();}";
    private static void declarations() throws Exception {
        ClassLoader loader = fixtures(CAN,
                "public static final byte CAN_GET_RPM = 93, CAN_GET_VEHICLE_SPEED = 12, CAN_GET_FUEL_LEVEL = 13;"
                + "public static int CAN_GET_ENGINE_SPEED; private static final int CAN_GET_ENG_RPM = 96;"
                + "public static final int CAN_SET_RPM = 1, CAN_GET_VIN = 2, CAN_GET_LOCATION = 3;",
                HSCAN, SELECTOR + "public float setCanSignalValue(int x)" + METHOD
                + "public float setCanSignalValue(int x, Integer y)" + METHOD
                + "public int getEngineSpeed()" + METHOD + "public void setEngineSpeed(int x)" + METHOD,
                ADAPTER, "public int setCanSignalValue(int x, int y)" + METHOD,
                CLUSTER, SELECTOR + "public float getUnknownThing()" + METHOD);
        String block = DeepInventory.collect(loader);
        contains(block, "deep_visible=4/13\n", "deep_rows=5\n", "deep_omitted=0\n", "deep_rpm_names=2\n",
                "deep_member,CAN_SIGNAL_TYPE,constant,engine_rpm,CAN_GET_RPM,-,byte\n",
                "CAN_GET_VEHICLE_SPEED,-,byte", "CAN_GET_FUEL_LEVEL,-,byte",
                "ITM_HSCANService,metadata_not_callable,selector,setCanSignalValue,(int|int),float\n",
                "ITM_HSCANService,method,engine_rpm,getEngineSpeed,(),int\n");
        for (String forbidden : new String[]{"CAN_SET", "VIN", "LOCATION", "93", "CAN_GET_ENG", "setEngine", "Unknown"})
            check(!block.contains(forbidden), "unexpected declaration or value: " + forbidden);
        check(block.indexOf("setCanSignalValue") == block.lastIndexOf("setCanSignalValue"), "exact selector only");
        check(block.equals(DeepInventory.collect(loader)) && DeepInventory.valid(block), "repeatable and valid");
        contains(DeepInventory.summary(block), "4/13", "names only", "RPM 2");
        GearFeedback recorder = new GearFeedback();
        AdvancedLog log = recorder.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                "unmatched", "simulated", 100);
        VehicleDiscovery catalog = new VehicleDiscovery();
        log.inventory(SignalInventory.collect(loader,catalog), CaptureCandidates.scan(loader), catalog, block, 110);
        recorder.stop(300, GearFeedback.End.USER);
        String report = recorder.text();
        check(GearReportStore.complete(report) && report.contains(block), "real recorder retains metadata");
        contains(AdvancedLog.summary(report), "RPM 2", "RPM: no input");
        check(!report.contains("CAN_GET_RPM=93"), "no constant value");
    }

    private static String getters(String names) {
        StringBuilder out = new StringBuilder();
        for (String name : names.split(" ")) out.append("public int ").append(name).append("()").append(METHOD);
        return out.toString();
    }

    private static void families() throws Exception {
        String[][] names = {
            {"engine_rpm", "getRPM navi_getEngSpdVal readEngineRevolutions getCrankshaftSpeed getTachometer"},
            {"boost_map", "getBoostPressure getTurboBoostPrsr getMAP getManifoldAbsolutePressure getIntakeManifoldPressure"},
            {"baro", "getBaro getBarometricPressure getAtmosphericPrsr getAmbientAirPressure"},
            {"iat", "getIAT getIntakeAirTemperature getInletTemp getChargeAirTemp"},
            {"fuel_rail", "getGdiRailPressure getFuelRailActualPrsr getFuelRailPressure getRailPressVal"},
            {"rail_alias", "getFRP"},
            {"transmission_temp", "getDCTOilTemp getATFTemp getClutchTemperature getTransmissionFluidTemperature"},
            {"transmission", "getTransmissionType getTCUType getClutchSlip"},
            {"awd", "getAWDTorqueSplit get4WDStatus getAllWheelDriveMode"},
            {"gear", "getCurrentGear getGearPosition getDctGear getShiftLeverPosition"},
            {"afr_lambda", "getLambda getAFR getAirFuelRatio getWidebandLambdaBank1"},
            {"ignition", "getSparkAdvance getIgnitionTiming getKnockRetard"},
            {"target", "getTargetBoost getDesiredRpm getFuelRailTarPrsr getFuelRailPressureSetPoint getCommandedLambda"},
            {"status", "getBoostPressureWarning getEngineRpmLimit getFuelRailPressureStatus"}
        };
        String rejected = "getFanRpm getBlowerRPM getTurboRpm getBrakePressure getCylPrsrVal getMapVersion "
                + "getGPSMap getTurboReset getVINGear getAwdSerial getContactFuelRailPressure getIATPhone "
                + "getLocationBoost getEngineId getLatitudeGear getSecurityKeyGear getRpmControl getAndSetBoost "
                + "getDeviceIdRPM getVehicleIdentifier getFuelRailPressureReset getFuelPumpPressure getClassifiedMap "
                + "getCanUnlock getWriteGear readFuelRailPressureRequest getCANSetSpeed getUnknownStatus getRpmGps";
        StringBuilder source = new StringBuilder(getters(rejected));
        for (String[] group : names) source.append(getters(group[1]));
        source.append("public boolean getBoost()" + METHOD + "public static int getEngineRpm()" + METHOD);
        String block = DeepInventory.collect(fixtures(ADAPTER, source.toString()));
        for (String[] group : names) for (String name : group[1].split(" "))
            contains(block, "," + group[0] + "," + name + ",(),int\n");
        for (String name : rejected.split(" ")) check(!block.contains("," + name + ","), "unsafe or false lead: " + name);
        check(!block.contains(",getEngineRpm,"), "static method");
        contains(block, "status,getBoost,(),boolean", "deep_rpm_names=5\n", "deep_boost_map_names=5\n");
        String summary = DeepInventory.summary(block);
        contains(summary, "1/13", "names only", "RPM 5", "pressure", "boost/MAP 5", "baro 4", "rail 4");
        check(DeepInventory.valid(block) && summary.split("\n").length <= 2, "families validate and stay concise");
    }

    private static void callbacks() throws Exception {
        String block = DeepInventory.collect(fixtures(
            BUS, "public void onHscanMicomDataReceived(int code,byte[] packet)" + METHOD
                + "public void onEngineRpmChanged(short rpm)" + METHOD + SELECTOR,
            MICOM, "public void onMicomEvent(int a, int b, byte[] c)" + METHOD
                + "public void onDataReceived(byte[] p)" + METHOD + "public void onReceivePacket(int x, Object payload)" + METHOD
                + "public void onMicomDataCallback(int x,byte[] d)" + METHOD + "public void onEvent(byte[] packet)" + METHOD
                + "public void onContactDataReceived(int x)" + METHOD + "public void onSecretPacket(byte[] x)" + METHOD
                + "public void sendPacket(byte[] x)" + METHOD + "public void onLocationChanged(byte[] x)" + METHOD,
            CLUSTER, "public void onClusterEvent(int code,int[] buf)" + METHOD + "public void onTurboBoostReceived(float p)" + METHOD,
            NMODE, "public void onPowerTorqueTurboBoostReceived(byte[] p)" + METHOD
                + "public void onOilCoolantTemperature(byte[] p)" + METHOD + "public void onNAddInfoReceived(byte[] p)" + METHOD
                + "public void onGForceDataReceived(byte[] p)" + METHOD + "public void onGearChanged(int gear)" + METHOD
                + "public void onMapChanged(boolean ok)" + METHOD,
            ADAPTER, SELECTOR + "public float getCanSignalValue(int x,int y)" + METHOD
                + "public void onDataReceived(byte[] packet)" + METHOD,
            CAN, "public static final short CAN_GET_RAIL_PRESSURE=10, CAN_GET_MAP=11, CAN_GET_BARO_PRSR=12,"
                + "CAN_GET_IAT=13, CAN_GET_WHEEL_SPEED_FL=14, CAN_GET_ENGINE_TORQUE=15, CAN_GET_BATTERY_VOLTAGE=16,"
                + "CAN_GET_DRIVE_MODE=17, CAN_GET_STEERING_ANGLE=18, CAN_GET_TPMS_PRESSURE=19, CAN_GET_COOLANT_TEMP=20,"
                + "CAN_GET_GEAR_POSITION=21, CAN_GET_AWD=22, CAN_GET_FAN_RPM=23, CAN_GET_BRAKE_PRESSURE=24,"
                + "CAN_GET_RPM_TARGET=25, CAN_GET_SECRET_RPM=26, CAN_GET_DEVICE_ID=27, CAN_GET_UNKNOWN_SWITCH=28;"));
        contains(block, "deep_visible=6/13\n", "deep_rpm_names=1\n", "deep_boost_map_names=2\n",
                "IHscanMicomListener,method,packet,onHscanMicomDataReceived,(int|byte[]),void",
                "engine_rpm,onEngineRpmChanged,(short),void", "packet,onMicomEvent,(int|int|byte[]),void",
                "packet,onDataReceived,(byte[]),void", "packet,onReceivePacket,(int|other),void",
                "packet,onMicomDataCallback,", "packet,onEvent,", "packet,onClusterEvent,(int|int[]),void",
                "boost_map,onTurboBoostReceived,", "packet,onPowerTorqueTurboBoostReceived,", "packet,onNAddInfoReceived,",
                "packet,onOilCoolantTemperature,", "packet,onGForceDataReceived,", "gear,onGearChanged,", "status,onMapChanged,",
                "TM_HSCANAdapter,metadata_not_callable,selector,setCanSignalValue,", "can_signal,getCanSignalValue,",
                "fuel_rail,CAN_GET_RAIL_PRESSURE,", "boost_map,CAN_GET_MAP,", "baro,CAN_GET_BARO_PRSR,", "iat,CAN_GET_IAT,",
                "gear,CAN_GET_GEAR_POSITION,", "awd,CAN_GET_AWD,", "target,CAN_GET_RPM_TARGET,");
        for (String name : "WHEEL_SPEED_FL ENGINE_TORQUE BATTERY_VOLTAGE DRIVE_MODE STEERING_ANGLE TPMS_PRESSURE COOLANT_TEMP".split(" "))
            contains(block, ",CAN_GET_" + name + ",-,short");
        for (String part : new String[]{"SECRET", "Secret", "Contact", "DEVICE_ID", "UNKNOWN", "Location", "sendPacket",
                "java.lang", "IHscanMicomListener,metadata_not_callable", "TM_HSCANAdapter,method,packet,onDataReceived"})
            check(!block.contains(part), "unsafe or out-of-scope: " + part);
        check(DeepInventory.valid(block), "callbacks validate");
    }

    private static int value(String block, String key) {
        int start = block.indexOf(key + "=");
        check(start >= 0, "missing " + key);
        return Integer.parseInt(block.substring(start + key.length() + 1, block.indexOf('\n', start)));
    }

    private static String large(List<String> names) throws Exception {
        StringBuilder fields = new StringBuilder("public static final byte CAN_GET_RPM=1,CAN_GET_MAP=2;");
        for (String name : names) fields.append("public static final int ").append(name).append("=1;");
        return DeepInventory.collect(fixtures(CAN, fields.toString(), HSCAN, SELECTOR,
                MICOM, "public void onMicomDataReceived(byte[] data)" + METHOD));
    }

    private static void bounded() throws Exception {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 850; i++) names.add("CAN_GET_" + (i % 2 == 0 ? "SPEED_" : "STEERING_WHEEL_ANGLE_") + i);
        String block = large(names);
        check(block.length() <= 32 * 1024, "32 KiB including all metadata, headers and newlines: " + block.length());
        int rows = value(block, "deep_rows"), skipped = value(block, "deep_omitted");
        check(skipped > 0 && rows + skipped == names.size() + 4, "retained and omitted reconcile");
        contains(block, "deep_priority=", "CAN_GET_RPM,", "CAN_GET_MAP,", "setCanSignalValue,", "onMicomDataReceived,");
        contains(DeepInventory.summary(block), skipped + " omitted", "RPM 1", "boost/MAP 1");
        check(DeepInventory.valid(block), "saturated block validates");
        for (String line : block.split("\n")) check(line.matches("(?:# )?deep_[ -~]+"), "non-ASCII or unexpected prefix");
        Collections.reverse(names);
        check(large(names).equals(block), "stable reverse order");
        Collections.shuffle(names, new Random(7));
        check(large(names).equals(block), "stable shuffled order");
        Collections.sort(names);
        for (int i = 0; i < names.size(); i++)
            check(block.contains("," + names.get(i) + ",") == (i < rows - 4), "retained priority prefix");
        System.out.println("Bounded fixture: " + block.length() + " ASCII bytes, " + rows + " kept, " + skipped + " omitted");
        for (int i = 0; i < names.size(); i++) names.set(i, "CAN_GET_ENGINE_RPM_" + i);
        String aliases = large(names);
        check(DeepInventory.valid(aliases), "many matching aliases");
        contains(aliases, "CAN_GET_RPM,", "CAN_GET_MAP,", "setCanSignalValue,", "deep_boost_map_names=1\n");
        String collisions = DeepInventory.collect(fixtures(MICOM, "public void onEvent(Object a)" + METHOD
                + "public void onEvent(String a)" + METHOD));
        contains(collisions, "deep_rows=1\n", "deep_omitted=1\n", "onEvent,(other),void");
        check(DeepInventory.valid(collisions), "redacted overloads counted as omissions");
    }

    private static void reject(String block, String old, String replacement) {
        String changed = block.replace(old, replacement);
        check(!changed.equals(block) && !DeepInventory.valid(changed), "accepted edit: " + old + " -> " + replacement);
    }

    private static void malformed() throws Exception {
        String block = DeepInventory.collect(fixtures(HSCAN, SELECTOR + "public int getEngineSpeed()" + METHOD,
                CAN, "public static final byte CAN_GET_MAP=1;"));
        check(DeepInventory.valid(block), "valid control");
        String field = "deep_member,CAN_SIGNAL_TYPE,constant,boost_map,CAN_GET_MAP,-,byte\n";
        String rpm = "deep_member,ITM_HSCANService,method,engine_rpm,getEngineSpeed,(),int\n";
        for (String bad : new String[]{"", "\n", block.substring(0, block.length() - 1), block + field,
                block + "\n", block + "deep_extra=1\n", "# deep_fake\n" + block, block + block,
                block.replace("\n", "\r\n"), new String(new char[32769]) + "\n"})
            check(!DeepInventory.valid(bad), "invalid framing");
        reject(block, "deep_state=checked", "deep_state=not_run");
        reject(block, "deep_visible=2/13", "deep_visible=1/13");
        reject(block, "deep_rows=3", "deep_rows=03");
        reject(block, "deep_omitted=0", "deep_omitted=1");
        reject(block, "deep_rpm_names=1", "deep_rpm_names=2");
        reject(block, "deep_boost_map_names=1", "deep_boost_map_names=0");
        reject(block, "deep_priority=selector", "deep_priority=other");
        reject(block, "# deep_surface,", "# extra,");
        reject(block, "# deep_member,", "");
        reject(block, "CAN_SIGNAL_TYPE,visible,", "CAN_SIGNAL_TYPE,metadata_denied,");
        reject(block, "CAN_SIGNAL_TYPE,visible,", "CAN_SIGNAL_TYPE,visible,99999999");
        reject(block, "ITM_HSCANService,visible,", "Other,visible,");
        reject(block, field + rpm, rpm + field);
        reject(block, field, "");
        reject(block, field, "deep_member,,,,,,\n");
        reject(block, "CAN_GET_MAP,-,byte", "CAN_GET_MAP,(),byte");
        reject(block, "CAN_GET_MAP,-,byte", "CAN_GET_MAP,-,void");
        reject(block, "CAN_GET_MAP", "CAN_GET_LOCATION");
        reject(block, "boost_map,CAN_GET_MAP", "engine_rpm,CAN_GET_MAP");
        reject(block, "metadata_not_callable", "method");
        reject(block, "(int|int),float", "(int|int),int");
        reject(block, "(int|int),float", "(int),float");
        reject(block, "setCanSignalValue", "setGear");
        reject(block, "getEngineSpeed", "getFanRpm");
        reject(block, "getEngineSpeed", "getEngineSp\u00e9ed");
        for (String shape : new String[]{"(),void", "(),boolean", "(void),int", "(other||int),int", "(args:8),int",
                "(args:255),int", "(),java.lang.Integer", "(int[][]),int", "(),int,123", "(byte\u0000),int"})
            reject(block, "(),int", shape);
        String forged = block.replace("deep_rows=3", "deep_rows=2").replace("deep_omitted=0", "deep_omitted=1")
                .replace("deep_boost_map_names=1", "deep_boost_map_names=0").replace(field, "");
        check(!DeepInventory.valid(forged), "cannot account for a missing surface row as redaction");
        forged = block.replace("deep_rows=3", "deep_rows=2").replace("deep_omitted=0", "deep_omitted=1")
                .replace("deep_rpm_names=1", "deep_rpm_names=0").replace(rpm, "");
        check(!DeepInventory.valid(forged), "a single primitive selector cannot hide a second method under budget");
        // A known getter cannot be silently replaced by a second setter-shaped overload.
        reject(block, "getEngineSpeed", "setCanSignalValue");
        contains(DeepInventory.summary(forged), "invalid");
    }

    private static void aliases() throws Exception {
        String block = DeepInventory.collect(fixtures(CAN,
                "public static final byte CAN_GET_ENGINE_RPM=1,CAN_GET_ENG_SPD=2,CAN_GET_TURBO_BOOST=3,"
                + "CAN_GET_MANIFOLD_ABS_PRSR=4,CAN_GET_ATM_PRESS=5,CAN_GET_TRANS_TEMP=6,CAN_GET_CYL_PRSR_VAL=7,"
                + "CAN_GET_IGNITION_ADVANCE=8,CAN_GET_BAT_SOC=9,CAN_GET_DRIVING_MODE=10,CAN_GET_FUEL_DISP_LVL=11,"
                + "CAN_GET_ACCEL_PDL=12,CAN_GET_RPM_AND_RESET=13,CAN_GET_TARGET_MAP=14,CAN_GET_VEHICLE_ID=15;",
                ADAPTER, getters("getEngineRevolutionSpeed getEngineRpmValue getTachoRpm getEmsEngineSpeed getBoostPrs "
                    + "getMAPSensor getIntakeManifoldAbsolutePressure getTurboChargerPressure getBarometricPrsr "
                    + "getGearOilTemp getTransmissionTemperature getAllWheelDriveTorqueRatio getAtOilTemp getIgnitionAngle "
                    + "getEngineRPMTarget getBoostPressureRequested getTargetFuelRailPressure getAirFuelRatioTarget "
                    + "getManifoldMapLocation getFuelRailPressurePassword getUserRPM getEngineSpeedSerial getOilPressure "
                    + "getRpmAndReset getMapVersion getEnableGear getDiagnosticRpm getMapRoute getFanSpeed getPumpRpm"),
                MICOM, "public void onMicomPacketReceived(byte[] raw)" + METHOD
                    + "public void onMicomDataEvent(int a, byte[] b)" + METHOD + "public void onReceiveMicomData(byte[] b)" + METHOD,
                NMODE, "public void onNewMyDriveModeReceived(Object o)" + METHOD));
        contains(block, "deep_rpm_names=6\n", "deep_boost_map_names=6\n", "deep_baro_names=2\n", "deep_fuel_rail_names=0\n",
                "transmission_temp,getGearOilTemp,", "awd,getAllWheelDriveTorqueRatio,", "target,CAN_GET_TARGET_MAP,",
                "can_signal,CAN_GET_CYL_PRSR_VAL,", "can_signal,CAN_GET_DRIVING_MODE,", "can_signal,CAN_GET_ACCEL_PDL,",
                "can_signal,CAN_GET_FUEL_DISP_LVL,", "packet,onMicomPacketReceived,", "packet,onMicomDataEvent,",
                "packet,onReceiveMicomData,", "packet,onNewMyDriveModeReceived,(other),void");
        for (String s : "AND_RESET VEHICLE_ID Password User Serial OilPressure AndReset MapVersion Enable Diagnostic Route Fan Pump".split(" "))
            check(!block.contains(s), "alias false positive " + s);
        check(DeepInventory.valid(block), "aliases validate");
    }

    private static void moreDeclarations() throws Exception {
        String block = DeepInventory.collect(fixtures(
                CAN, "public static final byte CAN_ENGINE_RPM=1, CAN_SIGNAL_BOOST_PRESSURE=2, CAN_SET_GEAR=3,"
                    + "CAN_CMD_GEAR=4, CAN_ID_RPM=5, CAN_SIGNAL_RPM_LOCATION=6, CAN_GET_ECU_ID=7, CAN_GET_AIR_TEMP=8;",
                ADAPTER, "public static final int HSCAN_GET_ENG_RPM=51, CAN_GET_RPM_RESET=52;"
                    + "public static final String CAN_GET_MOTOR_RPM=\"private\";",
                NMODE, "public void onEngineRpmChanged(boolean ok, boolean current)" + METHOD
                    + "public void onBoostPressureChanged(Object tag,boolean ok)" + METHOD
                    + "public void onEngineSpeedChanged(int code,byte[] raw)" + METHOD
                    + "public void onIntakeAirTemperatureChanged(short temp)" + METHOD,
                MICOM, "public void onMicomData(int a,int b,int c,int d,int e,int f,int g,int h,int i)" + METHOD));
        contains(block, "deep_rpm_names=3\n", "deep_boost_map_names=1\n", "engine_rpm,CAN_ENGINE_RPM,",
                "boost_map,CAN_SIGNAL_BOOST_PRESSURE,", "engine_rpm,HSCAN_GET_ENG_RPM,", "can_signal,CAN_GET_AIR_TEMP,",
                "status,onEngineRpmChanged,", "status,onBoostPressureChanged,", "iat,onIntakeAirTemperatureChanged,",
                "packet,onMicomData,(args:9),void");
        for (String s : "CAN_SET CAN_CMD CAN_ID LOCATION ECU_ID RESET MOTOR private".split(" "))
            check(!block.contains(s), "unexpected field " + s);
        check(DeepInventory.valid(block), "more declarations validate");
    }

    public static void main(String[] args) throws Exception {
        pending();
        unavailable();
        declarations();
        families();
        callbacks();
        bounded();
        malformed();
        aliases();
        moreDeclarations();
        System.out.println("DeepInventoryTest PASS");
    }
}

package one.ndash;

import static one.ndash.NDashSettingsTest.require;

/** Stand-ins exercise declaration visibility, not vehicle support. */
public final class AdvancedV7Test {
    public static final class Radio {
        static { if (System.nanoTime() != 0) throw new AssertionError("initialized an OEM class"); }
        public float getFuelRailPressure() { throw new AssertionError("called"); }
        public float getFuelRailPressure(byte bank) { throw new AssertionError("called"); }
        public void onTargetRailPrsrChanged(int value) { throw new AssertionError("called"); }
        public int getFRP() { throw new AssertionError("called"); }
        public int getFuelPressure() { throw new AssertionError("called"); }
        public int navi_getSasAngleVal() { throw new AssertionError("called"); }
        public int getLeftWheelSpeed() { throw new AssertionError("called"); }
        public int getRegenLevel() { throw new AssertionError("called"); }
        public int getInverterTemp() { throw new AssertionError("called"); }
        public int getWidebandLambda() { throw new AssertionError("called"); }
        public int getLongTermFuelTrim() { throw new AssertionError("called"); }
        public int getFuelRailPressureReset() { throw new AssertionError("called"); }
        public int getFuelRailPressureVIN() { throw new AssertionError("called"); }
        public int getGpsSpeed() { throw new AssertionError("called"); }
        public int getLastKnownLocation() { throw new AssertionError("called"); }
        public int getPhoneBattery() { throw new AssertionError("called"); }
        public void setBoostTarget(int value) { throw new AssertionError("called"); }
        public static int getFakeFuelRailPressure() { throw new AssertionError("called"); }
    }
    private static void discovery() {
        VehicleDiscovery scan = new VehicleDiscovery();
        String existing = SignalInventory.inspect(Radio.class.getClassLoader(), Radio.class.getName(), null, "HSCAN", scan);
        require(!existing.contains("getFakeFuelRailPressure"), "same exclusions for legacy inventory");
        String body = scan.rows();
        for (String part : new String[]{"HSCAN,fuel_rail_pressure,getFuelRailPressure,(),float", "getFuelRailPressure,(byte),float",
                "rail_target,onTargetRailPrsrChanged", "rail_possible,getFRP", "fuel_pressure,getFuelPressure",
                "navi_getSasAngleVal", "getLeftWheelSpeed", "getRegenLevel", "getInverterTemp", "getWidebandLambda", "getLongTermFuelTrim"})
            require(body.contains(part), "Missing " + part + " in " + body);
        for (String part : new String[]{"Reset", "VIN", "Gps", "Location", "Phone", "setBoost", "Fake", "getClass"})
            require(!body.contains(part), "private or control method " + part);
        GearFeedback g = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(g, "unknown", 100);
        log.inventory("", null, scan, 101);
        g.stop(105,GearFeedback.End.USER);
        String data = g.text();
        require(data.contains("\nfuel_rail_pressure=name_only\n") && data.contains(body)
                && data.contains("\nrail_pressure_sampled=no\n") && AdvancedLog.complete(data), "discovery persisted as metadata only");
        require(!AdvancedLog.complete(data.replace("# discovery,", "# lost,")), "missing discovery");
        require(!AdvancedLog.complete(data.replace("# capability,", "\n# note\n" + body + "# capability,")), "stray discovery row");
        String legacy = AdvancedV8Test.v7(data);
        require(AdvancedLog.complete(legacy), "legacy V7 discovery");
        require(!AdvancedLog.complete(legacy.replace("Log v7", "Log v6").replace("end advanced v7", "end advanced v6")),"no V7-as-V6");
        VehicleDiscovery missing = new VehicleDiscovery();
        String names=SignalInventory.collect(Radio.class.getClassLoader(), missing);
        String unavailable = report(missing);
        require(unavailable.contains("discovery_interfaces=0/8\n") && unavailable.contains("fuel_rail_pressure=not_visible")
                && names.contains("api.HSCAN=not_visible"),"unavailable isn't a negative");
        reject(unavailable, "fuel_rail_pressure=not_visible", "fuel_rail_pressure=no_visible_match");
        g.discard(); log = AdvancedLogTest.start(g,"unknown",120);
        log.seal(); log.inventory("",null,scan,130); g.stop(131,GearFeedback.End.BACKGROUND);
        require(!g.text().contains("getFuelRailPressure") && AdvancedLog.complete(g.text()),"scan cannot cross consent");
    }

    public static final class OtherRadio {
        public boolean isFuelRailPressureWarning() { throw new AssertionError(); }
        public float getRequestedFuelRailPressure() { throw new AssertionError(); }
        public int onRailPressureCommanded(int p) { throw new AssertionError(); }
        public void onFuelRailPressureChanged(boolean b) { throw new AssertionError(); }
        public int getFuelRailPressureTarget() { throw new AssertionError(); }
        public int getFuelRailPressureStatus() { throw new AssertionError(); }
        public int getFuelPumpPressure() { throw new AssertionError(); }
        public float getCylPrsrVal() { throw new AssertionError(); }
        public int getBrakePressure() { throw new AssertionError(); }
        public int getAuxBattVolt() { throw new AssertionError(); }
        public float getCabinTemperature() { throw new AssertionError(); }
        public float getEvMotorSpeed() { throw new AssertionError(); }
        public void onHV_BatterySOCUpdated(float p) { throw new AssertionError(); }
        public int getUnfamiliarVehicleChannel() { throw new AssertionError(); }
        public int getDefaultCode() { throw new AssertionError(); }
        public void getFuelRailPressureWrite() { throw new AssertionError(); }
    }
    public interface Targets {
        int getFuelRailTarPrsr();
        int getFuelRailPressureSetPoint();
        int getFuelRailSetPointPressure();
        int getSetPointFuelRailPressure();
        int getAndSetPointFuelRailPressure();
        int getFuelRailPressureReset();
        int getFuelRailPressureResetPoint();
        int getFuelRailPressureSetPointReset();
        int getFuelRailPressureSetPointVIN();
        int getFuelRailPressureRequest();
        int getRailPressureCommand();
        Boolean isRailPressure();
        void onRailPressure(Boolean flag);
        boolean getFuelRailTarPrsrValid();
    }
    private static void targets() {
        VehicleDiscovery scan = new VehicleDiscovery();
        scan.inspect("HSCAN", Targets.class.getMethods());
        String rows = scan.rows();
        for (String name : new String[]{"getFuelRailTarPrsr", "getFuelRailPressureSetPoint", "getFuelRailSetPointPressure", "getSetPointFuelRailPressure"})
            require(rows.contains("rail_target," + name + ","), "missing passive target " + name + ": " + rows);
        for (String name : new String[]{"isRailPressure", "onRailPressure", "getFuelRailTarPrsrValid"})
            require(rows.contains("rail_status," + name + ","), "not a pressure sample: " + name);
        require(!rows.contains("Reset") && !rows.contains("AndSet") && !rows.contains("VIN") && !rows.contains("Request") && !rows.contains("Command")
                && scan.summary().contains("fuel_rail_pressure=target_only"), "targets do not admit controls or identifiers");
    }

    public interface Overloads {
        int getFuelPressure(String bank);
        int getFuelPressure(Object bank);
        int getFRP();
    }
    private static void retention() {
        VehicleDiscovery scan = new VehicleDiscovery();
        scan.inspect("BCM", Overloads.class.getMethods());
        scan.inspect("VehicleInfo", Radio.class.getMethods());
        require(scan.rows().startsWith("discovery,VehicleInfo,fuel_rail_pressure,"), "specific rail names before aliases on other APIs");
        require(scan.summary().contains("discovery_api.BCM=visible;methods:3;leads:3\n")
                && scan.summary().contains("discovery_omitted=1\n"), "disclose the overload collapsed to (other)");
        reject(report(scan), "discovery_omitted=1", "discovery_omitted=0");
    }

    private static String report(VehicleDiscovery scan) {
        GearFeedback g = new GearFeedback();
        AdvancedLogTest.start(g, "other", 100).inventory("", null, scan, 101);
        g.stop(102, GearFeedback.End.USER);
        String data = g.text();
        require(AdvancedLog.complete(data), "valid discovery: " + scan.summary());
        return data;
    }

    private static void reject(String report, String original, String replacement) {
        require(report.contains(original) && !AdvancedLog.complete(report.replace(original, replacement)),
                "must reject " + original + " -> " + replacement);
    }

    public interface Status {
        boolean getRailPressure();
        void onGearChanged(int[] gear, String[] labels, boolean ok);
        Object getFuelLevel(int a, int b, int c, int d, int e, int f, int g, int h, int i);
    }
    private static void malformed() {
        VehicleDiscovery scan = new VehicleDiscovery();
        scan.inspect("HSCAN", Status.class.getMethods());
        String data = report(scan);
        String row = "discovery,HSCAN,rail_status,getRailPressure,(),boolean";
        reject(data, row, "discovery,,,,,");
        reject(data, row, row.replace("HSCAN", "Cluster"));
        for (String name : new String[]{"", "setRailPressure", "getRailPressure Reset", "getRailPressureVIN", "getRailPressureReset", "getOilTemp"})
            reject(data, "getRailPressure", name);
        reject(data, "transmission,onGearChanged", "fuel,onGearChanged");
        reject(data, "rail_status,getRailPressure", "fuel_rail_pressure,getRailPressure");
        reject(data, "(),boolean", "(),int");
        for (String signature : new String[]{"(void),void", "(int||long),void", "(int),void[]", "(int),String", "(args:8),void",
                "(args:999),void", "(int|int|int|int|int|int|int|int|int),void", "(int[]|java.lang.String|boolean),void"})
            reject(data, "(int[]|other[]|boolean),void", signature);
        reject(data, "(args:9),other", "(args:9),");
        reject(data, "discovery,HSCAN,fuel,getFuelLevel,(args:9),other", row);
    }
    private static void claims() {
        String unchecked = report(new VehicleDiscovery());
        reject(unchecked, "fuel_rail_pressure=not_checked", "fuel_rail_pressure=name_only");
        reject(unchecked, "discovery_interfaces=0/0", "discovery_interfaces=0/8");
        VehicleDiscovery scan = new VehicleDiscovery();
        scan.inspect("HSCAN", Status.class.getMethods());
        scan.unavailable("Cluster", "metadata_denied");
        String data = report(scan);
        require(data.contains("fuel_rail_pressure=status_only\n") && data.contains("discovery_interfaces=1/2\n"),
                "partial scan with boolean-only rail evidence");
        for (String claim : new String[]{"name_only", "possible_alias", "target_only", "no_visible_match", "not_visible"})
            reject(data, "fuel_rail_pressure=status_only", "fuel_rail_pressure=" + claim);
        reject(data, "discovery_state=partial", "discovery_state=visible");
        reject(data, "discovery_interfaces=1/2", "discovery_interfaces=2/2");
        reject(data, "discovery_omitted=0", "discovery_omitted=10");
        reject(data, "methods:3;leads:3", "methods:2;leads:3");
        reject(data, "discovery_api.Cluster=metadata_denied\n", "");
        reject(data, "discovery_api.Cluster", "discovery_api.Unknown");
        reject(data, "metadata_denied", "metadata_denied\ndiscovery_api.Cluster=not_visible");
        reject(data, "metadata_denied", "unknown");
        reject(data, "HSCAN", "Unknown");
        scan = new VehicleDiscovery();
        scan.inspect("HSCAN", Status.class.getMethods());
        scan.inspect("BCM", Object.class.getMethods());
        reject(report(scan), "discovery,HSCAN,transmission,", "discovery,BCM,transmission,");
        scan = new VehicleDiscovery();
        for (String api : new String[]{"HSCAN", "NModeListener", "NModeManager", "VehicleInfo", "System", "Cluster", "BCM", "BCMListener"})
            scan.inspect(api, Targets.class.getMethods());
        require(report(scan).contains("discovery_interfaces=8/8\n"), "full scan, including boxed boolean status");
        VehicleDiscovery alias = new VehicleDiscovery();
        alias.inspect("System", Overloads.class.getMethods());
        require(report(alias).contains("fuel_rail_pressure=possible_alias\n"), "alias alone is not a literal rail name");
    }

    private static void limits() {
        VehicleDiscovery partial = new VehicleDiscovery();
        partial.unavailable("Cluster","metadata_denied");
        SignalInventory.inspect(OtherRadio.class.getClassLoader(), OtherRadio.class.getName(), null, "HSCAN", partial);
        String names=partial.rows();
        require(names.contains("rail_status,isFuelRailPressureWarning") && names.contains("rail_status,getFuelRailPressureStatus")
                && names.contains("rail_target,getFuelRailPressureTarget") && partial.summary().contains("fuel_rail_pressure=target_only")
                && partial.summary().contains("discovery_state=partial") && names.contains("fuel_pressure,getFuelPumpPressure")
                && !names.contains("fuel_rail_pressure,"), "separate warning, target and generic pressure from actual rail names");
        require(names.contains("getUnfamiliarVehicleChannel") && names.contains("getCylPrsrVal")
                && names.contains("getEvMotorSpeed") && names.contains("onHV_BatterySOCUpdated") && !names.contains("Write"),"cross-platform metadata");
        require(names.contains("rail_target,getRequestedFuelRailPressure") && names.contains("rail_target,onRailPressureCommanded")
                && names.contains("rail_status,onFuelRailPressureChanged"), "requested pressure or boolean status is not a measurement");
        VehicleDiscovery blocked=new VehicleDiscovery();
        ClassLoader denied = new ClassLoader() {
            @Override public Class<?> loadClass(String name) { throw new SecurityException("denied"); }
        };
        SignalInventory.collect(denied,blocked);
        require(report(blocked).contains("discovery_api.HSCAN=metadata_denied") && blocked.rows().isEmpty(), "metadata denied not unsupported");
        VehicleDiscovery broken = new VehicleDiscovery();
        SignalInventory.collect(new ClassLoader() {
            @Override public Class<?> loadClass(String name) { throw new NoClassDefFoundError("absent return type"); }
        }, broken);
        require(report(broken).contains("discovery_api.HSCAN=metadata_unresolved") && broken.rows().isEmpty(),"unresolved metadata");
        VehicleDiscovery generic = new VehicleDiscovery();
        generic.inspect("System", OtherRadio.class.getMethods());
        require(!generic.rows().contains("getUnfamiliarVehicleChannel"),"do not list unrelated system APIs");
        VehicleDiscovery empty = new VehicleDiscovery();
        empty.inspect("HSCAN", Object.class.getMethods());
        require(report(empty).contains("fuel_rail_pressure=no_visible_match") && empty.rows().isEmpty(),"visible but no matching declaration");
        System.out.println("PASS: distinct target, status and generic pressure leads; cross-model and denial controls");
    }

    private static void batteryPlaceholders() {
        GearFeedback g = new GearFeedback();
        AdvancedLog log = AdvancedLogTest.start(g, "other", 100);
        FactoryGetter.Status ok = FactoryGetter.Status.VALUE;
        java.util.Map<PerformanceTelemetry.FactoryChannel,Float> raw = new java.util.EnumMap<>(PerformanceTelemetry.FactoryChannel.class);
        int at = 101;
        for (float charge : new float[]{0, -1, 101, 56, 0}) {
            raw.put(PerformanceTelemetry.FactoryChannel.BATTERY, charge);
            PerformanceTelemetry.Frame frame = PerformanceTelemetry.factoryReadings(16,raw,Float.NaN);
            FactoryGetter.Status status = at == 105 ? FactoryGetter.Status.DENIED : ok;
            log.factoryRound(at+1,at,frame,ok,ok,ok,ok,ok,0,status,charge);
            log.factoryRound(at+2,at,frame,ok,ok,ok,ok,ok,0,status,charge);
            at++;
        }
        log.factoryRound(606,106,PerformanceTelemetry.vehicleUnavailable(),ok,ok,ok,ok,ok,0,ok,0);
        g.stop(608,GearFeedback.End.USER);
        String data = g.text();
        require(data.contains("\nhscan_charge_zero=1\n") && data.contains("\nhscan_charge_out_of_range=2\n")
                && data.contains("\nhscan_read,charge,1,3,1,") && AdvancedLog.complete(data),
                "differentiate zero from out-of-range without showing either as a percentage");
        reject(data,"hscan_charge_zero=1", "hscan_charge_zero=2");
    }

    private static void rounds() {
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other",100);
        PerformanceTelemetry.Frame frame = PerformanceTelemetry.Frame.fromValues(
                new PerformanceTelemetry.Metric[]{PerformanceTelemetry.Metric.SPEED, PerformanceTelemetry.Metric.PEDAL_INPUT}, new float[]{0,11});
        FactoryGetter.Status ok = FactoryGetter.Status.VALUE;
        for (long at : new long[]{99,100,101,101,102,103,110,604}) {
            a.factoryRound(at==604 ? 1104 : 105,at,frame,ok,FactoryGetter.Status.DENIED,
                    FactoryGetter.Status.NOT_EXPOSED,ok,FactoryGetter.Status.SKIPPED,Float.NaN,ok,Float.NaN);
        }
        a.seal(); a.factoryRound(1200,1200,frame,ok,ok,ok,ok,ok,0,ok,Float.NaN);
        g.stop(1201,GearFeedback.End.BACKGROUND);
        String data=g.text();
        require(data.contains("\nhscan_rounds=3\n") && data.contains("\nhscan_expired=1\n")
                && data.contains("\nhscan_read,pedal,3,0,0,0,0,0,0,0,0,0,11.0,11.0,0\n")
                && data.contains("\nhscan_read,brake,0,0,3,") && data.contains("\nhscan_read,charge,0,3,"),
                "distinct fresh delivered HSCAN rounds, invalid, denied, repeated, future and consent boundaries");
        require(data.contains("\nhscan_mean_round_gap_ms=1\n") && data.contains("\nhscan_mean_delivery_age_ms=3\n"),
                "only valid rounds in average gap and local delivery delay");
        reject(data,"hscan_mean_delivery_age_ms=3", "hscan_mean_delivery_age_ms=5");
        reject(data,"hscan_mean_round_gap_ms=1", "hscan_mean_round_gap_ms=0");
        reject(data,"hscan_mean_round_gap_ms=1", "hscan_mean_round_gap_ms=1\nhscan_mean_round_gap_ms=1");
        reject(data,"listener_session_attempts_at_snapshot=", "listener_session_attempts_at_snapshot=6");
        String earlier = AdvancedV8Test.v7(data).replaceAll("(?m)^(hscan_(mean_|charge_)|listener_session_attempts_at_snapshot=).*\\n", "");
        require(AdvancedLog.complete(earlier) && !AdvancedLog.summary(earlier).contains("Mean round gap"),
                "older V7 without optional pacing metrics");
        require(AdvancedLog.summary(data).contains("Mean round gap 1 ms") && AdvancedLog.summary(data).contains("delivery age 3 ms"),
                "show local timing when available");
        require(AdvancedLog.complete(data) && !AdvancedLog.complete(data.replace("# hscan_read,", "# removed,")),"require V7 receipt table");
        require(!AdvancedLog.complete(data.replace("hscan_rounds=3", "hscan_rounds=4")),"wrong number of HSCAN rounds");
        require(!AdvancedLog.complete(data.replace("hscan_read,pedal,", "hscan_read,brake,")),"duplicate HSCAN channel");
        require(!AdvancedLog.complete(data.replace("hscan_read,pedal,3,", "hscan_read,pedal,1,")),"channel totals disagree");
        require(!AdvancedLog.complete(data.replace("fuel_rail_pressure=not_checked\n", "")), "missing rail result");
        require(!AdvancedLog.complete(data.replace("rail_pressure_sampled=no", "rail_pressure_sampled=yes\nrail_pressure_sampled=no")), "duplicate rail claim");
        require(!AdvancedLog.complete(data.replace("discovery_omitted=0", "discovery_omitted=-1")), "invalid discovery omissions");
        require(!AdvancedLog.complete(data.replace("# mode,", "\nhscan_read,extra\n# mode,")), "misplaced receipt before mode");
        g.discard(); a=AdvancedLogTest.start(g,"other",1300);
        java.util.Map<PerformanceTelemetry.FactoryChannel,Float> raw = new java.util.EnumMap<>(PerformanceTelemetry.FactoryChannel.class);
        raw.put(PerformanceTelemetry.FactoryChannel.SELECTOR,0f);
        raw.put(PerformanceTelemetry.FactoryChannel.BATTERY,0f);
        PerformanceTelemetry.Frame parked=PerformanceTelemetry.factoryReadings(0,raw,1);
        a.factoryRound(1302,1301,parked,ok,ok,ok,ok,ok,1,ok,0);
        g.stop(1303,GearFeedback.End.USER);
        require(g.text().contains("\nhscan_mean_round_gap_ms=\n") && !AdvancedLog.summary(g.text()).contains("Mean round gap"),
                "a single round has no rate");
        require(AdvancedLog.complete(g.text()), "one observation sets both mean and maximum age");
        reject(g.text(),"hscan_mean_delivery_age_ms=1", "hscan_mean_delivery_age_ms=0");
        reject(g.text(),"hscan_max_round_gap_ms=\n", "hscan_max_round_gap_ms=1\n");
        require(g.text().contains("hscan_read,selector_range,0,1,") && g.text().contains("hscan_read,factory_park,1,0,")
                && g.text().contains("hscan_read,charge,0,1,"),"Park and charge placeholders cannot count as valid selector or percent");
        g.discard(); a=AdvancedLogTest.start(g,"other",1400);
        a.factoryRound(1401,1401,parked,ok,ok,ok,ok,ok,1,ok,0);
        a.factoryRound(1414,1411,parked,ok,ok,ok,ok,ok,1,ok,0);
        g.stop(1415,GearFeedback.End.USER);
        require(AdvancedLog.complete(g.text()) && g.text().contains("hscan_mean_delivery_age_ms=2\n"),
                "minimum possible mean rounds a half up");
        reject(g.text(),"hscan_mean_delivery_age_ms=2", "hscan_mean_delivery_age_ms=1");
        reject(g.text(),"hscan_mean_round_gap_ms=10", "hscan_mean_round_gap_ms=9");
        reject(g.text(),"hscan_max_delivery_age_ms=3", "hscan_max_delivery_age_ms=500");
    }

    public static void main(String[] args) {
        targets();
        malformed();
        claims();
        retention();
        limits();
        batteryPlaceholders();
        rounds();
        discovery();
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g,"other",100);
        a.inventory(SignalInventory.collect(Radio.class.getClassLoader()),101);
        g.stop(102,GearFeedback.End.USER);
        String report = g.text();
        require(report.startsWith("NDash Advanced Log v9\n") && AdvancedLog.complete(report),"one valid V9 report");
        require(report.contains("\nfuel_rail_pressure=not_checked\n"),"unfinished discovery isn't a negative");
        System.out.println("PASS: V7 discovery");
    }
}

package one.ndash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

final class AdvancedLogTest {
    public static final class Probe {
        static { if (System.nanoTime() != 0) throw new AssertionError("initialized a vehicle class"); }
        public void getDtcList() { throw new AssertionError("called"); }
        public void getDefaultCode() { throw new AssertionError("called"); }
        public void onDiagnosticTroubleCodes() {}
        public void getKnockRetard() {}
        public void isMILOn() {}
        public void getBoostTarget() {}
        public void getTPMSPressure() {}
        public void getFuelLevel() {}
        public void getBatteryVoltage() {}
        public void getLTFT_B1() {}
        public void onStftChanged() {}
        public void getIAT() {}
        public void getInletAirTemperature() {}
        public void getAmbientAirTemp() {}
        public void onIntakeAirTemp() {}
        public void getLongTermFuelTrim() {}
        public void getShortTermFuelTrim() {}
        public void getAndClearDtc() {}
        public void getFuelTrimVIN() {}
        public void getLocationIAT() {}
        public void getTcuTemp() {}
        public void getClusterWarning() {}
        public void getGPSFuelPosition() {}
        public void getVIN() {}
        public void clearDtc() {}
        public void requestDiagnosis() {}
        public void getAndResetFault() {}
        public void onWriteDtc() {}
        public void getFuelLevel(int i) {}
    }
    public static final class ObdProbe {
        static { if (System.nanoTime() != 0) throw new AssertionError("initialized OBD fixture"); }
        public int getOBD2PidValue(int pid) { throw new AssertionError("called"); }
        public void onMode_01_Data() { throw new AssertionError("called"); }
        public void readPIDData() { throw new AssertionError("called"); }
        private void getOBDData() {}
        public void getPid() {}
        public void getRapidData() {}
        public void getAppIdValue() {}
        public void getProcessPidData() {}
        public void getPIDController() {}
        public void getMode01Control() {}
        public void getOBDDataAndSet() {}
        public void getOBDReadWriteData() {}
        public void onOBDDataRequest() {}
        public void getOBDSecurityAccess() {}
        public void getOBDDataToken() {}
        public void getOBDVINData() {}
        public void getOBDVIN_DTC() {}
        public void onSetSTFT() {}
        public void getOBDSetFaultCode() {}
    }
    public static final class PidProbe {
        static { if (System.nanoTime() != 0) throw new AssertionError("initialized PID fixture"); }
        public void getService01Pid06() {}
        public void getOBDLiveData() {}
        public void onOBDIIDataReceived() {}
        public void getSupportedPIDs() {}
        public void hasOBDDataAccess() {}
        public void getPIDValue() {}
        public void getPID_0F_Value() {}
        public void onMode01Response() {}
        public void onObdSupportedPidList() {}
        public void getMode02Data() {}
        public void getMode010Data() {}
        public void onOBDDtc() {}
        public void readFuelLevel() {}
        public void getSHRTFT1() {}
        public void getECU_STFT_B1() {}
        public void onLONGFT_1() {}
        public void readOBD_IAT() {}
        public void getShortFT_B1() {}
        public void getOBD2_LONGFT1() {}
        public void getOBDFuelLevel() {}
        public void getMode01FuelEconomy() {}
        public void getOBD2AmbientAirTemp() {}
        public void getPIDControllerVoltage() {}
        public void getAndSetSTFT() {}
        public void getLTFTSecurityAccess() {}
        public void onOBDKeySTFT() {}
        public void getOBDReadWriteFuelTrim() {}
    }
    static AdvancedLog start(GearFeedback g, String product, long at) {
        return g.startAdvanced(OctaneEvidence.Phase.BEFORE_REFUEL, OctaneEvidence.CalibrationNote.STOCK,
                product, "eng.vmadmin.20260507.105519", at);
    }
    static void checkCapture() {
        GearFeedback g = new GearFeedback();
        String model = "wp_daudioplus_cn7npe_ca";
        AdvancedLog a = start(g, model, 100);
        require(a != null && g.active() && !g.legacyActive() && !g.octaneActive(), "distinct shared slot");
        require(!g.startManualTest(model, "x", 101, 39) && start(g, model, 101) == null, "no overwrite");
        Frame h = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.BRAKE_INPUT, Metric.STEERING_ANGLE, Metric.BATTERY_CHARGE},
                new float[]{0, 3, -12.5f, 88});
        Frame p = Frame.fromValues(new Metric[]{Metric.RPM, Metric.BOOST}, new float[]{2345, 0});
        byte[] input = new byte[]{5,1,2,75,3,4,5,6};
        a.power(100, p, input);
        g.pollAdvanced(101,h,100,5,1);
        a.power(135,p,input);
        input[3]=42;
        a.power(121,PerformanceTelemetry.vehicleUnavailable(), input);
        a.temperature(180,PerformanceTelemetry.nModeTemperatures(new byte[]{100,(byte)255}));
        a.chassis(200,Frame.fromValues(new Metric[]{Metric.G_LONGITUDINAL},new float[]{0.5f}));
        byte[] gearbox = new byte[41]; gearbox[19]=8; gearbox[14]=3; gearbox[13]=3; gearbox[37]=66;
        a.gear(220,gearbox);
        a.mode(221,13);
        g.pollAdvanced(250,h,250,5,1);
        g.pollAdvanced(351,h,345,5,1);
        g.pollAdvanced(851,h,900,5,1);
        g.stop(900,GearFeedback.End.USER);
        String result = g.text();
        require(AdvancedLog.complete(result) && result.contains("rows=3\n") && result.contains("dtc_status=not_checked")
                && result.contains("ecu_learning_status=unavailable") && result.contains("tester_calibration=stock"), result);
        require(AdvancedLog.summary(result).contains("3 samples") && AdvancedLog.summary(result).contains("1 power")
                && AdvancedLog.summary(result).contains("1 gear") && AdvancedLog.summary(result).contains("not checked"),"report overview");
        require(result.contains("power_b3_distinct=1") && result.contains("power_b3_min=75") && result.contains("power_b3_max=75"),"B3 callback coverage");
        String[] polls = result.split("\npoll,");
        String[] keys = AdvancedLog.COLUMNS.substring(7).split(",");
        for (int i=1;i<4;i++) {
            String[] fields = polls[i].split("\n")[0].split(",",-1);
            require(fields.length==keys.length, "parse shape " + polls[i]);
            if (i==1 || i==3) for(int k=1;k<fields.length;k++) require(fields[k].isEmpty(),"pre-consent, stale and future absent " + keys[k]);
            if(i==2) for(String pair:new String[]{"speed_kmh_x10=0","brake_raw_x1000=3000","steering_deg_x10=-125","charge_pct_x10=880",
                    "rpm=2345","boost_est_psi_x1000=0","power_age_ms=216","power_b3_raw=75","power_page=3","oil_c_x100=3500",
                    "g_long_x1000=500","gear_bytes=41","tcu_target_raw=3","at_word_raw=66","mode_raw=13"}) {
                String[] expect = pair.split("=");int index=Arrays.asList(keys).indexOf(expect[0]);
                require(index>=0 && fields[index].equals(expect[1]), pair+" vs "+polls[i]);
            }
        }
        require(!AdvancedLog.complete(result.substring(0,result.lastIndexOf("poll,"))) && start(g,model,1000)==null,"sealed slot and truncation");
        g.discard();
        AdvancedLog b=start(g,"other",1000);
        a.inventory("stale",1001);a.power(1002,p,input);a.gear(1003,gearbox);
        require(g.modeScope(1113) != null, "mode report is not tied to a particular gear firmware");
        b.power(1111,p,input);b.gear(1112,gearbox);b.mode(1113,13);
        g.pollAdvanced(1115,h,1114,0,1);
        b.seal();
        b.power(1200,p,input);b.gear(1201,gearbox);b.inventory("leaked",1201);
        g.tick(1000+AdvancedLog.LIMIT_MS);
        require(!g.text().contains("leaked") && g.text().contains("gear_callbacks=1\n") && g.text().contains("power_b3_distinct=\n"),"seal before other locks and raw gate");
        require(!g.active() && g.text().contains("stop=time_limit") && !g.text().contains("stale") && g.text().contains("power_callbacks=1\n"),"time cap and abandoned token");
        String[] vals=g.text().split("\npoll,")[1].split("\n")[0].split(",",-1);
        require(vals[Arrays.asList(keys).indexOf("mode_raw")].equals("13")
                && vals[Arrays.asList(keys).indexOf("mode_age_ms")].equals("2")
                && g.text().contains("\nmode_last_raw=13\nmode_last_elapsed_ms=113\n"), "cross-build mode receipt retained");
        for(String k:new String[]{"power_b3_raw","power_page","tcu_target_raw","at_word_raw"})
            require(vals[Arrays.asList(keys).indexOf(k)].isEmpty(),"no raw decode on other firmware: "+k);
        require(vals[Arrays.asList(keys).indexOf("gear_bytes")].equals("41"),"retain length only");
        System.out.println("PASS: advanced shared slot, consent epoch, stale/future and true zero, firmware, timing and expiry.");
    }
    private static void modeReceipts() {
        GearFeedback g = new GearFeedback();
        String model = "wp_daudioplus_cn7npe_ca";
        ConfirmedDctSelector selector = new ConfirmedDctSelector(true);
        byte[] status = new byte[16];
        Frame empty = PerformanceTelemetry.vehicleUnavailable();
        start(g, model, 90);
        GearFeedback.ModeScope old = g.modeScope(95);
        g.discard();
        start(g, model, 100);
        GearFeedback.ModeScope scope = g.modeScope(100);
        require(old != null && scope != null && old != scope, "distinct mode consent scopes");
        g.recordMode(scope, selector.acceptProfile(1, status, 102), 13, 100);
        g.pollAdvanced(103, empty, -1, Float.NaN, Float.NaN);
        g.recordMode(scope, selector.acceptProfile(1, status, 710), 13, 110);
        g.pollAdvanced(711, empty, -1, Float.NaN, Float.NaN);
        // An earlier receipt validated later in the same scope must not replace the fresh mode.
        g.recordMode(scope, selector.acceptProfile(1, status, 971), 13, 970);
        g.recordMode(scope, selector.acceptProfile(1, status, 972), 42, 969);
        g.recordMode(old, selector.acceptProfile(1, status, 972), 43, 971);
        g.pollAdvanced(972, empty, -1, Float.NaN, Float.NaN);
        g.stop(973, GearFeedback.End.USER);
        String[] polls = g.text().split("\npoll,");
        String[] keys = AdvancedLog.COLUMNS.substring(7).split(",");
        int age = Arrays.asList(keys).indexOf("mode_age_ms"), raw = Arrays.asList(keys).indexOf("mode_raw");
        require(polls.length == 4, "three mode polls");
        for (int i = 1; i <= 3; i++) {
            String[] row = polls[i].split("\n")[0].split(",", -1);
            require(row[age].equals(i == 3 ? "2" : "") && row[raw].equals(i == 3 ? "13" : ""),
                    "mode age and code must follow receipt, not profile validation: " + polls[i]);
        }
        require(g.text().contains("\nmode_events=2\n"), "only stale and fresh in-scope receipts counted");
    }
    private static void storage() throws IOException {
        GearFeedback g = new GearFeedback();
        AdvancedLog current=start(g,"wp_daudioplus_cn7npe_ca",0);
        String inventory = SignalInventory.collect(AdvancedLogTest.class.getClassLoader());
        current.inventory(inventory,1);
        Frame f=Frame.fromValues(Metric.values(),new float[Metric.values().length]);
        for(int at=1;at<AdvancedLog.LIMIT_MS;at+=250) {
            current.power(at,f,new byte[8]);current.chassis(at,f);current.gear(at,new byte[41]);current.temperature(at,f);
            g.pollAdvanced(at,f,at,0,1);
        }
        g.stop(AdvancedLog.LIMIT_MS,GearFeedback.End.USER);
        String text=g.text();
        require(text.contains("\nrows=2400\n") && text.contains("api_inventory=names_and_declarations\n"+inventory),"bounded ten minutes");
        Path p=Files.createTempDirectory(java.nio.file.Paths.get("build").toRealPath(),"advanced-log-"), usb=Files.createDirectory(p.resolve("usb0")), table=p.resolve("mounts");
        try {
            GearReportStore store=new GearReportStore(p.toFile());store.save(text);
            require(text.equals(new GearReportStore(p.toFile()).load()),"private recovery");
            Files.write(table,("119 15 0:50 / "+usb.toString().replace(" ","\\040")+" rw,nosuid,nodev - vfat /dev/block/vold/8:2 rw\n").getBytes(StandardCharsets.UTF_8));
            GearUsbExport dest=new GearUsbExport(p.toFile(),table.toFile(),"one.ndash");
            try { dest.saveReport(text, () -> null, null); throw new AssertionError("no unguarded USB export"); }
            catch (IOException expected) { require(usb.toFile().list().length==0,"no output"); }
            int[] calls={0};
            try { dest.saveAdvanced(text,()->null,()->{ if(++calls[0]>=3) throw new GearUsbExport.Unavailable("expired"); });
                throw new AssertionError("must abort on lost Park"); }
            catch (GearUsbExport.Unavailable expected) { require(usb.toFile().list().length==0,"remove interrupted file"); }
            String name=dest.saveAdvanced(text,()->null,()->{});
            require(name.startsWith("NDash-advanced-v9-") && Arrays.equals(Files.readAllBytes(usb.resolve(name)),text.getBytes(StandardCharsets.UTF_8)),"USB name/readback");
            store.discard();
            require(store.load()==null && Files.exists(usb.resolve(name)),"private discard only");
            System.out.println("PASS: 2400 samples, private recovery, lease cancellation and byte-exact advanced USB export.");
        } finally {
            try (java.util.stream.Stream<Path> files=Files.walk(p)) {
                for(Path path:(Iterable<Path>) files.sorted(java.util.Comparator.reverseOrder())::iterator) Files.delete(path);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        String names = SignalInventory.inspect(Probe.class.getClassLoader(), Probe.class.getName());
        for (String s : new String[]{"getDtcList", "onDiagnosticTroubleCodes", "getKnockRetard", "isMILOn", "getBoostTarget",
                "getTPMSPressure", "getFuelLevel", "getBatteryVoltage", "getLTFT_B1", "onStftChanged", "getIAT", "getInletAirTemperature", "getTcuTemp", "getClusterWarning"})
            require(names.contains(s), "missing name " + s);
        require(!names.matches(".*(GPS|VIN|clear|request|Reset|Write|Clear|Location).*"), "exclude private and control methods");
        require(names.indexOf("getFuelLevel") == names.lastIndexOf("getFuelLevel"), "deduplicate overloaded methods");
        require(SignalInventory.inspect(null,"one.missing.Class").equals("not_visible"), "not visible");
        require(SignalInventory.inspect(null,"java.lang.Object").startsWith("checked:"), "visible, nothing relevant");
        String list = SignalInventory.collect(AdvancedLogTest.class.getClassLoader());
        require(list.contains("api.HSCAN=not_visible") && list.contains("api.Cluster=") && list.contains("api.NModeListener="), "fixed list");
        SignalInventory.EngineNames engine = new SignalInventory.EngineNames();
        SignalInventory.inspect(Probe.class.getClassLoader(), Probe.class.getName(), engine, "Fixture");
        require(engine.visible == 1 && engine.result(0).contains("getLTFT_B1") && engine.result(0).contains("getLongTermFuelTrim"), "long trim aliases");
        require(engine.result(1).contains("onStftChanged") && engine.result(1).contains("getShortTermFuelTrim"), "short trim aliases");
        require(engine.result(2).contains("getIAT") && engine.result(2).contains("onIntakeAirTemp") && engine.result(2).contains("getInletAirTemperature"), "intake aliases");
        require(engine.result(3).contains("getDtcList") && engine.result(3).contains("onDiagnosticTroubleCodes"), "DTC list candidates");
        require(!names.contains("getDefaultCode") && !engine.result(3).contains("getDefaultCode"),
                "a default code is not a fault code in either inventory");
        for (int i = 0; i < 4; i++) require(!engine.result(i).matches(".*(GPS|VIN|Location|[Cc]lear|[Ww]rite|Reset|MIL|FuelLevel|Ambient|ClusterWarning).*"), "specific private-safe names");
        String obd = SignalInventory.inspect(ObdProbe.class.getClassLoader(), ObdProbe.class.getName());
        require(obd.endsWith(";fault_names:none;signal_names:none;obd_names:getOBD2PidValue,onMode_01_Data,readPIDData"),
                "only public OBD data leads: " + obd);
        String pids = SignalInventory.inspect(PidProbe.class.getClassLoader(), PidProbe.class.getName());
        require(pids.endsWith(";fault_names:onOBDDtc;signal_names:getECU_STFT_B1,getOBD2_LONGFT1,getSHRTFT1,getShortFT_B1,onLONGFT_1,readOBD_IAT"
                + ";obd_names:getOBDLiveData,getPIDValue,getPID_0F_Value,getService01Pid06,"
                + "getSupportedPIDs,hasOBDDataAccess,onMode01Response,onOBDIIDataReceived,onObdSupportedPidList"),
                "OBD and Mode 01 names separate from faults: " + pids);
        SignalInventory.EngineNames channels = new SignalInventory.EngineNames();
        SignalInventory.inspect(PidProbe.class.getClassLoader(), PidProbe.class.getName(), channels, "Fixture");
        require(channels.result(0).equals("Candidate: Fixture.getOBD2_LONGFT1, Fixture.onLONGFT_1"), "long fuel trim only");
        require(channels.result(1).equals("Candidate: Fixture.getECU_STFT_B1, Fixture.getSHRTFT1, Fixture.getShortFT_B1"), "short fuel trim only");
        require(channels.result(2).equals("Candidate: Fixture.readOBD_IAT"), "IAT only, not ambient air");
        require(channels.result(3).equals("Candidate: Fixture.onOBDDtc"), "not a Service 01 PID");
        require(channels.result(4).endsWith("Fixture.getPID_0F_Value …"), "bounded OBD leads");
        GearFeedback report = new GearFeedback();
        start(report, "fixture", 0).inventory("api.Fixture=" + pids + "\n", 1);
        report.stop(2, GearFeedback.End.USER);
        require(report.text().contains("\napi_inventory=names_and_declarations\napi.Fixture=" + pids + "\n")
                && report.text().contains("\ndtc_status=not_checked\n"), "logger retains candidate names, not a DTC result");
        SignalInventory.EngineNames access = new SignalInventory.EngineNames();
        SignalInventory.inspect(ObdProbe.class.getClassLoader(), ObdProbe.class.getName(), access, "Fixture");
        require(access.result(4).equals("Candidate: Fixture.getOBD2PidValue, Fixture.onMode_01_Data, Fixture.readPIDData"),
                "OBD data names retain their public source");
        for (int i=0; i<4; i++) require(access.result(i).equals("No matching name"), "data access is not a channel or DTC");
        SignalInventory.EngineNames none = SignalInventory.engineNames(AdvancedLogTest.class.getClassLoader());
        require(none.visible == 0 && none.result(0).equals("No interface visible") && none.result(4).equals("No interface visible"), "no factory classes");
        SignalInventory.inspect(null, "java.lang.Object", none, "Object");
        require(none.visible == 1 && none.result(3).equals("No matching name") && none.result(4).equals("No matching name"), "absence is not a clean scan");
        checkCapture();
        modeReceipts();
        storage();
        System.out.println("PASS: bounded public interface inventory without activation or calls.");
    }
}

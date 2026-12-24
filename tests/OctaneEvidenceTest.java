package one.ndash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.stream.Stream;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

final class OctaneEvidenceTest {
    private static final Frame HSCAN = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.PEDAL_INPUT, Metric.BATTERY_CHARGE},
            new float[]{45.5f, 100, 87});
    private static final Frame POWER = Frame.fromValues(new Metric[]{Metric.RPM, Metric.BOOST}, new float[]{4200, 12.5f});
    private static final Frame RPM_ONLY = Frame.fromValues(new Metric[]{Metric.RPM}, new float[]{2400});
    private static final Frame NONE = PerformanceTelemetry.vehicleUnavailable();

    public static final class FixtureApi {
        static { if (System.nanoTime() != 0) throw new AssertionError("metadata scan must not initialize API"); }
        public int getFAC_AD_KNK() { throw new AssertionError("must not invoke learned factor getter"); }
        public int getBoostTarget() { throw new AssertionError("must not invoke target pressure getter"); }
        public int getTurboBoost() { throw new AssertionError("measured boost is not target pressure"); }
        public int getFuelLevel() { throw new AssertionError("must not invoke getters"); }
        public int getFuelType() { throw new AssertionError("fuel category is not a candidate"); }
        public int getKnockRetard() { throw new AssertionError("must not invoke timing getters"); }
        public void setOctaneLearnMode(int mode) { throw new AssertionError("must not invoke setters"); }
        public int getSpeed() { return 1; }
    }

    public static final class ParkFixture {
        private final boolean parked;
        ParkFixture(boolean parked) { this.parked = parked; }
        public boolean getGearPStatus() { return parked; }
    }

    public static void main(String[] args) throws IOException {
        metadataNamesAreNotReadings();
        monitorShowsOnlyFreshContextFromTheCorrectSource();
        currentPollMustConfirmStoppedAndIndependentPark();
        observationsAtConsentTickAreUnknown();
        modeAndCalibrationAreBoundedUserNotes();
        reportTypesShareOneSlotWithoutChangingTheirFormats();
        String report = onlyConsentedFreshContextIsSaved();
        discardingCannotGiveAnotherCaptureOldMetadata();
        reportStorageAndUsbRetainExactBytes(report);
        System.out.println("PASS: Octane same-poll Park, consent/expiry, names-only inventory, tester notes, shared report exclusion and exact private/USB bytes.");
    }

    private static void metadataNamesAreNotReadings() {
        ClassLoader loader = OctaneEvidenceTest.class.getClassLoader();
        String names = OctaneEvidence.inspectApi(loader, FixtureApi.class.getName());
        require(names.equals("getBoostTarget,getFAC_AD_KNK,getFuelLevel,getKnockRetard"), "factor and target are leads, not measured boost or callable getters: " + names);
        require(OctaneEvidence.inspectApi(loader, "invalid.FixtureNotInstalled").equals("not_visible"), "missing OEM library is explicit");
        require(OctaneEvidence.inspectApi(loader, Object.class.getName()).equals("no_matching_names"), "visible interface need not expose a candidate");
    }

    private static void monitorShowsOnlyFreshContextFromTheCorrectSource() {
        long now = 20_000;
        Frame road = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.PEDAL_INPUT, Metric.BOOST}, new float[]{0, 0, 30});
        Frame power = Frame.fromValues(new Metric[]{Metric.RPM, Metric.BOOST, Metric.SPEED, Metric.PEDAL_INPUT},
                new float[]{800, 0, 90, 200});
        OctaneEvidence.LiveSample same = new OctaneEvidence.LiveSample(now, road, now - 499, power, now);
        require(same.value(Metric.SPEED) == 0 && same.value(Metric.PEDAL_INPUT) == 0, "actual stationary and zero-pedal samples stay zero");
        require(same.value(Metric.BOOST) == 0 && same.value(Metric.RPM) == 800, "power values come from one callback, not HSCAN");
        require(!same.expired(Metric.BOOST) && Float.isNaN(same.value(Metric.BATTERY_CHARGE)), "only approved channels enter the monitor");

        OctaneEvidence.LiveSample stalePower = new OctaneEvidence.LiveSample(now, road, now, power, now - 500);
        require(Float.isNaN(stalePower.value(Metric.BOOST)) && stalePower.expired(Metric.BOOST)
                && stalePower.value(Metric.SPEED) == 0, "power expires at the capture cutoff without expiring road values");
        OctaneEvidence.LiveSample staleRoad = new OctaneEvidence.LiveSample(now, road, now - 500, POWER, now - 1);
        require(Float.isNaN(staleRoad.value(Metric.SPEED)) && staleRoad.expired(Metric.SPEED)
                && staleRoad.value(Metric.BOOST) == 12.5f, "HSCAN expiry does not hide current power");

        OctaneEvidence.LiveSample missing = new OctaneEvidence.LiveSample(now, road, -1, RPM_ONLY, now);
        require(Float.isNaN(missing.value(Metric.PEDAL_INPUT)) && !missing.expired(Metric.PEDAL_INPUT), "unavailable HSCAN is not stale or zero");
        require(Float.isNaN(missing.value(Metric.BOOST)) && !missing.expired(Metric.BOOST) && missing.value(Metric.RPM) == 2400,
                "a missing boost field is not zero, even with current RPM");
        OctaneEvidence.LiveSample future = new OctaneEvidence.LiveSample(now, HSCAN, now + 1, POWER, now + 1);
        require(Float.isNaN(future.value(Metric.SPEED)) && !future.expired(Metric.SPEED)
                && Float.isNaN(future.value(Metric.RPM)) && !future.expired(Metric.RPM), "future values are unknown, not stale");
    }

    private static OctaneEvidence startWithUnknownNotes(GearFeedback run, OctaneEvidence.Phase phase, String product, String build, long now) {
        return run.startOctane(phase, OctaneEvidence.DriveModeNote.UNKNOWN, OctaneEvidence.CalibrationNote.UNKNOWN, product, build, now);
    }

    private static void observationsAtConsentTickAreUnknown() {
        GearFeedback run = new GearFeedback();
        long start = 10_000;
        // These were already cached before consent, but the monotonic millisecond clock ties.
        startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", start);
        run.pollOctane(start + 50, HSCAN, start, POWER, start);
        run.pollOctane(start + 550, HSCAN, start + 549, POWER, start + 549);
        run.stop(start + 551, GearFeedback.End.USER);
        require(run.text().contains("\npoll,50,,,,,,\n"), "do not export pre-consent observations tied to the consent tick");
        require(run.text().contains("\npoll,550,455,100000,1,4200,12500,1\n"), "later fresh readings remain eligible");
    }

    private static void currentPollMustConfirmStoppedAndIndependentPark() {
        long cachedAt = 20_000;
        Frame stopped = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, 0});
        Frame moving = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{3, 0});
        Frame conflicting = Frame.fromValues(new Metric[]{Metric.SPEED, Metric.GEAR_SELECTOR}, new float[]{0, 3});
        FactoryGetter park = FactoryGetter.bind(ParkFixture.class, "getGearPStatus", true);
        FactoryGetter.Sample yes = park.read(new ParkFixture(true), cachedAt);
        FactoryGetter.Sample no = park.read(new ParkFixture(false), cachedAt);
        FactoryGetter.Sample missing = FactoryGetter.Sample.only(FactoryGetter.Status.NOT_EXPOSED);
        require(OctaneEvidence.freshPark(cachedAt + 1, stopped, cachedAt, stopped, cachedAt, yes), "fresh stopped speed and positive independent Park from one poll");
        require(!OctaneEvidence.freshPark(cachedAt + 1, stopped, cachedAt, stopped, cachedAt, missing), "selector zero is not independent Park");
        require(!OctaneEvidence.freshPark(cachedAt + 1, stopped, cachedAt, stopped, cachedAt, no), "negative Park is not positive evidence");
        require(!OctaneEvidence.freshPark(cachedAt + 500, stopped, cachedAt, stopped, cachedAt, yes), "the same cached positive can expire before confirmation");
        require(!OctaneEvidence.freshPark(cachedAt - 1, stopped, cachedAt, stopped, cachedAt, yes), "reject a future poll");
        require(!OctaneEvidence.freshPark(cachedAt + 1, stopped, cachedAt + 1, stopped, cachedAt, yes), "do not combine different HSCAN rounds");
        require(!OctaneEvidence.freshPark(cachedAt + 1, moving, cachedAt, stopped, cachedAt, yes), "a new moving frame can tie at the same clock tick");
        require(!OctaneEvidence.freshPark(cachedAt + 1, moving, cachedAt, moving, cachedAt, yes), "Park indication cannot override moving speed");
        require(!OctaneEvidence.freshPark(cachedAt + 1, conflicting, cachedAt, conflicting, cachedAt, yes), "Park indication cannot override a contradictory selector");
    }

    private static void modeAndCalibrationAreBoundedUserNotes() {
        GearFeedback run = new GearFeedback();
        run.startOctane(OctaneEvidence.Phase.AFTER_REFUEL, OctaneEvidence.DriveModeNote.NORMAL,
                OctaneEvidence.CalibrationNote.TUNED, "f", "b", 100);
        run.stop(101, GearFeedback.End.USER);
        String report = run.text();
        require(report.contains("\ntester_drive_mode=normal\ntester_calibration=tuned\n"), "drive mode and calibration are normalized notes");
        require(report.contains("user-entered"), "header makes clear that the notes are not measured");
        require(report.contains("\n# poll,elapsed_ms,speed_kmh_x10,pedal_raw_x1000,hscan_round_age_ms,rpm,boost_est_psi_x1000,power_age_ms\n"), "the v1 sample schema stays unchanged");
    }

    private static void reportTypesShareOneSlotWithoutChangingTheirFormats() {
        GearFeedback run = new GearFeedback();
        require(run.start(GearFeedback.Transmission.DCT, "f", "b", 100, true), "begin a conventional report");
        require(startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 101) == null, "an active conventional report blocks Octane");
        run.stop(102, GearFeedback.End.USER);
        String legacy = run.text();
        require(legacy.startsWith(GearFeedback.HEADER) && legacy.contains("\nscope=expanded\n"), "conventional format stays separate");
        require(startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 103) == null && run.text() == legacy, "do not overwrite a conventional report");
        run.discard();
        require(run.startManualTest("f", "b", 104, 33), "begin a 6MT report");
        require(startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 105) == null, "an active 6MT report blocks Octane");
        run.stop(106, GearFeedback.End.USER);
        String manual = run.text();
        require(ManualGearCapture.isReport(manual), "6MT format stays separate");
        require(startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 107) == null && run.text() == manual, "do not overwrite a 6MT report");
        run.discard();
        require(startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 108) != null && !run.legacyActive(), "Octane is not a legacy capture");
        require(!run.startManualTest("f", "b", 109, 33) && !run.start(GearFeedback.Transmission.DCT, "f", "b", 109), "Octane blocks other capture types");
        run.stop(110, GearFeedback.End.USER);
        GearFeedback recovered = new GearFeedback();
        recovered.restore(run.text());
        require(!recovered.startManualTest("f", "b", 111, 33) && !recovered.start(GearFeedback.Transmission.DCT, "f", "b", 111), "restored Octane report still uses the slot");
    }

    private static String onlyConsentedFreshContextIsSaved() {
        GearFeedback run = new GearFeedback();
        long start = 10_000;
        run.pollOctane(start, HSCAN, start, POWER, start);
        require(run.text() == null, "capture must not start by itself");
        OctaneEvidence token = startWithUnknownNotes(run, OctaneEvidence.Phase.AFTER_REFUEL, "fixture_product", "fixture_build", start);
        require(token != null && run.octaneActive() && !run.expanded(), "dedicated opt-in scope");
        run.packet(start + 5, new byte[41]);
        run.poll(start + 5, 1, 0, 45, 4200, 10, HSCAN);
        run.pollOctane(start + 100, HSCAN, start - 1, POWER, start + 10);
        run.pollOctane(start + 150, HSCAN, start + 100, POWER, start + 110);
        run.pollOctane(start + 600, HSCAN, start + 570, RPM_ONLY, start + 590);
        run.pollOctane(start + 1100, HSCAN, start + 600, POWER, start + 1150);
        run.acceptOctaneInventory(token, "HSCAN=getFuelLevel\n", start + 1200);
        run.stop(start + 1230, GearFeedback.End.BACKGROUND);
        String report = run.text();
        require(report.startsWith("NDash Octane Test v1\napp_version=0.4.11\n"), "distinct report schema and version");
        require(report.contains("\nrefuel_context=after_refuel\ntester_drive_mode=unknown\ntester_calibration=unknown\necu_learning_status=unavailable\n"),
                "a selected context supplies no mode, calibration, or ECU reading");
        require(report.contains("\nstop=background\nrows=3\napi_inventory=names_only\nHSCAN=getFuelLevel\n"),
                "bounded rows and known names accounted for without treating names as values");
        require(report.contains("\npoll,100,,,,4200,12500,90\n"), "no pre-consent HSCAN samples; power values share one timestamp");
        require(report.contains("\npoll,600,455,100000,30,2400,,10\n"), "keep a valid RPM with missing boost and matched factory-round age");
        require(report.contains("\npoll,1100,,,,,,\n"), "stale HSCAN and future power are unavailable, not zero");
        require(!report.contains("\ngear,") && !report.contains("battery") && !report.contains("park_raw"), "other diagnostic scopes must not leak");
        run.pollOctane(start + 1300, HSCAN, start + 1290, POWER, start + 1280);
        require(run.text() == report && startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", start + 1301) == null,
                "stopped report immutable and no overwrite");
        return report;
    }

    private static void discardingCannotGiveAnotherCaptureOldMetadata() {
        GearFeedback run = new GearFeedback();
        OctaneEvidence old = startWithUnknownNotes(run, OctaneEvidence.Phase.BEFORE_REFUEL, "f", "b", 100);
        run.discard();
        startWithUnknownNotes(run, OctaneEvidence.Phase.UNMARKED, "f", "b", 100);
        run.acceptOctaneInventory(old, "HSCAN=getFuelLevel\n", 101);
        run.pollOctane(100, NONE, -1, NONE, -1);
        run.pollOctane(100 + GearFeedback.DURATION_MS, HSCAN, 120, POWER, 120);
        String report = run.text();
        require(report.contains("\nstop=time_limit\nrows=1\n"), "time cap remains enforced");
        require(report.contains("\napi_inventory=not_completed\n") && !report.contains("HSCAN=getFuelLevel"), "late results cannot cross captures");
    }

    private static void reportStorageAndUsbRetainExactBytes(String report) throws IOException {
        Path scratch = Files.createTempDirectory(Paths.get("build").toRealPath(), "octane-fixture-");
        Path usb = Files.createDirectory(scratch.resolve("usb0"));
        try {
            Path storage = Files.createDirectory(scratch.resolve("private"));
            GearReportStore store = new GearReportStore(storage.toFile());
            GearFeedback legacy = new GearFeedback();
            legacy.start(GearFeedback.Transmission.DCT, "f", "b", 20);
            legacy.poll(30, 0, 1, 0, 0, 5);
            legacy.stop(31, GearFeedback.End.USER);
            store.save(legacy.text());
            GearReportStore reopened = new GearReportStore(storage.toFile());
            try {
                reopened.save(report);
                throw new AssertionError("Octane must not replace a saved gear report");
            } catch (IOException occupied) {
                require(legacy.text().equals(reopened.load()), "the old gear report recovers unchanged from the same store");
            }
            store.discard();
            store.save(report);
            String recovered = new GearReportStore(storage.toFile()).load();
            require(report.equals(recovered), "a reopened private store returns the exact report");
            Path table = scratch.resolve("mountinfo");
            Files.write(table, ("119 15 0:50 / " + usb.toString().replace(" ", "\\040")
                    + " rw,nosuid,nodev - vfat /dev/block/vold/8:2 rw\n").getBytes(StandardCharsets.UTF_8));
            String app = "one.ndash";
            GearUsbExport export = new GearUsbExport(scratch.toFile(), table.toFile(), app);
            String name = export.saveReport(recovered, () -> null, () -> {});
            require(name.startsWith("NDash-octane-test-") && name.endsWith(".txt"), "recognizable report name");
            require(report.equals(new String(Files.readAllBytes(usb.resolve(name)), StandardCharsets.UTF_8)), "USB readback must match reviewed text");
            Path own = Files.createDirectories(usb.resolve("Android/data/" + app + "/files"));
            Path sibling = Files.createDirectories(usb.resolve("Android/data/one.ndash.octanecheck/files"));
            Files.setPosixFilePermissions(usb, PosixFilePermissions.fromString("r-x------"));
            require(!Files.isWritable(usb), "fixture needs an unprivileged UID");
            try {
                export.saveReport(recovered, () -> new java.io.File[]{sibling.toFile()}, () -> {});
                throw new AssertionError("do not write to the old lab app's folder");
            } catch (GearUsbExport.Failure expected) {
                require(expected.getMessage().contains("permission denied"), "expected root refusal");
            }
            String fallback = export.saveReport(recovered, () -> new java.io.File[]{sibling.toFile(), own.toFile()}, () -> {});
            require(fallback.startsWith("Android/data/" + app + "/files/NDash-octane-test-")
                    && report.equals(new String(Files.readAllBytes(usb.resolve(fallback)), StandardCharsets.UTF_8)), "scoped fallback byte readback");
            store.discard();
            require(new GearReportStore(storage.toFile()).load() == null, "discard survives reopening");
        } finally {
            Files.setPosixFilePermissions(usb, PosixFilePermissions.fromString("rwx------"));
            try (Stream<Path> paths = Files.walk(scratch)) {
                for (Path p : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
            }
        }
    }
}

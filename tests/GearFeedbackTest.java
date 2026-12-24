package one.ndash;

import static one.ndash.NDashSettingsTest.require;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import one.ndash.ConfirmedDctSelector.ProfileEvent;
import one.ndash.GearFeedback.End;
import one.ndash.GearFeedback.ModeScope;
import one.ndash.GearFeedback.Transmission;

final class GearFeedbackTest {
    private static final String PRODUCT = "wp_daudioplus_cn7npe_ca";
    private static final String BUILD = "eng.vmadmin.20260507.105519";

    private static byte[] sample() {
        byte[] packet = new byte[41];
        packet[4] = 0; packet[5] = 1; packet[8] = (byte) 255; packet[13] = 2; packet[14] = 1;
        packet[15] = 4; packet[16] = 5; packet[17] = 6; packet[18] = 7; packet[19] = 8;
        packet[36] = 0; packet[37] = 91; packet[38] = 8; packet[39] = 1;
        packet[20] = (byte) 199; // Not a whitelisted field.
        return packet;
    }

    public static void main(String[] args) throws Exception {
        recordsOrdinaryDrive();
        GearFeedback cap = new GearFeedback();
        cap.packet(0, sample());
        cap.poll(5, 0, 1, 0, 700, 1);
        require(!cap.active() && cap.text() == null, "never record or export before consent");
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 1000), "explicit DCT consent");
        require(!cap.start(Transmission.MANUAL, PRODUCT, BUILD, 1000), "cannot silently replace an active capture");
        require(!cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, 1000, 33), "a manual test cannot replace an active DCT report");
        cap.packet(999, sample());
        cap.packet(1100, sample());
        cap.packet(1110, sample());
        cap.poll(1120, 0, 1, 0, 780, 20);
        cap.poll(1130, 0, 1, 0, 780, 20);
        cap.poll(1400, Float.NaN, Float.NaN, Float.NaN, 999, 3000);
        cap.packet(1410, new byte[39]);
        require(cap.active() && cap.text() == null, "review/export requires a finished immutable snapshot");
        cap.stop(1600, End.USER);
        String report = cap.text();
        require(!cap.active() && report != null, "explicit stop freezes report");
        require(report.startsWith("NDash gear feedback v1\napp_version=0.4.11\n") && report.contains("transmission=dct\n")
                && report.contains("oem_gear_decode=matched\n"), "versioned technical header");
        require(report.contains("duration_ms=600\n") && report.contains("stop=user\n") && report.contains("packets=3\n"), "bounded counts and elapsed time");
        require(report.contains("gear,100,41,8,255,0,1,1,2,4,5,6,7,91,8,1,1\n"), "one allowlisted packet with provenance fields");
        require(!report.contains("gear,110,") && !report.contains(",199,"), "duplicate unlogged, other packet bytes not exported");
        require(report.contains("poll,120,0,1,0,780,20\n") && !report.contains("poll,130,"), "post-consent HSCAN sample and poll rate limit");
        require(report.contains("poll,400,,,,,\n"), "unavailable HSCAN and stale RPM appear blank");
        require(report.contains("gear,410,39,,,,,,,,,,,,,,\n"), "unsupported lengths disclose length only");
        cap.packet(1610, sample());
        require(cap.text().equals(report), "late callback cannot change the reviewed export");
        cap.discard();
        require(cap.text() == null && !cap.active(), "discard clears buffered report");

        GearFeedback other = new GearFeedback();
        require(other.start(Transmission.MANUAL, "private@example.com\nVIN=sample", "Other.Firmware.1", 2000), "manual volunteer consent");
        other.packet(2001, sample());
        other.tick(2000 + GearFeedback.DURATION_MS);
        String metadataOnly = other.text();
        require(metadataOnly.contains("transmission=manual\n") && metadataOnly.contains("product=unavailable\n")
                && !metadataOnly.contains("example.com") && !metadataOnly.contains("VIN=sample"), "unsafe metadata is omitted");
        require(metadataOnly.contains("oem_gear_decode=length_only\n") && metadataOnly.contains("gear,1,41,,,,,,,,,,,,,,\n")
                && metadataOnly.contains("stop=time_limit\n"), "no unvalidated packet offsets; ends at timer without callback");

        boundedDriveReport();
        GearFeedback expanded = new GearFeedback();
        PerformanceTelemetry.Frame readings = PerformanceTelemetry.Frame.fromValues(
                new PerformanceTelemetry.Metric[] {PerformanceTelemetry.Metric.BOOST, PerformanceTelemetry.Metric.OIL_TEMP,
                        PerformanceTelemetry.Metric.BATTERY_CHARGE}, new float[] {11.25f, 90f, 83f});
        expanded.start(Transmission.MANUAL, PRODUCT, BUILD, 10, true);
        expanded.poll(20, 0, 0, 20, 1600, 25, readings);
        expanded.stop(30, End.USER);
        String extraRow = java.util.Arrays.stream(expanded.text().split("\n"))
                .filter(line -> line.startsWith("poll,")).findFirst().orElse("");
        String[] cells = extraRow.split(",", -1);
        require(expanded.text().contains("scope=expanded\n") && expanded.text().contains("boost_psi_x1000")
                && cells.length == 24 && cells[7].equals("11250") && cells[8].equals("90000") && cells[17].equals("83000")
                && java.util.Arrays.stream(cells, 9, 17).allMatch(String::isEmpty)
                && java.util.Arrays.stream(cells, 18, 24).allMatch(String::isEmpty),
                "explicit expanded mode includes allowlisted values and leaves unobserved channels blank");
        require(!report.contains("boost_psi_x1000"), "standard capture excludes expanded fields");
        modeDiagnostics();
        modeCaptureDoesNotCarryOver();
        lateModeCannotCrossCaptureReplacement();
        modeBelongsToOneAcceptedProfile();
        modeExpiresWithCapture();
        GearFeedback shortForm = new GearFeedback();
        shortForm.start(Transmission.MANUAL, PRODUCT, BUILD, 500);
        byte[] shortPacket = java.util.Arrays.copyOf(sample(), 19);
        shortPacket[3] = 6;
        shortPacket[4] = 3;
        shortForm.packet(510, shortPacket);
        shortForm.stop(520, End.USER);
        require(shortForm.text().contains("gear,10,19,6,255,3,1,1,2,4,5,6,7,,,,\n"),
                "trace the stock 19-byte manual inputs at the shorter layout's offsets, without inventing flags or temperature");
        manualTestIsAnIndependentConsentScope();
        manualBackgroundKeepsOnlyForegroundObservations();
        manualSealDoesNotWaitForRecorder();
        manualDeadlineUsesReceiptBeforeUiFinalizes();
        delayedManualCallbackCannotJoinReplacement();
        System.out.println("PASS: opted-in gear reports, capture-scoped mode, stale/no-data, stop, expiry, cap and discard.");
    }

    private static void manualTestIsAnIndependentConsentScope() {
        GearFeedback cap = new GearFeedback();
        byte[] packet = sample();
        long start = 1_000;
        packet[4] = 4;
        cap.packet(start - 1, packet);
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start, 33), "dedicated clutch-pedal consent opens capture");
        require(!cap.start(Transmission.DCT, PRODUCT, BUILD, start, true) && !cap.expanded(),
                "manual test cannot run alongside an ordinary report");
        cap.packet(start - 1, packet);
        cap.packet(start, packet);
        cap.packet(start + 1, start - 1, packet);
        cap.packet(start + 1, start, packet);
        cap.packet(start + 1, start + 2, packet);
        packet[4] = (byte) 255;
        cap.packet(start + 2, start + 1, packet);
        cap.poll(start + 3, 0, 1, 0, 700, 1);
        cap.pollManual(start + 3, 0, start + 2, 750, start + 1);
        cap.stop(start + 4, End.BACKGROUND);
        String report = cap.text();
        require(!cap.active() && cap.manualTestSnapshot(start + 4) == null
                        && report.startsWith("NDash 6MT test v2\napp_version=0.4.11\napp_build=33\n")
                        && report.contains("transmission=manual_owner_confirmed\nscope=candidate_b4_unverified\n")
                        && report.contains("stop=background\ncallbacks=1\nrows=2\n")
                        && report.endsWith(ManualGearCapture.COLUMNS + "gear,1,41,255,,,,\npoll,3,,,0,1,750,2\n"),
                "only the post-consent candidate and manual poll enter the report, not queued prior or same-tick packets or legacy polls");
        cap.packet(start + 5, packet);
        cap.pollManual(start + 5, 8, start + 4, 800, start + 4);
        require(cap.text().equals(report) && !cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start + 5, 33),
                "background freezes the report; a completed report blocks new consent until discard");
        cap.discard();
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start + 6, 33), "start after discarding");
        cap.packet(start + 5, packet);
        cap.packet(start + 6, packet);
        cap.stop(start + 7, End.USER);
        require(cap.text().contains("stop=user\ncallbacks=0\nrows=0\n"), "old and same-tick packets cannot carry into the replacement");
    }


    private static void manualBackgroundKeepsOnlyForegroundObservations() {
        GearFeedback cap = new GearFeedback();
        long start = 1_000;
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start, 33), "start a manual cutoff capture");
        cap.packet(start + 1, sample());
        cap.pollManual(start + 10, 0, start + 8, 0, start + 9);
        long pause = start + 260;
        byte[] later = sample();
        later[4] = 9;
        cap.packet(pause, later);
        cap.packet(pause + 1, new byte[19]);
        cap.pollManual(pause, 60, pause, 3600, pause);
        cap.stop(pause, End.BACKGROUND);
        String report = cap.text();
        require(!cap.active() && report.contains("\nduration_ms=260\nstop=background\ncallbacks=1\nrows=2\n")
                        && report.contains("\ngear_rows=1\npoll_rows=1\nlength_samples=1\nb4_samples=1\nb4_distinct=1\nspeed_samples=1\nrpm_samples=1\n")
                        && report.endsWith(ManualGearCapture.COLUMNS + "gear,1,41,0,,,,\npoll,10,,,0,2,0,1\n"),
                "pause excludes already buffered same-tick and later gear and poll observations from rows, counts and duration");
    }

    private static void manualDeadlineUsesReceiptBeforeUiFinalizes() {
        GearFeedback cap = new GearFeedback();
        long start = 1_000;
        long deadline = start + ManualGearCapture.DURATION_MS;
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start, 33), "start a manual deadline capture");
        cap.packet(deadline + 10, deadline - 1, sample());
        cap.packet(deadline + 11, deadline, null);
        cap.pollManual(deadline, 60, deadline, 3600, deadline);
        require(cap.active() && cap.text() == null, "the receipt path does not finalize before the UI tick or pause");
        cap.tick(deadline + 12);
        String report = cap.text();
        cap.packet(deadline + 13, deadline - 2, sample());
        require(!cap.active() && report.equals(cap.text())
                        && report.contains("\nduration_ms=300000\nstop=time_limit\ncallbacks=1\nrows=1\n")
                        && report.endsWith(ManualGearCapture.COLUMNS + "gear,299999,41,0,,,,\n"),
                "a released in-window receipt counts, the exact deadline does not, and nothing appends after finalization");
    }

    private static void manualSealDoesNotWaitForRecorder() throws Exception {
        GearFeedback cap = new GearFeedback();
        long start = 1_000, pause = start + 200;
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start, 33), "start a sealed manual capture");
        FutureTask<Void> sealing = new FutureTask<>(() -> { cap.sealManualTest(pause); return null; });
        Thread ui = new Thread(sealing, "manual pause");
        ui.setDaemon(true);
        synchronized (cap) {
            ui.start();
            sealing.get(5, TimeUnit.SECONDS);
            cap.packet(pause + 10, pause - 1, sample()); // An earlier receipt released while the UI waits.
            cap.packet(pause, null);
            cap.packet(pause + 11, null);
            ManualGearCapture.Snapshot snapshot = cap.manualTestSnapshot(pause - 1);
            require(snapshot.feed == ManualGearCapture.Feed.CANDIDATE && snapshot.rawCode == 0,
                    "sealed capture rejects same-tick and later receipts before they can change the live observation");
        }
        cap.stop(pause + 25, End.BACKGROUND);
        require(cap.text().contains("\nduration_ms=200\nstop=background\ncallbacks=1\nrows=1\n")
                        && cap.text().endsWith("gear,199,41,0,,,,\n"), "a later stop honors the already published cutoff");
    }

    private static void delayedManualCallbackCannotJoinReplacement() {
        GearFeedback cap = new GearFeedback();
        long start = 1_000, replacement = start + 20;
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, start, 33), "start original manual scope");
        ManualGearCapture original = cap.manualTestScope();
        cap.stop(start + 10, End.USER);
        cap.discard();
        require(cap.startManualTest("wp_daudioplus_cn7npe_us", BUILD, replacement, 33), "start replacement manual scope");
        cap.packet(replacement + 2, replacement + 1, null, original);
        cap.packet(replacement + 2, replacement + 1, null, null);
        cap.packet(replacement + 2, replacement + 1, sample(), cap.manualTestScope());
        cap.stop(replacement + 3, End.USER);
        require(cap.text().contains("\ncallbacks=1\nrows=1\n") && cap.text().endsWith("gear,1,41,0,,,,\n"),
                "a callback in flight before new consent cannot join a replacement, even with a newer clock stamp");
    }

    private static void modeDiagnostics() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        GearFeedback cap = new GearFeedback();
        require(cap.modeScope(1) == null, "no mode read before consent");
        cap.start(Transmission.DCT, PRODUCT, BUILD, 2, true);
        require(cap.modeScope(1) == null, "no mode read timestamped before this capture");
        cap.recordMode(cap.modeScope(10), probe.acceptProfile(1, new byte[16], 10), 3);
        probe.accept(new byte[41], 11);
        require(probe.observePark(12), "independent Park even without the mode profile mask");
        byte[] m1 = sample();
        m1[13] = 1;
        probe.accept(m1, 14);
        ConfirmedDctSelector.Diagnostic diag = probe.diagnostic(20, Float.NaN, false, false);
        cap.poll(20, 0, 0, 12, 1500, 1, null, diag);
        cap.stop(30, End.USER);
        require(cap.text().contains(",drive_mode_raw,drive_profile_mask,drive_profile_age_ms,gear_callback_age_ms,dct_qualification,dct_readout\n")
                && cap.text().contains(",3,0,10,6,CONFIRMED_PARK,M1\n"), "aligned expanded diagnostics show raw mode, availability, input age and automatic output");
        require(probe.diagnostic(514, Float.NaN, false, false).readout == ConfirmedDctSelector.Readout.UNAVAILABLE,
                "diagnostic readout follows live expiry, not a held gear");
        require(new ConfirmedDctSelector(false).diagnostic(20, Float.NaN, false, false) == null,
                "no decoded diagnostic on unsupported firmware");
        cap.discard();
        cap.start(Transmission.DCT, "different_product", BUILD, 2, true);
        require(cap.modeScope(10) == null, "no mode read on unmatched expanded firmware");
        cap.poll(20, 0, 0, 12, 1500, 1, null, diag);
        cap.stop(30, End.USER);
        require(!cap.text().contains("CONFIRMED_PARK,M1") && cap.text().contains("oem_gear_decode=length_only\n"),
                "writer excludes decoded diagnostic outside known firmware");
        cap.discard();
        cap.start(Transmission.DCT, PRODUCT, BUILD, 2, false);
        require(cap.modeScope(10) == null, "no mode read in a gear-only capture");
        cap.poll(20, 0, 0, 12, 1500, 1, null, diag);
        cap.stop(30, End.USER);
        require(!cap.text().contains("drive_mode_raw") && !cap.text().contains("CONFIRMED_PARK,M1"),
                "gear-only export omits mode and diagnostic columns");
    }

    private static void modeCaptureDoesNotCarryOver() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        GearFeedback cap = new GearFeedback();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 1000, true), "start capture A");
        ModeScope scope = cap.modeScope(1100);
        ProfileEvent profile = probe.acceptProfile(1, new byte[16], 1100);
        cap.recordMode(scope, profile, 42);
        pollMode(cap, probe, 1120);
        cap.stop(1130, End.USER);
        String reportA = cap.text();
        require(pollAt(reportA, 120)[18].equals("42"), "capture A includes its own mode");
        cap.recordMode(scope, profile, 99);
        require(cap.modeScope(1130) == null && reportA.equals(cap.text()), "stopped capture cannot be updated by a callback");
        cap.discard();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 1500, true), "start capture B in the same receive session");
        pollMode(cap, probe, 1510);
        cap.stop(1520, End.USER);
        String[] firstB = pollAt(cap.text(), 10);
        require(firstB[18].isEmpty() && firstB[19].equals("0") && firstB[20].equals("410"),
                "capture B starts with empty raw mode but retains independent profile mask and age");
    }

    private static void lateModeCannotCrossCaptureReplacement() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        GearFeedback cap = new GearFeedback();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 10, true), "start old capture");
        ModeScope oldScope = cap.modeScope(20);
        cap.discard();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 20, true), "start replacement in the callback's millisecond");
        ModeScope newScope = cap.modeScope(20);
        require(oldScope != null && newScope != null && oldScope != newScope, "replacement gets distinct consent");
        ProfileEvent late = probe.acceptProfile(1, new byte[16], 20);
        cap.recordMode(oldScope, late, 42);
        pollMode(cap, probe, 20);
        cap.recordMode(newScope, probe.acceptProfile(1, new byte[16], 20), 255);
        cap.recordMode(oldScope, late, 42); // Still cannot displace the replacement's valid sample.
        pollMode(cap, probe, 270);
        cap.stop(280, End.USER);
        String[] lateRow = pollAt(cap.text(), 0), newRow = pollAt(cap.text(), 250);
        require(lateRow[18].isEmpty() && lateRow[19].equals("0") && lateRow[20].equals("0"),
                "late raw mode is rejected even at the start timestamp; valid profile remains independent");
        require(newRow[18].equals("255") && newRow[19].equals("0") && newRow[20].equals("250"),
                "replacement can record its own valid new raw mode");
    }

    private static void modeBelongsToOneAcceptedProfile() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        GearFeedback cap = new GearFeedback();
        cap.start(Transmission.DCT, PRODUCT, BUILD, 0, true);
        ModeScope scope = cap.modeScope(20);
        byte[] bits = new byte[16];
        java.util.Arrays.fill(bits, 12, 16, (byte) 1);
        cap.recordMode(scope, probe.acceptProfile(1, bits, 20), 0);
        byte[] invalidBits = bits.clone();
        invalidBits[15] = 3;
        for (ProfileEvent rejected : new ProfileEvent[] {probe.acceptProfile(0, bits, 20),
                probe.acceptProfile(1, null, 20), probe.acceptProfile(1, new byte[15], 20),
                probe.acceptProfile(1, invalidBits, 20), probe.acceptProfile(1, bits, 19)}) {
            require(rejected == null, "invalid or out-of-order callback is not an accepted profile event");
            cap.recordMode(scope, rejected, 29);
        }
        pollMode(cap, probe, 20);
        probe.acceptProfile(1, bits, 20); // Same time and mask, no raw value read for this event.
        pollMode(cap, probe, 270);
        cap.recordMode(scope, probe.acceptProfile(1, bits, 500), 256);
        pollMode(cap, probe, 520);
        cap.stop(530, End.USER);
        String[] accepted = pollAt(cap.text(), 20), missing = pollAt(cap.text(), 270), invalid = pollAt(cap.text(), 520);
        require(accepted[18].equals("0") && accepted[19].equals("15") && accepted[20].equals("0"),
                "invalid callbacks do not replace the last accepted raw mode, including valid raw zero");
        require(missing[18].isEmpty() && missing[19].equals("15") && missing[20].equals("250"),
                "a different callback with the same timestamp and mask cannot inherit the raw code");
        require(invalid[18].isEmpty() && invalid[19].equals("15") && invalid[20].equals("20")
                        && invalid[22].equals("FACTORY_PROFILE"),
                "an unavailable raw byte cannot disqualify the accepted profile");
    }

    private static void modeExpiresWithCapture() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        GearFeedback cap = new GearFeedback();
        long limit = GearFeedback.DURATION_MS;
        cap.start(Transmission.DCT, PRODUCT, BUILD, 0, true);
        ModeScope scope = cap.modeScope(limit - 1);
        cap.recordMode(scope, probe.acceptProfile(1, new byte[16], limit - 1), 42);
        pollMode(cap, probe, limit - 1);
        cap.recordMode(scope, probe.acceptProfile(1, new byte[16], limit), 43);
        require(!cap.active() && cap.modeScope(limit) == null && cap.text().contains("stop=time_limit\n")
                        && pollAt(cap.text(), limit - 1)[18].equals("42"),
                "in-flight mode read is rejected at the exact capture expiry boundary");
        cap.discard();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, limit, true), "new capture after expiry");
        pollMode(cap, probe, limit);
        cap.stop(limit, End.USER);
        require(pollAt(cap.text(), 0)[18].isEmpty(), "no raw mode survives expiry and restart");
    }

    private static void pollMode(GearFeedback cap, ConfirmedDctSelector probe, long now) {
        cap.poll(now, 0, 0, 12, 1500, 1, null, probe.diagnostic(now, Float.NaN, false, false));
    }

    private static String[] pollAt(String report, long elapsed) {
        String prefix = "poll," + elapsed + ",";
        for (String line : report.split("\n")) {
            if (line.startsWith(prefix)) return line.split(",", -1);
        }
        throw new AssertionError("missing poll at " + elapsed + " ms");
    }

    private static void recordsOrdinaryDrive() {
        GearFeedback cap = new GearFeedback();
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 1000), "drive capture explicitly started while stopped");
        byte[] bytes = sample();
        for (int i = 0; i < 1200; i++) {
            long now = 1000 + 125L * i;
            bytes[19] = (byte) (i < 800 ? 5 : 8);
            bytes[4] = (byte) (i % 2 + 2);
            cap.packet(now, bytes);
            cap.poll(now, 0, 0, 48, 2400, 5);
        }
        require(cap.active(), "capture must remain active more than a minute into a normal drive");
        cap.stop(151_000, End.USER);
        String text = cap.text();
        require(text.contains("gear,100000,41,8,255,2,") && text.contains("poll,100000,0,0,480,2400,5\n"),
                "log moving gear, speed and RPM at shared elapsed times, including after a minute");
        require(text.contains("stop=user\n") && text.contains("duration_ms=150000\n"), "stop after drive freezes the full sample window");
    }

    private static void boundedDriveReport() {
        GearFeedback full = new GearFeedback();
        require(GearFeedback.DURATION_MS == 1_200_000L, "20-minute limit");
        full.start(Transmission.UNSPECIFIED, PRODUCT, BUILD, 0, true);
        byte[] varying = new byte[41];
        java.util.Arrays.fill(varying, (byte) 255);
        PerformanceTelemetry.Metric[] metrics = PerformanceTelemetry.Metric.values();
        float[] values = new float[metrics.length];
        java.util.Arrays.fill(values, -1.0e7f);
        PerformanceTelemetry.Frame expanded = PerformanceTelemetry.Frame.fromValues(metrics, values);
        for (long t = 0; t < GearFeedback.DURATION_MS; t += 25) {
            varying[19] = (byte) (250 + t / 125 % 2);
            full.packet(t, varying);
            full.poll(t, 255, 255, 150, 4000, 12, expanded);
        }
        require(full.active(), "changing callbacks cannot consume the time budget early");
        full.tick(GearFeedback.DURATION_MS);
        String report = full.text();
        require(report.contains("stop=time_limit\npackets=48000\nrows=14400\n") && report.contains("poll,1199750,")
                && report.length() < 2 * 1024 * 1024, "full expanded report stays bounded and retains late polls");
        GearFeedback.Preview preview = new GearFeedback.Preview(report);
        StringBuilder reconstructed = new StringBuilder();
        require(preview.size() > 1, "large report is reviewed in pages");
        for (int i = 0; i < preview.size(); i++) {
            String page = preview.page(i);
            require(page.length() <= 4096 && page.endsWith("\n"), "review page is bounded and breaks at a complete line");
            reconstructed.append(page);
        }
        require(report.contentEquals(reconstructed), "all preview pages preserve the exact report without omitted rows");
        legacyNotices();
        require(!full.start(Transmission.MANUAL, PRODUCT, BUILD, 1_200_005), "keep an unhandled report until discarded");
        full.discard();
        require(full.start(Transmission.MANUAL, PRODUCT, BUILD, 1_200_005), "fresh capture after discard");
        full.stop(1_200_015, End.BACKGROUND);
        require(full.text().contains("rows=0\n") && full.text().contains("stop=background\n"), "background stops; no sample bleed");
    }

    private static void legacyNotices() {
        String prefix = new String(new char[4095]).replace('\0', 'x') + "\n";
        String notice = "# Boost scale unverified, pedal/brake raw, 12V charge not voltage. Engine raw codes are uncalibrated candidates.\n";
        String data = "tester_calibration=tuned\n# Boost scale comparison\npoll,250,0,0\n";
        GearFeedback.Preview preview = new GearFeedback.Preview(prefix + notice + data);
        require(preview.size() == 2 && prefix.equals(preview.displayPage(0)), "unrelated pages unchanged");
        require(preview.displayPage(1).equals("# Boost is estimated, pedal/brake raw, 12V charge not voltage. Engine raw codes are candidates only.\n" + data),
                "legacy gauge notice removed without dropping adjacent notes or samples");
        require(preview.page(1).equals(notice + data), "display cleanup leaves original bytes available");
    }
}

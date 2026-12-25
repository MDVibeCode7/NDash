package one.ndash;

import static one.ndash.NDashSettingsTest.require;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.stream.Stream;

import one.ndash.GearFeedback.End;
import one.ndash.ManualGearCapture.Feed;

final class ManualGearCaptureTest {
    private static final String PRODUCT = "wp_daudioplus_cn7npe_us";
    private static final String MAY = "eng.vmadmin.20260507.105519";
    private static final String SEPTEMBER = "eng.vmadmin.20260903.174430";
    private static final long START = 20_000;
    private static final int APP_BUILD = 34;

    public static void main(String[] args) throws IOException {
        identifiesAnEmptyAdvancedCapture();
        onlyExactProfilesAndPacketShape();
        otherFirmwareRecordsLengthsOnly();
        olderCallbacksKeepTheirReceiptPosition();
        heartbeatFreshnessAndGapsUseRealCallbacks();
        alignsFreshContextWithoutFillingGaps();
        contextIsBoundedWithoutCallbacks();
        limitsClearTheActiveScope();
        pauseTrimsAFullBufferBeforeUiTick();
        sharesOnePrivateReportAndExportsExactBytes();
        requiresFreshStoppedSpeed();
        System.out.println("PASS: 6MT v2 time alignment and freshness, exact B4 gates, five-minute bounds, summaries, and v1/v2 private recovery and USB bytes.");
    }

    private static void identifiesAnEmptyAdvancedCapture() {
        ManualGearCapture log = new ManualGearCapture(START, PRODUCT, MAY, APP_BUILD);
        log.finish(End.USER, START + 40);
        String report = log.report();
        require(report.startsWith("NDash 6MT test v2\napp_version=0.4.12\napp_build=34\n")
                        && report.contains("\ncallbacks=0\n") && report.contains("\nb4_samples=0\n")
                        && report.contains("\nspeed_samples=0\n") && report.contains("\nrpm_samples=0\n")
                        && ManualGearCapture.summary(report).startsWith("No gear callbacks received."),
                "a v2 report identifies the installed build and distinguishes missing capture data");
        ManualGearCapture emptyPacket = new ManualGearCapture(START, PRODUCT, MAY, -1);
        emptyPacket.accept(null, START + 1);
        emptyPacket.finish(End.USER, START + 2);
        require(ManualGearCapture.summary(emptyPacket.report()).startsWith("Gear callbacks had no packet length.")
                        && emptyPacket.report().contains("\napp_build=unknown\n"), "null callbacks are not reported as a packet or a number");
    }

    private static void onlyExactProfilesAndPacketShape() {
        for (String build : new String[]{MAY, SEPTEMBER}) {
            ManualGearCapture log = new ManualGearCapture(START, PRODUCT, build, APP_BUILD);
            requireFeed(log, START, Feed.WAITING, -1);
            byte[] exact = packet(41, 255);
            exact[3] = (byte) 199;
            exact[19] = (byte) 197;
            log.accept(exact, START + 1);
            requireFeed(log, START + 1, Feed.CANDIDATE, 255);
            exact[4] = 0;
            log.accept(exact, START + 2);
            requireFeed(log, START + 2, Feed.CANDIDATE, 0);
            log.accept(null, START + 3);
            requireFeed(log, START + 3, Feed.LENGTH_ONLY, -1);
            log.accept(packet(19, 5), START + 4);
            log.accept(packet(40, 6), START + 5);
            log.accept(packet(42, 1), START + 6);
            log.accept(packet(0, 1), START + 7);
            log.finish(End.USER, START + 8);
            requireFeed(log, START + 8, Feed.ENDED, -1);
            String report = log.report();
            require(report.contains("firmware=" + build + "\n") && report.contains("scope=candidate_b4_unverified\n")
                            && report.contains("callbacks=7\nrows=7\n")
                            && report.endsWith(ManualGearCapture.COLUMNS + "gear,1,41,255,,,,\ngear,2,41,0,,,,\ngear,3,,,,,,\n"
                            + "gear,4,19,,,,,\ngear,5,40,,,,,\ngear,6,42,,,,,\ngear,7,0,,,,,\n")
                            && ManualGearCapture.summary(report).startsWith("2 raw B4 samples · 2 different values observed."),
                    "only one unsigned byte is retained on the exact shape; other data is blank");
        }
    }

    private static void otherFirmwareRecordsLengthsOnly() {
        for (String[] profile : new String[][]{{"wp_daudioplus_cn7npe_ca", MAY}, {PRODUCT + "x", SEPTEMBER},
                {null, MAY}, {PRODUCT, SEPTEMBER.toUpperCase(Locale.ROOT)}, {PRODUCT, " " + MAY},
                {PRODUCT, "eng.vmadmin.20260507.105520"}, {PRODUCT, MAY + "\nVIN=not-metadata"}}) {
            ManualGearCapture log = new ManualGearCapture(START, profile[0], profile[1], APP_BUILD);
            requireFeed(log, START, Feed.UNSUPPORTED, -1);
            log.accept(packet(41, 31), START + 10);
            requireFeed(log, START + 11, Feed.UNSUPPORTED, -1);
            log.poll(START + 11, 19.6f, START + 11, 1580, START + 10);
            log.finish(End.USER, START + 20);
            String report = log.report();
            require(report.contains("scope=length_only\n") && !report.contains("VIN=")
                            && report.endsWith(ManualGearCapture.COLUMNS + "gear,10,41,,,,,\npoll,11,,,196,0,1580,1\n")
                            && ManualGearCapture.summary(report).startsWith("Length-only gear data; no raw B4 samples."),
                    "never normalize a profile into a match or record packet content off-profile");
        }
    }

    private static void olderCallbacksKeepTheirReceiptPosition() {
        ManualGearCapture log = new ManualGearCapture(START, PRODUCT, MAY, APP_BUILD);
        log.accept(packet(41, 0), START + 400);
        log.accept(packet(40, 99), START + 350);
        log.accept(null, START + 300);
        log.accept(null, START + 310);
        log.accept(packet(41, 7), START + 200);
        log.accept(packet(41, 0), START + 410);
        requireFeed(log, START + 410, Feed.CANDIDATE, 0);
        log.accept(null, START + 500);
        log.accept(packet(41, 8), START + 450);
        requireFeed(log, START + 500, Feed.LENGTH_ONLY, -1);
        log.finish(End.USER, START + 550);
        String report = log.report();
        require(report.contains("\ncallbacks=8\nrows=6\ngear_rows=6\npoll_rows=0\nlength_samples=4\nb4_samples=3\nb4_distinct=3\n")
                        && report.endsWith(ManualGearCapture.COLUMNS + "gear,200,41,7,,,,\ngear,300,,,,,,\ngear,350,40,,,,,\n"
                        + "gear,400,41,0,,,,\ngear,450,41,8,,,,\ngear,500,,,,,,\n"),
                "count every in-window callback including duplicate and malformed observations, but emit distinct rows in receipt order");
    }

    private static void heartbeatFreshnessAndGapsUseRealCallbacks() {
        ManualGearCapture log = new ManualGearCapture(START, PRODUCT, SEPTEMBER, APP_BUILD);
        byte[] same = packet(41, 3);
        log.accept(same, START + 10);
        log.accept(same, START + 40);
        log.accept(same, START + 1009);
        log.accept(same, START + 1010);
        log.accept(packet(41, 4), START + 1011);
        requireFeed(log, START + 1010, Feed.STALE, -1); // Latest callback is in the future of this snapshot.
        requireFeed(log, START + 2211, Feed.CANDIDATE, 4);
        requireFeed(log, START + 2212, Feed.STALE, -1);
        log.accept(packet(42, 4), START + 2500);
        requireFeed(log, START + 2500, Feed.LENGTH_ONLY, -1);
        log.accept(packet(41, 5), START + 2500);
        log.accept(packet(41, 99), START + 2400);
        requireFeed(log, START + 2501, Feed.CANDIDATE, 5);
        log.finish(End.BACKGROUND, START + 2800);
        String report = log.report();
        log.accept(packet(41, 7), START + 2900);
        require(report.equals(log.report())
                        && report.contains("duration_ms=2800\nstop=background\ncallbacks=8\nrows=6\n")
                        && report.endsWith(ManualGearCapture.COLUMNS + "gear,10,41,3,,,,\ngear,1010,41,3,,,,\n"
                        + "gear,1011,41,4,,,,\ngear,2400,41,99,,,,\ngear,2500,42,,,,,\ngear,2500,41,5,,,,\n"),
                "log changes and actual heartbeat arrivals in receipt order, with no synthetic gap or reordered same-tick samples");
    }

    private static void alignsFreshContextWithoutFillingGaps() {
        ManualGearCapture log = new ManualGearCapture(START, PRODUCT, MAY, APP_BUILD);
        log.poll(START, 66, START, 6666, START);
        log.poll(START + 1, 66, START, 6666, START - 1);
        log.poll(START + 251, 23.4f, START + 225, 2400, START + 249);
        log.poll(START + 500, 66, START + 500, 6666, START + 500);
        log.poll(START + 501, 66, START + 502, 6666, START + 1);
        log.poll(START + 751, 0, START + 751, 0, START + 751);
        log.poll(START + 499, 66, START + 499, 6666, START + 499);
        log.poll(START + 1001, Float.POSITIVE_INFINITY, START + 1001, 10001, START + 1001);
        log.poll(START + 1251, -1, START + 1251, 3500, START + 752);
        log.accept(packet(41, 0), START + 150);
        log.accept(packet(41, 0), START + 1251);
        require(log.elapsedSeconds(START + 999) == 0 && log.elapsedSeconds(START + 1251) == 1, "badge uses the same elapsed clock");
        log.finish(End.USER, START + 1300);
        String report = log.report();
        require(report.endsWith(ManualGearCapture.COLUMNS + "poll,1,,,,,,\ngear,150,41,0,,,,\npoll,251,,,234,26,2400,2\n"
                        + "poll,501,,,,,,\npoll,751,,,0,0,0,0\npoll,1001,,,,,,\ngear,1251,41,0,,,,\npoll,1251,,,,,3500,499\n")
                        && report.contains("\ngear_rows=2\npoll_rows=6\nlength_samples=2\nb4_samples=2\nb4_distinct=1\nspeed_samples=2\nrpm_samples=3\n")
                        && ManualGearCapture.summary(report).equals("2 raw B4 samples · one value observed.\nCallbacks: 2 · Speed rows: 2 · RPM rows: 3"),
                "each lane is merged in order with independent ages and valid zeroes, not stale, pre-consent or future samples");
    }

    private static void contextIsBoundedWithoutCallbacks() {
        GearFeedback cap = new GearFeedback();
        require(cap.startManualTest(PRODUCT, MAY, START, APP_BUILD), "start bounded v2 context capture");
        for (int i = 1; i < ManualGearCapture.DURATION_MS; i += ManualGearCapture.POLL_MS) {
            cap.pollManual(START + i, 39, START + i, 2000, START + i);
            cap.pollManual(START + i + 1, 6, START + i, 600, START + i);
        }
        cap.pollManual(START + ManualGearCapture.DURATION_MS, 99, START, 9000, START);
        cap.tick(START + ManualGearCapture.DURATION_MS);
        String report = cap.text();
        require(!cap.active() && report.contains("stop=time_limit\ncallbacks=0\nrows=1200\ngear_rows=0\npoll_rows=1200\n")
                        && report.endsWith("poll,299751,,,390,0,2000,0\n")
                        && ManualGearCapture.summary(report).equals("No gear callbacks received.\nCallbacks: 0 · Speed rows: 1200 · RPM rows: 1200"),
                "a context-only capture reaches the hard deadline without fake gear rows or extra polls");
    }

    private static void limitsClearTheActiveScope() {
        GearFeedback cap = new GearFeedback();
        require(cap.startManualTest(PRODUCT, SEPTEMBER, START, APP_BUILD), "start callback-cap capture");
        int limit = ManualGearCapture.CALLBACK_LIMIT;
        byte[] same = packet(41, 0);
        for (int i = 1; i <= limit; i++) cap.packet(START + i, same);
        cap.packet(START + limit + 1, packet(41, 99));
        cap.tick(START + limit);
        require(cap.active() && cap.text() == null, "a UI tick that ties the full buffer defers its finalization");
        cap.tick(START + limit + 1);
        require(!cap.active() && cap.manualTestSnapshot(START + limit + 1) == null
                        && cap.text().contains("stop=row_limit\ncallbacks=8192\nrows=9\n")
                        && cap.text().endsWith("gear,8001,41,0,,,,\n"),
                "the UI ends a full buffer without counting overflow or emitting rows for every callback");
        cap.discard();
        long next = START + limit + 2;
        require(cap.startManualTest(PRODUCT, SEPTEMBER, next, APP_BUILD), "start empty timed capture after discard");
        require(cap.manualTestSnapshot(next).feed == Feed.WAITING, "no observation carries across replacement");
        cap.tick(next + 300_000);
        cap.packet(next + 300_000, packet(41, 99));
        require(!cap.active() && cap.manualTestSnapshot(next + 300_000) == null
                        && cap.text().contains("duration_ms=300000\nstop=time_limit\ncallbacks=0\nrows=0\n"),
                "foreground tick ends an empty scope at five minutes, even without any callbacks");
    }

    private static void pauseTrimsAFullBufferBeforeUiTick() {
        GearFeedback cap = new GearFeedback();
        require(cap.startManualTest(PRODUCT, MAY, START, APP_BUILD), "start a manual buffer cutoff capture");
        byte[] same = packet(41, 0);
        for (int i = 1; i < ManualGearCapture.CALLBACK_LIMIT; i++) cap.packet(START + 1, same);
        long pause = START + 200;
        cap.packet(pause, packet(41, 99));
        require(cap.active() && cap.text() == null, "a full buffer cannot finalize on the receipt thread before pause");
        cap.sealManualTest(pause);
        cap.stop(pause, End.BACKGROUND);
        require(cap.text().contains("\nduration_ms=200\nstop=background\ncallbacks=8191\nrows=1\n")
                        && cap.text().endsWith(ManualGearCapture.COLUMNS + "gear,1,41,0,,,,\n"),
                "pause cuts an already full buffer without counting the speculative same-tick receipt");
    }

    private static void requiresFreshStoppedSpeed() {
        require(GearFeedback.manualTestStopped(0, START, START + 499) && GearFeedback.manualTestStopped(0.5f, START, START),
                "use a fresh stopped-speed observation without selector or Park");
        require(!GearFeedback.manualTestStopped(0, START, START + 500) && !GearFeedback.manualTestStopped(0, START + 1, START)
                        && !GearFeedback.manualTestStopped(0, -1, START) && !GearFeedback.manualTestStopped(Float.NaN, START, START)
                        && !GearFeedback.manualTestStopped(Float.POSITIVE_INFINITY, START, START)
                        && !GearFeedback.manualTestStopped(-1, START, START) && !GearFeedback.manualTestStopped(0.501f, START, START),
                "unavailable, future, expired or moving factory speed must not allow the manual test");
    }

    private static void requireFeed(ManualGearCapture log, long now, Feed feed, int code) {
        ManualGearCapture.Snapshot snap = log.snapshot(now);
        require(snap.feed == feed && snap.rawCode == code, "expected " + feed + " with raw code " + code + ", got " + snap.feed);
    }

    private static void sharesOnePrivateReportAndExportsExactBytes() throws IOException {
        Path scratch = Files.createTempDirectory(Paths.get("build").toRealPath(), "6mt-report-");
        try {
            Path privateFiles = Files.createDirectory(scratch.resolve("private"));
            GearReportStore store = new GearReportStore(privateFiles.toFile());
            GearFeedback cap = new GearFeedback();
            require(cap.startManualTest(PRODUCT, SEPTEMBER, START, APP_BUILD), "start consented 6MT report");
            for (int i = 1; i <= 800; i++) cap.packet(START + i, packet(41, i % 2 == 0 ? 0 : 255));
            cap.stop(START + 810, GearFeedback.End.USER);
            String report = cap.text();
            store.save(report);
            GearReportStore reopened = new GearReportStore(privateFiles.toFile());
            GearFeedback recovered = new GearFeedback();
            recovered.restore(reopened.load());
            require(report.equals(recovered.text()) && !recovered.active() && recovered.manualTestSnapshot(START + 811) == null
                            && !recovered.startManualTest(PRODUCT, SEPTEMBER, START + 811, APP_BUILD),
                    "a fresh instance recovers the same completed text, not a live scope");
            GearFeedback.Preview review = new GearFeedback.Preview(recovered.text());
            StringBuilder reviewed = new StringBuilder();
            require(review.size() > 1, "6MT can reuse bounded pages");
            for (int i = 0; i < review.size(); i++) {
                require(review.page(i).endsWith("\n") && review.page(i).length() <= 4096, "pages end on a complete line");
                reviewed.append(review.page(i));
            }
            require(report.contentEquals(reviewed), "review uses the entire immutable report");

            String legacy = "NDash gear feedback v1\napp_version=0.4.0\n# poll,elapsed_ms\n";
            try {
                reopened.save(legacy);
                throw new AssertionError("ordinary and 6MT reports must not occupy separate slots");
            } catch (IOException locked) {
                require(report.equals(reopened.load()), "cannot replace the previously consented report");
            }

            Path usbRoot = Files.createDirectory(scratch.resolve("usb0"));
            Path mounts = scratch.resolve("mountinfo");
            String mount = "80 5 8:1 / " + usbRoot.toString().replace(" ", "\\040") + " rw - vfat /dev/block/vold/8:1 rw\n";
            Files.write(mounts, mount.getBytes(StandardCharsets.UTF_8));
            GearUsbExport usb = new GearUsbExport(scratch.toFile(), mounts.toFile(), "one.ndash");
            String path = usb.saveReport(recovered.text(), () -> null, () -> {});
            require(path.matches("NDash-6MT-test-[^/]+\\.txt"), "USB filename identifies the distinct 6MT schema");
            require(Arrays.equals(Files.readAllBytes(usbRoot.resolve(path)), report.getBytes(StandardCharsets.UTF_8)),
                    "USB bytes match the recovered review exactly");

            Path appUsb = Files.createDirectories(usbRoot.resolve("Android/data/one.ndash/files"));
            Files.setPosixFilePermissions(usbRoot, PosixFilePermissions.fromString("r-x------"));
            try {
                if (!Files.isWritable(usbRoot)) {
                    String fallback = usb.saveReport(recovered.text(), () -> new File[]{appUsb.toFile()}, () -> {});
                    require(fallback.startsWith("Android/data/one.ndash/files/NDash-6MT-test-")
                                    && Arrays.equals(Files.readAllBytes(usbRoot.resolve(fallback)), report.getBytes(StandardCharsets.UTF_8)),
                            "protected-root fallback stays on the verified USB mount with the same text and filename family");
                }
            } finally {
                Files.setPosixFilePermissions(usbRoot, PosixFilePermissions.fromString("rwx------"));
            }
            reopened.discard();
            require(store.load() == null && Files.exists(usbRoot.resolve(path)), "discard survives reopen and leaves USB intact");
            String v1 = "NDash 6MT test v1\napp_version=0.4.0\nelapsed_ms,packet_bytes,candidate_b4_raw\n7,41,0\n";
            store.save(v1);
            String recoveredV1 = reopened.load();
            require(v1.equals(recoveredV1) && ManualGearCapture.summary(recoveredV1).startsWith("Earlier 6MT format"),
                    "saved v1 reports can still be reviewed, with an honest legacy summary");
            String legacyName = usb.saveReport(recoveredV1, () -> null, () -> {});
            require(legacyName.startsWith("NDash-6MT-test-") && Files.readAllLines(usbRoot.resolve(legacyName)).get(3).equals("7,41,0"),
                    "saved v1 export keeps the same file family and data");
            reopened.discard();
            store.save(legacy);
            require(legacy.equals(reopened.load()), "same private slot still reads old reports");
        } finally {
            try (Stream<Path> paths = Files.walk(scratch)) {
                for (Path p : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
            }
        }
    }

    private static byte[] packet(int length, int code) {
        byte[] packet = new byte[length];
        if (length > 4) packet[4] = (byte) code;
        return packet;
    }
}

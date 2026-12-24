package one.ndash;

import static one.ndash.NDashSettingsTest.require;

/** A burst, including unknown codes and repeats, can fit between two polling ticks. */
final class AdvancedV2Test {
    private static byte[] packet(int code) {
        byte[] bytes = new byte[41];
        bytes[19] = (byte) code; bytes[38] = 8; bytes[39] = 1;
        if (code == 8) bytes[13] = bytes[14] = 3;
        return bytes;
    }

    private static void rejectedCallback() {
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other", 0);
        ConfirmedDctSelector main = new ConfirmedDctSelector(false);
        DctSelectorPreview preview = new DctSelectorPreview();
        byte[] drive = packet(5);
        main.accept(drive, 1000);
        preview.accept(drive, 1000, preview.parkSnapshot(), 1000);
        a.gear(1000, drive);
        byte[] reverse = packet(7);
        DctSelectorPreview.ParkSnapshot queued = preview.parkSnapshot();
        preview.retireConflict(3); // Agreeing HSCAN D stamped 980 arrives while R is queued.
        main.accept(reverse, 1015);
        require(!preview.accept(reverse, 1015, queued, 1040), "queued R must be rejected");
        a.gear(1015, reverse);
        ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Readout shown = main.dashboardReadout(1490, 3, true, false, mainReceipt);
        require(shown == ConfirmedDctSelector.Readout.DRIVE && preview.sample(1490, 3, previewReceipt) == DctSelectorPreview.Sample.DRIVE,
                "both displayed sources still agree at render");
        require(mainReceipt.forLabel("D") == -1 && previewReceipt.forLabel("D") == 1000,
                "only the original automatic D supplied a qualifying callback");
        a.display(1490, shown, DctSelectorPreview.Sample.OFF, 980, mainReceipt, previewReceipt);
        a.poll(1500, PerformanceTelemetry.vehicleUnavailable(), 980, 3, 0);
        g.stop(1501, GearFeedback.End.USER);
        String row = g.text().split("\npoll,")[1].split("\n")[0];
        require(row.contains(",485,41,") && g.text().contains("\ngear_callbacks=2\n"), "raw R must still be logged");
        require(row.endsWith(",,,,,"), "generation-rejected R renewed expired agreeing D: " + row);
    }

    private static void agreeingDisplay() {
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other", 0);
        PerformanceTelemetry.Frame hscan = PerformanceTelemetry.Frame.fromValues(
                new PerformanceTelemetry.Metric[]{PerformanceTelemetry.Metric.GEAR_SELECTOR}, new float[]{3});
        float legacy = hscan.get(PerformanceTelemetry.Metric.GEAR_SELECTOR);
        ConfirmedDctSelector main = new ConfirmedDctSelector(false);
        ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Readout drive = main.dashboardReadout(685, legacy, true, false, mainReceipt);
        DctSelectorPreview.Sample off = DctSelectorPreview.Sample.OFF;
        byte[] packet = packet(5);
        DctSelectorPreview preview = new DctSelectorPreview();
        preview.accept(packet, 674, preview.parkSnapshot(), 674);
        require(drive == ConfirmedDctSelector.Readout.DRIVE && preview.sample(685, legacy, previewReceipt) == DctSelectorPreview.Sample.DRIVE,
                "fixture must supply two agreeing Drive readings");
        a.gear(674, packet);
        // The agreeing automatic D was merged into the main label; HSCAN alone is too old.
        a.display(685, drive, off, 100, mainReceipt, previewReceipt);
        a.poll(700, hscan, 100, 3, 0);
        require(preview.sample(1160, legacy, previewReceipt) == DctSelectorPreview.Sample.DRIVE, "D before expiry");
        a.display(1160, drive, off, 100, mainReceipt, previewReceipt);
        a.poll(1174, hscan, 100, 3, 0); // A redraw cannot renew the original 674 ms receipt.
        preview.stop();
        byte[] unrelated = new byte[41];
        main.accept(unrelated, 1410);
        a.gear(1410, unrelated);
        a.display(1420, main.dashboardReadout(1420, legacy, true, false, mainReceipt),
                preview.sample(1420, legacy, previewReceipt), 100, mainReceipt, previewReceipt);
        a.poll(1430, hscan, 100, 3, 0); // An unrelated packet cannot refresh a stale HSCAN label.
        preview.accept(packet, 1510, preview.parkSnapshot(), 1510);
        a.gear(1510, packet);
        require(preview.sample(1990, legacy, previewReceipt) == DctSelectorPreview.Sample.DRIVE, "second D");
        a.display(1990, drive, off, 1980, mainReceipt, previewReceipt);
        a.poll(2010, hscan, 1980, 3, 0); // HSCAN is now the newer of two agreeing sources.
        g.stop(2020, GearFeedback.End.USER);
        String[] rows = g.text().split("\npoll,");
        require(rows.length == 5 && rows[1].split("\n")[0].endsWith(",15,D,D,,main"), "missing fresh agreeing DCT");
        require(rows[2].split("\n")[0].endsWith(",,,,,"), "redraw renewed gear receipt");
        require(rows[3].split("\n")[0].endsWith(",,,,,"), "nonmatching packet used as evidence");
        require(rows[4].split("\n")[0].endsWith(",20,D,D,,main"), "lost fresher HSCAN evidence");
    }

    private static void confirmedDisplay() {
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "wp_daudioplus_cn7npe_ca", 0);
        ConfirmedDctSelector main = new ConfirmedDctSelector(true);
        ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
        DctSelectorPreview preview = new DctSelectorPreview();
        DctSelectorPreview.Sample off = DctSelectorPreview.Sample.OFF;
        PerformanceTelemetry.Frame blank = PerformanceTelemetry.vehicleUnavailable();
        byte[] profile = new byte[16];
        profile[12] = profile[13] = profile[14] = profile[15] = 1;
        main.acceptProfile(1, profile, 50);
        byte[] drive = packet(5); drive[38] = 0; // Confirmed range only, no automatic detection.
        main.accept(drive, 700); a.gear(700, drive);
        a.display(710, main.dashboardReadout(710, 3, true, false, mainReceipt), off, 100, mainReceipt, previewReceipt);
        a.poll(720, blank, 100, 3, 0);

        byte[] target = packet(8);
        main.accept(target, 1000); a.gear(1000, target);
        preview.accept(target, 1000, preview.parkSnapshot(), 1000);
        DctSelectorPreview.ParkSnapshot queued = preview.parkSnapshot();
        preview.retireConflict(3);
        byte[] reverse = packet(7);
        main.accept(reverse, 1015); a.gear(1015, reverse);
        require(!preview.accept(reverse, 1015, queued, 1040), "R rejected only by preview");
        // A missing poll now leaves the confirmed R underneath the still-visible automatic M3.
        ConfirmedDctSelector.Readout hidden = main.dashboardReadout(1490, Float.NaN, false, false, mainReceipt);
        DctSelectorPreview.Sample shown = preview.sample(1490, Float.NaN, previewReceipt);
        require(hidden == ConfirmedDctSelector.Readout.REVERSE && shown == DctSelectorPreview.Sample.M3, "different sources");
        a.display(1490, hidden, shown, -1, mainReceipt, previewReceipt);
        a.poll(1500, blank, -1, Float.NaN, Float.NaN);

        preview.stop();
        preview.sample(1750, Float.NaN, previewReceipt);
        main.accept(target, 1750); a.gear(1750, target);
        a.display(1760, main.dashboardReadout(1760, 3, true, false, mainReceipt), off, -1, mainReceipt, previewReceipt);
        a.poll(1768, blank, 1758, 3, 0);
        ConfirmedDctSelector.Readout sampled = main.dashboardReadout(2240, 3, true, false, mainReceipt);
        main.accept(reverse, 2240); a.gear(2240, reverse); // Same tick, between sampling and recording.
        require(mainReceipt.forLabel("M3") == 1750 && mainReceipt.forLabel("R") == -1, "sampled target changed");
        a.display(2240, sampled, off, -1, mainReceipt, previewReceipt);
        a.poll(2250, blank, 2239, 3, 0);

        byte[] invalid = packet(255);
        main.accept(invalid, 2730); a.gear(2730, invalid);
        a.display(2740, main.dashboardReadout(2740, 0, true, true, mainReceipt), off, 2250, mainReceipt, previewReceipt);
        a.poll(2750, blank, 2749, 0, 1); // New Park poll, but the original display had only the older poll.
        g.stop(2751, GearFeedback.End.USER);
        String[] rows = g.text().split("\npoll,");
        require(rows.length == 6 && rows[1].split("\n")[0].endsWith(",10,D,D,,main"), "lost confirmed Drive");
        require(rows[2].split("\n")[0].endsWith(",,,,,"), "hidden confirmed R renewed automatic M3");
        require(rows[3].split("\n")[0].endsWith(",8,M3,M,3,main"), "lost confirmed target");
        require(rows[4].split("\n")[0].endsWith(",,,,,"), "later callback renewed sampled main target");
        require(rows[5].split("\n")[0].endsWith(",,,,,"), "unrelated callback renewed Park fallback");
    }

    private static void modeReceiptOrder() {
        GearFeedback g = new GearFeedback();
        AdvancedLogTest.start(g, "other", 90);
        GearFeedback.ModeScope old = g.modeScope(95);
        g.discard();
        AdvancedLogTest.start(g, "other", 100);
        GearFeedback.ModeScope scope = g.modeScope(100);
        ConfirmedDctSelector.ProfileEvent profile = ConfirmedDctSelector.modeOnly(1, new byte[16], 130);
        g.recordModeNs(scope, profile, 4, 100_999_999L); // Tied with the consent millisecond.
        g.recordModeNs(old, profile, 4, 128_000_000L);
        g.recordModeNs(scope, null, 4, 128_000_001L);
        g.recordModeNs(scope, profile, 0, 121_000_100L);
        g.recordModeNs(scope, profile, 1, 121_999_998L);
        g.recordModeNs(scope, profile, 1, 121_999_999L); // Same code, distinct receipt.
        g.recordModeNs(scope, profile, 4, 121_999_999L); // Identical timestamp is not newer.
        g.recordModeNs(scope, profile, 2, 121_000_101L); // Earlier callback lost the session lock.
        g.pollAdvanced(132, PerformanceTelemetry.vehicleUnavailable(), -1, Float.NaN, Float.NaN);
        g.stop(140, GearFeedback.End.USER);
        String report = g.text();
        require(report.contains("\nmode_events=3\nmode_last_raw=1\nmode_last_elapsed_ms=21\n"), "mode scope or ordering");
        require(report.contains("\nmode,21,0,NORMAL\nmode,21,1,SPORT\nmode,21,1,SPORT\n# poll,"), "same-ms history");
        require(report.split("\npoll,")[1].split("\n")[0].endsWith(",11,1,,,,,"), "poll lost newest receipt or age");
    }

    public static void main(String[] args) throws Exception {
        rejectedCallback();
        agreeingDisplay();
        confirmedDisplay();
        modeReceiptOrder();
        GearFeedback g = new GearFeedback();
        AdvancedLog a = AdvancedLogTest.start(g, "other", 100);
        a.mode(100, 4);
        a.mode(121, 0);
        a.mode(121, 1);
        a.mode(122, 15);
        a.mode(130, 2);
        a.mode(131, 255);
        a.mode(131, 255);
        a.mode(116, 13);
        a.seal();
        a.mode(132, 13);
        g.stop(150, GearFeedback.End.USER);
        String s = g.text();
        require(s.startsWith("NDash Advanced Log v9\n") && s.contains("\nmode_events=6\n"), "missing V2 history");
        require(s.contains("\nmode,21,0,NORMAL\nmode,21,1,SPORT\nmode,22,15,UNKNOWN\n"
                + "mode,30,2,ECO\nmode,31,255,UNKNOWN\nmode,31,255,UNKNOWN\n"), "lost event between polls");
        require(!s.contains(",13,CUSTOM_2") && AdvancedLog.complete(s), "consent or seal");
        require(AdvancedLog.history(s).contains("Unknown   ·   Code 15"), "unknown receipt labelled");
        require(AdvancedLog.COLUMNS.endsWith(",display_age_ms,display_label,display_selector,display_target,display_source"), "no dashboard evidence columns");
        String v1 = AdvancedLog.V1_HEADER + "app_version=old\n" + AdvancedLog.V1_COLUMNS + "\n# end advanced v1\n";
        require(AdvancedLog.complete(v1) && AdvancedLog.history(v1).isEmpty(), "legacy V1 must reopen");
        require(!AdvancedLog.complete(v1.replace("end advanced v1", "end advanced v2")), "mixed report");
        require(!AdvancedLog.complete(s.substring(0, s.length()-2)), "truncated log");
        require(!AdvancedLog.complete(s.replace(AdvancedLog.COLUMNS, AdvancedLog.V1_COLUMNS)), "wrong columns");
        g.discard();
        a = AdvancedLogTest.start(g, "other", 100);
        PerformanceTelemetry.Frame blank = PerformanceTelemetry.vehicleUnavailable();
        ConfirmedDctSelector.Readout none = ConfirmedDctSelector.Readout.UNAVAILABLE;
        DctSelectorPreview.Sample off = DctSelectorPreview.Sample.OFF;
        ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
        ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
        DctSelectorPreview preview = new DctSelectorPreview();
        byte[] packet = packet(8);
        preview.accept(packet, 100, preview.parkSnapshot(), 100); // Tied with consent; not evidence.
        a.display(105, none, preview.sample(105, Float.NaN, previewReceipt), -1, mainReceipt, previewReceipt);
        a.poll(106, blank, -1, Float.NaN, Float.NaN);
        preview.accept(packet, 350, preview.parkSnapshot(), 350);
        a.gear(350, packet);
        a.display(360, none, preview.sample(360, Float.NaN, previewReceipt), -1, mainReceipt, previewReceipt);
        a.poll(370, blank, -1, Float.NaN, Float.NaN);
        byte[] invalid = packet(8); invalid[13] = 2;
        preview.accept(invalid, 632, preview.parkSnapshot(), 632);
        a.gear(632, invalid);
        a.display(640, ConfirmedDctSelector.Readout.DRIVE, preview.sample(640, 3, previewReceipt), 638, mainReceipt, previewReceipt);
        a.poll(642, blank, 638, 3, 0);
        preview.stop();
        a.display(910, ConfirmedDctSelector.Readout.DRIVE, preview.sample(910, 3, previewReceipt), 902, mainReceipt, previewReceipt);
        a.poll(918, blank, 902, 3, 0);
        byte[] drive = packet(5);
        preview.accept(drive, 1180, preview.parkSnapshot(), 1180);
        a.gear(1180, drive);
        a.display(1200, none, preview.sample(1200, Float.NaN, previewReceipt), -1, mainReceipt, previewReceipt);
        a.poll(1210, blank, -1, Float.NaN, Float.NaN);
        a.poll(1681, blank, -1, Float.NaN, Float.NaN);
        previewReceipt.clear();
        a.display(1960, ConfirmedDctSelector.Readout.PARK, off, 1950, mainReceipt, previewReceipt);
        a.poll(1970, blank, 1950, 0, 0);
        a.display(2230, ConfirmedDctSelector.Readout.PARK, off, 2229, mainReceipt, previewReceipt);
        a.poll(2240, blank, 2229, 0, 1);
        a.hideDisplay(); a.poll(2495,blank,2494,0,1);
        g.stop(2500,GearFeedback.End.USER);
        String[] rows = g.text().split("\npoll,");
        String[] tails = {"", ",,,,,", ",10,M3,M,3,automatic", ",,,,,", ",8,D,D,,main", ",10,D,D,,automatic", ",,,,,", ",,,,,", ",10,P,P,,main", ",,,,,"};
        require(rows.length==tails.length && g.text().contains("\ndisplay_rows=4\n"),"display count");
        for (int i=1; i<rows.length; i++) {
            String line = rows[i].split("\n")[0];
            String[] fields = line.split(",", -1);
            require(line.endsWith(tails[i]) && fields.length == AdvancedLog.COLUMNS.substring(7).split(",").length, line);
            for(int j=23; j<=26; j++) require(fields[j].isEmpty(), "unmatched candidate: " + line);
        }
        g.discard();
        a = AdvancedLogTest.start(g, "other", 0);
        GearFeedback.ModeScope scope = g.modeScope(1);
        preview.stop();
        for(int at=1;at<AdvancedLog.LIMIT_MS;at+=250) {
            preview.accept(packet, at, preview.parkSnapshot(), at);
            a.gear(at,packet); a.display(at,none,preview.sample(at, Float.NaN, previewReceipt),-1,mainReceipt,previewReceipt);
            g.pollAdvanced(at,blank,-1,Float.NaN,Float.NaN);
        }
        for(int i=0; i<=AdvancedLog.MODE_LIMIT; i++) {
            long at = 599800 + i / 100;
            g.recordMode(scope, ConfirmedDctSelector.modeOnly(1,new byte[16],at),13,at);
        }
        g.tick(599999);
        String full = g.text();
        require(!g.active() && full.contains("\nstop=row_limit\n") && full.contains("\nrows=2400\n")
                && full.split("\nmode,", -1).length-1 == AdvancedLog.MODE_LIMIT && AdvancedLog.complete(full), "bounded history");
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory(java.nio.file.Paths.get("build").toRealPath(),"v2-");
        GearReportStore store = new GearReportStore(dir.toFile());
        try {
            for (String text : new String[]{v1,full}) {
                store.save(text);
                require(text.equals(new GearReportStore(dir.toFile()).load()), "private roundtrip");
                store.discard();
            }
        } finally { store.discard(); java.nio.file.Files.delete(dir); }
        System.out.println("PASS: V2 burst events, selector receipts and rejected callbacks, display precedence and ages, raw gating, bounded history and V1/V2 recovery.");
    }
}

package one.ndash;

import static one.ndash.NDashSettingsTest.require;
import one.ndash.GearFeedback.End;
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

    public static void main(String[] args) {
        recordsOrdinaryDrive();
        GearFeedback cap = new GearFeedback();
        cap.packet(0, sample());
        cap.poll(5, 0, 1, 0, 700, 1);
        require(!cap.active() && cap.text() == null, "never record or export before consent");
        require(cap.start(Transmission.DCT, PRODUCT, BUILD, 1000), "explicit DCT consent");
        require(!cap.start(Transmission.MANUAL, PRODUCT, BUILD, 1000), "cannot silently replace an active capture");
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
        require(report.startsWith("NDash gear feedback v1\napp_version=0.3.2\n") && report.contains("transmission=dct\n")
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
                && cells.length == 18 && cells[7].equals("11250") && cells[8].equals("90000") && cells[17].equals("83000")
                && java.util.Arrays.stream(cells, 9, 17).allMatch(String::isEmpty),
                "explicit expanded mode includes allowlisted values and leaves unobserved channels blank");
        require(!report.contains("boost_psi_x1000"), "standard capture excludes expanded fields");
        GearFeedback shortForm = new GearFeedback();
        shortForm.start(Transmission.MANUAL, PRODUCT, BUILD, 500);
        byte[] shortPacket = java.util.Arrays.copyOf(sample(), 19);
        shortPacket[3] = 6;
        shortPacket[4] = 3;
        shortForm.packet(510, shortPacket);
        shortForm.stop(520, End.USER);
        require(shortForm.text().contains("gear,10,19,6,255,3,1,1,2,4,5,6,7,,,,\n"),
                "trace the stock 19-byte manual inputs at the shorter layout's offsets, without inventing flags or temperature");
        System.out.println("PASS: opt-in, safe firmware metadata, minimized fields, stale/no-data, stop, expiry, cap and discard.");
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
        require(preview.size() > 1 && !GearFeedback.canShare(report), "large report uses pages and stays out of the share Intent");
        for (int i = 0; i < preview.size(); i++) {
            String page = preview.page(i);
            require(page.length() <= 4096 && page.endsWith("\n"), "review page is bounded and breaks at a complete line");
            reconstructed.append(page);
        }
        require(report.contentEquals(reconstructed), "all preview pages preserve the exact report without omitted rows");
        require(!full.start(Transmission.MANUAL, PRODUCT, BUILD, 1_200_005), "keep an unhandled report until discarded");
        full.discard();
        require(full.start(Transmission.MANUAL, PRODUCT, BUILD, 1_200_005), "fresh capture after discard");
        full.stop(1_200_015, End.BACKGROUND);
        require(full.text().contains("rows=0\n") && full.text().contains("stop=background\n"), "background stops; no sample bleed");
    }
}

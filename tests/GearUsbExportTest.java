package one.ndash;

import static one.ndash.NDashSettingsTest.require;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

final class GearUsbExportTest {
    private static final String REPORT = "NDash gear feedback v1\nrows=1\n"
            + "# poll,elapsed_ms,hscan_selector_raw,park_raw,speed_kmh_x10,rpm,rpm_age_ms\npoll,200,0,0,480,2400,5\n";
    private static final GearUsbExport.SaveGuard PARKED = () -> {};
    private static final String STANDARD = "one.ndash", PREVIEW = "one.ndash.octanepreview";

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createTempDirectory(Paths.get("build").toRealPath(), "usb-fixture-");
        try {
            Path port0 = Files.createDirectory(scratch.resolve("usb0"));
            Path port1 = Files.createDirectory(scratch.resolve("usb1"));
            Path table = scratch.resolve("mountinfo");
            GearUsbExport usb = new GearUsbExport(scratch.toFile(), table.toFile(), STANDARD);
            for (String invalid : new String[]{null, "../one.ndash", "one.ndash/files", "one..ndash", "one.ndash."}) {
                try {
                    new GearUsbExport(scratch.toFile(), table.toFile(), invalid);
                    throw new AssertionError("invalid package identifier accepted");
                } catch (IllegalArgumentException expected) {
                    require("Invalid Android package name".equals(expected.getMessage()), "reject unsafe USB folder identity");
                }
            }
            write(table, mount(port0, 90, "rw", "vfat"));
            try { usb.saveReport(REPORT, () -> null, null); throw new AssertionError("legacy report must require a lease"); }
            catch (GearUsbExport.Unavailable expected) { require(port0.toFile().list().length == 0, "no unguarded legacy file"); }
            String first = usb.saveReport(REPORT, () -> null, PARKED);
            String second = usb.saveReport(REPORT + "# second\n", () -> null, PARKED);
            require(first.matches("NDash-gear-feedback-[^/]+\\.txt") && !first.equals(second), "save new USB names, never overwrite");
            require(Arrays.equals(Files.readAllBytes(port0.resolve(first)), REPORT.getBytes(StandardCharsets.UTF_8)), "read back exact report bytes");
            require(new String(Files.readAllBytes(port0.resolve(second)), StandardCharsets.UTF_8).equals(REPORT + "# second\n"), "full second report");
            require(port0.toFile().list().length == 2 && port1.toFile().list().length == 0, "only the two selected outputs exist");

            SessionLog.Data drive = new SessionLog.Data();
            PerformanceTelemetry.Frame sample = PerformanceTelemetry.vehicleUnavailable();
            for (int i = 0; i < 10_000; i++) drive.add(new SessionLog.Sample(i * SessionLog.SAMPLE_MS, sample));
            ByteArrayOutputStream csv = new ByteArrayOutputStream();
            SessionLog.exportCsv(drive, csv);
            require(csv.size() > 8192, "CSV spans readback buffers");
            String csvA = usb.saveCsv("NDash-drive-1700000000000.csv", drive, () -> null);
            String csvB = usb.saveCsv("NDash-drive-1700000000000.csv", drive, () -> null);
            require(csvA.startsWith("NDash-drive-1700000000000-") && csvA.endsWith(".csv") && !csvA.equals(csvB),
                    "multiple CSV exports use distinct safe filenames");
            require(Arrays.equals(Files.readAllBytes(port0.resolve(csvA)), csv.toByteArray())
                    && Arrays.equals(Files.readAllBytes(port0.resolve(csvB)), csv.toByteArray()), "full long CSV matches on both exports");
            try { usb.saveCsv("../outside.csv", drive, () -> null); throw new AssertionError("unsafe CSV destination accepted"); }
            catch (IOException rejected) { require(rejected.getMessage().equals("Invalid CSV filename"), "invalid CSV name rejected before write"); }
            Files.delete(port0.resolve(csvA));
            Files.delete(port0.resolve(csvB));

            write(table, mount(scratch, 14, "rw", "vfat"));
            refuses(usb, "never write into an unmounted usb directory");
            write(table, mount(port0, 90, "ro", "vfat"));
            refuses(usb, "reject read-only media");
            write(table, mount(port0, 90, "rw", "tmpfs"));
            refuses(usb, "a tmpfs placeholder is not removable storage");
            write(table, mount(port0, 90, "rw", "vfat") + mount(port1, 91, "rw", "exfat"));
            refuses(usb, "do not choose silently among multiple drives");
            write(table, mount(port0, 90, "rw", "vfat") + mount(port0, 91, "ro", "tmpfs"));
            refuses(usb, "a stacked mount is ambiguous");
            Path link = Files.createSymbolicLink(scratch.resolve("usb2"), port1);
            write(table, mount(link, 92, "rw", "vfat"));
            refuses(usb, "do not follow a removable path symlink to an unrelated location");
            require(port0.toFile().list().length == 2 && port1.toFile().list().length == 0, "refusals did not write to either directory");

            int[] mountsRead = {0};
            GearUsbExport removed = new GearUsbExport(scratch.toFile(), () -> new BufferedReader(new StringReader(
                    ++mountsRead[0] == 1 ? mount(port1, 91, "rw", "vfat") : "")), STANDARD);
            refuses(removed, "removed before copy must not write to the bare directory");
            require(port1.toFile().list().length == 0, "unplug leaves no internal copy at the USB mount path");

            Path spaced = Files.createDirectory(scratch.resolve("Mount Fixture"));
            Path spacedPort = Files.createDirectory(spaced.resolve("usb0"));
            write(table, mount(spacedPort, 97, "rw", "vfat"));
            String onEscapedPath = new GearUsbExport(spaced.toFile(), table.toFile(), STANDARD).saveReport(REPORT, () -> null, PARKED);
            require(Arrays.equals(Files.readAllBytes(spacedPort.resolve(onEscapedPath)), REPORT.getBytes(StandardCharsets.UTF_8)),
                    "match kernel-escaped mount paths; tests also run from a source folder with spaces");

            write(table, mount(port1, 91, "rw", "vfat"));
            Path scoped = Files.createDirectories(port1.resolve("Android/data/one.ndash/files"));
            Path internal = Files.createDirectories(scratch.resolve("internal/Android/data/one.ndash/files"));
            Files.createDirectories(port1.resolve("Android/data/" + PREVIEW + "/files"));
            Files.setPosixFilePermissions(port1, PosixFilePermissions.fromString("r-x------"));
            try {
                if (!Files.isWritable(port1)) {
                    try {
                        usb.saveReport(REPORT, () -> null, PARKED);
                        throw new AssertionError("app must not write to a protected USB root");
                    } catch (IOException expected) {
                        require(expected.getMessage().contains("USB file creation failed (permission denied)"),
                                "distinguish USB create permission failure from readback failure");
                    }
                    try {
                        usb.saveReport(REPORT, () -> new File[]{internal.toFile()}, PARKED);
                        throw new AssertionError("an internal app-specific path is not USB");
                    } catch (GearUsbExport.Failure expected) {
                        require(expected.getMessage().contains("permission denied"), "USB permission refusal");
                    }
                    String name = usb.saveReport(REPORT, () -> new File[]{null, internal.toFile(), scoped.toFile()}, PARKED);
                    require(name.startsWith("Android/data/one.ndash/files/NDash-gear-feedback-"), "tell owner where USB file really is");
                    require(Arrays.equals(Files.readAllBytes(port1.resolve(name)), REPORT.getBytes(StandardCharsets.UTF_8)),
                            "a mounted USB with a protected root supports an app-assigned folder and exact readback");
                    require(internal.toFile().list().length == 0 && port1.toFile().list().length == 1,
                            "no silent internal destination or partial file at the USB root");
                    write(table, mount(port1, 91, "rw", "vfat") + mount(scoped.getParent(), 96, "rw", "ext4"));
                    try {
                        usb.saveReport(REPORT, () -> new File[]{scoped.toFile()}, PARKED);
                        throw new AssertionError("reject nested mount even with a canonical app-directory path");
                    } catch (GearUsbExport.Unavailable nested) {
                        require(nested.getMessage().contains("separate mount"), "explain nested-mount refusal");
                    }
                    require(scoped.toFile().list().length == 1, "refusing nested mounts does not create a file on them");
                    System.out.println("PASS: protected-root fallback only to the original USB mount.");
                    write(table, mount(port1, 91, "rw", "vfat"));
                    verifyPreviewFallback(scratch, table, port1, scoped, name, drive, csv.toByteArray());
                    try {
                        usb.saveReport(REPORT, () -> new File[]{port1.resolve("Android/data/" + PREVIEW + "/files").toFile()}, PARKED);
                        throw new AssertionError("regular app must not export to the preview directory");
                    } catch (GearUsbExport.Failure expected) {
                        require(expected.getMessage().contains("permission denied"), "regular app rejects sibling folder");
                    }
                } else System.out.println("SKIP: protected-root fallback; test UID can still write to the protected fixture.");
            } finally {
                Files.setPosixFilePermissions(port1, PosixFilePermissions.fromString("rwx------"));
            }
        } finally {
            try (Stream<Path> paths = Files.walk(scratch)) {
                for (Path p : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
            }
        }
        System.out.println("PASS: exact new USB files, valid CSV names, and unmounted/read-only/ambiguous mount refusals.");
    }

    private static void verifyPreviewFallback(Path storage, Path table, Path port, Path stable, String stableFile,
                                              Timeline trace, byte[] csv) throws Exception {
        String folder = "Android/data/" + PREVIEW + "/files/";
        Path preview = port.resolve(folder);
        require(Files.isDirectory(preview), "preview fixture directory exists");
        GearUsbExport exporter = new GearUsbExport(storage.toFile(), table.toFile(), PREVIEW);
        String report;
        try {
            report = exporter.saveReport(REPORT, () -> new File[]{preview.toFile()}, PARKED);
        } catch (IOException rejected) {
            throw new AssertionError("Preview must export to its own framework-provided folder when the USB root is protected", rejected);
        }
        require(report.startsWith(folder + "NDash-gear-feedback-")
                        && Arrays.equals(Files.readAllBytes(port.resolve(report)), REPORT.getBytes(StandardCharsets.UTF_8)),
                "report saved under the preview ID with its exact bytes");
        GearUsbExport.AppDirectories candidates = () -> new File[]{stable.toFile(), preview.toFile()};
        for (String kind : new String[]{"drive", "run"}) {
            String name = exporter.saveCsv("NDash-" + kind + "-1700000000000.csv", trace, candidates);
            require(name.startsWith(folder + "NDash-" + kind + "-1700000000000-")
                            && Arrays.equals(Files.readAllBytes(port.resolve(name)), csv),
                    "the shared " + kind + " writer uses the exact preview destination and CSV bytes");
        }
        try {
            exporter.saveReport(REPORT, () -> new File[]{stable.toFile()}, PARKED);
            throw new AssertionError("preview must not export to the regular app's directory");
        } catch (GearUsbExport.Failure expected) {
            require(expected.getMessage().contains("permission denied"), "wrong app folder still fails closed");
        }
        require(stable.toFile().list().length == 1 && preview.toFile().list().length == 3
                        && Arrays.equals(Files.readAllBytes(port.resolve(stableFile)), REPORT.getBytes(StandardCharsets.UTF_8)),
                "the preview does not change the regular app's USB directory");
        System.out.println("PASS: protected-root preview report, drive and run exports use only the preview package directory.");
    }

    private static void refuses(GearUsbExport usb, String label) throws Exception {
        try { usb.saveReport(REPORT, () -> null, PARKED); throw new AssertionError(label); }
        catch (IOException expected) { require(!expected.getMessage().isEmpty(), "actionable USB failure"); }
    }

    private static void write(Path out, String text) throws IOException {
        Files.write(out, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String mount(Path port, int id, String flags, String type) {
        String path = port.toString().replace(" ", "\\040"); // Linux mountinfo escapes spaces in a path.
        return id + " 5 8:1 / " + path + " " + flags + ",nosuid - " + type + " /dev/block/vold/8:1 rw\n";
    }
}

package one.ndash;

import static one.ndash.NDashSettingsTest.require;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

final class GearUsbExportTest {
    private static final String REPORT = "NDash gear feedback v1\nrows=1\npoll,200,0,0,480,2400,5\n";

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createTempDirectory(Paths.get("build").toRealPath(), "usb-fixture-");
        try {
            Path port0 = Files.createDirectory(scratch.resolve("usb0"));
            Path port1 = Files.createDirectory(scratch.resolve("usb1"));
            Path table = scratch.resolve("mountinfo");
            GearUsbExport usb = new GearUsbExport(scratch.toFile(), table.toFile());
            write(table, mount(port0, 90, "rw", "vfat"));
            String first = usb.save(REPORT);
            String second = usb.save(REPORT + "# second\n");
            require(first.matches("NDash-gear-feedback-[^/]+\\.txt") && !first.equals(second), "save new USB names, never overwrite");
            require(Arrays.equals(Files.readAllBytes(port0.resolve(first)), REPORT.getBytes(StandardCharsets.UTF_8)), "read back exact report bytes");
            require(new String(Files.readAllBytes(port0.resolve(second)), StandardCharsets.UTF_8).equals(REPORT + "# second\n"), "full second report");
            require(port0.toFile().list().length == 2 && port1.toFile().list().length == 0, "only the two selected outputs exist");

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
                    ++mountsRead[0] == 1 ? mount(port1, 91, "rw", "vfat") : "")));
            refuses(removed, "removed before copy must not write to the bare directory");
            require(port1.toFile().list().length == 0, "unplug leaves no internal copy at the USB mount path");

            Path spaced = Files.createDirectory(scratch.resolve("Mount Fixture"));
            Path spacedPort = Files.createDirectory(spaced.resolve("usb0"));
            write(table, mount(spacedPort, 97, "rw", "vfat"));
            String onEscapedPath = new GearUsbExport(spaced.toFile(), table.toFile()).save(REPORT);
            require(Arrays.equals(Files.readAllBytes(spacedPort.resolve(onEscapedPath)), REPORT.getBytes(StandardCharsets.UTF_8)),
                    "match kernel-escaped mount paths; tests also run from a source folder with spaces");
        } finally {
            try (Stream<Path> paths = Files.walk(scratch)) {
                for (Path p : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
            }
        }
        System.out.println("PASS: exact new USB files, no internal fallback, read-only/multiple/symlink/unmount refusals.");
    }

    private static void refuses(GearUsbExport usb, String label) throws Exception {
        try { usb.save(REPORT); throw new AssertionError(label); }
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

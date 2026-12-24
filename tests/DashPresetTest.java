package one.ndash;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.CRC32;

public final class DashPresetTest {
    private static final String CANVAS = "v1;RPM,RETRO,0,0,2,2;SPEED,DIGITAL,2,1,3,1";
    private static final String CANVAS_FILE = "NDD1|" + CANVAS + "|2DBDF97B";
    private static final String EMPTY_FILE = "NDD1|v1|8D25B713";
    private static final String PALETTE = "v1:CARBON:012345:336699:102030";
    private static final String STREET = "v2,BOOST,COOLANT,PEAK_RPM,STEERING,ACCELERATOR,BRAKE,POWER,TORQUE,FORCE,BOOST";
    private static final String LOOK_BODY = "NDL1|CARBON|" + PALETTE + '|' + STREET + '|';
    private static final String LOOK_FILE = LOOK_BODY + CANVAS + "|279E61FD";
    private static final GearUsbExport.AppDirectories NO_SCOPED = () -> null;
    private static final GearUsbExport.SaveGuard PARKED = () -> { };

    public static void main(String[] args) throws Exception {
        canvasExactBytes();
        lookExactClipboardBytes();
        extendedPresets();
        strictPayloads();
        usbRootRoundTrip();
        mountChecks();
        refuseReplacingDestination();
        refuseDanglingDestination();
        refuseNestedWriteMount();
        verifyReadbackFailure();
        cancelledWriteNeverLeavesPreset();
        readAfterChange();
        protectedRoot();
        rejectedEntries();
        boundListing();
        System.out.println("PASS: exact cosmetic files, clipboard interoperability, and bounded mount-verified USB presets.");
    }

    private static void canvasExactBytes() {
        DashPreset preset = DashPreset.fromCanvas(MyDashLayout.parse(CANVAS));
        require(preset.kind == DashPreset.Kind.CANVAS && Arrays.equals(ascii(CANVAS_FILE), preset.bytes()),
                "canvas file contains only ordered geometry and its version/checksum");
        for (String ending : new String[]{"", "\n", "\r\n"}) {
            DashPreset restored = DashPreset.read(DashPreset.Kind.CANVAS, ascii(CANVAS_FILE + ending));
            require(restored != null && restored.kind == DashPreset.Kind.CANVAS && restored.look == null,
                    "a canvas-only read does not return a look");
            require(CANVAS.equals(restored.canvas.encode()), "file restores the exact ordered geometry");
        }
        require(Arrays.equals(ascii(EMPTY_FILE), DashPreset.fromCanvas(MyDashLayout.EMPTY).bytes())
                        && DashPreset.read(DashPreset.Kind.CANVAS, ascii(EMPTY_FILE)).canvas.size() == 0,
                "the blank canvas is a valid preset");
    }

    private static void lookExactClipboardBytes() {
        String clipboard = LookCode.encode(DashboardTheme.CARBON, CustomLook.restore(PALETTE),
                DashboardLayout.restore(STREET), CANVAS);
        require(LOOK_FILE.equals(clipboard), "fixture matches historical clipboard code bytes");
        DashPreset restored = DashPreset.read(DashPreset.Kind.LOOK, ascii(clipboard + "\r\n"));
        require(restored != null && restored.kind == DashPreset.Kind.LOOK, "existing clipboard code is a USB look file");
        require(restored.look.theme == DashboardTheme.CARBON && PALETTE.equals(restored.look.custom.encode())
                        && STREET.equals(restored.look.layout) && CANVAS.equals(restored.canvas.encode()),
                "look restores exactly the palette, Street slots and My Dash geometry");
        DashPreset exported = DashPreset.fromLook(" \n" + clipboard + "\t");
        require(exported != null && Arrays.equals(ascii(LOOK_FILE), exported.bytes()),
                "clipboard whitespace does not change the exported NDL1 bytes");
        require(LookCode.decode(new String(exported.bytes(), StandardCharsets.US_ASCII), CANVAS::equals) != null,
                "USB look bytes remain compatible with existing paste and preview");
        require(DashPreset.fromLook(clipboard + '\0') == null, "no clipboard control or binary padding");
    }

    private static MyDashLayout denseCanvas() {
        MyDashLayout layout = MyDashLayout.EMPTY;
        for (int i = 0; i < 16; i++) {
            layout = layout.add(MyDashLayout.Gauge.FINISH_QUARTER, MyDashLayout.Face.PIT_BOARD)
                    .configure(i, MyDashLayout.Gauge.FINISH_QUARTER, MyDashLayout.Face.PIT_BOARD,
                            MyDashLayout.Mode.LIVE, MyDashLayout.Digits.MEDIUM, MyDashLayout.Accent.WHITE, true, false);
        }
        return layout;
    }

    private static void extendedPresets() throws Exception {
        MyDashLayout full = denseCanvas();
        String canvas = full.encode();
        require(canvas.length() > 512 && canvas.length() <= MyDashLayout.MAX_ENCODED_LENGTH, "test a real long v2 layout");
        String code = LookCode.encode(DashboardTheme.CARBON, CustomLook.restore(PALETTE), DashboardLayout.restore(STREET), canvas);
        require(code.length() > 960 && code.length() <= LookCode.MAX_LENGTH, "the whole look exceeds the old limit");
        require(seal(LOOK_BODY + canvas).equals(code), "v2 does not change the appearance envelope");
        DashPreset look = DashPreset.fromLook(" \n" + code + "\t");
        DashPreset dash = DashPreset.fromCanvas(full);
        require(look != null && look.look.canvas.equals(canvas) && Arrays.equals(look.bytes(), ascii(code)), "long clipboard code");
        require(Arrays.equals(dash.bytes(), ascii(seal("NDD1|" + canvas))) && dash.look == null, "canvas-only scope");
        try (Media media = new Media()) {
            for (DashPreset preset : new DashPreset[]{look, dash}) {
                String name = media.usb.savePreset(preset, NO_SCOPED, PARKED);
                require(Arrays.equals(Files.readAllBytes(media.port.resolve(name)), preset.bytes()), "write full v2 bytes");
                byte[] damaged = preset.bytes();
                damaged[damaged.length / 2] ^= 1;
                require(DashPreset.read(preset.kind, damaged) == null, "check the entire long payload");
            }
            List<GearUsbExport.PresetSource> sources = media.usb.listPresets(NO_SCOPED);
            require(sources.size() == 2, "list both extended scopes");
            for (GearUsbExport.PresetSource source : sources) {
                DashPreset restored = media.usb.readPreset(source);
                require(restored.canvas.size() == 16 && restored.canvas.encode().equals(canvas), "read back full canvas from USB fixture");
                if (source.kind == DashPreset.Kind.LOOK) {
                    require(restored.look.layout.equals(STREET) && restored.look.custom.encode().equals(PALETTE), "full Garage look");
                } else require(restored.look == null, "no palette or Street settings in canvas scope");
            }
        }
        for (String bad : new String[]{canvas.replace("FINISH_QUARTER", "MISSING"), canvas.replace("LIVE", "PEAK"),
                canvas.replace(",1,0", ",1,2"), canvas + ";OIL,DIGITAL,0,6,2,2,LIVE,AUTO,THEME,1,0",
                "v2;OIL,DIGITAL,0,0,4,2,LIVE,AUTO,THEME,1,0", "v1;OIL,DIGITAL,0,0,1,1"}) {
            require(DashPreset.read(DashPreset.Kind.CANVAS, ascii(seal("NDD1|" + bad))) == null,
                    "a correct checksum cannot smuggle malformed v2 geometry into canvas");
            require(DashPreset.read(DashPreset.Kind.LOOK, ascii(seal(LOOK_BODY + bad))) == null,
                    "a correct checksum cannot smuggle malformed v2 geometry into a look");
        }
    }

    private static void strictPayloads() {
        require(DashPreset.read(DashPreset.Kind.LOOK, ascii(CANVAS_FILE)) == null
                        && DashPreset.read(DashPreset.Kind.CANVAS, ascii(LOOK_FILE)) == null,
                "the two file types are not interchangeable");
        String[] badCanvases = {"v2", "v1;RPM,ROUND,0,0,2,2", "v1;UNKNOWN,RETRO,0,0,2,2",
                "v1;RPM,RETRO,0,0,2,1", "v1;RPM,RETRO,5,0,2,2", "v1;RPM,RETRO,00,0,2,2",
                "v1;RPM,RETRO,0,0,2,2;SPEED,DIGITAL,1,1,2,1", CANVAS + ';', CANVAS + "|extra"};
        for (String canvas : badCanvases) {
            require(DashPreset.read(DashPreset.Kind.CANVAS, ascii(seal("NDD1|" + canvas))) == null,
                    "invalid canvas-only geometry: " + canvas);
            require(DashPreset.read(DashPreset.Kind.LOOK, ascii(seal(LOOK_BODY + canvas))) == null,
                    "invalid look geometry: " + canvas);
        }
        require(DashPreset.read(DashPreset.Kind.CANVAS, ascii(seal("NDD2|" + CANVAS))) == null,
                "unknown envelope version");
        for (DashPreset.Kind kind : DashPreset.Kind.values()) {
            String wire = kind == DashPreset.Kind.LOOK ? LOOK_FILE : CANVAS_FILE;
            for (String bad : new String[]{"", "\n", ' ' + wire, '\n' + wire, wire + ' ', wire + '\r', wire + "\n\n",
                    wire + '\0', wire + '\u007f', wire + "\ngarbage", wire.substring(0, wire.length() - 1) + '0'}) {
                require(DashPreset.read(kind, ascii(bad)) == null, "reject invalid wrapper or checksum for " + kind);
            }
            require(DashPreset.read(kind, ('\ufeff' + wire).getBytes(StandardCharsets.UTF_8)) == null,
                    "reject UTF-8 BOM and non-ASCII");
            require(DashPreset.read(kind, Arrays.copyOf(ascii(wire), DashPreset.MAX_BYTES + 1)) == null,
                    "reject oversized bytes");
        }
    }

    private static void usbRootRoundTrip() throws Exception {
        try (Media media = new Media()) {
            String lookName = media.usb.savePreset(DashPreset.fromLook(LOOK_FILE), NO_SCOPED, PARKED);
            String canvasName = media.usb.savePreset(DashPreset.fromCanvas(MyDashLayout.parse(CANVAS)), NO_SCOPED, PARKED);
            require(lookName.endsWith(".ndashlook") && canvasName.endsWith(".ndashdash"), "typed USB file extensions");
            require(Arrays.equals(Files.readAllBytes(media.port.resolve(lookName)), ascii(LOOK_FILE))
                            && Arrays.equals(Files.readAllBytes(media.port.resolve(canvasName)), ascii(CANVAS_FILE)),
                    "writer commits exact private file bytes, not an internal copy");
            String renamed = "Track setup (2).NDASHDASH";
            Files.move(media.port.resolve(canvasName), media.port.resolve(renamed));
            List<GearUsbExport.PresetSource> sources = media.usb.listPresets(NO_SCOPED);
            require(sources.size() == 2, "find both file types at the USB root");
            for (GearUsbExport.PresetSource source : sources) {
                DashPreset restored = media.usb.readPreset(source);
                if (lookName.equals(source.name)) {
                    require(source.kind == DashPreset.Kind.LOOK && Arrays.equals(restored.bytes(), ascii(LOOK_FILE)), "look USB round-trip");
                } else {
                    require(renamed.equals(source.name) && source.kind == DashPreset.Kind.CANVAS && Arrays.equals(restored.bytes(), ascii(CANVAS_FILE)),
                            "find and read a readable safe rename without an NDash prefix");
                }
            }
        }
    }

    private static void mountChecks() throws Exception {
        try (Media media = new Media()) {
            DashPreset preset = DashPreset.fromCanvas(MyDashLayout.EMPTY);
            Path previous = Files.write(media.port.resolve("Keep.ndashdash"), ascii(EMPTY_FILE));
            GearUsbExport.PresetSource original = media.usb.listPresets(NO_SCOPED).get(0);
            media.table("");
            rejects(() -> media.usb.listPresets(NO_SCOPED), "No mounted USB");
            rejects(() -> media.usb.readPreset(original), "No mounted USB");
            rejects(() -> media.usb.savePreset(preset, NO_SCOPED, PARKED), "No mounted USB");
            String other = Media.mount(media.port, 81, "rw", "vfat");
            media.table(other);
            rejects(() -> media.usb.readPreset(original), "drive changed");
            Path secondPort = Files.createDirectory(media.storage.resolve("usb1"));
            media.table(other + Media.mount(secondPort, 82, "rw", "vfat"));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "Multiple USB mounts");
            rejects(() -> media.usb.savePreset(preset, NO_SCOPED, PARKED), "Multiple USB mounts");
            media.table(Media.mount(media.port, 80, "ro", "vfat"));
            require(Arrays.equals(ascii(EMPTY_FILE), media.usb.readPreset(media.usb.listPresets(NO_SCOPED).get(0)).bytes()),
                    "read-only supported media can import");
            rejects(() -> media.usb.savePreset(preset, NO_SCOPED, PARKED), "read-only or unsupported");
            media.table(Media.mount(media.port, 80, "rw", "tmpfs"));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "not a supported storage drive");
            media.table(media.initialMount().replace("8:1 / ", "8:1 /not-the-volume-root "));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "not a supported storage drive");
            Path linkedPort = Files.createSymbolicLink(media.storage.resolve("usb2"), media.port);
            media.table(Media.mount(linkedPort, 83, "rw", "vfat"));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "not a supported storage drive");
            require(Arrays.equals(ascii(EMPTY_FILE), Files.readAllBytes(previous)) && media.port.toFile().list().length == 1,
                    "failed exports never change a previous preset or create an internal copy");
        }
    }

    private static void refuseReplacingDestination() throws Exception {
        try (Media media = new Media()) {
            byte[] existing = ascii("leave this preset unchanged");
            Path[] collision = {null};
            GearUsbExport writer = media.exporter(() -> {
                Path part = media.findPart();
                if (part != null && collision[0] == null) {
                    collision[0] = media.port.resolve(part.getFileName().toString().replaceFirst("\\.part$", ""));
                    Files.write(collision[0], existing);
                }
                return new BufferedReader(new StringReader(media.initialMount()));
            });
            rejects(() -> writer.savePreset(DashPreset.fromCanvas(MyDashLayout.EMPTY), NO_SCOPED, PARKED), "file finalization failed");
            require(collision[0] != null && Arrays.equals(existing, Files.readAllBytes(collision[0]))
                    && media.findPart() == null && media.port.toFile().list().length == 1,
                    "a finalization collision preserves the existing bytes and cleans the incomplete copy");
        }
    }

    private static void refuseDanglingDestination() throws Exception {
        try (Media media = new Media()) {
            Path[] collision = {null};
            Path missing = media.storage.resolve("not-a-preset");
            GearUsbExport writer = media.exporter(() -> {
                Path part = media.findPart();
                if (part != null && collision[0] == null) {
                    collision[0] = media.port.resolve(part.getFileName().toString().replaceFirst("\\.part$", ""));
                    Files.createSymbolicLink(collision[0], missing);
                }
                return new BufferedReader(new StringReader(media.initialMount()));
            });
            try {
                writer.savePreset(DashPreset.fromCanvas(MyDashLayout.EMPTY), NO_SCOPED, PARKED);
                throw new AssertionError("must not replace even a dangling destination symlink");
            } catch (IOException failure) {
                require(!failure.getMessage().contains(media.storage.toString()), "dangling link failure is sanitized");
            }
            require(collision[0] != null && missing.equals(Files.readSymbolicLink(collision[0]))
                    && !Files.exists(missing) && media.findPart() == null,
                    "the symlink and its target are unchanged; only the staged copy is discarded");
        }
    }

    private static void refuseNestedWriteMount() throws Exception {
        try (Media media = new Media()) {
            GearUsbExport writer = media.exporter(() -> {
                Path part = media.findPart();
                String nested = part == null ? "" : Media.mount(part, 85, "rw", "vfat");
                return new BufferedReader(new StringReader(media.initialMount() + nested));
            });
            rejects(() -> writer.savePreset(DashPreset.fromCanvas(MyDashLayout.EMPTY), NO_SCOPED, PARKED), "separate mount");
            Path part = media.findPart();
            require(part != null && Files.size(part) == 0 && media.port.toFile().list().length == 1,
                    "never write to, rename, or clean up a path now on a separate mount");
        }
    }

    private static void verifyReadbackFailure() throws Exception {
        try (Media media = new Media()) {
            Path previous = Files.write(media.port.resolve("Previous.ndashdash"), ascii(EMPTY_FILE));
            Path[] finished = {null};
            boolean[] tampered = {false};
            GearUsbExport writer = media.exporter(() -> {
                Path part = media.findPart();
                if (part != null) finished[0] = media.port.resolve(part.getFileName().toString().replaceFirst("\\.part$", ""));
                if (!tampered[0] && part == null && finished[0] != null && Files.isRegularFile(finished[0])) {
                    byte[] dirty = ascii(CANVAS_FILE);
                    dirty[dirty.length - 1] = '0';
                    Files.write(finished[0], dirty);
                    tampered[0] = true;
                }
                return new BufferedReader(new StringReader(media.initialMount()));
            });
            rejects(() -> writer.savePreset(DashPreset.fromCanvas(MyDashLayout.parse(CANVAS)), NO_SCOPED, PARKED),
                    "file contents did not match");
            require(tampered[0] && !Files.exists(finished[0]) && media.findPart() == null
                    && Arrays.equals(ascii(EMPTY_FILE), Files.readAllBytes(previous)) && media.port.toFile().list().length == 1,
                    "readback mismatch discards only the failed copy and leaves previous bytes intact");
        }
    }

    private static void readAfterChange() throws Exception {
        try (Media media = new Media()) {
            Path file = Files.write(media.port.resolve("My Dash.ndashdash"), ascii(CANVAS_FILE));
            int[] recheck = {0};
            GearUsbExport reader = media.exporter(() -> {
                int id = recheck[0] == 0 || recheck[0]++ < 3 ? 80 : 81;
                return new BufferedReader(new StringReader(Media.mount(media.port, id, "rw", "vfat")));
            });
            GearUsbExport.PresetSource source = reader.listPresets(NO_SCOPED).get(0);
            rejects(() -> media.usb.readPreset(source), "Choose a preset from this USB drive");
            recheck[0] = 1; // Same at pre-open and open; replacement appears at post-read validation.
            rejects(() -> reader.readPreset(source), "drive changed");
            recheck[0] = 0;
            long stamp = Files.getLastModifiedTime(file).toMillis();
            Files.write(file, ascii(seal("NDD1|" + CANVAS.replace("SPEED", "BOOST"))));
            Files.setLastModifiedTime(file, FileTime.fromMillis(stamp + 60_000));
            require(Files.size(file) == CANVAS_FILE.length(), "replacement has the same byte length");
            rejects(() -> reader.readPreset(source), "preset changed");
            GearUsbExport.PresetSource changed = reader.listPresets(NO_SCOPED).get(0);
            Files.delete(file);
            Files.createSymbolicLink(file, Files.write(media.storage.resolve("Outside.ndashdash"), ascii(CANVAS_FILE)));
            rejects(() -> reader.readPreset(changed), "preset changed");
        }
    }

    private static void protectedRoot() throws Exception {
        try (Media media = new Media()) {
            String relative = "Android/data/" + Media.PACKAGE + "/files";
            Path scoped = Files.createDirectories(media.port.resolve(relative));
            Path sibling = Files.createDirectories(media.port.resolve("Android/data/one.ndash.settings/files"));
            Path internal = Files.createDirectories(media.storage.resolve("emulated/" + relative));
            Files.write(sibling.resolve("Sibling.ndashdash"), ascii(EMPTY_FILE));
            Files.write(internal.resolve("Internal.ndashlook"), ascii(LOOK_FILE));
            GearUsbExport.AppDirectories onlyWrong = () -> new File[]{null, sibling.toFile(), internal.toFile()};
            GearUsbExport.AppDirectories fromFramework = () -> new File[]{null, sibling.toFile(), internal.toFile(), scoped.toFile()};
            Files.setPosixFilePermissions(media.port, PosixFilePermissions.fromString("--x------"));
            try {
                if (Files.isWritable(media.port) || Files.isReadable(media.port)) {
                    System.out.println("SKIP: preset protected-root fixture needs a UID subject to permissions.");
                    return;
                }
                rejects(() -> media.usb.savePreset(DashPreset.fromLook(LOOK_FILE), onlyWrong, PARKED), "permission denied");
                rejects(() -> media.usb.listPresets(onlyWrong), "folders could not be read");
                String look = media.usb.savePreset(DashPreset.fromLook(LOOK_FILE), fromFramework, PARKED);
                String canvas = media.usb.savePreset(DashPreset.fromCanvas(MyDashLayout.parse(CANVAS)), fromFramework, PARKED);
                require(look.startsWith(relative + '/') && canvas.startsWith(relative + '/'), "return exact NDash-scoped paths");
                require(Arrays.equals(ascii(LOOK_FILE), Files.readAllBytes(media.port.resolve(look)))
                                && Arrays.equals(ascii(CANVAS_FILE), Files.readAllBytes(media.port.resolve(canvas))),
                        "scoped exports have exact bytes for both kinds");
                List<GearUsbExport.PresetSource> sources = media.usb.listPresets(fromFramework);
                require(sources.size() == 2, "list only the framework-assigned path for the regular ID");
                for (GearUsbExport.PresetSource source : sources) {
                    boolean wholeLook = source.kind == DashPreset.Kind.LOOK;
                    require(source.name.equals(wholeLook ? look : canvas)
                                    && Arrays.equals(ascii(wholeLook ? LOOK_FILE : CANVAS_FILE), media.usb.readPreset(source).bytes()),
                            "both scoped candidates import exactly, without including sibling/internal data");
                }
                media.table(media.initialMount() + Media.mount(scoped.getParent(), 84, "rw", "vfat"));
                rejects(() -> media.usb.listPresets(fromFramework), "separate mount");
                rejects(() -> media.usb.readPreset(sources.get(0)), "separate mount");
                rejects(() -> media.usb.savePreset(DashPreset.fromLook(LOOK_FILE), fromFramework, PARKED), "separate mount");
                require(sibling.toFile().list().length == 1 && internal.toFile().list().length == 1
                                && scoped.toFile().list().length == 2, "denial never writes to sibling, internal or nested mount");
                media.table(media.initialMount());
                Path aliasTarget = Files.move(scoped, scoped.resolveSibling("unassigned"));
                Files.createSymbolicLink(scoped, aliasTarget);
                rejects(() -> media.usb.listPresets(fromFramework), "folders could not be read");
                rejects(() -> media.usb.savePreset(DashPreset.fromLook(LOOK_FILE), fromFramework, PARKED), "permission denied");
                require(aliasTarget.toFile().list().length == 2, "reject even an on-volume symlink in place of the scope");
                System.out.println("PASS: unreadable and unwritable root; exact preset fallback only to the assigned preview folder.");
            } finally {
                Files.setPosixFilePermissions(media.port, PosixFilePermissions.fromString("rwx------"));
            }
        }
    }

    private static void rejectedEntries() throws Exception {
        try (Media media = new Media()) {
            Files.write(media.port.resolve("Malformed.ndashdash"), ascii("Not a preset"));
            Files.write(media.port.resolve("Wrong type.ndashlook"), ascii(CANVAS_FILE));
            Path valid = Files.write(media.port.resolve("Good.ndashlook"), ascii(LOOK_FILE));
            Files.createSymbolicLink(media.port.resolve("Link.ndashlook"), valid);
            Files.createSymbolicLink(media.port.resolve("Broken.ndashdash"), media.storage.resolve("not-there"));
            Files.createFile(media.port.resolve("Empty.ndashdash"));
            Files.write(media.port.resolve("Large.ndashdash"), new byte[DashPreset.MAX_BYTES + 1]);
            Files.createDirectory(media.port.resolve("Folder.ndashlook"));
            Files.write(media.port.resolve("Folder.ndashlook/Hidden.ndashdash"), ascii(CANVAS_FILE));
            for (String name : new String[]{"bad\\name.ndashdash", "bad\nname.ndashlook", "é.ndashlook", ".hidden.ndashdash",
                    "Preset.ndashlook.part", "looks.txt"}) Files.write(media.port.resolve(name), ascii(CANVAS_FILE));
            List<GearUsbExport.PresetSource> found = media.usb.listPresets(NO_SCOPED);
            require(found.size() == 3 && found.get(0).name.equals("Good.ndashlook")
                    && found.get(1).name.equals("Malformed.ndashdash") && found.get(2).name.equals("Wrong type.ndashlook"),
                    "skip unsafe names, other suffixes, sizes, directories and symlinks; do not trust contents yet");
            require(Arrays.equals(media.usb.readPreset(found.get(0)).bytes(), ascii(LOOK_FILE)), "valid entry remains readable");
            rejects(() -> media.usb.readPreset(found.get(1)), "Invalid NDash preset");
            rejects(() -> media.usb.readPreset(found.get(2)), "Invalid NDash preset");
            media.table(media.initialMount() + Media.mount(valid, 85, "rw", "vfat"));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "separate mount");
        }
    }

    private static void boundListing() throws Exception {
        try (Media media = new Media()) {
            for (int i = 0; i < 32; i++) Files.write(media.port.resolve(i + ".ndashdash"), ascii(EMPTY_FILE));
            require(media.usb.listPresets(NO_SCOPED).size() == 32, "accept a list at the selection bound");
            Path overflow = Files.write(media.port.resolve("OneMore.ndashdash"), ascii(EMPTY_FILE));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "Too many NDash presets");
            Files.delete(overflow);
            for (int i = 32; i <= 4096; i++) Files.createFile(media.port.resolve(i + ".txt"));
            rejects(() -> media.usb.listPresets(NO_SCOPED), "Too many files in a USB folder");
        }
    }

    private static void cancelledWriteNeverLeavesPreset() throws Exception {
        for (String phase : new String[]{"queued", "mounted", "staged", "readback"}) {
            try (Media media = new Media()) {
                Path previous = Files.write(media.port.resolve("Keep.ndashdash"), ascii(EMPTY_FILE));
                int[] mountReads = {0};
                boolean[] revoked = {"queued".equals(phase)};
                GearUsbExport writer = media.exporter(() -> {
                    mountReads[0]++;
                    Path part = media.findPart();
                    if ("mounted".equals(phase)) revoked[0] = true;
                    if ("staged".equals(phase) && part != null && Files.size(part) > 0) revoked[0] = true;
                    if ("readback".equals(phase) && part == null) {
                        try (Stream<Path> files = Files.list(media.port)) {
                            revoked[0] |= files.anyMatch(file -> !file.equals(previous));
                        }
                    }
                    return new BufferedReader(new StringReader(media.initialMount()));
                });
                DashPreset preset = DashPreset.fromCanvas(MyDashLayout.parse(CANVAS));
                rejects(() -> writer.savePreset(preset, NO_SCOPED, () -> {
                    if (revoked[0]) throw new GearUsbExport.Unavailable("Park was lost. USB save canceled.");
                }), "USB save canceled");
                require(revoked[0] && (!"queued".equals(phase) || mountReads[0] == 0),
                        "revoked job checks before initial I/O, and can be revoked during real I/O: " + phase);
                try (Stream<Path> files = Files.list(media.port)) {
                    require(files.count() == 1 && Arrays.equals(Files.readAllBytes(previous), ascii(EMPTY_FILE)),
                            "cancellation preserves only the prior preset, with no partial or final new file: " + phase);
                }
            }
        }
    }

    private interface IoAction { void run() throws IOException; }

    private static void rejects(IoAction act, String message) throws IOException {
        try { act.run(); }
        catch (IOException failure) {
            require(failure.getMessage().contains(message) && !failure.getMessage().contains("preset fixture"),
                    "expected sanitized error containing '" + message + "', got '" + failure.getMessage() + "'");
            return;
        }
        throw new AssertionError("expected USB refusal: " + message);
    }

    private static final class Media implements AutoCloseable {
        private static final String PACKAGE = "one.ndash";
        final Path storage, port, table;
        final GearUsbExport usb;

        Media() throws Exception {
            storage = Files.createTempDirectory(Paths.get("build").toRealPath(), "preset fixture ");
            port = Files.createDirectory(storage.resolve("usb0"));
            table = storage.resolve("mountinfo");
            table(initialMount());
            usb = new GearUsbExport(storage.toFile(), table.toFile(), PACKAGE);
        }

        void table(String contents) throws IOException { Files.write(table, ascii(contents)); }
        String initialMount() { return mount(port, 80, "rw", "vfat"); }
        GearUsbExport exporter(GearUsbExport.MountTable contents) {
            return new GearUsbExport(storage.toFile(), contents, PACKAGE);
        }

        Path findPart() throws IOException {
            try (Stream<Path> entries = Files.list(port)) {
                return entries.filter(path -> path.getFileName().toString().endsWith(".part")).findFirst().orElse(null);
            }
        }

        @Override public void close() throws Exception {
            try (Stream<Path> paths = Files.walk(storage)) {
                for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(path);
            }
        }

        private static String mount(Path point, int id, String flags, String filesystem) {
            String path = point.toString().replace(" ", "\\040");
            return id + " 5 8:1 / " + path + ' ' + flags + ",nosuid - " + filesystem + " /dev/block/vold/8:1 " + flags + '\n';
        }
    }

    private static String seal(String body) {
        CRC32 crc = new CRC32();
        crc.update(ascii(body));
        return body + '|' + String.format(Locale.ROOT, "%08X", crc.getValue());
    }

    private static byte[] ascii(String text) { return text.getBytes(StandardCharsets.US_ASCII); }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

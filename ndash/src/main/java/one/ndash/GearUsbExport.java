package one.ndash;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Ordinary app-UID copy to one mounted Gen5W USB root. Never mounts or changes permissions. */
final class GearUsbExport {
    private static final String PART_SUFFIX = ".part";
    private static final String[] USB_PORTS = {"usb0", "usb1", "usb2"};
    private final File storage;
    private final MountTable mounts;

    interface MountTable { BufferedReader open() throws IOException; }

    static final class Unavailable extends IOException {
        Unavailable(String message) { super(message); }
    }

    GearUsbExport() { this(new File("/storage"), new File("/proc/self/mountinfo")); }

    GearUsbExport(File storage, File mountInfo) {
        this(storage, () -> new BufferedReader(new FileReader(mountInfo)));
    }

    GearUsbExport(File storage, MountTable mounts) {
        this.storage = storage;
        this.mounts = mounts;
    }

    /** Returns only the verified new filename, not a path or a successful-looking partial file. */
    String save(String report) throws IOException {
        Mount drive = selectedMount();
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        requireSameMount(drive);
        File temporary = File.createTempFile("NDash-gear-feedback-", ".txt" + PART_SUFFIX, drive.root);
        String name = temporary.getName();
        File target = new File(drive.root, name.substring(0, name.length() - PART_SUFFIX.length()));
        boolean moved = false;
        boolean saved = false;
        try {
            requireSameMount(drive);
            if (!temporary.getCanonicalFile().equals(temporary)) throw new IOException("Unsafe temporary destination");
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                requireSameMount(drive);
                output.write(bytes);
                output.getFD().sync();
            }
            requireSameMount(drive);
            if (target.exists() || !target.getCanonicalFile().equals(target) || !temporary.renameTo(target)) {
                throw new IOException("Could not finalize a new USB file");
            }
            moved = true;
            requireSameMount(drive);
            try (InputStream input = new FileInputStream(target)) {
                if (!matches(input, bytes)) throw new IOException("USB readback differs");
            }
            requireSameMount(drive);
            saved = true;
            return target.getName();
        } finally {
            if (!saved) removeIncomplete(drive, moved ? target : temporary);
        }
    }

    private void removeIncomplete(Mount drive, File file) {
        try {
            requireSameMount(drive);
            // Best effort only on the original mount. Never touch a newly inserted drive.
            file.delete();
        } catch (IOException | SecurityException ignored) { }
    }

    private void requireSameMount(Mount expected) throws IOException {
        Mount current = selectedMount();
        if (!current.root.equals(expected.root) || !current.identity.equals(expected.identity)) {
            throw new Unavailable("USB drive changed. Reinsert one drive and retry.");
        }
    }

    private Mount selectedMount() throws IOException {
        Mount found = null;
        try (BufferedReader reader = mounts.open()) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split(" +");
                if (fields.length < 10) continue;
                for (String port : USB_PORTS) {
                    File root = new File(storage, port);
                    if (!fields[4].equals(mountPath(root))) continue;
                    if (found != null) throw new Unavailable("Multiple USB mounts found. Leave one drive inserted or choose a file location.");
                    int separator = line.indexOf(" - ");
                    String[] tail = separator < 0 ? new String[0] : line.substring(separator + 3).split(" +");
                    boolean writable = fields[3].equals("/") && hasFlag(fields[5], "rw") && tail.length == 3
                            && isMediaFilesystem(tail[0]) && hasFlag(tail[2], "rw");
                    found = new Mount(root, line, writable);
                }
            }
        }
        if (found == null) throw new Unavailable("No mounted USB drive found. Insert one and wait for the radio to recognize it.");
        if (!found.writable || !found.root.isDirectory() || !found.root.equals(found.root.getCanonicalFile())) {
            throw new Unavailable("NDash cannot write directly to this USB drive. Try Choose file location.");
        }
        return found;
    }

    private static boolean hasFlag(String flags, String flag) { return ("," + flags + ",").contains("," + flag + ","); }

    private static String mountPath(File file) {
        // mountinfo renders reserved path characters with octal escapes.
        return file.getPath().replace("\\", "\\134").replace(" ", "\\040").replace("\t", "\\011").replace("\n", "\\012");
    }

    private static boolean isMediaFilesystem(String fs) {
        switch (fs) {
            case "vfat": case "exfat": case "texfat": case "msdos":
            case "ntfs": case "ntfs3": case "fuseblk": case "fuse.ntfs-3g": case "fuse.exfat":
            case "fuse": case "sdcardfs": return true;
            default: return false;
        }
    }

    static boolean matches(InputStream input, byte[] expected) throws IOException {
        if (input == null) return false;
        byte[] buffer = new byte[8192];
        int offset = 0;
        while (offset < expected.length) {
            int count = input.read(buffer, 0, Math.min(expected.length - offset, buffer.length));
            if (count <= 0) return false;
            for (int i = 0; i < count; i++) if (buffer[i] != expected[offset++]) return false;
        }
        return input.read() == -1;
    }

    private static final class Mount {
        final File root;
        final String identity;
        final boolean writable;
        Mount(File root, String identity, boolean writable) {
            this.root = root; this.identity = identity; this.writable = writable;
        }
    }
}

package one.ndash;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** Ordinary app-UID copy to one mounted Gen5W USB volume. Never mounts or changes permissions. */
final class GearUsbExport {
    private static final String PART_SUFFIX = ".part";
    private static final String[] USB_PORTS = {"usb0", "usb1", "usb2"};
    private final File storage;
    private final MountTable mounts;
    private final String appUsbFolder;

    interface MountTable { BufferedReader open() throws IOException; }
    interface AppDirectories { File[] list(); }
    private interface Content { void write(OutputStream out) throws IOException; }

    static final class Unavailable extends IOException {
        Unavailable(String message) { super(message); }
    }

    static final class Failure extends IOException {
        final boolean useAppDirectory;
        Failure(String stage, Exception cause) { this(stage, cause, reason(cause)); }
        private Failure(String stage, Exception cause, String reason) {
            super("USB " + stage + " failed (" + reason + ").", cause);
            // Some legacy Filesystem implementations report a generic error for protected root operations.
            useAppDirectory = "permission denied".equals(reason) || ("I/O error".equals(reason)
                    && ("file creation".equals(stage) || "file finalization".equals(stage)));
        }
    }

    GearUsbExport(String packageName) { this(new File("/storage"), new File("/proc/self/mountinfo"), packageName); }
    GearUsbExport(File storage, File mountInfo, String packageName) {
        this(storage, () -> new BufferedReader(new FileReader(mountInfo)), packageName);
    }
    GearUsbExport(File storage, MountTable mounts, String packageName) {
        if (packageName == null || !packageName.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")) {
            throw new IllegalArgumentException("Invalid Android package name");
        }
        this.storage = storage;
        this.mounts = mounts;
        appUsbFolder = "Android/data/" + packageName + "/files";
    }

    String save(String report) throws IOException { return save(report, () -> null); }

    String save(String report, AppDirectories appDirectories) throws IOException {
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        String prefix = OctaneEvidence.isReport(report) ? "NDash-octane-test-"
                : ManualGearCapture.isReport(report) ? "NDash-6MT-test-" : "NDash-gear-feedback-";
        return export(prefix, ".txt", out -> out.write(bytes), appDirectories);
    }

    String saveCsv(String filename, Timeline trace, AppDirectories appDirectories) throws IOException {
        if (!filename.matches("NDash-(drive|run)-[0-9]{1,16}\\.csv")) throw new IOException("Invalid CSV filename");
        String prefix = filename.substring(0, filename.length() - 4) + "-";
        return export(prefix, ".csv", out -> SessionLog.exportCsv(trace, out), appDirectories);
    }

    /** Returns the verified location relative to USB. Never reports an internal copy as USB. */
    private String export(String prefix, String extension, Content content, AppDirectories appDirectories) throws IOException {
        final Mount drive;
        try { drive = selectedMount(); }
        catch (Unavailable unavailable) { throw unavailable; }
        catch (IOException | SecurityException failure) { throw new Failure("mount check", failure); }
        try { return copy(drive, drive.root, prefix, extension, content); }
        catch (Failure rootFailure) {
            if (!rootFailure.useAppDirectory) throw rootFailure;
            File scoped = appDirectory(drive, appDirectories);
            if (scoped == null) throw rootFailure;
            return appUsbFolder + "/" + copy(drive, scoped, prefix, extension, content);
        }
    }

    private File appDirectory(Mount drive, AppDirectories directories) throws IOException {
        requireSameMount(drive);
        File[] candidates;
        try { candidates = directories.list(); }
        catch (RuntimeException unavailable) { return null; }
        requireSameMount(drive);
        if (candidates == null) return null;
        File expected = new File(drive.root, appUsbFolder);
        if (!expected.isDirectory() || !expected.equals(expected.getCanonicalFile())) return null;
        for (File entry : candidates) {
            if (entry != null && expected.equals(entry.getCanonicalFile())) return expected;
        }
        return null;
    }

    private String copy(Mount drive, File directory, String prefix, String extension, Content content) throws IOException {
        String stage = "file creation";
        File temporary = null, target = null;
        boolean moved = false;
        boolean saved = false;
        try {
            requireSameMount(drive, directory);
            temporary = File.createTempFile(prefix, extension + PART_SUFFIX, directory);
            String name = temporary.getName();
            target = new File(directory, name.substring(0, name.length() - PART_SUFFIX.length()));
            requireSameMount(drive, directory);
            if (!temporary.getCanonicalFile().equals(temporary)) throw new IOException("Unsafe temporary destination");
            stage = "file write";
            MessageDigest written = sha256();
            long length;
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                requireSameMount(drive, directory);
                content.write(new DigestOutputStream(output, written));
                length = output.getChannel().position();
                stage = "flush";
                output.getFD().sync();
            }
            stage = "file finalization";
            requireSameMount(drive, directory);
            if (target.exists() || !target.getCanonicalFile().equals(target) || !temporary.renameTo(target)) {
                throw new IOException("Could not finalize a new USB file");
            }
            moved = true;
            stage = "readback verification";
            requireSameMount(drive, directory);
            if (!target.equals(target.getCanonicalFile()) || !target.isFile() || target.length() != length) {
                throw new IOException("USB readback differs");
            }
            try (InputStream input = new FileInputStream(target)) {
                if (!matches(input, length, written.digest())) throw new IOException("USB readback differs");
            }
            requireSameMount(drive, directory);
            saved = true;
            return target.getName();
        } catch (Unavailable unavailable) {
            throw unavailable;
        } catch (IOException | SecurityException failure) {
            throw new Failure(stage, failure);
        } finally {
            if (!saved && temporary != null) removeIncomplete(drive, moved ? target : temporary);
        }
    }

    private void removeIncomplete(Mount drive, File file) {
        try {
            requireSameMount(drive, file.getParentFile());
            // Best effort only on the original mount. Never touch a newly inserted drive.
            file.delete();
        } catch (IOException | SecurityException ignored) { }
    }

    private void requireSameMount(Mount expected, File directory) throws IOException {
        Mount current = selectedMount(expected.root, directory);
        if (!current.root.equals(expected.root) || !current.identity.equals(expected.identity)) {
            throw new Unavailable("USB drive changed. Reinsert one drive and retry.");
        }
        if (!directory.equals(directory.getCanonicalFile())) throw new Unavailable("USB destination changed. Retry with one USB drive.");
    }

    private void requireSameMount(Mount expected) throws IOException { requireSameMount(expected, expected.root); }

    private Mount selectedMount() throws IOException { return selectedMount(null, null); }

    private Mount selectedMount(File originalRoot, File directory) throws IOException {
        String rootPrefix = originalRoot == null ? null : mountPath(originalRoot) + "/";
        String destination = directory == null ? null : mountPath(directory);
        Mount found = null;
        try (BufferedReader reader = mounts.open()) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split(" +");
                if (fields.length < 10) continue;
                String point = fields[4];
                if (rootPrefix != null && destination != null && point.startsWith(rootPrefix)
                        && (destination.equals(point) || destination.startsWith(point + "/"))) {
                    throw new Unavailable("The USB save folder is on a separate mount. Try another storage-only drive.");
                }
                for (String port : USB_PORTS) {
                    File root = new File(storage, port);
                    if (!point.equals(mountPath(root))) continue;
                    if (found != null) throw new Unavailable("Multiple USB mounts found. Leave just one storage drive inserted.");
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
            throw new Unavailable("That USB mount is read-only or unsupported. Try another storage-only drive.");
        }
        return found;
    }

    private static boolean hasFlag(String flags, String flag) { return ("," + flags + ",").contains("," + flag + ","); }

    private static String reason(Exception failure) {
        String message = String.valueOf(failure.getMessage()).toLowerCase(Locale.ROOT);
        if (failure instanceof SecurityException || message.contains("permission denied") || message.contains("eacces")
                || message.contains("eperm") || message.contains("operation not permitted")) return "permission denied";
        if (message.contains("enospc") || message.contains("no space left") || message.contains("quota")) return "drive full";
        if (message.contains("erofs") || message.contains("read-only")) return "read-only mount";
        if (message.contains("differs")) return "file contents did not match";
        return "I/O error";
    }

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

    private static MessageDigest sha256() throws IOException {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException missing) { throw new IOException("USB digest unavailable", missing); }
    }

    /** Bounded verification, without a second in-memory copy of a two-hour CSV. */
    private static boolean matches(InputStream input, long length, byte[] expected) throws IOException {
        MessageDigest readback = sha256();
        byte[] buffer = new byte[8192];
        while (length > 0) {
            int count = input.read(buffer, 0, (int) Math.min(length, buffer.length));
            if (count <= 0) return false;
            readback.update(buffer, 0, count);
            length -= count;
        }
        return input.read() == -1 && MessageDigest.isEqual(expected, readback.digest());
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

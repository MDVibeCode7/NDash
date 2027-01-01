// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Ordinary app-UID handoff on one mounted Gen5W USB volume. Never mounts or changes permissions. */
final class GearUsbExport {
    private static final String PART_SUFFIX = ".part";
    private static final String[] USB_PORTS = {"usb0", "usb1", "usb2"};
    private static final int MAX_PRESETS = 32, MAX_DIRECTORY_ENTRIES = 4096;
    private static final Pattern PRESET_BASENAME = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9 _().-]{0,119}");
    private final File storage;
    private final MountTable mounts;
    private final String appUsbFolder;

    interface MountTable { BufferedReader open() throws IOException; }
    interface AppDirectories { File[] list(); }
    interface SaveGuard { void check() throws Unavailable; }
    interface Content { void write(OutputStream out) throws IOException; }

    /** Backups are not presets: bind the choice to this reader, this mount and the listed file. */
    static final class BackupSource {
        final String name;
        final long length;
        private final GearUsbExport owner;
        private final Mount drive;
        private final File file;
        private final long modified;

        private BackupSource(GearUsbExport owner, Mount drive, File file, String name, long length) {
            this.owner = owner;
            this.drive = drive;
            this.file = file;
            this.name = name;
            this.length = length;
            modified = file.lastModified();
        }
    }

    private static final String BACKUP = ".ndashbackup";
    static final long MAX_BACKUP = 768L * 1024 * 1024;
    interface BackupReader<T> { T read(InputStream stream) throws IOException; }

    String saveBackup(Content content, AppDirectories folders, SaveGuard parked) throws IOException {
        if (content == null || parked == null) throw new IOException();
        // A theme can take a while to validate. Check again when its bytes actually reach
        // the volume, not just when the producer started or the final rename is due.
        Content bounded = output -> content.write(new OutputStream() {
            long remaining = MAX_BACKUP;
            @Override public void write(int b) throws IOException {
                parked.check();
                if (remaining == 0) throw new IOException();
                output.write(b);
                remaining--;
            }
            @Override public void write(byte[] data, int offset, int length) throws IOException {
                if (length < 0 || length > remaining) throw new IOException();
                while (length > 0) {
                    parked.check();
                    int n = Math.min(length, 32768);
                    output.write(data, offset, n);
                    offset += n;
                    remaining -= n;
                    length -= n;
                }
            }
        });
        return export("NDash-backup-" + System.currentTimeMillis() + "-", BACKUP, bounded, folders, parked);
    }

    List<BackupSource> listBackups(AppDirectories folders, SaveGuard parked) throws IOException {
        parked.check();
        Mount drive = selectedMount(null, null, true);
        List<BackupSource> results = new ArrayList<>();
        boolean readable = collectBackups(drive, drive.root, "", results, parked);
        parked.check();
        File scoped = appDirectory(drive, folders, true);
        if (scoped != null) readable |= collectBackups(drive, scoped, appUsbFolder + "/", results, parked);
        parked.check();
        requireSameMount(drive, drive.root, true);
        if (!readable) throw new Unavailable("Cannot list backups. Try a readable USB drive.");
        Collections.sort(results, (a, b) -> b.name.compareTo(a.name));
        return results;
    }

    private boolean collectBackups(Mount drive, File folder, String path, List<BackupSource> results,
                                   SaveGuard parked) throws IOException {
        parked.check();
        requireSameMount(drive, folder, true);
        parked.check();
        String[] names = folder.list();
        parked.check();
        requireSameMount(drive, folder, true);
        if (names == null) return false;
        if (names.length > MAX_DIRECTORY_ENTRIES) throw new Unavailable("Too many files. Try a smaller USB folder.");
        for (String name : names) {
            if (!name.endsWith(BACKUP) || !PRESET_BASENAME.matcher(name).matches()) continue;
            parked.check();
            File file = new File(folder, name);
            if (!file.equals(file.getCanonicalFile()) || !file.isFile() || !file.canRead()) continue;
            long length = file.length();
            if (length <= 0 || length > MAX_BACKUP) continue;
            requireSameMount(drive, file, true);
            if (results.size() == MAX_PRESETS) throw new Unavailable("Keep at most 32 backups on the drive and retry.");
            results.add(new BackupSource(this, drive, file, path + name, length));
        }
        return true;
    }

    void verifyBackup(BackupSource source, SaveGuard parked) throws IOException {
        parked.check();
        if (source == null || source.owner != this) throw new IOException();
        requireSameMount(source.drive, source.file, true);
        parked.check();
        if (!source.file.isFile() || source.file.length() != source.length || source.file.lastModified() != source.modified)
            throw new Unavailable("USB backup changed. Choose it again.");
    }

    <T> T readBackup(BackupSource source, SaveGuard parked, BackupReader<T> reader) throws IOException {
        verifyBackup(source, parked);
        T result;
        try (FileInputStream input = new FileInputStream(source.file)) {
            verifyBackup(source, parked);
            result = reader.read(new InputStream() {
                long remaining = source.length;
                @Override public int read() throws IOException {
                    parked.check();
                    if (remaining == 0) return -1;
                    int b = input.read();
                    if (b >= 0) remaining--;
                    return b;
                }
                @Override public int read(byte[] data, int offset, int length) throws IOException {
                    parked.check();
                    if (length == 0) return 0;
                    if (remaining == 0) return -1;
                    int n = input.read(data, offset, (int)Math.min(remaining, Math.min(length, 32768)));
                    if (n == 0) throw new IOException();
                    if (n > 0) remaining -= n;
                    return n;
                }
            });
            parked.check();
            if (input.getChannel().position() != source.length || input.read() != -1) throw new IOException();
        }
        verifyBackup(source, parked);
        return result;
    }

    /** Opaque selection from a list made by this exporter, on one exact mount. */
    static final class PresetSource {
        final String name;
        final DashPreset.Kind kind;
        private final GearUsbExport owner;
        private final Mount drive;
        private final File file;
        private final int length;
        private final long modified;

        private PresetSource(GearUsbExport owner, Mount drive, File file, String name, DashPreset.Kind kind, int length) {
            this.owner = owner;
            this.drive = drive;
            this.file = file;
            this.name = name;
            this.kind = kind;
            this.length = length;
            this.modified = file.lastModified();
        }
    }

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

    String saveAdvanced(String report, AppDirectories directories, SaveGuard guard) throws IOException {
        return saveAdvanced(report, directories, guard, SupportAttachments.NONE);
    }

    String saveAdvanced(String report, AppDirectories directories, SaveGuard guard, SupportAttachments attachments) throws IOException {
        if (!AdvancedLog.isReport(report)) throw new Unavailable("Review a completed advanced report while safely parked.");
        return saveReport(report, directories, guard, attachments);
    }

    String saveReport(String report, AppDirectories directories, SaveGuard guard) throws IOException {
        return saveReport(report, directories, guard, SupportAttachments.NONE);
    }

    String saveReport(String report, AppDirectories directories, SaveGuard guard, SupportAttachments attachments) throws IOException {
        if (guard == null || (!attachments.empty() && !AdvancedLog.isUnified(report))) {
            throw new Unavailable("Review a completed report while safely parked.");
        }
        guard.check();
        if (!GearReportStore.complete(report)) throw new Unavailable("The report is incomplete and was not exported.");
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        String prefix = AdvancedLog.isV10(report) ? "NDash-advanced-v10-"
                : AdvancedLog.isV9(report) ? "NDash-advanced-v9-"
                : AdvancedLog.isV8(report) ? "NDash-advanced-v8-"
                : AdvancedLog.isV7(report) ? "NDash-advanced-v7-" : AdvancedLog.isUnified(report) ? "NDash-advanced-v6-" : AdvancedLog.isReport(report) ? "NDash-advanced-"
                : OctaneEvidence.isReport(report) ? "NDash-octane-test-" : ManualGearCapture.isReport(report) ? "NDash-6MT-test-" : "NDash-gear-feedback-";
        return export(prefix, ".txt", out -> {
            guard.check();
            out.write(bytes);
            attachments.append(out, guard);
        }, directories, guard);
    }

    String saveCsv(String filename, Timeline trace, AppDirectories appDirectories) throws IOException {
        if (!filename.matches("NDash-(drive|run)-[0-9]{1,16}\\.csv")) throw new IOException("Invalid CSV filename");
        String prefix = filename.substring(0, filename.length() - 4) + "-";
        return export(prefix, ".csv", out -> SessionLog.exportCsv(trace, out), appDirectories);
    }

    String savePreset(DashPreset preset, AppDirectories appDirectories, SaveGuard parked) throws IOException {
        if (preset == null || parked == null) throw new IOException("No authorized NDash preset to save.");
        byte[] data = preset.bytes();
        String prefix = preset.kind == DashPreset.Kind.LOOK ? "NDash-look-" : "NDash-mydash-";
        try { return export(prefix, preset.kind.extension, out -> out.write(data), appDirectories, parked); }
        catch (Unavailable | Failure checked) { throw checked; }
        catch (IOException | SecurityException failure) { throw new Failure("preset destination", failure); }
    }

    /** Lists bounded candidates, not decoded presets. Nothing is read or applied until a choice is made. */
    List<PresetSource> listPresets(AppDirectories appDirectories) throws IOException {
        try {
            Mount drive = selectedMount(null, null, true);
            List<PresetSource> results = new ArrayList<>();
            boolean rootReadable = collectPresets(drive, drive.root, "", results);
            File folder = appDirectory(drive, appDirectories, true);
            boolean scopedReadable = folder != null && collectPresets(drive, folder, appUsbFolder + "/", results);
            requireSameMount(drive, drive.root, true);
            if (!rootReadable && !scopedReadable) {
                throw new Unavailable("USB folders could not be read. Try a readable storage-only drive.");
            }
            Collections.sort(results, (a, b) -> a.name.compareTo(b.name));
            return Collections.unmodifiableList(results);
        } catch (Unavailable unavailable) { throw unavailable; }
        catch (IOException | SecurityException failure) { throw new Failure("preset listing", failure); }
    }

    private boolean collectPresets(Mount drive, File directory, String path, List<PresetSource> results) throws IOException {
        requireSameMount(drive, directory, true);
        // API 19 File.list() snapshots a single directory. Bound processing and results, and never recurse.
        String[] names = directory.list();
        requireSameMount(drive, directory, true);
        if (names == null) return false;
        if (names.length > MAX_DIRECTORY_ENTRIES) {
            throw new Unavailable("Too many files in a USB folder. Use a drive with fewer files and retry.");
        }
        for (String name : names) {
            DashPreset.Kind kind = presetKind(name);
            if (kind == null) continue;
            File file = new File(directory, name);
            if (!file.equals(file.getCanonicalFile()) || !file.isFile() || !file.canRead()) continue;
            long length = file.length();
            if (length <= 0 || length > DashPreset.MAX_BYTES) continue;
            requireSameMount(drive, file, true);
            if (results.size() == MAX_PRESETS) {
                throw new Unavailable("Too many NDash presets on USB. Keep only the files you want to import and retry.");
            }
            results.add(new PresetSource(this, drive, file, path + name, kind, (int) length));
        }
        return true;
    }

    private static DashPreset.Kind presetKind(String name) {
        if (!PRESET_BASENAME.matcher(name).matches()) return null;
        String lower = name.toLowerCase(Locale.ROOT);
        for (DashPreset.Kind kind : DashPreset.Kind.values()) if (lower.endsWith(kind.extension)) return kind;
        return null;
    }

    /** Verifies the mount again around the bounded read; this method does not apply the result. */
    DashPreset readPreset(PresetSource source) throws IOException {
        requireSelection(source);
        byte[] data = new byte[DashPreset.MAX_BYTES + 1];
        int size = 0;
        try {
            requireSamePreset(source);
            try (InputStream input = new FileInputStream(source.file)) {
                requireSamePreset(source);
                while (size < data.length) {
                    int count = input.read(data, size, data.length - size);
                    if (count < 0) break;
                    if (count == 0) throw new IOException("USB preset read did not progress");
                    size += count;
                }
            }
            requireSamePreset(source);
            if (size != source.length) throw presetChanged();
        } catch (Unavailable unavailable) { throw unavailable; }
        catch (IOException | SecurityException failure) { throw new Failure("preset reading", failure); }
        DashPreset preset = DashPreset.read(source.kind, Arrays.copyOf(data, size));
        if (preset == null) throw new IOException("Invalid NDash preset. Export it again or choose the matching file type.");
        return preset;
    }

    /** On explicit confirmation, compare the exact previewed cosmetic code to a second bounded read. */
    void verifyPreset(PresetSource source, DashPreset previewed) throws IOException {
        DashPreset current = readPreset(source);
        if (previewed == null || previewed.kind != current.kind || !Arrays.equals(previewed.bytes(), current.bytes())) {
            throw presetChanged();
        }
    }

    /** Final, mount-table-only check before settings commit; never access the media itself on the UI thread. */
    void verifyPresetMount(PresetSource source) throws IOException {
        requireSelection(source);
        requireIdentity(source.drive, mountFromTable(source.drive.root, source.file, true));
    }

    private void requireSelection(PresetSource source) throws IOException {
        if (source == null || source.owner != this) throw new IOException("Choose a preset from this USB drive first.");
    }

    private void requireSamePreset(PresetSource source) throws IOException {
        requireSameMount(source.drive, source.file, true);
        if (!source.file.isFile() || source.file.length() != source.length || source.file.lastModified() != source.modified) {
            throw presetChanged();
        }
    }

    private static Unavailable presetChanged() { return new Unavailable("USB preset changed. Reopen the USB preset list."); }

    /** Returns the verified location relative to USB. Never reports an internal copy as USB. */
    private String export(String prefix, String extension, Content content, AppDirectories appDirectories) throws IOException {
        return export(prefix, extension, content, appDirectories, null);
    }

    private String export(String prefix, String extension, Content content, AppDirectories appDirectories,
                          SaveGuard parked) throws IOException {
        final Mount drive;
        try {
            checkSave(parked);
            drive = selectedMount();
        }
        catch (Unavailable unavailable) { throw unavailable; }
        catch (IOException | SecurityException failure) { throw new Failure("mount check", failure); }
        try { return copy(drive, drive.root, prefix, extension, content, parked); }
        catch (Failure rootFailure) {
            if (!rootFailure.useAppDirectory) throw rootFailure;
            checkSave(parked);
            File scoped = appDirectory(drive, appDirectories, false);
            if (scoped == null) throw rootFailure;
            return appUsbFolder + "/" + copy(drive, scoped, prefix, extension, content, parked);
        }
    }

    private static void checkSave(SaveGuard parked) throws Unavailable { if (parked != null) parked.check(); }

    private File appDirectory(Mount drive, AppDirectories directories, boolean readingPreset) throws IOException {
        requireSameMount(drive, drive.root, readingPreset);
        File[] candidates;
        try { candidates = directories.list(); }
        catch (RuntimeException unavailable) { return null; }
        requireSameMount(drive, drive.root, readingPreset);
        if (candidates == null) return null;
        File expected = new File(drive.root, appUsbFolder);
        if (!expected.isDirectory() || !expected.equals(expected.getCanonicalFile())) return null;
        for (File entry : candidates) {
            if (entry != null && expected.equals(entry.getCanonicalFile())) return expected;
        }
        return null;
    }

    private String copy(Mount drive, File directory, String prefix, String extension, Content content,
                        SaveGuard parked) throws IOException {
        boolean presetCopy = parked != null;
        String stage = "file creation";
        File temporary = null, target = null;
        boolean reserved = false;
        boolean moved = false;
        boolean saved = false;
        try {
            checkSave(parked);
            requireSameMount(drive, directory);
            checkSave(parked);
            temporary = File.createTempFile(prefix, extension + PART_SUFFIX, directory);
            String name = temporary.getName();
            target = new File(directory, name.substring(0, name.length() - PART_SUFFIX.length()));
            File stagingPath = presetCopy ? temporary : directory;
            File finalPath = presetCopy ? target : directory;
            requireSameMount(drive, stagingPath);
            if (!temporary.getCanonicalFile().equals(temporary)) throw new IOException("Unsafe temporary destination");
            stage = "file write";
            MessageDigest written = sha256();
            long length;
            checkSave(parked);
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                requireSameMount(drive, stagingPath);
                checkSave(parked);
                content.write(new DigestOutputStream(output, written));
                length = output.getChannel().position();
                stage = "flush";
                checkSave(parked);
                output.getFD().sync();
            }
            stage = "file finalization";
            requireSameMount(drive, stagingPath);
            if (presetCopy) {
                requireSameMount(drive, finalPath);
                checkSave(parked);
                // Exclusive reservation also rejects dangling symlinks that File.exists() can miss.
                if (!target.createNewFile()) throw new IOException("Could not finalize a new USB file");
                reserved = true;
                requireSameMount(drive, stagingPath);
                requireSameMount(drive, finalPath);
                if (!target.isFile() || target.length() != 0) {
                    throw new Unavailable("USB destination changed. Retry with one USB drive.");
                }
            }
            if ((!presetCopy && target.exists()) || !target.getCanonicalFile().equals(target)) {
                throw new IOException("Could not finalize a new USB file");
            }
            checkSave(parked);
            if (!temporary.renameTo(target)) throw new IOException("Could not finalize a new USB file");
            moved = true;
            stage = "readback verification";
            requireSameMount(drive, finalPath);
            if (!target.equals(target.getCanonicalFile()) || !target.isFile() || target.length() != length) {
                throw new IOException("USB readback differs");
            }
            try (InputStream input = new FileInputStream(target)) {
                if (presetCopy) requireSameMount(drive, finalPath);
                if (!matches(input, length, written.digest(), BACKUP.equals(extension) ? parked : null)) throw new IOException("USB readback differs");
            }
            requireSameMount(drive, finalPath);
            checkSave(parked);
            saved = true;
            return target.getName();
        } catch (Unavailable unavailable) {
            throw unavailable;
        } catch (IOException | SecurityException failure) {
            throw new Failure(stage, failure);
        } finally {
            if (!saved && temporary != null) {
                removeIncomplete(drive, moved ? target : temporary, presetCopy, false);
                if (reserved && !moved) removeIncomplete(drive, target, true, true);
            }
        }
    }

    private void removeIncomplete(Mount drive, File file, boolean checkFile, boolean emptyOnly) {
        try {
            requireSameMount(drive, checkFile ? file : file.getParentFile());
            // Best effort only on the original mount. Never touch a newly inserted drive.
            if (!emptyOnly || (file.isFile() && file.length() == 0)) file.delete();
        } catch (IOException | SecurityException ignored) { }
    }

    private void requireSameMount(Mount expected, File directory) throws IOException {
        requireSameMount(expected, directory, false);
    }

    private void requireSameMount(Mount expected, File path, boolean readingPreset) throws IOException {
        requireIdentity(expected, selectedMount(expected.root, path, readingPreset));
        if ((!path.equals(expected.root) && !path.getPath().startsWith(expected.root.getPath() + File.separator))
                || !path.equals(path.getCanonicalFile())) {
            if (readingPreset) throw presetChanged();
            throw new Unavailable("USB destination changed. Retry with one USB drive.");
        }
    }

    private Mount selectedMount() throws IOException { return selectedMount(null, null, false); }

    private static void requireIdentity(Mount expected, Mount current) throws Unavailable {
        if (!current.root.equals(expected.root) || !current.identity.equals(expected.identity)) {
            throw new Unavailable("USB drive changed. Reinsert one drive and retry.");
        }
    }

    private Mount selectedMount(File originalRoot, File directory, boolean readingPreset) throws IOException {
        Mount found = mountFromTable(originalRoot, directory, readingPreset);
        if (!found.root.isDirectory() || !found.root.equals(found.root.getCanonicalFile())) throw unsupported(readingPreset);
        return found;
    }

    private Mount mountFromTable(File originalRoot, File directory, boolean readingPreset) throws IOException {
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
                    if (readingPreset) throw new Unavailable("The USB preset path is on a separate mount. Copy presets to the USB root and retry.");
                    throw new Unavailable("The USB save folder is on a separate mount. Try another storage-only drive.");
                }
                for (String port : USB_PORTS) {
                    File root = new File(storage, port);
                    if (!point.equals(mountPath(root))) continue;
                    if (found != null) throw new Unavailable("Multiple USB mounts found. Leave just one storage drive inserted.");
                    int separator = line.indexOf(" - ");
                    String[] tail = separator < 0 ? new String[0] : line.substring(separator + 3).split(" +");
                    boolean media = fields[3].equals("/") && tail.length == 3 && isMediaFilesystem(tail[0]);
                    boolean mountRw = hasFlag(fields[5], "rw"), fsRw = media && hasFlag(tail[2], "rw");
                    boolean accessible = media && (readingPreset
                            ? (mountRw || hasFlag(fields[5], "ro")) && (fsRw || hasFlag(tail[2], "ro"))
                            : mountRw && fsRw);
                    found = new Mount(root, line, accessible);
                }
            }
        }
        if (found == null) throw new Unavailable("No mounted USB drive found. Insert one and wait for the radio to recognize it.");
        if (!found.accessible) throw unsupported(readingPreset);
        return found;
    }

    private static Unavailable unsupported(boolean readingPreset) {
        return new Unavailable(readingPreset ? "That USB mount is not a supported storage drive. Try another drive."
                : "That USB mount is read-only or unsupported. Try another storage-only drive.");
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
    private static boolean matches(InputStream input, long length, byte[] expected, SaveGuard guard) throws IOException {
        MessageDigest readback = sha256();
        byte[] buffer = new byte[8192];
        while (length > 0) {
            checkSave(guard);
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
        final boolean accessible;
        Mount(File root, String identity, boolean accessible) {
            this.root = root; this.identity = identity; this.accessible = accessible;
        }
    }
}

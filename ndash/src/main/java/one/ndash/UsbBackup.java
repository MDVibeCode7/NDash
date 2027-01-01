// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import one.ndash.CommunityCatalog.Design;
import one.ndash.CommunityCatalog.Row;
import one.ndash.GearUsbExport.BackupSource;
import one.ndash.GearUsbExport.SaveGuard;
import one.ndash.GearUsbExport.Unavailable;

/** Worker only. A closed, uncompressed sequence, not a filesystem archive. No input paths,
 * preferences files, object deserialization, network access, catalogue or capture reports. */
final class UsbBackup {
    private static final int MAGIC = 0x4e444201; // NDB 1
    private static final int DISPLAY = 32768, MAX_STARS = 1024;
    private static final String LEGACY_MY_DASH = "mydash.enabled.v1";
    private static final Object TRANSFER = new Object(); // Also serialize across Activity recreation.
    private final File root, drives, runs, staging;
    private final SharedPreferences display, likes;
    private final CommunityLibrary library;
    private final GearUsbExport usb;
    private final GearUsbExport.AppDirectories directories;
    private final SaveGuard guard;
    private final byte[] buffer = new byte[32768];

    UsbBackup(Context context, GearUsbExport usb, GearUsbExport.AppDirectories directories, SaveGuard guard)
            throws IOException {
        guard.check();
        this.guard = guard;
        this.usb = usb;
        this.directories = directories;
        root = context.getFilesDir().getCanonicalFile();
        drives = new File(root, "sessions");
        runs = new File(root, "runs");
        staging = new File(root, ".usb-restore-v1");
        library = new CommunityLibrary(root);
        likes = ThemeShelf.favourites(context);
        display = context.getSharedPreferences("dashboard", Context.MODE_PRIVATE);
    }

    private static void require(boolean ok) throws IOException { if (!ok) throw new IOException("Invalid backup"); }

    private static MessageDigest digest() throws IOException {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException unavailable) { throw new IOException(unavailable); }
    }

    private static void safe(File file) throws IOException {
        require(file.equals(file.getCanonicalFile()));
    }

    // On KitKat exists() follows links and can report false for a dangling link.
    // Never let a same-filesystem rename replace even that private directory entry.
    private static boolean occupied(File target) throws IOException {
        safe(target);
        if (target.exists()) return true;
        File parent = target.getParentFile();
        if (!parent.exists()) return false;
        String[] names = parent.list();
        require(names != null);
        for (String name : names) require(!name.equals(target.getName()));
        return false;
    }

    private static void mkdir(File folder) throws IOException {
        safe(folder);
        require(folder.isDirectory() || folder.mkdir());
        safe(folder);
    }

    // These names are ASCII and at most 160 bytes. Validate their exact grammar before use.
    private static String identifier(DataInputStream in) throws IOException {
        int size = in.readUnsignedByte();
        require(size > 0 && size <= 160);
        byte[] bytes = new byte[size];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static void identifier(DataOutputStream out, String id) throws IOException {
        require(id.length() > 0 && id.length() <= 160);
        out.writeByte(id.length());
        out.writeBytes(id);
    }

    private static String count(int n, String noun) { return n + " " + noun + (n == 1 ? "" : "s"); }

    private static int bounded(int n, long limit) throws IOException {
        require(n >= 0 && n <= limit);
        return n;
    }

    private static byte[] block(DataInputStream in, int limit) throws IOException {
        byte[] bytes = new byte[bounded(in.readInt(), limit)];
        in.readFully(bytes);
        return bytes;
    }

    private static void block(DataOutputStream out, byte[] data) throws IOException {
        out.writeInt(data.length);
        out.write(data);
    }

    private void transfer(InputStream input, OutputStream out, long length) throws IOException {
        while (length > 0) {
            guard.check();
            int n = input.read(buffer, 0, (int)Math.min(length, buffer.length));
            require(n > 0);
            guard.check();
            out.write(buffer, 0, n);
            length -= n;
        }
    }

    private Set<String> favourites() throws IOException {
        Set<String> stars = likes.getStringSet("stars", Collections.<String>emptySet());
        bounded(stars.size(), MAX_STARS);
        for (String key : stars) require(ThemeShelf.validFavourite(key));
        return new TreeSet<>(stars);
    }

    // Garage bindings belong to this installation. Reuse the radio allowlist and all its
    // semantic checks, but not the size of a compressed NEMESIS settings slot or its opt-in.
    private Map<String,Object> settings() {
        Map<String,Object> values = new TreeMap<>();
        for (Map.Entry<String,?> entry : display.getAll().entrySet()) {
            String key = entry.getKey();
            if (RadioSnapshot.includes(key) && !GarageProfiles.PREF.equals(key)) values.put(key, entry.getValue());
        }
        return values;
    }

    private static byte[] snapshot(Map<String,Object> values) throws IOException {
        byte[] data = RadioSnapshot.write(values);
        if (data == null) return new byte[0];
        DashboardSnapshot.checked(data);
        return data;
    }

    private List<File> downloads() throws IOException {
        File dir = library.activeFile().getParentFile();
        safe(dir);
        List<File> found = new ArrayList<>();
        if (!dir.exists()) return found;
        File[] files = dir.listFiles();
        require(files != null);
        for (File file : files) if (CommunityLibrary.downloadName(file.getName())) {
            safe(file);
            require(file.isFile());
            found.add(file);
            bounded(found.size(), CommunityLibrary.MAX_DOWNLOADS);
        }
        return found;
    }

    private byte[] theme(File file, boolean active) throws IOException {
        guard.check();
        safe(file);
        long length = file.length();
        require(file.isFile() && length > 0 && length <= CommunityLibrary.MAX_RECORD);
        byte[] data = new byte[(int)length];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            in.readFully(data);
            require(in.read() == -1);
        }
        Design design = CommunityLibrary.verifiedRecord(data, active);
        require(active || library.saved(design.row).equals(file));
        return data;
    }

    private void recording(DataOutputStream out, File file, RunHistory.Entry run) throws IOException {
        guard.check();
        safe(file);
        long length = file.length();
        require(file.isFile() && length > 0 && length <= (run == null ? SessionLog.MAX_BYTES : RunHistory.MAX_BYTES));
        if (run == null) SessionLog.validateArchive(file, Integer.MAX_VALUE, -1, guard::check);
        else RunHistory.validateArchive(file, run, guard::check);
        identifier(out, file.getName());
        out.writeInt((int)length);
        try (FileInputStream input = new FileInputStream(file)) {
            transfer(input, out, length);
            require(input.read() == -1);
        }
    }

    private void write(OutputStream stream) throws IOException {
        guard.check();
        MessageDigest hash = digest();
        BufferedOutputStream buffered = new BufferedOutputStream(stream);
        DataOutputStream out = new DataOutputStream(new DigestOutputStream(buffered, hash));
        out.writeInt(MAGIC);
        block(out, snapshot(settings()));
        Set<String> stars = favourites();
        out.writeInt(stars.size());
        for (String key : stars) identifier(out, key);
        List<File> saved = downloads();
        out.writeInt(saved.size());
        for (File file : saved) block(out, theme(file, false));
        File active = library.activeFile();
        block(out, active.exists() ? theme(active, true) : new byte[0]);
        safe(drives);
        safe(runs);
        List<SessionLog.Entry> logs = SessionLog.list(drives);
        out.writeInt(bounded(logs.size(), SessionLog.MAX_SESSIONS));
        for (SessionLog.Entry entry : logs) recording(out, new File(drives, entry.id), null);
        List<RunHistory.Entry> history = RunHistory.list(runs);
        out.writeInt(bounded(history.size(), RunHistory.LIMIT));
        for (RunHistory.Entry entry : history) recording(out, new File(runs, entry.id), entry);
        guard.check();
        buffered.write(hash.digest());
        buffered.flush(); // GearUsbExport syncs, reserves a new file, publishes, then verifies readback.
    }

    String save() throws IOException {
        synchronized (TRANSFER) {
            guard.check();
            return usb.saveBackup(this::write, directories, guard);
        }
    }

    List<BackupSource> list() throws IOException { return usb.listBackups(directories, guard); }

    /** No staging paths, mutable Android views, large designs or log samples survive review. */
    static final class Review {
        final BackupSource source;
        final String summary;
        final boolean canApply;
        private final byte[] hash;
        private final Set<String> additions;
        private final Map<String,Object> displayChanges;
        private Review(BackupSource source, String summary, boolean canApply, byte[] hash,
                       Set<String> additions, Map<String,Object> displayChanges) {
            this.source = source;
            this.summary = summary;
            this.canApply = canApply;
            this.hash = hash;
            this.additions = additions;
            // A local legacy choice can change a proposed value without changing its key or count.
            this.displayChanges = new TreeMap<>(displayChanges);
        }
    }

    Review preview(BackupSource source) throws IOException { return transfer(source, null, false).review; }
    Result restore(Review reviewed, boolean apply) throws IOException { return transfer(reviewed.source, reviewed, apply); }

    static final class Result {
        final Review review;
        final Design applied;
        Result(Review review, Design applied) { this.review = review; this.applied = applied; }

        boolean changesAppearance() {
            if (applied != null || !review.displayChanges.isEmpty()) return true;
            for (String item : review.additions) if (ThemeShelf.validFavourite(item)) return true;
            return false;
        }
    }

    private Result transfer(BackupSource source, Review reviewed, boolean apply) throws IOException {
        synchronized (TRANSFER) {
            guard.check();
            mkdir(staging);
            // Reclaim only our own unpublished private parts after process death, never live files.
            File[] stale = staging.listFiles();
            require(stale != null);
            for (File file : stale) {
                guard.check();
                if (file.getName().matches("item-[-0-9]+\\.part")) {
                    safe(file);
                    require(file.isFile() && file.delete());
                }
            }
            Plan plan = new Plan();
            try {
                Review current = usb.readBackup(source, guard, input -> plan.read(source, input));
                if (reviewed == null) return new Result(current, null);
                if (!MessageDigest.isEqual(reviewed.hash, current.hash) || !current.summary.equals(reviewed.summary)
                        || !current.additions.equals(reviewed.additions) || current.canApply != reviewed.canApply
                        || !current.displayChanges.equals(reviewed.displayChanges))
                    throw new Unavailable("Backup or local files changed. Review the file again.");
                require(!apply || current.canApply);
                plan.publish(source, apply);
                return new Result(current, apply ? plan.active : null);
            } finally {
                for (File part : plan.parts) part.delete();
                staging.delete();
            }
        }
    }

    private final class Plan {
        final List<File> parts = new ArrayList<>();
        final Map<File,File> pending = new TreeMap<>();
        final Set<File> seen = new HashSet<>();
        final Set<String> additions = new HashSet<>();
        final Map<String,Object> before = settings();
        final Map<String,Object> changes = new TreeMap<>();
        Set<String> oldStars, stars;
        Design active;
        File activePart, extraDownload;
        int kept;

        private File stage(InputStream input, int length) throws IOException {
            guard.check();
            File part = File.createTempFile("item-", ".part", staging);
            parts.add(part);
            try (FileOutputStream out = new FileOutputStream(part)) {
                transfer(input, out, length);
                guard.check();
                out.getFD().sync();
            }
            require(part.length() == length);
            return part;
        }

        private File stage(byte[] data) throws IOException {
            return stage(new ByteArrayInputStream(data), data.length);
        }

        // Never rename over a live file, including a damaged download or an empty recording.
        private boolean add(File destination, File part) throws IOException {
            require(seen.add(destination));
            if (occupied(destination)) {
                require(destination.isFile());
                kept++;
                return false;
            }
            pending.put(destination, part);
            additions.add(destination.getName());
            return true;
        }

        private int recordings(DataInputStream in, boolean run) throws IOException {
            File dir = run ? runs : drives;
            safe(dir);
            int limit = run ? RunHistory.LIMIT : SessionLog.MAX_SESSIONS;
            int used = run ? RunHistory.list(dir).size() : SessionLog.list(dir).size();
            int count = bounded(in.readInt(), limit);
            for (int i = 0; i < count; i++) {
                guard.check();
                String id = identifier(in);
                RunHistory.Entry entry = run ? RunHistory.entry(id) : null;
                require(run ? entry != null : SessionLog.archiveName(id));
                int length = bounded(in.readInt(), run ? RunHistory.MAX_BYTES : SessionLog.MAX_BYTES);
                File part = stage(in, length);
                if (run) RunHistory.validateArchive(part, entry, guard::check);
                else SessionLog.validateArchive(part, Integer.MAX_VALUE, -1, guard::check);
                if (add(new File(dir, id), part)) used++;
            }
            if (used > limit) throw new Unavailable(run ? "Not enough free run slots. Keep the backup and free space first."
                    : "Not enough free drive slots. Keep the backup and free space first.");
            return count;
        }

        private int display(DataInputStream in) throws IOException {
            byte[] bytes = block(in, DISPLAY);
            if (bytes.length == 0) return 0;
            Map<String,Object> values = DashboardSnapshot.checked(bytes);
            require(!values.containsKey(GarageProfiles.PREF));
            changes.putAll(values);
            changes.keySet().removeAll(before.keySet());
            keepLocalVisibility();
            // A composite Shift Lab setup takes precedence over both older controls on load.
            // Do not import a competing setup or its obsolete fallback values.
            if (before.containsKey(ShiftLab.PREF) || (changes.containsKey(ShiftLab.PREF)
                    && (before.containsKey(ShiftLab.LEGACY_LIGHT) || before.containsKey(ShiftLab.LEGACY_MODE)))) {
                changes.remove(ShiftLab.PREF);
                changes.remove(ShiftLab.LEGACY_LIGHT);
                changes.remove(ShiftLab.LEGACY_MODE);
            }
            keepLocalColours();
            Map<String,Object> merged = new TreeMap<>(before);
            merged.putAll(changes);
            snapshot(merged);
            return values.size();
        }

        private void keepLocalColours() {
            // A style without a colour flag uses its signature by default, except Classic.
            boolean signature = before.containsKey(InstrumentStyle.KEY)
                    && !InstrumentStyle.CLASSIC.name().equals(before.get(InstrumentStyle.KEY))
                    && !Boolean.FALSE.equals(before.get(InstrumentStyle.COLORS));
            if (signature) changes.remove(InstrumentStyle.COLORS);

            // Never pair one installation's activation switch with the other's RGB values.
            if (before.containsKey(CustomLook.PREF_ACTIVE) || before.containsKey(CustomLook.PREF_LOOK)) {
                changes.remove(CustomLook.PREF_ACTIVE);
                changes.remove(CustomLook.PREF_LOOK);
            } else if (signature || before.containsKey("theme")) {
                // Missing RGB values may be recovered for editing, but not activated over a local choice.
                changes.remove(CustomLook.PREF_ACTIVE);
            }
            if (!before.containsKey("theme") && !Boolean.TRUE.equals(before.get(CustomLook.PREF_ACTIVE))) return;

            // A non-Classic style could implicitly select a different palette. Only add its
            // geometry when the combined preferences explicitly use the manual colours.
            Object style = changes.get(InstrumentStyle.KEY);
            Object colours = before.containsKey(InstrumentStyle.COLORS)
                    ? before.get(InstrumentStyle.COLORS) : changes.get(InstrumentStyle.COLORS);
            if (style != null && !InstrumentStyle.CLASSIC.name().equals(style) && !Boolean.FALSE.equals(colours)) {
                changes.remove(InstrumentStyle.KEY);
                changes.remove(InstrumentStyle.COLORS);
            }
        }

        private void keepLocalVisibility() {
            if (before.containsKey(DashboardPages.KEY)) {
                changes.remove(LEGACY_MY_DASH);
                return;
            }
            String incoming = (String)changes.get(DashboardPages.KEY);
            if (incoming == null || !before.containsKey(LEGACY_MY_DASH)) return;
            boolean visible = Boolean.TRUE.equals(before.get(LEGACY_MY_DASH));
            DashboardPages pages = DashboardPages.restore(incoming, false); // Already validated.
            DashboardPages.Dashboard myDash = DashboardPages.Dashboard.MY_DASH;
            if ((pages.index(myDash) >= 0) == visible) return;
            if (!visible && pages.count() == 1) {
                // The backup shows only My Dash. Keep the existing tabs rather than hiding all.
                changes.remove(DashboardPages.KEY);
            } else {
                // Preserve the other rows and use the ordinary hidden-start fallback.
                changes.put(DashboardPages.KEY, pages.toggle(myDash).encode());
            }
        }

        private int stars(DataInputStream in) throws IOException {
            oldStars = favourites();
            stars = new TreeSet<>();
            int count = bounded(in.readInt(), MAX_STARS);
            for (int i = 0; i < count; i++) {
                String key = identifier(in);
                require(ThemeShelf.validFavourite(key) && stars.add(key));
            }
            stars.removeAll(oldStars);
            additions.addAll(stars);
            stars.addAll(oldStars);
            bounded(stars.size(), MAX_STARS);
            return count;
        }

        private int themes(DataInputStream in) throws IOException {
            int used = downloads().size();
            int count = bounded(in.readInt(), CommunityLibrary.MAX_DOWNLOADS);
            Map<File,Row> rows = new TreeMap<>();
            for (int i = 0; i < count; i++) {
                guard.check();
                byte[] data = block(in, CommunityLibrary.MAX_RECORD);
                Design design = CommunityLibrary.verifiedRecord(data, false);
                File target = library.saved(design.row);
                rows.put(target, design.row);
                if (add(target, stage(data))) used++;
            }
            if (used > CommunityLibrary.MAX_DOWNLOADS)
                throw new Unavailable("Not enough download slots. Keep the backup and free space first.");
            byte[] data = block(in, CommunityLibrary.MAX_RECORD);
            if (data.length != 0) {
                guard.check();
                active = CommunityLibrary.verifiedRecord(data, true);
                File saved = library.saved(active.row);
                if (rows.containsKey(saved)) require(active.row.matches(rows.get(saved)));
                else if (!occupied(saved) && used < CommunityLibrary.MAX_DOWNLOADS) {
                    // Even a removed-but-active revision can be recovered for later parked preview.
                    extraDownload = saved;
                    add(saved, stage(CommunityLibrary.record(active, false)));
                }
                if (!occupied(library.activeFile())) activePart = stage(data);
            }
            return count;
        }

        Review read(BackupSource source, InputStream input) throws IOException {
            guard.check();
            MessageDigest hash = digest();
            DigestInputStream body = new DigestInputStream(new BufferedInputStream(input), hash);
            DataInputStream in = new DataInputStream(body);
            require(in.readInt() == MAGIC);
            int settings = display(in), favourites = stars(in), saved = themes(in);
            int drives = recordings(in, false), runs = recordings(in, true);
            body.on(false);
            byte[] fingerprint = hash.digest(), expected = new byte[32];
            in.readFully(expected);
            require(in.read() == -1 && MessageDigest.isEqual(fingerprint, expected));
            guard.check();
            String summary = source.name + "\n" + count(settings, "display setting") + " (" + changes.size() + " new), "
                    + count(saved, "download") + ", " + count(favourites, "favourite") + ", "
                    + count(drives, "drive") + ", " + count(runs, "run") + ".\n"
                    + "Adds missing items only. Keeps current settings and " + count(kept, "same-name file") + ".";
            if (active != null) {
                summary += "\nPrevious theme: " + active.row.name + " by " + active.row.by
                        + (active.row.freeform() ? active.matchMenus ? " · Match theme" : " · Keep my colours" : "")
                        + (activePart == null ? ". Current theme kept." : ".");
                if (extraDownload != null) summary += " An active-only theme can be saved as a download.";
                else if (!seen.contains(library.saved(active.row)) && !library.saved(active.row).exists())
                    summary += " No spare download slot for this active-only theme.";
            }
            return new Review(source, summary, activePart != null, fingerprint, additions, changes);
        }

        private void publish(BackupSource source, boolean apply) throws IOException {
            if (apply) {
                if (extraDownload != null) pending.remove(extraDownload);
                pending.put(library.activeFile(), activePart);
            }
            guard.check();
            for (File target : pending.keySet()) {
                guard.check();
                mkdir(target.getParentFile());
                require(!occupied(target));
            }
            require(before.equals(settings()) && oldStars.equals(favourites()));
            usb.verifyBackup(source, guard);
            // Only complete synced files enter the live stores. A process kill between renames
            // leaves a valid additive prefix; retry skips it and completes the rest.
            List<File> published = new ArrayList<>();
            try {
                for (Map.Entry<File,File> item : pending.entrySet()) {
                    File target = item.getKey();
                    require(!occupied(target));
                    guard.check();
                    require(item.getValue().renameTo(target));
                    published.add(target);
                }
                guard.check();
                if (!stars.equals(oldStars) && !likes.edit().putStringSet("stars", stars).commit()) {
                    // Even a failed Android commit can have changed the in-memory map.
                    likes.edit().putStringSet("stars", oldStars).commit();
                    throw new IOException();
                }
                if (!changes.isEmpty()) {
                    SharedPreferences.Editor editor = display.edit();
                    for (Map.Entry<String,Object> change : changes.entrySet()) {
                        String key = change.getKey();
                        Object value = change.getValue();
                        if (value instanceof String) editor.putString(key, (String)value);
                        else if (value instanceof Boolean) editor.putBoolean(key, (Boolean)value);
                        else editor.putInt(key, (Integer)value);
                    }
                    guard.check();
                    if (!editor.commit()) {
                        SharedPreferences.Editor rollback = display.edit();
                        for (String key : changes.keySet()) rollback.remove(key);
                        rollback.commit();
                        throw new IOException();
                    }
                }
            } catch (IOException | RuntimeException problem) {
                for (File target : published) target.renameTo(pending.get(target));
                throw problem;
            }
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import one.ndash.CommunityCatalog.Check;
import one.ndash.CommunityCatalog.Design;
import one.ndash.CommunityCatalog.Row;
import static one.ndash.CommunityCatalog.require;

/** App-private, never included in Garage, radio backup, presets or telemetry. */
final class CommunityLibrary {
    static final int MAX_DOWNLOADS = 24;
    // Optional marker before the length in an opted-in V3 active record only. It cannot
    // be a valid body length. Existing records and downloads retain their exact format.
    private static final int MATCH_MENUS = 0x4d4e5533;
    private final File dir, catalog, active;

    CommunityLibrary(File files) {
        dir = new File(files, "community-v2");
        catalog = new File(dir, "index");
        active = new File(dir, "active");
    }

    // Only the final same-directory rename publishes the worker's synced bytes. It runs on the
    // foreground thread, in the same turn as the last owner, Wi-Fi (if required) and Park checks.
    static final class Stage {
        private final File temp, target;
        Stage(File temp, File target) { this.temp = temp; this.target = target; }
        void publish(Check check) throws IOException {
            try {
                check.check();
                require(temp.renameTo(target));
            } finally { discard(); }
        }
        void discard() { temp.delete(); }
    }

    private Stage stage(File target, byte[] data, Check check) throws IOException {
        check.check();
        require(dir.isDirectory() || dir.mkdir());
        check.check();
        File temp = File.createTempFile("writing-", ".part", dir);
        boolean ready = false;
        try {
            check.check();
            try (FileOutputStream out = new FileOutputStream(temp)) {
                check.check();
                out.write(data);
                out.getFD().sync();
            }
            check.check();
            ready = true;
            return new Stage(temp, target);
        } finally { if (!ready) temp.delete(); }
    }

    private static void header(DataOutputStream out, Row row) throws IOException {
        out.writeUTF(row.localId()); out.writeUTF(row.revision); out.writeUTF(row.rev);
        out.writeUTF(row.name); out.writeUTF(row.by); out.writeUTF(row.published);
        out.writeBoolean(row.featured); out.writeUTF(row.digest);
    }

    private static Row header(DataInputStream in) throws IOException {
        String id = in.readUTF();
        boolean v3 = id.startsWith(":");
        return new Row(v3, v3 ? id.substring(1) : id, in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF(),
                in.readUTF(), in.readBoolean(), in.readUTF());
    }

    Stage index(List<Row> rows, Check check) throws IOException {
        require(rows.size() <= CommunityCatalog.MAX_ROWS);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(rows.size());
            for (Row row : rows) header(out, row);
        }
        return stage(catalog, bytes.toByteArray(), check);
    }

    List<Row> index() {
        List<Row> rows = new ArrayList<>();
        if (!catalog.isFile() || catalog.length() > 65536) return rows;
        try (DataInputStream in = input(catalog)) {
            int count = in.readInt();
            require(count >= 0 && count <= CommunityCatalog.MAX_ROWS);
            for (int i = 0; i < count; i++) rows.add(header(in));
            require(in.read() == -1);
        } catch (IOException | RuntimeException corrupt) { rows.clear(); }
        return rows;
    }

    private static DataInputStream input(File file) throws IOException {
        return new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
    }

    File saved(Row row) {
        return new File(dir, (row.freeform() ? "saved-v3_" : "saved-") + row.revision);
    }

    static boolean downloadName(String name) { return name.matches("saved-(?:v3_)?[A-Za-z0-9]{20}"); }

    List<Row> downloads() {
        ArrayList<Row> rows = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) for (File file : files) {
            if (!downloadName(file.getName())) continue;
            try (DataInputStream in = input(file)) {
                Row row = header(in);
                if (saved(row).equals(file)) rows.add(row);
            } catch (IOException | RuntimeException ignored) { /* Never preview a broken entry. */ }
            if (rows.size() == MAX_DOWNLOADS) break;
        }
        return rows;
    }

    private Stage store(File file, Design design, boolean matchMenus, Check check) throws IOException {
        require(!matchMenus || (file.equals(active) && design.row.freeform()));
        return stage(file, record(design, matchMenus), check);
    }

    static byte[] record(Design design, boolean matchMenus) throws IOException {
        require(!matchMenus || design.row.freeform());
        String data = design.theme.encode();
        require(CommunityCatalog.digest(data).equals(design.row.digest));
        byte[] body = data.getBytes(StandardCharsets.UTF_8);
        require(design.row.freeform() == (design.theme.freeform != null));
        require(body.length <= (design.row.freeform() ? Freeform.BYTES : CreatorArtJson.LIMIT));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            header(out, design.row);
            if (matchMenus) out.writeInt(MATCH_MENUS);
            out.writeInt(body.length);
            out.write(body);
        }
        return bytes.toByteArray();
    }

    static final int MAX_RECORD = Freeform.BYTES + 1024;
    File activeFile() { return active; }

    private Design read(File file) throws IOException {
        require(file.length() <= MAX_RECORD);
        try (DataInputStream in = input(file)) { return parse(in, file.equals(active)); }
    }

    // A USB file cannot use a valid digest on a repaired or noncanonical design to smuggle extra data.
    static Design verifiedRecord(byte[] bytes, boolean active) throws IOException {
        require(bytes.length <= MAX_RECORD);
        Design design = parse(new DataInputStream(new java.io.ByteArrayInputStream(bytes)), active);
        require(java.util.Arrays.equals(bytes, record(design, design.matchMenus)));
        return design;
    }

    private static Design parse(DataInputStream in, boolean active) throws IOException {
        try {
            Row row = header(in);
            int length = in.readInt();
            boolean matchMenus = length == MATCH_MENUS;
            if (matchMenus) {
                require(active && row.freeform());
                length = in.readInt();
            }
            require(length > 0 && length <= (row.freeform() ? Freeform.BYTES : CreatorArtJson.LIMIT));
            byte[] body = new byte[length];
            in.readFully(body);
            require(in.read() == -1);
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
            require(CommunityCatalog.digest(json).equals(row.digest));
            CreatorTheme theme = CreatorTheme.parse(json);
            require(row.freeform() == (theme.freeform != null));
            require(theme.name.equals(row.name) && theme.by.equals(row.by));
            return new Design(row, theme, matchMenus);
        } catch (RuntimeException malformed) { throw new IOException(malformed); }
    }

    Stage download(Design design, Check check) throws IOException {
        check.check();
        require(saved(design.row).exists() || downloads().size() < MAX_DOWNLOADS);
        return store(saved(design.row), design, false, check);
    }

    Design open(Row expected) throws IOException {
        Design found = read(saved(expected));
        require(expected.matches(found.row));
        return found;
    }

    Stage apply(Row previewed, Check check) throws IOException {
        return apply(previewed,false,check);
    }

    Stage apply(Row previewed, boolean matchMenus, Check check) throws IOException {
        check.check();
        return store(active,open(previewed),matchMenus,check);
    }

    Design active() {
        try { return active.isFile() ? read(active) : null; }
        catch (IOException | RuntimeException corrupt) { return null; }
    }

    void remove(Row row, Check check) throws IOException {
        check.check();
        require(saved(row).delete());
    }

    void revert(Check check) throws IOException {
        check.check();
        require(!active.exists() || active.delete());
    }
}

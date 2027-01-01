// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Anonymous read-only access to the public, moderated collection. No supplied URLs or credentials. */
final class CommunityCatalog {
    private static final String PATH = "projects/ndash-7227f/databases/(default)/documents/catalog";
    private static final String CATALOG = "https://firestore.googleapis.com/v1/" + PATH;
    private static final int PAGE_BYTES = 2 * 1024 * 1024, SYNC_BYTES = 10 * 1024 * 1024;
    private static final String V3_PREFIX = "v3_";
    static final int MAX_ROWS = 100;
    interface Check { void check() throws IOException; }
    interface Transport { String get(URL url, Check check) throws IOException; }
    private final Transport transport;
    private final boolean includeFreeform;
    CommunityCatalog() { this(CommunityCatalog::https,true); }
    CommunityCatalog(Transport transport) { this(transport,false); }
    CommunityCatalog(Transport transport, boolean includeFreeform) {
        this.transport = transport;
        this.includeFreeform = includeFreeform;
    }

    // Sync retains only these fields, never a usable design. The digest pins content, not identity:
    // authenticity relies on platform TLS and the publication rules, not on a self-asserted signature.
    static final class Row {
        final String id, revision, rev, name, by, published, digest;
        final boolean featured;
        private final boolean v3;

        // V2 document ids may themselves start with v3_. A colon was never a legal
        // document id character here, so it distinguishes new headers and favourites
        // without migrating or reinterpreting a single byte of Build 58 data.
        static String local(boolean v3, String id) { return v3 ? ":" + id : id; }
        String localId() { return local(v3,id); }

        Row(String id, String revision, String rev, String name, String by, String published,
            boolean featured, String digest) throws IOException {
            this(id.startsWith(V3_PREFIX),id,revision,rev,name,by,published,featured,digest);
        }

        Row(boolean v3, String id, String revision, String rev, String name, String by, String published,
            boolean featured, String digest) throws IOException {
            this.v3 = v3;
            require(id.matches((v3 ? V3_PREFIX : "") + "[a-zA-Z0-9_-]{1,128}") && revision.matches("[a-zA-Z0-9]{20}")
                    && rev.matches("[1-9][0-9]{0,9}") && digest.matches("[a-f0-9]{64}")
                    && published.matches("[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])T([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9](\\.[0-9]{1,9})?Z")
                    && name.length() <= 36 && by.length() <= 26 && !name.trim().isEmpty() && !by.trim().isEmpty());
            this.id = id; this.revision = revision; this.rev = rev; this.name = name; this.by = by;
            this.published = published; this.featured = featured; this.digest = digest;
        }

        boolean freeform() { return v3; }

        boolean matches(Row other) {
            return other != null && v3 == other.v3 && id.equals(other.id) && revision.equals(other.revision) && rev.equals(other.rev)
                    && published.equals(other.published) && name.equals(other.name) && by.equals(other.by)
                    && digest.equals(other.digest);
        }
    }

    static final class Design {
        final Row row;
        final CreatorTheme theme;
        // Only the private active copy can carry a driver's choice. Never a Studio field.
        final boolean matchMenus;
        Design(Row row, CreatorTheme theme) { this(row,theme,false); }
        Design(Row row, CreatorTheme theme, boolean matchMenus) {
            this.row = row; this.theme = theme; this.matchMenus = matchMenus;
        }
    }

    interface Poster { void render(Design design); }

    List<Row> sync(Check check) throws IOException { return sync(check, null); }

    List<Row> sync(Check check, Poster poster) throws IOException {
        ArrayList<Row> rows = new ArrayList<>();
        HashSet<String> ids = new HashSet<>();
        int remaining = collect(check,poster,false,rows,ids,SYNC_BYTES);
        // Publish only a complete refresh. If either request fails the caller keeps
        // the previous index, posters, downloads and active copy untouched.
        if (includeFreeform) collect(check,poster,true,rows,ids,remaining);
        return rows;
    }

    private int collect(Check check, Poster poster, boolean v3, List<Row> rows, HashSet<String> ids,
                        int remaining) throws IOException {
        // One worst-case V3 document, with REST escaping, fits the existing page cap.
        int pageSize = v3 ? 1 : 10;
        HashSet<String> tokens = new HashSet<>();
        String token = "";
        try {
            do {
                check.check();
                require(tokens.size() < (v3 ? MAX_ROWS : 20) && tokens.add(token));
                String query = "?pageSize=" + pageSize + (token.isEmpty() ? "" : "&pageToken=" + URLEncoder.encode(token, "UTF-8"));
                String response = transport.get(new URL(CATALOG + (v3 ? "V3" : "") + query), check);
                check.check();
                int size = response.getBytes(StandardCharsets.UTF_8).length;
                remaining -= size;
                require(size <= PAGE_BYTES && remaining >= 0);
                JSONObject data = parse(response);
                require(data.length() == (data.has("documents") ? 1 : 0) + (data.has("nextPageToken") ? 1 : 0));
                token = data.has("nextPageToken") ? string(data.get("nextPageToken")) : "";
                require(token.length() <= 4096);
                if (!data.has("documents")) continue; // Firestore omits an empty repeated field.
                JSONArray documents = data.getJSONArray("documents");
                require(documents.length() <= pageSize);
                for (int i = 0; i < documents.length(); i++) {
                    check.check();
                    JSONObject doc = documents.getJSONObject(i);
                    require(ids.size() < MAX_ROWS && ids.add(Row.local(v3,id(doc,v3))));
                    Design d = decode(doc,v3);
                    if (d != null) {
                        rows.add(d.row);
                        if (poster != null) { check.check(); poster.render(d); }
                    }
                }
            } while (!token.isEmpty());
            check.check();
            return remaining;
        } catch (JSONException | RuntimeException invalid) { throw new IOException(invalid); }
    }

    /** Both Preview and Download read this exact document afresh. Never accept a newer revision implicitly. */
    Design fetch(Row expected, Check check) throws IOException {
        try {
            check.check();
            boolean v3 = expected.freeform();
            String project = v3 ? expected.id.substring(V3_PREFIX.length()) : expected.id;
            require(project.matches("[a-zA-Z0-9_-]{1,128}"));
            String response = transport.get(new URL(CATALOG + (v3 ? "V3/" : "/") + project), check);
            check.check();
            require(response.getBytes(StandardCharsets.UTF_8).length <= (v3 ? PAGE_BYTES : 256 * 1024));
            Design found = decode(parse(response),v3);
            require(found != null && expected.matches(found.row));
            check.check();
            return found;
        } catch (JSONException | RuntimeException invalid) { throw new IOException(invalid); }
    }

    private static String id(JSONObject doc, boolean v3) throws JSONException, IOException {
        String path = string(doc.get("name"));
        String prefix = PATH + (v3 ? "V3/" : "/");
        require(path.startsWith(prefix));
        String id = path.substring(prefix.length());
        require(id.matches("[a-zA-Z0-9_-]{1,128}"));
        return v3 ? V3_PREFIX + id : id;
    }

    private static JSONObject fields(JSONObject parent, String key) throws JSONException, IOException {
        Object wrapper = scalar(parent,key,"mapValue");
        require(wrapper instanceof JSONObject && ((JSONObject)wrapper).length() == 1);
        return ((JSONObject)wrapper).getJSONObject("fields");
    }

    private static JSONObject freeformPage(JSONObject data, String key) throws JSONException, IOException {
        JSONObject page = fields(data,key), position = fields(page,"settings");
        require(page.length() == 3 && position.length() == 2);
        JSONObject at = new JSONObject();
        for (String axis : new String[]{"x","y"}) {
            String value = string(scalar(position,axis,"integerValue"));
            require(value.matches("0|[1-9][0-9]{0,3}"));
            at.put(axis,Integer.parseInt(value));
        }
        return new JSONObject().put("bg",string(scalar(page,"bg","stringValue")))
                .put("settings",at).put("layers",string(scalar(page,"layers","stringValue")));
    }

    private static Design decode(JSONObject doc, boolean v3) throws JSONException, IOException {
        JSONObject fields = doc.getJSONObject("fields");
        JSONObject data = fields(fields,"design");
        if (!v3 && !data.has("version")) return null; // V1 is not a migration source.
        require(fields.length() == 5 && data.length() == (v3 ? 9 : 8)
                && (v3 ? "3" : "2").equals(scalar(data,"version","integerValue")));
        JSONObject wire = new JSONObject().put("version",v3 ? 3 : 2);
        for (String key : new String[]{"name", "by", "desc", "tone"})
            wire.put(key, string(scalar(data,key,"stringValue")));
        for (String key : new String[]{"street", "track", "my"})
            wire.put(key, v3 ? freeformPage(data,key) : string(scalar(data,key,"stringValue")));
        if (v3) wire.put("assets",string(scalar(data,"assets","stringValue")));
        CreatorTheme theme = CreatorTheme.fromWire(wire);
        Object featured = scalar(fields, "featured", "booleanValue");
        require(featured instanceof Boolean);
        Row row = new Row(v3,id(doc,v3), string(scalar(fields, "revision", "stringValue")),
                string(scalar(fields, "rev", "integerValue")), theme.name, theme.by,
                string(scalar(fields, "published", "timestampValue")), (Boolean) featured, digest(theme.encode()));
        return new Design(row, theme);
    }

    private static Object scalar(JSONObject fields, String key, String kind) throws JSONException, IOException {
        JSONObject wrapper = fields.getJSONObject(key);
        require(wrapper.length() == 1);
        return wrapper.get(kind);
    }

    static String digest(String content) throws IOException {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(Character.forDigit((b >>> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException unavailable) { throw new IOException(unavailable); }
    }

    private static String string(Object value) throws IOException {
        require(value instanceof String);
        return (String) value;
    }

    static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid or changed Community data");
    }

    // Bounded strict REST structure before org.json coercion. Firestore encodes integers as strings.
    private static JSONObject parse(String source) throws IOException, JSONException {
        try (JsonReader reader = new JsonReader(new StringReader(source))) {
            Object result = readValue(reader, 0, new int[]{24000});
            require(result instanceof JSONObject && reader.peek() == JsonToken.END_DOCUMENT);
            return (JSONObject) result;
        }
    }

    private static Object readValue(JsonReader reader, int depth, int[] left) throws IOException, JSONException {
        require(depth <= 18 && --left[0] >= 0);
        switch (reader.peek()) {
            case BEGIN_ARRAY:
                JSONArray array = new JSONArray();
                reader.beginArray();
                while (reader.hasNext()) array.put(readValue(reader, depth + 1, left));
                reader.endArray();
                return array;
            case BEGIN_OBJECT:
                JSONObject object = new JSONObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    require(key.length() <= 128 && !object.has(key));
                    object.put(key, readValue(reader, depth + 1, left));
                }
                reader.endObject();
                return object;
            case STRING: return reader.nextString();
            case BOOLEAN: return reader.nextBoolean();
            default: throw new IOException("Unexpected Firestore field type");
        }
    }

    private static String https(URL url, Check check) throws IOException {
        check.check();
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        try {
            connection.setRequestMethod("GET");
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-cache");
            connection.setRequestProperty("Accept-Encoding", "identity");
            check.check();
            require(connection.getResponseCode() == 200);
            check.check();
            int limit = url.getQuery() == null && !url.toString().startsWith(CATALOG + "V3/")
                    ? 256 * 1024 : PAGE_BYTES;
            require(connection.getContentLength() <= limit);
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                while (true) {
                    check.check();
                    int n = in.read(buffer);
                    if (n < 0) break;
                    require(body.size() + n <= limit);
                    body.write(buffer, 0, n);
                }
                check.check();
                require(connection.getContentLength() < 0 || body.size() == connection.getContentLength());
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body.toByteArray())).toString();
            }
        } finally { connection.disconnect(); }
    }
}

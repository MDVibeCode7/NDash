// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.util.JsonWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small, closed JSON dialect for Studio artwork, not a general JSON loader. Old Android
 * JSON readers accept some non-JSON escapes and duplicate keys. Reject them here,
 * before creating an object tree; never skip or descend into arbitrary subtrees. */
final class CreatorArtJson {
    static final int LIMIT = 65536;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final String text;
    private int at, nodes;

    static final class Obj extends LinkedHashMap<String, Object> { }

    static void check(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid NDash Studio design");
    }

    static int bytes(String s) {
        return bytes(s,LIMIT);
    }

    static int bytes(String s, int limit) {
        check(s != null && s.length() <= limit);
        int size = s.getBytes(UTF8).length;
        check(size <= limit);
        return size;
    }

    static Object read(String text) {
        return read(text,LIMIT);
    }

    static Object read(String text, int limit) {
        bytes(text,limit);
        CreatorArtJson parser = new CreatorArtJson(text);
        Object value = parser.value(0, "");
        parser.space();
        check(parser.at == text.length());
        return value;
    }

    private CreatorArtJson(String text) { this.text = text; }

    private char peek() { return at == text.length() ? 0 : text.charAt(at); }
    private boolean take(char c) {
        if (peek() != c) return false;
        at++;
        return true;
    }
    private void space() {
        while (take(' ') || take('\n') || take('\r') || take('\t')) { }
    }

    private Object value(int depth, String field) {
        space();
        // Even a file filled with minimal coordinates cannot have this many legal values.
        check(++nodes <= 72000);
        // envelope → design → pages → page → layers → layer → path coordinates
        if (peek() == '{' || peek() == '[') check(depth < 7);
        if (take('{')) {
            Obj obj = new Obj();
            space();
            if (take('}')) return obj;
            do {
                space();
                String key = string(220);
                check(obj.size() < 18 && !obj.containsKey(key));
                space();
                check(take(':'));
                obj.put(key, value(depth + 1,key));
                space();
            } while (take(','));
            check(take('}'));
            return obj;
        }
        if (take('[')) {
            List<Object> array = new ArrayList<>();
            space();
            if (take(']')) return array;
            do {
                check(array.size() < (field.equals("points") ? 2048 : 64));
                array.add(value(depth + 1,""));
                space();
            } while (take(','));
            check(take(']'));
            return array;
        }
        if (peek() == '"') return string(field.equals("data") ? Freeform.ASSETS_BYTES : 220);
        if (text.startsWith("true", at)) { at += 4; return true; }
        if (text.startsWith("false", at)) { at += 5; return false; }
        // All permitted literals are integers with at most four digits. No nulls,
        // leading zeroes, exponent, fractional syntax, string coercion or overflow.
        boolean negative = take('-');
        if (take('0')) return 0;
        check(peek() >= '1' && peek() <= '9');
        int number = 0;
        do {
            number = number * 10 + text.charAt(at++) - '0';
            check(number < 10000);
        } while (peek() >= '0' && peek() <= '9');
        return negative ? -number : number;
    }

    private String string(int limit) {
        check(take('"'));
        StringBuilder b = new StringBuilder();
        while (!take('"')) {
            check(b.length() < limit && peek() >= ' ');
            char c = text.charAt(at++);
            if (c == '\\') {
                check(at < text.length());
                char escape = text.charAt(at++);
                if (escape == 'u') {
                    int code = 0;
                    for (int i = 0; i < 4; i++) {
                        char digit = peek();
                        int n = Character.digit(digit,16);
                        check(digit <= 127 && n >= 0);
                        code = code * 16 + n;
                        at++;
                    }
                    c = (char) code;
                } else {
                    int i = "\"\\/bfnrt".indexOf(escape);
                    check(i >= 0);
                    c = "\"\\/\b\f\n\r\t".charAt(i);
                }
            }
            b.append(c);
        }
        return b.toString();
    }

    // Only our own bounded, schema-ordered trees reach the platform writer.
    static String encode(Object value) {
        StringWriter buffer = new StringWriter();
        JsonWriter writer = new JsonWriter(buffer);
        try {
            write(writer, value);
            writer.close();
        } catch (IOException impossible) { throw new IllegalArgumentException(impossible); }
        return buffer.toString();
    }

    private static void write(JsonWriter writer, Object value) throws IOException {
        if (value instanceof Obj) {
            writer.beginObject();
            for (Map.Entry<String,Object> field : ((Obj) value).entrySet()) {
                writer.name(field.getKey());
                write(writer, field.getValue());
            }
            writer.endObject();
        } else if (value instanceof List) {
            writer.beginArray();
            for (Object item : (List<?>) value) write(writer, item);
            writer.endArray();
        } else if (value instanceof String) writer.value((String) value);
        else if (value instanceof Boolean) writer.value((boolean) value);
        else writer.value((int) value);
    }

}

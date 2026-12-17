package one.ndash;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

/** A private, cosmetic-only file. A checksum detects corruption, not authorship. */
final class DashPreset {
    static final int MAX_BYTES = LookCode.MAX_LENGTH + 2; // Optional final CRLF.
    private static final String CANVAS_PREFIX = "NDD1|";

    enum Kind {
        LOOK(".ndashlook"), CANVAS(".ndashdash");

        final String extension;
        Kind(String extension) { this.extension = extension; }
    }

    final Kind kind;
    final LookCode.Look look;
    final MyDashLayout canvas;
    private final String wire;

    private DashPreset(Kind kind, LookCode.Look look, MyDashLayout canvas, String wire) {
        this.kind = kind;
        this.look = look;
        this.canvas = canvas;
        this.wire = wire;
    }

    static DashPreset fromLook(String code) {
        if (code == null || code.length() > LookCode.MAX_LENGTH) return null;
        // Keep ordinary clipboard whitespace, but not e.g. a NUL that String.trim would drop.
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if ((c < ' ' || c > '~') && c != '\t' && c != '\r' && c != '\n') return null;
        }
        LookCode.Look look = LookCode.decode(code, value -> canonicalCanvas(value) != null);
        return look == null ? null : new DashPreset(Kind.LOOK, look, canonicalCanvas(look.canvas), code.trim());
    }

    static DashPreset fromCanvas(MyDashLayout layout) {
        if (layout == null) return null;
        String body = CANVAS_PREFIX + layout.encode();
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.US_ASCII));
        String wire = body + '|' + String.format(Locale.ROOT, "%08X", crc.getValue());
        return new DashPreset(Kind.CANVAS, null, layout, wire);
    }

    static DashPreset read(Kind kind, byte[] data) {
        if (kind == null || data == null || data.length == 0 || data.length > MAX_BYTES) return null;
        int length = data.length;
        if (data[length - 1] == '\n') {
            length--;
            if (length > 0 && data[length - 1] == '\r') length--;
        }
        if (length == 0 || length > LookCode.MAX_LENGTH) return null;
        // Validate before ASCII decoding so bytes outside the format cannot be replaced or trimmed.
        for (int i = 0; i < length; i++) if (data[i] <= 0x20 || data[i] > 0x7e) return null;
        String wire = new String(data, 0, length, StandardCharsets.US_ASCII);
        if (kind == Kind.LOOK) return fromLook(wire);
        if (!wire.startsWith(CANVAS_PREFIX)) return null;
        int end = wire.length() - 9; // Delimiter plus eight uppercase hex digits.
        if (end < CANVAS_PREFIX.length() || wire.charAt(end) != '|') return null;
        DashPreset result = fromCanvas(canonicalCanvas(wire.substring(CANVAS_PREFIX.length(), end)));
        return result != null && result.wire.equals(wire) ? result : null;
    }

    byte[] bytes() { return wire.getBytes(StandardCharsets.US_ASCII); }

    private static MyDashLayout canonicalCanvas(String text) {
        MyDashLayout layout = MyDashLayout.parse(text);
        return layout != null && layout.encode().equals(text) ? layout : null;
    }
}

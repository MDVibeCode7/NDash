// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

/** A versioned, cosmetic-only code; the checksum detects typos, not authenticity. */
final class LookCode {
    private static final int MAX_CANVAS = MyDashLayout.MAX_ENCODED_LENGTH;
    static final int MAX_LENGTH = MAX_CANVAS + 448; // Same allowance for the palette, Street layout and envelope.
    private static final String PREFIX = "NDL1";
    interface CanvasFormat { boolean valid(String canvas); }

    static final class Look {
        final DashboardTheme theme;
        final CustomLook custom;
        final String layout, canvas;

        private Look(DashboardTheme theme, CustomLook custom, String layout, String canvas) {
            this.theme = theme;
            this.custom = custom;
            this.layout = layout;
            this.canvas = canvas;
        }
    }

    private LookCode() { }

    static String encode(DashboardTheme theme, CustomLook activeLook, DashboardLayout layout, String canvas) {
        if (!safeCanvas(canvas) || activeLook != null && (!activeLook.hasOverrides() || activeLook.preset != theme)) {
            throw new IllegalArgumentException("Invalid appearance");
        }
        String payload = PREFIX + '|' + theme.name() + '|' + (activeLook == null ? "-" : activeLook.encode())
                + '|' + layout.save() + '|' + canvas;
        return payload + '|' + checksum(payload);
    }

    static Look decode(String raw, CanvasFormat format) {
        if (raw == null || raw.length() > MAX_LENGTH || format == null) return null;
        // Only ordinary clipboard whitespace is allowed, not e.g. a NUL that String.trim would drop.
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c < ' ' || c > '~') && c != '\t' && c != '\r' && c != '\n') return null;
        }
        String value = raw.trim();
        int end = value.lastIndexOf('|');
        if (end < 0 || value.length() - end != 9) return null;
        String payload = value.substring(0, end);
        if (!value.regionMatches(end + 1, checksum(payload), 0, 8)) return null;
        String[] parts = payload.split("\\|", -1);
        if (parts.length != 5 || !PREFIX.equals(parts[0]) || !safeCanvas(parts[4]) || !format.valid(parts[4])) return null;
        try {
            DashboardTheme theme = DashboardTheme.valueOf(parts[1]);
            CustomLook custom = "-".equals(parts[2]) ? null : CustomLook.restore(parts[2]);
            if (!"-".equals(parts[2]) && (custom == null || !custom.hasOverrides() || theme != custom.preset
                    || !custom.encode().equals(parts[2]))) return null;
            if (!DashboardLayout.restore(parts[3]).save().equals(parts[3])) return null;
            return new Look(theme, custom, parts[3], parts[4]);
        } catch (IllegalArgumentException malformed) { return null; }
    }

    private static boolean safeCanvas(String canvas) {
        if (canvas == null || canvas.isEmpty() || canvas.length() > MAX_CANVAS) return false;
        for (int i = 0; i < canvas.length(); i++) {
            char c = canvas.charAt(i);
            if (c <= 0x20 || c > 0x7e || c == '|') return false;
        }
        return true;
    }

    private static String checksum(String value) {
        CRC32 crc = new CRC32();
        crc.update(value.getBytes(StandardCharsets.US_ASCII));
        return String.format(Locale.ROOT, "%08X", crc.getValue());
    }
}

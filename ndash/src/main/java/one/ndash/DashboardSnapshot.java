// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A bounded settings copy; neither the encoding nor the checksum provides confidentiality. */
final class DashboardSnapshot {
    private static final String PREFIX = "v2.";
    private static final int MAX_WIRE = 13 * 255;
    private static final int MAX_COMPRESSED = (MAX_WIRE - PREFIX.length()) * 6 / 8;
    private static final int MAX_BINARY = 32768; // RadioSnapshot's binary limit, before parsing any fields.
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private DashboardSnapshot() { }

    private static IOException invalid() { return new IOException("Invalid dashboard snapshot"); }

    static String encode(Map<String,?> local) throws IOException {
        if (local == null) throw invalid();
        byte[] data = RadioSnapshot.write(local);
        if (data == null) return null;
        checked(data); // Validate the exact allowlisted bytes, not a second view of local.
        return pack(compress(data));
    }

    static Map<String,Object> decode(String wire) throws IOException {
        return checked(expand(unpack(wire)));
    }

    // Identify the exact saved text for stale-copy checks, not an equivalent re-encoding.
    static String fingerprint(String wire) throws IOException {
        if (wire == null) throw invalid();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(wire.getBytes(StandardCharsets.UTF_8));
            String digits = "0123456789abcdef";
            StringBuilder hex = new StringBuilder(64);
            for (byte b : hash) hex.append(digits.charAt((b & 255) >>> 4)).append(digits.charAt(b & 15));
            return hex.toString();
        } catch (NoSuchAlgorithmException unavailable) { throw new IOException(unavailable); }
    }

    static Map<String,Object> checked(byte[] data) throws IOException {
        Map<String,Object> prefs = RadioSnapshot.read(data);
        // Validate pages, style, theme and per-metric units. Discard v1's generated defaults.
        NemesisDisplay.encode(prefs);
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            String choice = (String)prefs.get(mode.key);
            if (choice != null && !DriveModeLink.SAVED.equals(choice) && mode.theme(choice) == null) throw invalid();
        }
        String graph = (String)prefs.get("live.graph.window.v1");
        if (graph != null && !graph.equals(LiveGraphWindow.restore(graph).name())) throw invalid();
        Integer direction = (Integer)prefs.get("mydash.steering.direction.v1");
        if (direction != null && direction != SteeringVisual.directionOrUnset(direction)) throw invalid();
        Integer marker = (Integer)prefs.get(RpmRedline.PREF);
        if (marker != null && marker != RpmRedline.restore(marker)) throw invalid();

        // Several local readers repair invalid values. Never turn a repair into a backup.
        String home = (String)prefs.get("home.layout.v1");
        if (home != null && !validHome(home)) throw invalid();
        String canvas = (String)prefs.get("mydash.layout.v1");
        if (canvas != null && MyDashLayout.parse(canvas) == null) throw invalid();
        String garage = (String)prefs.get(GarageProfiles.PREF);
        if (garage != null && !garage.equals(GarageProfiles.restore(garage).save())) throw invalid();
        String colors = (String)prefs.get(CustomLook.PREF_LOOK);
        CustomLook look = CustomLook.restore(colors);
        if (colors != null && (look == null || !colors.equals(look.encode()))) throw invalid();
        if (Boolean.TRUE.equals(prefs.get(CustomLook.PREF_ACTIVE)) && (look == null || !look.hasOverrides())) throw invalid();
        String cue = (String)prefs.get(ShiftLab.PREF);
        if (cue != null && !cue.equals(ShiftLab.restore(cue, null, null).save())) throw invalid();
        String light = (String)prefs.get(ShiftLab.LEGACY_LIGHT);
        if (light != null && !light.equals(ShiftLight.restore(light).save())) throw invalid();
        String pattern = (String)prefs.get(ShiftLab.LEGACY_MODE);
        if (pattern != null && !pattern.equals(ShiftPattern.Mode.restore(pattern).name())) throw invalid();
        return prefs;
    }

    private static boolean validHome(String home) {
        // v1 has the same grammar except for PEAK_RPM. Check slots before restore's
        // automatic CHARGE migration; keep the original v1 bytes in the snapshot.
        if (home.startsWith("v1,")) {
            if (home.contains(",PEAK_RPM,")) return false;
            home = "v2" + home.substring(2);
        }
        return home.equals(DashboardLayout.restore(home).save());
    }

    // Allow one extra output byte so filling the limit exactly can still finish the stream.
    private static byte[] compress(byte[] data) throws IOException {
        byte[] out = new byte[MAX_COMPRESSED + 1];
        Deflater zlib = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            zlib.setInput(data);
            zlib.finish();
            int size = 0;
            while (!zlib.finished()) {
                int n = zlib.deflate(out, size, out.length - size);
                if (n == 0 && !zlib.finished()) throw invalid();
                size += n;
                if (size > MAX_COMPRESSED) throw new IOException("Dashboard snapshot too large");
            }
            return Arrays.copyOf(out, size);
        } finally { zlib.end(); }
    }

    private static byte[] expand(byte[] data) throws IOException {
        byte[] out = new byte[MAX_BINARY + 1];
        Inflater zlib = new Inflater();
        try {
            zlib.setInput(data);
            int size = 0;
            while (!zlib.finished()) {
                int n = zlib.inflate(out, size, out.length - size);
                if (n == 0 && !zlib.finished()) throw invalid(); // Truncation, dictionary or stalled stream.
                size += n;
                if (size > MAX_BINARY) throw invalid();
            }
            if (zlib.getRemaining() != 0) throw invalid(); // Exactly one zlib stream, no suffix.
            return Arrays.copyOf(out, size);
        } catch (DataFormatException malformed) {
            throw invalid();
        } finally { zlib.end(); }
    }

    // Unpadded URL-safe Base64. Only the low 'bits' bits remain pending after each step.
    private static String pack(byte[] data) throws IOException {
        StringBuilder text = new StringBuilder(PREFIX);
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 255);
            bits += 8;
            while (bits >= 6) {
                bits -= 6;
                text.append(ALPHABET.charAt((buffer >>> bits) & 63));
            }
        }
        if (bits != 0) text.append(ALPHABET.charAt((buffer << (6 - bits)) & 63));
        if (text.length() > MAX_WIRE) throw invalid();
        return text.toString();
    }

    private static byte[] unpack(String wire) throws IOException {
        if (wire == null || wire.length() > MAX_WIRE || !wire.startsWith(PREFIX)) throw invalid();
        int length = wire.length() - PREFIX.length();
        if (length == 0 || length % 4 == 1) throw invalid();
        byte[] data = new byte[length * 6 / 8];
        int buffer = 0, bits = 0, count = 0;
        for (int i = PREFIX.length(); i < wire.length(); i++) {
            int digit = ALPHABET.indexOf(wire.charAt(i));
            if (digit < 0) throw invalid();
            buffer = (buffer << 6) | digit;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                data[count++] = (byte)(buffer >>> bits);
            }
        }
        if ((buffer & ((1 << bits) - 1)) != 0) throw invalid(); // Reject nonzero padding bits.
        return data;
    }
}

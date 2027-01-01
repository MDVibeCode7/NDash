// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;

/** An explicit display-settings schema. Never copy a preferences file or arbitrary Android objects. */
final class RadioSnapshot {
    private static final int VERSION = 0x4e445301;
    private static final int MAX_BYTES = 32768;
    private static final Map<String,Class<?>> TYPES = new TreeMap<>();
    static {
        for (String key : new String[]{InstrumentStyle.KEY, "theme", "home.layout.v1", "live.graph.window.v1", "mydash.layout.v1", DashboardPages.KEY,
                GarageProfiles.PREF, CustomLook.PREF_LOOK, ShiftLab.PREF, ShiftLab.LEGACY_LIGHT, ShiftLab.LEGACY_MODE})
            TYPES.put(key, String.class);
        for (String key : new String[]{InstrumentStyle.COLORS, InstrumentStyle.FACES, "coldOilReminder",
                "driveModeClock", DriveModeLink.BADGE, DriveModeLink.AUTO,
                "dashboard.buttons.hidden.v1", "mydash.enabled.v1", CustomLook.PREF_ACTIVE}) TYPES.put(key, Boolean.class);
        TYPES.put(RpmRedline.PREF, Integer.class);
        TYPES.put("mydash.steering.direction.v1", Integer.class);
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) TYPES.put(mode.key, String.class);
        for (PerformanceTelemetry.Metric metric : PerformanceTelemetry.Metric.values()) TYPES.put("unit." + metric.name(), String.class);
    }

    static boolean includes(String key) { return key != null && TYPES.containsKey(key); }

    private static byte[] digest(byte[] data, int length) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(data, 0, length);
            return md.digest();
        } catch (NoSuchAlgorithmException failed) { throw new IOException(failed); }
    }

    static byte[] write(Map<String,?> source) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(VERSION);
        for (Map.Entry<String,Class<?>> entry : TYPES.entrySet()) {
            String key = entry.getKey();
            if (!source.containsKey(key)) continue;
            Object value = source.get(key);
            if (!entry.getValue().isInstance(value)) throw new IOException("Wrong setting type");
            out.writeUTF(key);
            if (value instanceof Boolean) out.writeBoolean((Boolean)value);
            else if (value instanceof Integer) out.writeInt((Integer)value);
            else {
                String text = (String)value;
                if (text.length() > 8192) throw new IOException("Oversize setting");
                out.writeUTF(text);
            }
            if (bytes.size() > MAX_BYTES - 32) throw new IOException("Settings too large");
        }
        if (bytes.size() == 4) return null;
        out.write(digest(bytes.toByteArray(), bytes.size()));
        return bytes.toByteArray();
    }

    static Map<String,Object> read(byte[] data) throws IOException {
        if (data == null || data.length <= 36 || data.length > MAX_BYTES) throw new IOException("Invalid size");
        int length = data.length - 32;
        byte[] stored = new byte[32];
        System.arraycopy(data, length, stored, 0, 32);
        if (!MessageDigest.isEqual(digest(data, length), stored)) throw new IOException("Damaged settings");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, length));
        if (in.readInt() != VERSION) throw new IOException("Unsupported format");
        Map<String,Object> result = new TreeMap<>();
        while (in.available() > 0) {
            String key = in.readUTF();
            Class<?> type = TYPES.get(key);
            if (type == null || result.containsKey(key)) throw new IOException("Unknown or duplicate setting");
            if (type == Boolean.class) result.put(key, in.readBoolean());
            else if (type == Integer.class) result.put(key, in.readInt());
            else result.put(key, in.readUTF());
        }
        if (!java.util.Arrays.equals(write(result), data)) throw new IOException("Invalid settings");
        return result;
    }
}

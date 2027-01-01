// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** One completed, consented report in the app's private files directory. */
final class GearReportStore {
    private static final int MAX_BYTES = DiagReport.MAX_BYTES;
    private static final int LEGACY_MAX_BYTES = 2 * 1024 * 1024;
    private final File saved, pending;

    GearReportStore(File privateFiles) {
        saved = new File(privateFiles, "volunteer-gear-report.txt");
        pending = new File(privateFiles, "volunteer-gear-report.part");
    }

    String load() throws IOException {
        if (!saved.exists()) return null;
        return read(saved);
    }

    void save(String report) throws IOException {
        byte[] bytes = report.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > limit(report) || !complete(report)) throw new IOException("Invalid volunteer report");
        String previous = load();
        if (report.equals(previous)) return;
        if (previous != null) throw new IOException("A previous volunteer report is still stored");
        try {
            try (FileOutputStream out = new FileOutputStream(pending)) {
                out.write(bytes);
                out.getFD().sync();
            }
            if (!report.equals(read(pending)) || !pending.renameTo(saved)) {
                throw new IOException("Could not commit local volunteer report");
            }
            if (!report.equals(read(saved))) throw new IOException("Local volunteer report did not verify");
        } finally {
            pending.delete();
        }
    }

    void discard() throws IOException {
        if (pending.exists() && !pending.delete() || saved.exists() && !saved.delete()) {
            throw new IOException("Could not remove local volunteer report");
        }
    }

    private static String read(File file) throws IOException {
        long size = file.length();
        if (size <= 0 || size > MAX_BYTES) throw new IOException("Invalid volunteer report size");
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream((int) size)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > MAX_BYTES) throw new IOException("Volunteer report exceeds size limit");
                out.write(buffer, 0, count);
            }
            byte[] bytes = out.toByteArray();
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (bytes.length > limit(text) || !complete(text) || !Arrays.equals(text.getBytes(StandardCharsets.UTF_8), bytes)) {
                throw new IOException("Incomplete volunteer report");
            }
            return text;
        }
    }

    private static int limit(String report) {
        return AdvancedLog.isV10(report) ? MAX_BYTES : LEGACY_MAX_BYTES;
    }

    static boolean complete(String report) {
        if (report == null || !report.endsWith("\n")) return false;
        if (AdvancedLog.isReport(report)) return AdvancedLog.complete(report);
        if (ManualGearCapture.isReport(report)) return ManualGearCapture.hasReportColumns(report);
        if (OctaneEvidence.isReport(report)) return report.contains("\n" + OctaneEvidence.POLL_COLUMNS + "\n");
        return report.startsWith(GearFeedback.HEADER) && report.contains("\n# poll,");
    }
}
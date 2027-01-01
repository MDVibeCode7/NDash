package one.ndash;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import one.ndash.AccelerationTimer.Target;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

public final class SupportAttachmentsTest {
    private static final Frame FRAME = Frame.fromValues(new Metric[]{Metric.SPEED}, new float[]{0});
    private static void remove(File f) {
        if (f.isDirectory()) for (File file : f.listFiles()) remove(file);
        f.delete();
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("ndash-unified");
        try {
            File drives = root.resolve("drives").toFile(), runs = root.resolve("runs").toFile();
            for (long date : new long[]{1700000000123L, 1700000123456L})
                try (SessionLog.Writer w = new SessionLog.Writer(drives, date)) {
                    w.append(new SessionLog.Sample(0, FRAME)); w.append(new SessionLog.Sample(250, FRAME));
                }
            AccelerationTimer timer = new AccelerationTimer();
            timer.onSpeed(1000, 0, 1000);
            require(timer.arm(Target.KMH_100, 1050), "arm run fixture");
            RunHistory.Capture run = new RunHistory.Capture(Target.KMH_100, 1700000234567L);
            for (int i = 0; i <= 25; i++) {
                long now = 1100 + i * 125L;
                timer.onSpeed(now, i * 4, now + 11);
                run.observe(timer, now, Frame.fromValues(new Metric[]{Metric.SPEED}, new float[]{i * 4}));
            }
            RunHistory.save(runs, run.finish(timer));
            List<SupportAttachments.Choice> choices = SupportAttachments.list(drives, runs, 1700000123456L);
            require(choices.size() == 2 && choices.get(0).run() && !choices.get(1).run(), "active drive excluded and stable ordering");
            List<SupportAttachments.Choice> selected = new ArrayList<>(choices);
            SupportAttachments choice = SupportAttachments.review(selected);
            require(choice.records().get(0).samples == 26 && choice.records().get(0).peakSpeed == 100, "review summary uses canonical samples");
            selected.clear(); // Transfer owns the exact reviewed selection.
            GearFeedback feedback = new GearFeedback();
            AdvancedLogTest.start(feedback, "other", 100);
            feedback.stop(110, GearFeedback.End.USER);
            String report = feedback.text();
            File usb = root.resolve("usb0").toFile(); require(usb.mkdir(), "usb fixture");
            String table = "119 15 0:50 / " + usb.getCanonicalPath() + " rw - vfat /dev/block/vold/8:2 rw\n";
            GearUsbExport export = new GearUsbExport(root.toFile().getCanonicalFile(),
                    () -> new BufferedReader(new StringReader(table)), "one.ndash");
            String plain = export.saveAdvanced(report, () -> null, () -> {});
            require(report.equals(new String(Files.readAllBytes(usb.toPath().resolve(plain)), StandardCharsets.UTF_8)), "default export is exact capture, no old history");
            require(plain.startsWith("NDash-advanced-v9-"), "legacy V9 export must keep its name");
            GearFeedback regular = new GearFeedback();
            regular.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.CalibrationNote.UNKNOWN,
                    "other", "test", 100, "one.ndash", 1);
            regular.stop(110, GearFeedback.End.USER);
            String v10 = DiagReport.finish(regular.text(), new ListenerEvidence(100).seal(110), "issue");
            String bundled = export.saveReport(v10, () -> null, () -> {}, choice);
            String bundle = new String(Files.readAllBytes(usb.toPath().resolve(bundled)), StandardCharsets.UTF_8);
            require(bundled.startsWith("NDash-advanced-v10-") && bundle.startsWith(v10 + "\n# selected archive appendix v1\n")
                    && bundle.contains("# archive_kind=run\n") && bundle.contains("# archive_kind=drive\n")
                    && bundle.endsWith("# end selected archive appendix\n"), "V10 plus reviewed records in one verified export");
            Files.delete(usb.toPath().resolve(bundled));
            List<SupportAttachments.Choice> all = SupportAttachments.list(drives, runs, -1L);
            require(!all.get(1).label().equals(all.get(2).label()), "same-kind drives get distinct chooser labels");
            byte[] driveBefore = Files.readAllBytes(drives.toPath().resolve(SessionLog.list(drives).get(1).id));
            String name = export.saveAdvanced(report, () -> null, () -> {}, choice);
            String contents = new String(Files.readAllBytes(usb.toPath().resolve(name)), StandardCharsets.UTF_8);
            require(contents.startsWith(report) && contents.endsWith("# end selected archive appendix\n"), "one report plus one appendix with end marker");
            require(contents.contains("# archive_kind=run\n# target=KMH_100\n") && contents.contains("# archive_kind=drive\n")
                    && contents.contains("\n250,0.0,"), "archive rows and run metadata in one file");
            require(!contents.contains("1700000") && !contents.contains("NDash-run-"), "no historical wall clocks or IDs are exported");
            require(Arrays.equals(driveBefore, Files.readAllBytes(drives.toPath().resolve(SessionLog.list(drives).get(1).id))), "source untouched");
            final int[] checks = {0};
            try {
                export.saveAdvanced(report, () -> null, () -> { if (++checks[0] > 8) throw new GearUsbExport.Unavailable("lost lease"); }, choice);
                throw new AssertionError("export continued after stopped authorization ended");
            } catch (GearUsbExport.Unavailable expected) { require("lost lease".equals(expected.getMessage()), "preserves cancellation reason"); }
            require(usb.list().length == 2, "only two completed files and no partials");
            File reviewedDrive = new File(drives, SessionLog.list(drives).get(1).id);
            long mt = reviewedDrive.lastModified();
            byte[] moved = new String(driveBefore, StandardCharsets.UTF_8).replace("250,0.0,", "250,1.0,").getBytes(StandardCharsets.UTF_8);
            require(moved.length == driveBefore.length && !Arrays.equals(moved, driveBefore), "different samples with same byte count");
            Files.write(reviewedDrive.toPath(), moved);
            require(reviewedDrive.setLastModified(mt) && reviewedDrive.lastModified() == mt, "replacement has same mtime");
            try {
                export.saveAdvanced(report, () -> null, () -> {}, choice);
                throw new AssertionError("same-size, same-time replacement escaped reviewed selection");
            } catch (GearUsbExport.Unavailable expected) {
                require(usb.list().length == 2, "replacement leaves no new file or partial");
            }
            Files.write(reviewedDrive.toPath(), driveBefore);
            require(reviewedDrive.setLastModified(mt), "restore test source before missing-file case");
            require(SessionLog.delete(drives, SessionLog.list(drives).get(1)), "simulate removed drive");
            try { export.saveAdvanced(report, () -> null, () -> {}, choice); throw new AssertionError("removed attachment silently skipped"); }
            catch (IOException expected) { require(usb.list().length == 2, "cannot leave a misleading partial bundle"); }
            System.out.println("PASS: optional saved drives/runs append to exactly one verified USB file; default, source retention, revoked lease and missing selection checked.");
        } finally { remove(root.toFile()); }
    }
}

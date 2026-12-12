package one.ndash.gearqa;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Exercises the signed app; the fabricated inputs and provider are never installed on a car. */
public final class GearInstrumentation extends Instrumentation {
    private static final String MARKER = "qa.032.upgrade.marker";
    private static final String M_MODE_TEST = "gear.mmode.preview.v1";
    private Activity dash;
    private String mode;
    private ClassLoader loader;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode = args == null ? "" : args.getString("mode", "");
        start();
    }

    @Override public void onStart() {
        Bundle status = new Bundle();
        SharedPreferences prefs = getTargetContext().getSharedPreferences("dashboard", Activity.MODE_PRIVATE);
        boolean restoreMMode = "m-mode-red".equals(mode) || "auto-m-mode-red".equals(mode) || "m-mode".equals(mode);
        boolean hadMMode = prefs.contains(M_MODE_TEST), previousMMode = prefs.getBoolean(M_MODE_TEST, false);
        int result = Activity.RESULT_CANCELED;
        try {
            need("ranchu".equals(Build.HARDWARE) || Build.FINGERPRINT.contains("generic"), "emulator only");
            String installed = getTargetContext().getPackageManager().getPackageInfo("one.ndash", 0).versionName;
            if (restoreMMode) {
                SharedPreferences.Editor edit = prefs.edit();
                if ("m-mode-red".equals(mode)) edit.putBoolean(M_MODE_TEST, true);
                else edit.remove(M_MODE_TEST);
                need(edit.commit(), "set fixture preference");
            }
            dash = startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext(), "one.ndash.NDashActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            loader = dash.getClassLoader();
            if ("m-mode-red".equals(mode)) {
                need("0.3.4".equals(installed), "M-mode red test needs the previous signed build");
                verifyManualTargetRed();
                status.putString("stream", "\nPASS: M1 rendered on the previous build.\n");
            } else if ("auto-m-mode-red".equals(mode)) {
                need("0.3.5".equals(installed), "auto-display red test needs the signed opt-in build");
                withSelectorFixture((running, decoder) -> {
                    byte[] profile = new byte[16];
                    Arrays.fill(profile, 12, 16, (byte) 1);
                    ui(() -> invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class}, 1, profile));
                    showPacket(running, 5, "D", "live");
                    ui(() -> invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, manualPacket(1)));
                    try { awaitText("M1"); }
                    catch (AssertionError absent) { throw new AssertionError("qualified M1 must display without enabling a setting", absent); }
                });
                status.putString("stream", "\nPASS: M1 rendered without a setting on the previous build.\n");
            } else if ("m-mode".equals(mode)) {
                need("0.3.7".equals(installed), "M-mode check needs the signed candidate");
                verifyManualTarget();
                status.putString("stream", "\nPASS: automatic M1–M8 on Street and Track, Park conflict and stale/no-data guards, and capture-scoped expanded mode diagnostics.\n");
            } else if ("report-resume".equals(mode)) {
                verifyReportSavedWhilePaused();
                status.putString("stream", "\nPASS: completed report status refreshes on resume.\n");
            } else if ("csv-usb".equals(mode) || "run-csv-usb".equals(mode)) {
                verifyCsvUsb("run-csv-usb".equals(mode));
                status.putString("stream", "\nPASS: saved CSV exports directly to the tested USB volume.\n");
            } else if ("usb-only-ui".equals(mode)) {
                beginGearCapture();
                tap("Settings");
                tap("Gear & volunteer report  ›");
                tap("Stop capture");
                tap("Review report");
                awaitText("Stored privately on this head unit.");
                try { verifyUsbOnlyControls(); }
                finally {
                    tap("Discard report");
                    dialogButton(AlertDialog.BUTTON_POSITIVE);
                    awaitText("Start volunteer capture");
                }
                status.putString("stream", "\nPASS: volunteer review offers only Save to USB for export.\n");
            } else if ("restart-write".equals(mode)) {
                beginGearCapture();
                tap("Settings");
                tap("Gear & volunteer report  ›");
                tap("Stop capture");
                tap("Review report");
                String exact = report();
                need(exact != null && exact.contains("stop=user\n"), "real capture stopped and ready to review");
                // Only the expected digest persists in the fixture, never the report itself.
                need(prefs.edit().putString("qa.restart.hash", fingerprint(exact)).commit(), "record expected digest");
                if (!"0.3.2".equals(installed)) awaitText("Stored privately on this head unit.");
                status.putString("stream", "\nPASS: stopped volunteer capture before process restart.\n");
            } else if ("restart-read".equals(mode)) {
                tap("Settings");
                tap("Gear & volunteer report  ›");
                if (!"0.3.2".equals(installed)) awaitText("Review report");
                ui(() -> need(find("Review report") != null, "finished volunteer report survives process restart"));
                tap("Review report");
                if (installed.matches("0\\.3\\.[4-7]")) verifyUsbOnlyControls();
                String restored = report();
                need(restored != null && fingerprint(restored).equals(prefs.getString("qa.restart.hash", "")),
                        "the reopened report matches the original byte for byte");
                verifyUsb(restored);
                tap("Discard report");
                dialogButton(AlertDialog.BUTTON_POSITIVE);
                awaitText("Start volunteer capture");
                status.putString("stream", "\nPASS: identical report after restart, USB export, and explicit discard.\n");
            } else if ("restart-discarded".equals(mode)) {
                tap("Settings");
                tap("Gear & volunteer report  ›");
                awaitText("Start volunteer capture");
                ui(() -> need(find("Review report") == null && report() == null, "discard is durable across restart"));
                status.putString("stream", "\nPASS: a discarded report does not reappear on restart.\n");
            } else if ("red-usb".equals(mode)) {
                need("0.3.1".equals(installed), "legacy baseline");
                tap("Settings");
                tap("Gear & volunteer report  ›");
                tap("Start volunteer capture");
                dialogButton(AlertDialog.BUTTON_POSITIVE);
                tap("Stop capture");
                tap("Review report");
                ui(() -> need(find("Save to USB") != null, "review must offer a direct Save to USB action"));
            } else if ("prepare".equals(mode)) {
                need(installed.matches("0\\.3\\.[0-6]"),
                        "test must start on a verified signed baseline");
                tap("Settings");
                ui(() -> need((find("Gear & volunteer report  ›") != null) == !"0.3.0".equals(installed), "baseline volunteer tools match its version"));
                need(prefs.edit().putString(MARKER, "kept-on-signed-upgrade").commit(), "prepare upgrade marker");
                status.putString("stream", "\nPASS: signed " + installed + " baseline and upgrade marker.\n");
            } else {
                need("0.3.7".equals(installed), "signed candidate version");
                need("kept-on-signed-upgrade".equals(prefs.getString(MARKER, null)), "signed in-place upgrade retains preferences");
                verifyFeedback();
                verifyLongPreview();
                verifySelector();
                verifyCsvUsb(false);
                verifyCsvUsb(true);
                status.putString("stream", "\nPASS: signed upgrade, selector and Park gating, USB-only reports, and exact USB CSV export from Drive Logs and Run history.\n");
            }
            result = Activity.RESULT_OK;
        } catch (Throwable failure) {
            status.putString("stream", "\nFAIL: " + android.util.Log.getStackTraceString(failure) + "\n");
        } finally {
            if (restoreMMode) {
                SharedPreferences.Editor edit = prefs.edit();
                if (hadMMode) edit.putBoolean(M_MODE_TEST, previousMMode);
                else edit.remove(M_MODE_TEST);
                if (!edit.commit()) {
                    result = Activity.RESULT_CANCELED;
                    status.putString("stream", status.getString("stream") + "\nFAIL: restore fixture preference.\n");
                }
            }
        }
        finish(result, status);
    }

    private void verifyFeedback() throws Exception {
        tap("Settings");
        tap("Gear & volunteer report  ›");
        ui(() -> {
            View status = find("DCT selector unavailable on this firmware");
            need(status != null && !status.isClickable() && find("DCT selector not available on this firmware") == null,
                    "automatic detection must show a status, not an Enable control");
            need(find("Review report") == null && !active(), "no capture or report before consent");
        });
        tap("Manual (6MT)");
        tap("Capture scope: Gear only");
        tap("Start volunteer capture");
        dialogButton(AlertDialog.BUTTON_NEGATIVE);
        ui(() -> need(!active() && find("Review report") == null, "consent cancel records nothing"));
        tap("Start volunteer capture");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        ui(() -> {
            need(active() && find("●  VOLUNTEER DRIVE CAPTURE ON") != null && find("Save to USB") == null, "consent returns to gauges, recording without export");
            need(find("●  Gear report") == null, "show only one drive capture indicator");
            injectReading(48, 0);
        });
        SystemClock.sleep(380);
        tap("Track");
        ui(() -> need(active() && find("●  VOLUNTEER DRIVE CAPTURE ON") != null, "capture continues when dashboard tab changes"));
        tap("Settings");
        tap("Gear & volunteer report  ›");
        ui(() -> {
            need(active() && find("Stop capture") == null, "controls blocked after a moving sample, not the capture");
            injectReading(0, 0);
        });
        tap("Gear & volunteer report  ›");
        tap("Stop capture");
        tap("Review report");
        awaitText("Stored privately on this head unit.");
        String exact = report();
        ui(() -> need(find("Stay parked. Review the report, then insert one storage-only USB drive, not the NEMESIS installer.") != null,
                "USB guidance distinguishes the storage-only stick from the installer"));
        need(exact != null && exact.contains("transmission=manual\nscope=expanded\n")
                && exact.contains("oem_gear_decode=length_only\n") && exact.contains("packets=0\n") && exact.contains(",480,"),
                "report logs moving speed but does not invent OEM packets or decode another firmware");
        ui(() -> need(find(exact) != null, "full exact report is shown for review"));
        verifyUsbOnlyControls();
        verifyUsb(exact);
        tap("Discard report");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        awaitText("Start volunteer capture");
        ui(() -> need(invoke(read(dash, "gearFeedback"), "text", new Class<?>[0]) == null, "discard erases in-app report"));
        tap("‹ Back");
        tap("‹ Back");
    }

    private void verifyCsvUsb(boolean run) throws Exception {
        File root = Files.createTempDirectory(dash.getCacheDir().toPath(), "csv-usb-qa-").toFile().getCanonicalFile();
        File port = new File(root, "usb0"), mounts = new File(root, "mountinfo"), archives = new File(root, "archives");
        need(port.mkdir() && archives.mkdir(), "isolated archives and USB directories");
        Files.write(mounts.toPath(), new byte[0]);
        String area = run ? "runsDirectory" : "directory";
        String filename = run ? "NDash-run-1700000000000-MPH_60-1200-00000000000000000000000000000000.csv"
                : "NDash-1700000000000-00000000000000000000000000000000.csv";
        File archived = new File(archives, filename);
        String baseHeader = "elapsed_ms,speed_kmh,rpm,boost_psi,power_hp,torque_lb_ft,oil_c,coolant_c,charge_pct,steering_deg,accelerator_raw,brake_raw,selector_code";
        String normalized = baseHeader + ",longitudinal_g,lateral_g";
        String[] values = new String[run ? 15 : 13];
        Arrays.fill(values, "");
        values[0] = "125";
        values[1] = "42.5";
        values[2] = "1625.0";
        String row = String.join(",", values);
        values[0] = "1200";
        values[1] = "98.5";
        String finish = String.join(",", values);
        byte[] original = ((run ? "# NDASH 2\n" + normalized : "# NDASH 1\n" + baseHeader)
                + ",record_end\n" + row + ",.\n" + (run ? finish + ",.\n" : "")).getBytes(StandardCharsets.UTF_8);
        byte[] expected = (normalized + "\n" + row + (run ? "\n" + finish : ",,") + "\n").getBytes(StandardCharsets.UTF_8);
        Files.write(archived.toPath(), original);
        Object stockUsb = read(dash, "gearUsb"), stockArchive = read(dash, area);
        Constructor<?> mountFixture = appClass("GearUsbExport").getDeclaredConstructor(File.class, File.class);
        mountFixture.setAccessible(true);
        boolean[] opened = {false}, boostPicker = {false};
        ActivityMonitor observer = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) {
                    boostPicker[0] = "*/*".equals(intent.getType()) && intent.hasCategory(Intent.CATEGORY_OPENABLE);
                    return new ActivityResult(Activity.RESULT_CANCELED, null);
                }
                if (!Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())) return null;
                opened[0] = true;
                return new ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        addMonitor(observer);
        try {
            ui(() -> {
                set(dash, "gearUsb", mountFixture.newInstance(root, mounts));
                set(dash, area, archives);
                invoke(dash, run ? "browseTimedRuns" : "openLogs", new Class<?>[0]);
            });
            String anchor = run ? "Review" : "View peaks";
            awaitText(anchor);
            if (!run) {
                boolean wasMoving = (Boolean) read(dash, "gearLastMoving");
                try {
                    ui(() -> {
                        set(dash, "gearLastMoving", true);
                        invoke(read(dash, "acceleration"), "lostSpeed", new Class<?>[0]);
                    });
                    tap("Boost check");
                    ui(() -> need(boostPicker[0] && read(dash, "pendingReference") == null,
                            "Boost check still opens its picker when live speed is unavailable"));
                } finally { ui(() -> set(dash, "gearLastMoving", wasMoving)); }
            }
            ui(() -> {
                View button = find("Export CSV to USB");
                if (button == null) button = find("Export CSV");
                need(button != null && button.performClick(), "export a saved " + (run ? "run" : "drive"));
            });
            awaitGearSave();
            need(!opened[0], "regular CSV export must not launch the Android file picker");
            need(port.list().length == 0 && Arrays.equals(original, Files.readAllBytes(archived.toPath())),
                    "absent USB cannot change the internal archive or report success");
            ui(() -> {
                Object notice = read(dash, run ? "runsNotice" : "logNotice");
                need(("No mounted USB drive found. Insert one and wait for the radio to recognize it. The original log is unchanged.").equals(notice),
                        "expected missing USB notice, got: " + notice);
            });
            Files.write(mounts.toPath(), ("94 77 8:1 / " + port + " rw,nosuid - vfat /dev/block/vold/8:1 rw\n").getBytes(StandardCharsets.UTF_8));
            tap("Export CSV to USB");
            awaitGearSave();
            File[] files = port.listFiles();
            need(files != null && files.length == 1 && files[0].getName().startsWith(run ? "NDash-run-" : "NDash-drive-")
                    && files[0].getName().endsWith(".csv") && Arrays.equals(expected, Files.readAllBytes(files[0].toPath())),
                    "USB contains the exact spreadsheet CSV without private archive markers");
            ui(() -> need(find(verifiedUsbNotice(files[0])) != null, "verified CSV save must say to safely eject the drive"));
            need(!opened[0] && Arrays.equals(original, Files.readAllBytes(archived.toPath())), "no picker and no change to the original archive");
            tap("‹ Back");
        } finally {
            removeMonitor(observer);
            ui(() -> { set(dash, "gearUsb", stockUsb); set(dash, area, stockArchive); });
            for (File f : port.listFiles()) Files.deleteIfExists(f.toPath());
            Files.deleteIfExists(archived.toPath());
            Files.deleteIfExists(archives.toPath());
            Files.deleteIfExists(mounts.toPath());
            Files.deleteIfExists(port.toPath());
            Files.deleteIfExists(root.toPath());
        }
    }

    private void verifyUsbOnlyControls() throws Exception {
        ui(() -> {
            need(find("Save to USB") != null && find("Save to USB").isEnabled(), "volunteer review retains Save to USB");
            need(find("Discard report") != null, "volunteer review retains explicit discard");
            need(find("Choose file location") == null && find("Share report") == null,
                    "volunteer review must have no picker or share actions");
        });
    }

    private void beginGearCapture() throws Exception {
        tap("Settings");
        tap("Gear & volunteer report  ›");
        awaitText("Start volunteer capture");
        tap("Start volunteer capture");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        SystemClock.sleep(320);
    }

    private void verifyReportSavedWhilePaused() throws Exception {
        beginGearCapture();
        ExecutorService worker = (ExecutorService) read(dash, "REPORT_FILES");
        CountDownLatch allowSave = new CountDownLatch(1);
        worker.execute(() -> {
            try { allowSave.await(12, TimeUnit.SECONDS); }
            catch (InterruptedException cancelled) { Thread.currentThread().interrupt(); }
        });
        try {
            tap("Settings");
            tap("Gear & volunteer report  ›");
            tap("Stop capture");
            tap("Review report");
            awaitText("Storing a private copy…");
            ui(() -> {
                callActivityOnPause(dash);
                need(!((Boolean) read(dash, "foreground")), "report view is paused during the write");
            });
            allowSave.countDown();
            boolean[] committed = {false};
            for (int i = 0; i < 60 && !committed[0]; i++) {
                ui(() -> committed[0] = (Boolean) read(dash, "gearStored") && !((Boolean) read(dash, "gearWriting")));
                if (!committed[0]) SystemClock.sleep(50);
            }
            need(committed[0], "private copy completed while UI was paused");
            ui(() -> callActivityOnResume(dash));
            ui(() -> need(find("Stored privately on this head unit.") != null && find("Storing a private copy…") == null,
                    "resuming the report must show the completed write without navigation"));
        } finally {
            allowSave.countDown();
            ui(() -> { if (!((Boolean) read(dash, "foreground"))) callActivityOnResume(dash); });
            if (report() != null) {
                tap("Discard report");
                dialogButton(AlertDialog.BUTTON_POSITIVE);
                awaitText("Start volunteer capture");
            }
        }
    }

    private void awaitText(String text) throws Exception {
        for (int i = 0; i < 60; i++) {
            boolean[] found = {false};
            ui(() -> found[0] = find(text) != null);
            if (found[0]) return;
            SystemClock.sleep(50L);
        }
        throw new AssertionError("missing UI text: " + text);
    }

    private static String fingerprint(String report) throws Exception {
        return android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256")
                .digest(report.getBytes(StandardCharsets.UTF_8)), android.util.Base64.NO_WRAP);
    }

    private static String verifiedUsbNotice(File saved) {
        return "Saved to USB: " + saved.getName() + "\nSafely eject the drive before unplugging.";
    }

    private void verifyUsb(String exact) throws Exception {
        File root = Files.createTempDirectory(dash.getCacheDir().toPath(), "usb-qa-").toFile().getCanonicalFile();
        File port = new File(root, "usb0"), mounts = new File(root, "mountinfo");
        need(port.mkdir(), "create isolated USB fixture directory");
        Files.write(mounts.toPath(), new byte[0]);
        Constructor<?> withMountTable = appClass("GearUsbExport").getDeclaredConstructor(File.class, File.class);
        withMountTable.setAccessible(true);
        Object stock = read(dash, "gearUsb");
        ui(() -> set(dash, "gearUsb", withMountTable.newInstance(root, mounts)));
        try {
            tap("Save to USB");
            awaitGearSave();
            ui(() -> need(find("No mounted USB drive found. Insert one and wait for the radio to recognize it.") != null
                    && exact.equals(report()), "unmounted USB is a visible refusal and preserves the report"));
            need(port.list().length == 0, "USB action did not write into a bare mount directory");

            Files.write(mounts.toPath(), ("88 77 8:1 / " + port + " rw,nosuid - vfat /dev/block/vold/8:1 rw\n")
                    .getBytes(StandardCharsets.UTF_8));
            need(port.setWritable(false, true), "make the simulated USB root unwritable to the normal UID");
            try {
                tap("Save to USB");
                awaitGearSave();
                ui(() -> need(find("USB file creation failed (permission denied). Stored privately on this head unit.") != null
                        && exact.equals(report()), "ordinary Android UID denied at root gets a clear reason and keeps its report"));
                need(port.list().length == 0, "denied USB root contains no report or partial file");
            } finally { need(port.setWritable(true, true), "restore the simulated root write mode"); }
            tap("Save to USB");
            awaitGearSave();
            File[] files = port.listFiles();
            need(files != null && files.length == 1 && files[0].getName().endsWith(".txt")
                    && Arrays.equals(Files.readAllBytes(files[0].toPath()), exact.getBytes(StandardCharsets.UTF_8)),
                    "verified Android writer produced the exact report bytes inside the simulated mounted USB root");
            ui(() -> need(find(verifiedUsbNotice(files[0])) != null && exact.equals(report()),
                    "show the verified report filename and safe-eject instruction, and keep the original review"));
            need(files[0].delete(), "remove only the simulated saved file");
        } finally {
            ui(() -> set(dash, "gearUsb", stock));
            Files.deleteIfExists(mounts.toPath());
            for (File file : port.listFiles()) Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(port.toPath());
            Files.deleteIfExists(root.toPath());
        }
    }

    private void awaitGearSave() throws Exception {
        for (int i = 0; i < 60; i++) {
            boolean[] busy = {true};
            ui(() -> busy[0] = (Boolean) read(dash, "documentBusy"));
            if (!busy[0]) return;
            SystemClock.sleep(50L);
        }
        throw new AssertionError("report save did not complete");
    }

    private String report() throws Exception { return (String) invoke(read(dash, "gearFeedback"), "text", new Class<?>[0]); }

    private void verifyLongPreview() throws Exception {
        tap("Settings");
        tap("Gear & volunteer report  ›");
        tap("Start volunteer capture");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        ui(() -> {
            Object capture = read(dash, "gearFeedback");
            long start = (Long) read(capture, "started");
            Class<?>[] shape = {long.class, float.class, float.class, float.class, float.class, long.class};
            Method poll = capture.getClass().getDeclaredMethod("poll", shape);
            poll.setAccessible(true);
            for (int i = 1; i <= 2500; i++) poll.invoke(capture, start + i * 250L, 0f, 0f, 48f, 2400f, 15L);
            Class<?> end = appClass("GearFeedback$End");
            invoke(capture, "stop", new Class<?>[]{long.class, end}, start + 625_001L, enumValue(end, "USER"));
        });
        tap("Settings");
        tap("Gear & volunteer report  ›");
        tap("Review report");
        awaitText("Stored privately on this head unit.");
        String exact = report();
        need(exact != null && exact.length() > 48 * 1024, "long report fixture spans many pages");
        ui(() -> need(find(exact) == null && find("Next page") != null, "long report uses paged review"));
        verifyUsbOnlyControls();
        tap("Next page");
        ui(() -> need((Integer) read(dash, "gearPreviewPage") == 1 && find("Previous page").isEnabled(), "see the next part of the stored report"));
        tap("Previous page");
        verifyUsb(exact);
        tap("Discard report");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        awaitText("Start volunteer capture");
        tap("‹ Back");
        tap("‹ Back");
    }

    private void withSelectorFixture(SelectorFixture test) throws Exception {
        if (read(dash, "live") == null) tap("Street");
        Class<?> probe = appClass("ConfirmedDctSelector");
        Constructor<?> decoder = probe.getDeclaredConstructor(boolean.class);
        decoder.setAccessible(true);
        Object feed = read(dash, "engine");
        Object original = read(feed, "session");
        need(original != null, "app established its receive session even with no OEM library");
        // The production session closes when the OEM classes are absent. Use a separate
        // receive session that never opens an OEM connection; don't reopen the closed one.
        Constructor<?> session = original.getClass().getDeclaredConstructor(Handler.class, Runnable.class,
                appClass("GearFeedback"));
        session.setAccessible(true);
        Runnable onPacket = () -> {
            try { invoke(dash, "requestRefresh", new Class<?>[0]); }
            catch (Exception failure) { throw new AssertionError(failure); }
        };
        Object running = session.newInstance(read(dash, "ui"), onPacket, read(dash, "gearFeedback"));
        ui(() -> {
            set(running, "selector", decoder.newInstance(true));
            set(feed, "session", running);
        });
        try {
            test.run(running, decoder);
        } finally {
            ui(() -> {
                invoke(running, "detach", new Class<?>[0]);
                set(feed, "session", original);
            });
        }
    }

    private interface SelectorFixture { void run(Object running, Constructor<?> decoder) throws Exception; }

    private void verifySelector() throws Exception {
        withSelectorFixture((running, decoder) -> {
            showPacket(running, 7, "—", "live");
            ui(() -> feedMode(running, 0, 0, 2));
            showPacket(running, 7, "—", "live");
            ui(() -> feedMode(running, 1, 15, 2));
            showPacket(running, 7, "R", "live");
            showPacket(running, 6, "N", "live");
            showPacket(running, 5, "D", "live");
            showPacket(running, 8, "—", "live");
            tap("Track");
            showPacket(running, 5, "D", "track");
            SystemClock.sleep(570);
            // The sample is already stale; wait for the scheduled UI refresh, not an exact frame deadline.
            awaitText("Gear selector unavailable. Open graph.");
            ui(() -> checkSelector("—", "track"));
            ui(() -> {
                feedMode(running, 1, 0, 3);
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(5));
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("—", "track");
                set(running, "selector", decoder.newInstance(true));
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(0));
                injectReading(0, 1);
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("P", "track");
                Object engine = read(dash, "engine");
                need("CONFIRMED_PARK".equals(invoke(engine, "selectorDetection", new Class<?>[0]).toString()), "fresh Park independently qualified the overlay");
                injectReading(12, 1);
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("—", "track");
                injectReading(0, 0);
            });
        });
    }

    private void verifyManualTargetRed() throws Exception {
        withSelectorFixture((running, decoder) -> {
            byte[] profile = new byte[16];
            Arrays.fill(profile, 12, 16, (byte) 1);
            ui(() -> invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class}, 1, profile));
            showPacket(running, 5, "D", "live");
            showManualTarget(running, 1, "live");
        });
    }

    private void verifyManualTarget() throws Exception {
        tap("Settings");
        tap("Gear & volunteer report  ›");
        awaitText("DCT selector unavailable on this firmware");
        tap("‹ Back");
        tap("‹ Back");
        withSelectorFixture((running, decoder) -> {
            showPacket(running, manualPacket(1), "—", "live");
            ui(() -> feedMode(running, 1, 15, 1));
            tap("Settings");
            tap("Gear & volunteer report  ›");
            ui(() -> need(find("M-mode gear test: Off") == null && find("M-mode gear test: On") == null,
                    "qualified firmware no longer offers a gear toggle"));
            tap("‹ Back");
            tap("‹ Back");
            showManualTarget(running, 1, "live");
            verifyExpandedModeCapture(running);
            ui(() -> feedMode(running, 1, 3, 43));
            for (int gear = 1; gear <= 8; gear++) showManualTarget(running, gear, "live");
            tap("Track");
            awaitSelectorBounds("track");
            ui(() -> feedMode(running, 1, 9, 44));
            for (int gear = 8; gear >= 1; gear--) showManualTarget(running, gear, "track");
            showPacket(running, 5, "D", "track");
            showManualTarget(running, 1, "track");
            byte[] disagree = manualPacket(2);
            disagree[13] = 3;
            showPacket(running, disagree, "—", "track");
            showManualTarget(running, 8, "track");
            awaitText("Gear selector unavailable. Open graph.");
            ui(() -> {
                checkSelector("—", "track");
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(0));
                injectReading(0, 1);
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("P", "track");
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, manualPacket(1));
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("—", "track");
            });
            ui(() -> {
                set(running, "selector", decoder.newInstance(true));
                injectReading(0, 0);
                feedMode(running, 1, 0, 45);
            });
            showPacket(running, manualPacket(1), "—", "track");
            ui(() -> {
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(0));
                injectReading(0, 1);
                injectReading(0, 0);
            });
            showManualTarget(running, 1, "track");
        });
    }

    private void verifyExpandedModeCapture(Object running) throws Exception {
        Object capture = read(dash, "gearFeedback");
        Class<?> reason = appClass("GearFeedback$End");
        ui(() -> {
            try {
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(0));
                injectReading(0, 1); // The Activity corroborates Park independently of the profile.
                startExpandedCapture(capture, SystemClock.elapsedRealtime());
                Object oldScope = modeScope(running);
                need(oldScope != null, "matched expanded capture authorizes a mode read");
                injectReading(12, 0);
                feedMode(running, 1, 0, 42, oldScope);
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, manualPacket(1));
                pollGearFeedback(SystemClock.elapsedRealtime());

                long restart = SystemClock.elapsedRealtime();
                invoke(capture, "stop", new Class<?>[]{long.class, reason}, restart, enumValue(reason, "USER"));
                String first = report();
                need(first != null && first.contains("drive_mode_raw,drive_profile_mask")
                                && first.matches("(?s).*,42,0,[0-9]+,[0-9]+,CONFIRMED_PARK,M1\\n.*"),
                        "expanded report records the mode mask, corroboration and live readout together");
                invoke(capture, "discard", new Class<?>[0]);
                startExpandedCapture(capture, restart);
                long pollAt = SystemClock.elapsedRealtime();
                pollGearFeedback(pollAt);
                feedMode(running, 1, 3, 99, oldScope);
                pollAt = Math.max(SystemClock.elapsedRealtime(), pollAt + 250);
                pollGearFeedback(pollAt);
                feedMode(running, 1, 9, 43);
                pollAt = Math.max(SystemClock.elapsedRealtime(), pollAt + 250);
                pollGearFeedback(pollAt);
                invoke(capture, "stop", new Class<?>[]{long.class, reason}, pollAt, enumValue(reason, "USER"));
                String[][] rows = Arrays.stream(report().split("\n")).filter(line -> line.startsWith("poll,"))
                        .map(line -> line.split(",", -1)).toArray(String[][]::new);
                need(rows.length == 3 && rows[0][18].isEmpty() && rows[0][19].equals("0")
                                && rows[1][18].isEmpty() && rows[1][19].equals("3")
                                && rows[2][18].equals("43") && rows[2][19].equals("9"),
                        "replacement capture rejects the old raw mode and late callback, but accepts its own mode");
            } finally { invoke(capture, "discard", new Class<?>[0]); }
        });
    }

    private void startExpandedCapture(Object capture, long now) throws Exception {
        Class<?> transmission = appClass("GearFeedback$Transmission");
        need((Boolean) invoke(capture, "start", new Class<?>[]{transmission, String.class, String.class, long.class, boolean.class},
                enumValue(transmission, "DCT"), "wp_daudioplus_cn7npe_ca", "eng.vmadmin.20260507.105519", now, true),
                "begin isolated expanded fixture");
    }

    private void pollGearFeedback(long now) throws Exception {
        Object frame = invoke(dash, "readFrame", new Class<?>[]{long.class}, now);
        invoke(dash, "sampleGearFeedback", new Class<?>[]{long.class, appClass("PerformanceTelemetry$Frame")}, now, frame);
    }

    private static Object modeScope(Object running) throws Exception {
        return invoke(running, "modeScope", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
    }

    private void feedMode(Object running, int valid, int mask, int modeCode) throws Exception {
        feedMode(running, valid, mask, modeCode, modeScope(running));
    }

    private void feedMode(Object running, int valid, int mask, int modeCode, Object scope) throws Exception {
        byte[] bits = new byte[16];
        for (int i = 10; i < 16; i++) bits[i] = (byte) ((mask >>> (15 - i)) & 1);
        invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class, appClass("GearFeedback$ModeScope"), int.class},
                valid, bits, scope, modeCode);
    }

    private void showManualTarget(Object running, int gear, String dashboard) throws Exception {
        String label = "M" + gear;
        ui(() -> invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, manualPacket(gear)));
        try { awaitText("Gear selector " + label + ". DCT target. Open graph."); }
        catch (AssertionError absent) { throw new AssertionError("qualified opted-in " + label + " must render on " + dashboard, absent); }
        ui(() -> {
            View panel = (View) read(dash, dashboard);
            checkFittedText(panel, label);
            checkFittedText(panel, "DCT target");
        });
    }

    private static void checkFittedText(View panel, String label) {
        View view = find(panel, label);
        need(view instanceof TextView, "selector label visible: " + label);
        TextView text = (TextView) view;
        Rect visible = new Rect();
        boolean hasRect = text.getGlobalVisibleRect(visible);
        need(text.getLayout() != null && hasRect && visible.width() >= text.getWidth() && visible.height() >= text.getHeight(),
                "selector label not clipped: " + label + " bounds=" + text.getWidth() + "x" + text.getHeight()
                        + " visible=" + visible + " laidOut=" + (text.getLayout() != null));
        for (int i = 0; i < text.getLayout().getLineCount(); i++) {
            need(text.getLayout().getEllipsisCount(i) == 0, "selector label not ellipsized: " + label);
        }
    }

    private void awaitSelectorBounds(String dashboard) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 800;
        boolean[] shown = {false};
        do {
            ui(() -> {
                ViewGroup scroll = (ViewGroup) read(dash, "dashboardScroll");
                View card = (View) read(read(dash, dashboard), "selector");
                Rect visible = new Rect();
                shown[0] = scroll.getChildAt(0).getTranslationX() == 0 && card.getGlobalVisibleRect(visible)
                        && visible.width() == card.getWidth() && visible.height() == card.getHeight();
            });
            if (shown[0]) return;
            SystemClock.sleep(25);
        } while (SystemClock.elapsedRealtime() < deadline);
        throw new AssertionError("selector card not in full view after " + dashboard + " animation");
    }


    private void showPacket(Object running, int raw, String expected, String dashboard) throws Exception {
        showPacket(running, packet(raw), expected, dashboard);
    }

    private void showPacket(Object running, byte[] bytes, String expected, String dashboard) throws Exception {
        ui(() -> {
            invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, bytes);
            invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
            checkSelector(expected, dashboard);
        });
    }

    private static byte[] packet(int value) {
        byte[] bytes = new byte[41];
        bytes[19] = (byte) value;
        bytes[8] = (byte) 255;
        bytes[14] = 1;
        return bytes;
    }

    private static byte[] manualPacket(int gear) {
        byte[] bytes = packet(8);
        bytes[13] = bytes[14] = (byte) gear;
        bytes[36] = bytes[37] = (byte) 255;
        bytes[38] = 8;
        bytes[39] = 1;
        return bytes;
    }

    private void checkSelector(String expected, String dashboard) throws Exception {
        Object panel = read(dash, dashboard);
        String spoken = "Gear selector " + ("—".equals(expected) ? "unavailable" : expected) + ". Open graph.";
        need(panel instanceof View && find((View) panel, expected) != null && find((View) panel, spoken) != null,
                "gauge " + dashboard + " reflects the selected value " + expected + "; actual tab: " + read(dash, "dashboard"));
        need(find((View) panel, "DCT target") == null, "ordinary selector has no stale target qualifier");
    }

    private void injectReading(float kmh, float park) throws Exception {
        Class<?> telemetry = appClass("PerformanceTelemetry"), frame = appClass("PerformanceTelemetry$Frame");
        Method readings = telemetry.getDeclaredMethod("factoryReadings", float.class, Map.class, float.class);
        readings.setAccessible(true);
        Object next = readings.invoke(null, kmh, Collections.emptyMap(), park);
        Class<?> sample = appClass("FactoryGetter$Sample"), sampleStatus = appClass("FactoryGetter$Status");
        Constructor<?> sampleValue = sample.getDeclaredConstructor(sampleStatus, float.class);
        sampleValue.setAccessible(true);
        Object one = sampleValue.newInstance(enumValue(sampleStatus, "VALUE"), park);
        Object notSeen = sampleValue.newInstance(enumValue(sampleStatus, "NOT_SEEN"), Float.NaN);
        Class<?> details = appClass("FactoryTelemetryFeed$SelectorBatteryDetails");
        Constructor<?> estimate = details.getDeclaredConstructor(long.class, frame, sample, sample, sample);
        estimate.setAccessible(true);
        long now = SystemClock.elapsedRealtime();
        set(read(dash, "car"), "latestDetails", estimate.newInstance(now, next, notSeen, one, notSeen));
        Class<?> carStatus = appClass("FactoryTelemetryFeed$Status");
        invoke(dash, "onFactoryReading", new Class<?>[]{carStatus, frame, long.class}, enumValue(carStatus, "LIVE"), next, now);
    }

    private boolean active() throws Exception { return (Boolean) invoke(read(dash, "gearFeedback"), "active", new Class<?>[0]); }
    private Class<?> appClass(String name) throws Exception { return Class.forName("one.ndash." + name, false, loader); }
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object enumValue(Class<?> type, String value) { return Enum.valueOf((Class) type, value); }
    private static Object invoke(Object receiver, String method, Class<?>[] types, Object... args) throws Exception {
        Method action = receiver.getClass().getDeclaredMethod(method, types);
        action.setAccessible(true);
        return action.invoke(receiver, args);
    }
    private static Field access(Object receiver, String field) throws Exception {
        Field f = receiver.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return f;
    }
    private static Object read(Object receiver, String name) throws Exception { return access(receiver, name).get(receiver); }
    private static void set(Object receiver, String name, Object value) throws Exception { access(receiver, name).set(receiver, value); }

    private void dialogButton(int button) throws Exception {
        ui(() -> {
            AlertDialog dialog = (AlertDialog) read(dash, "dialog");
            need(dialog != null && dialog.getButton(button).performClick(), "visible dialog choice");
        });
    }
    private void tap(String label) throws Exception {
        ui(() -> {
            View view = find(label);
            need(view != null && view.isEnabled() && view.performClick(), "action " + label);
        });
    }
    private View find(String label) { return find(dash.getWindow().getDecorView(), label); }
    private static View find(View root, String label) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView && label.contentEquals(((TextView) root).getText())) return root;
        if (root.getContentDescription() != null && label.contentEquals(root.getContentDescription())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View hit = find(group.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }
    private interface Step { void run() throws Exception; }
    private void ui(Step step) throws Exception {
        Throwable[] error = new Throwable[1];
        runOnMainSync(() -> { try { step.run(); } catch (Throwable failure) { error[0] = failure; } });
        if (error[0] != null) throw new AssertionError(error[0]);
        waitForIdleSync();
    }
    private static void need(boolean ok, String error) { if (!ok) throw new AssertionError(error); }
}

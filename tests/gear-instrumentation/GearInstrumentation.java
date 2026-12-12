package one.ndash.gearqa;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** Exercises the signed app; the fabricated inputs and provider are never installed on a car. */
public final class GearInstrumentation extends Instrumentation {
    private static final String MARKER = "qa.032.upgrade.marker";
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
        try {
            need("ranchu".equals(Build.HARDWARE) || Build.FINGERPRINT.contains("generic"), "emulator only");
            String installed = getTargetContext().getPackageManager().getPackageInfo("one.ndash", 0).versionName;
            dash = startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext(), "one.ndash.NDashActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            loader = dash.getClassLoader();
            SharedPreferences prefs = dash.getSharedPreferences("dashboard", Activity.MODE_PRIVATE);
            if ("red-usb".equals(mode)) {
                need("0.3.1".equals(installed), "legacy baseline");
                tap("Settings");
                tap("Gear & volunteer report  ›");
                tap("Start volunteer capture");
                dialogButton(AlertDialog.BUTTON_POSITIVE);
                tap("Stop capture");
                tap("Review report");
                ui(() -> need(find("Save to USB") != null, "review must offer a direct Save to USB action"));
            } else if ("prepare".equals(mode)) {
                need("0.3.0".equals(installed) || "0.3.1".equals(installed), "test must start on a verified signed baseline");
                tap("Settings");
                ui(() -> need((find("Gear & volunteer report  ›") != null) == "0.3.1".equals(installed), "baseline volunteer tools match its version"));
                need(prefs.edit().putString(MARKER, "kept-on-signed-upgrade").commit(), "prepare upgrade marker");
                status.putString("stream", "\nPASS: signed " + installed + " baseline and upgrade marker.\n");
            } else {
                need("0.3.2".equals(installed), "signed candidate version");
                need("kept-on-signed-upgrade".equals(prefs.getString(MARKER, null)), "signed in-place upgrade retains preferences");
                verifyFeedback();
                verifyLongPreview();
                verifySelector();
                status.putString("stream", "\nPASS: signed upgrade, automatic selector and Park gating, passive moving capture, exact paged preview, USB refusals and exact readback, picker and share.\n");
            }
            finish(Activity.RESULT_OK, status);
        } catch (Throwable failure) {
            status.putString("stream", "\nFAIL: " + android.util.Log.getStackTraceString(failure) + "\n");
            finish(Activity.RESULT_CANCELED, status);
        }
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
            need(active() && find("●  VOLUNTEER DRIVE CAPTURE ON") != null && find("Share report") == null, "consent returns to gauges, recording without export");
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
        String exact = report();
        ui(() -> need(find("Stay parked. Review the report, then insert one storage-only USB drive, not the NEMESIS installer.") != null,
                "USB guidance distinguishes the storage-only stick from the installer"));
        need(exact != null && exact.contains("transmission=manual\nscope=expanded\n")
                && exact.contains("oem_gear_decode=length_only\n") && exact.contains("packets=0\n") && exact.contains(",480,"),
                "report logs moving speed but does not invent OEM packets or decode another firmware");
        ui(() -> need(find(exact) != null, "full exact report is shown for review"));
        verifyUsb(exact);
        verifyNoDocument(exact, true);
        verifyNoDocument(exact, false);
        final boolean[] intercepted = {false, false};
        ActivityMonitor observer = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())) {
                    need("text/plain".equals(intent.getType()) && "NDash-gear-feedback.txt".equals(intent.getStringExtra(Intent.EXTRA_TITLE)),
                            "uses user-selected text file, not a fixed storage path");
                    intercepted[0] = true;
                    return new ActivityResult(Activity.RESULT_OK, new Intent().setData(ReportDestination.OUTPUT));
                }
                if (Intent.ACTION_CHOOSER.equals(intent.getAction())) {
                    Intent send = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    need(send != null && Intent.ACTION_SEND.equals(send.getAction()) && send.getComponent() == null
                            && send.getPackage() == null && exact.equals(send.getStringExtra(Intent.EXTRA_TEXT)), "share chooser receives only reviewed text");
                    intercepted[1] = true;
                    return new ActivityResult(Activity.RESULT_CANCELED, null);
                }
                return null;
            }
        };
        addMonitor(observer);
        try {
            tap("Choose file location");
            byte[] bytes = null;
            for (int i = 0; i < 20; i++) {
                if (!((Boolean) read(dash, "documentBusy"))) {
                    try (InputStream in = dash.getContentResolver().openInputStream(ReportDestination.OUTPUT)) {
                        if (in != null) {
                            ByteArrayOutputStream out = new ByteArrayOutputStream();
                            byte[] buffer = new byte[1024];
                            int n;
                            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                            bytes = out.toByteArray();
                        }
                    } catch (java.io.FileNotFoundException pending) { /* Wait for the background writer below. */ }
                }
                if (bytes != null) break;
                SystemClock.sleep(75);
            }
            need(intercepted[0] && Arrays.equals(bytes, exact.getBytes(StandardCharsets.UTF_8)), "read back exact UTF-8 document");
            ui(() -> need(find("Volunteer report saved to the selected file.") != null, "show verified document save"));
            tap("Share report");
            need(intercepted[1], "share chooser offered, not a send to a hardcoded account");
        } finally { removeMonitor(observer); }
        tap("Discard report");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        ui(() -> need(invoke(read(dash, "gearFeedback"), "text", new Class<?>[0]) == null, "discard erases in-app report"));
        tap("‹ Back");
        tap("‹ Back");
    }

    private void verifyNoDocument(String exact, boolean missingPicker) throws Exception {
        boolean[] intercepted = {false};
        ActivityMonitor probe = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction())) return null;
                intercepted[0] = true;
                if (missingPicker) throw new ActivityNotFoundException("Fixture: head unit has no document picker");
                return new ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        addMonitor(probe);
        try {
            tap("Choose file location");
            ui(() -> need(intercepted[0] && read(dash, "pendingGearReport") == null
                    && !((Boolean) read(dash, "documentBusy")) && find(exact) != null,
                    "missing or cancelled picker leaves the reviewed report available"));
            try (InputStream output = dash.getContentResolver().openInputStream(ReportDestination.OUTPUT)) {
                need(output == null, "missing or cancelled picker never writes a file");
            } catch (java.io.FileNotFoundException expected) { /* No file was selected or saved. */ }
        } finally { removeMonitor(probe); }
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
            tap("Save to USB");
            awaitGearSave();
            File[] files = port.listFiles();
            need(files != null && files.length == 1 && files[0].getName().endsWith(".txt")
                    && Arrays.equals(Files.readAllBytes(files[0].toPath()), exact.getBytes(StandardCharsets.UTF_8)),
                    "verified Android writer produced the exact report bytes inside the simulated mounted USB root");
            ui(() -> need(find("Saved to USB: " + files[0].getName()) != null && exact.equals(report()), "show successful verified filename, keep review"));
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
        String exact = report();
        need(exact != null && exact.length() > 48 * 1024, "long report fixture exceeds inline share budget");
        ui(() -> need(find(exact) == null && find("Next page") != null && find("Share report") == null,
                "long report uses paged review and has no oversized share action"));
        tap("Next page");
        ui(() -> need((Integer) read(dash, "gearPreviewPage") == 1 && find("Previous page").isEnabled(), "see the next part of the stored report"));
        tap("Previous page");
        verifyUsb(exact);
        tap("Discard report");
        dialogButton(AlertDialog.BUTTON_POSITIVE);
        tap("‹ Back");
        tap("‹ Back");
    }

    private void verifySelector() throws Exception {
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
        Runnable onPacket = () -> {};
        Object running = session.newInstance(read(dash, "ui"), onPacket, read(dash, "gearFeedback"));
        ui(() -> {
            set(running, "selector", decoder.newInstance(true));
            set(feed, "session", running);
        });
        try {
            showPacket(running, 7, "—", "live");
            ui(() -> invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class}, 0, new byte[16]));
            showPacket(running, 7, "—", "live");
            byte[] profile = new byte[16];
            Arrays.fill(profile, 12, 16, (byte) 1);
            ui(() -> invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class}, 1, profile));
            showPacket(running, 7, "R", "live");
            showPacket(running, 6, "N", "live");
            showPacket(running, 5, "D", "live");
            showPacket(running, 8, "—", "live");
            tap("Track");
            showPacket(running, 5, "D", "track");
            SystemClock.sleep(570);
            ui(() -> checkSelector("—", "track"));
            ui(() -> {
                invoke(running, "acceptDriveProfile", new Class<?>[]{int.class, byte[].class}, 1, new byte[16]);
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(5));
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("—", "track");
                set(running, "selector", decoder.newInstance(true));
                invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(0));
                injectReading(0, 1);
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("P", "track");
                need("CONFIRMED_PARK".equals(invoke(feed, "selectorDetection", new Class<?>[0]).toString()), "fresh Park independently qualified the overlay");
                injectReading(12, 1);
                invoke(dash, "present", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
                checkSelector("—", "track");
                injectReading(0, 0);
            });
        } finally {
            ui(() -> {
                invoke(running, "detach", new Class<?>[0]);
                set(feed, "session", original);
            });
        }
    }

    private void showPacket(Object running, int raw, String expected, String dashboard) throws Exception {
        ui(() -> {
            invoke(running, "acceptSelector", new Class<?>[]{byte[].class}, packet(raw));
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

    private void checkSelector(String expected, String dashboard) throws Exception {
        float actual = (Float) invoke(dash, "mainSelector", new Class<?>[]{long.class}, SystemClock.elapsedRealtime());
        Class<?> unit = appClass("PerformanceTelemetry$Unit");
        Object display = invoke(enumValue(unit, "SELECTOR"), "display", new Class<?>[]{float.class}, actual);
        need(expected.equals(display), "selector expected " + expected + " got " + display + " on " + read(dash, "page"));
        Object panel = read(dash, dashboard);
        String spoken = "Gear selector " + ("—".equals(expected) ? "unavailable" : expected) + ". Open graph.";
        need(panel instanceof View && find((View) panel, expected) != null && find((View) panel, spoken) != null,
                "gauge " + dashboard + " reflects the selected value " + expected + "; actual tab: " + read(dash, "dashboard"));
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

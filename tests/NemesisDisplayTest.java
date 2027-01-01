package one.ndash;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import one.ndash.DashboardPages.Dashboard;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

public final class NemesisDisplayTest {
    private static final String MY = "mydash.enabled.v1";
    private static final String HIDDEN = "dashboard.buttons.hidden.v1";
    private static final String CLOCK = "driveModeClock";
    private static final String DEFAULTS = "v1.STREET,TRACK,DRAG,-MY_DASH:STREET.CARBON.CLASSIC.1011."
            + "KMH.RPM.PSI.HP.LB_FT.CELSIUS.CELSIUS.PERCENT.DEGREES.RAW.RAW.SELECTOR.G.G";

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private interface Attempt { void run() throws IOException; }

    private static void reject(String why, Attempt attempt) {
        try { attempt.run(); throw new AssertionError(why); }
        catch (IOException expected) {
            check(!expected.toString().contains("private-value"), "exception disclosed input");
        }
    }

    private static void encodingBoundary() throws Exception {
        Map<String,Object> prefs = new HashMap<>();
        for (String key : new String[]{"mode", "wifi", "port", "classic", "source", "adapter", "obd_local", "unit.private",
                "password", "consent", "recording", "report", "acceleration", "logs", "mydash.manual.edit.v1",
                "manual.gear.beta.v1", "manual.gear.estimate.v1", "mydash.layout.v1", "home.layout.v1", "garage.profiles.v1",
                CustomLook.PREF_LOOK, CustomLook.PREF_ACTIVE, "live.graph.window.v1", "driveModeTheme", "shift.lab.v1"})
            prefs.put(key, "private-value");
        check(DEFAULTS.equals(NemesisDisplay.encode(prefs)), "a private or unrelated setting reached the wire");
        for (String key : new String[]{DashboardPages.KEY, "theme", InstrumentStyle.KEY, "unit.SPEED", MY,
                InstrumentStyle.COLORS, InstrumentStyle.FACES, HIDDEN, CLOCK}) {
            for (Object bad : new Object[]{"private-value", null, 1, "true", "", "☃", new String(new char[8192])}) {
                prefs.put(key, bad);
                reject("accepted invalid " + key, () -> NemesisDisplay.encode(prefs));
            }
            prefs.remove(key);
        }
        prefs.put("unit.SPEED", "PSI");
        reject("unit for another metric", () -> NemesisDisplay.encode(prefs));
        reject("null preferences", () -> NemesisDisplay.encode(null));
    }

    private static Map<String,Object> defaults() {
        Map<String,Object> prefs = new HashMap<>();
        prefs.put(DashboardPages.KEY, DashboardPages.defaults(false).encode());
        prefs.put(MY, false);
        prefs.put("theme", "CARBON");
        prefs.put(InstrumentStyle.KEY, "CLASSIC");
        prefs.put(InstrumentStyle.COLORS, true);
        prefs.put(InstrumentStyle.FACES, false);
        prefs.put(HIDDEN, true);
        prefs.put(CLOCK, true);
        for (Metric m : Metric.values()) prefs.put("unit." + m.name(), m.defaultUnit().name());
        return prefs;
    }

    private static String roundTrip(Map<String,Object> prefs) throws IOException {
        String wire = NemesisDisplay.encode(prefs);
        check(wire.matches("[!-~]{1,255}"), "non-ASCII or unbounded payload");
        Map<String,Object> restored = NemesisDisplay.decode(wire);
        check(prefs.equals(restored), "not the exact typed display allowlist");
        check(wire.equals(NemesisDisplay.encode(restored)), "noncanonical round trip");
        return wire;
    }

    private static void options() throws Exception {
        Map<String,Object> prefs = defaults();
        for (DashboardTheme theme : DashboardTheme.values()) {
            prefs.put("theme", theme.name());
            for (InstrumentStyle style : InstrumentStyle.values()) {
                prefs.put(InstrumentStyle.KEY, style.name());
                for (int mask = 0; mask < 16; mask++) {
                    prefs.put(InstrumentStyle.COLORS, (mask & 1) != 0);
                    prefs.put(InstrumentStyle.FACES, (mask & 2) != 0);
                    prefs.put(HIDDEN, (mask & 4) != 0);
                    prefs.put(CLOCK, (mask & 8) != 0);
                    roundTrip(prefs);
                }
            }
        }
        for (Metric m : Metric.values()) {
            String longest = "";
            for (Unit unit : m.units()) {
                prefs.put("unit." + m.name(), unit.name());
                roundTrip(prefs);
                if (unit.name().length() > longest.length()) longest = unit.name();
            }
            prefs.put("unit." + m.name(), longest);
        }
        prefs.put("theme", "N_MODE_INSPIRED");
        prefs.put(InstrumentStyle.KEY, "NIGHTSHIFT");
        Set<String> seen = new HashSet<>();
        ArrayDeque<DashboardPages> queue = new ArrayDeque<>();
        queue.add(DashboardPages.defaults(false));
        int longest = 0;
        while (!queue.isEmpty()) {
            DashboardPages pages = queue.remove();
            if (!seen.add(pages.encode())) continue;
            prefs.put(DashboardPages.KEY, pages.encode());
            prefs.put(MY, pages.index(Dashboard.MY_DASH) >= 0);
            longest = Math.max(longest, roundTrip(prefs).length());
            for (Dashboard d : Dashboard.values()) {
                queue.add(pages.primary(d));
                queue.add(pages.toggle(d));
                queue.add(pages.move(d, -1));
            }
        }
        check(seen.size() == 768 && longest == 180, "all page orders, visibility, starts and worst-case wire size");
    }

    private static void malformedWire() {
        for (String bad : new String[]{null, "", "v1", DEFAULTS.replace("v1.", "v2."), DEFAULTS + ".",
                DEFAULTS.substring(0, DEFAULTS.length() - 1), DEFAULTS.replace("TRACK", "STREET"),
                DEFAULTS.replace(":STREET", ":MY_DASH"), DEFAULTS.replace("CARBON", "private-value"),
                DEFAULTS.replace("CLASSIC", "apex"), DEFAULTS.replace("1011", "1x11"), DEFAULTS.replace("1011", "101"),
                DEFAULTS.replace("KMH", "BAR"), DEFAULTS.replace(".RPM.", ".ＲＰＭ."), DEFAULTS + "\n", DEFAULTS + "\0",
                DEFAULTS + "=mode", DEFAULTS + ".wifi=x", DEFAULTS + ";exit", new String(new char[256])})
            reject("accepted malformed wire", () -> NemesisDisplay.decode(bad));
    }

    private static String parse(String text) throws IOException {
        return NemesisDisplay.parse(new ByteArrayInputStream(text.getBytes("UTF-8")));
    }

    private static void valuesFile() throws Exception {
        String header = "# one.ndash: written by NEMESIS. To change one: nemesis setting set one.ndash <key> <value>\n#changed";
        check("".equals(parse(header + "\ndisplay_v1=\n")), "declared but not yet saved");
        check(DEFAULTS.equals(parse(header + " display_v1\ndisplay_v1=" + DEFAULTS + "\n")), "saved values fixture");
        check(parse(header + "\nother=display_v1=ignored\ndisplay_v10=also-ignored\n") == null, "undeclared key");
        check("a=b=c".equals(parse("#display_v1=x\r\nother=été=1\r\ndisplay_v1=a=b=c\r\n")), "first equals only");
        String max = new String(new char[255]).replace('\0', 'a');
        check(max.equals(parse("display_v1=" + max + "\n")), "255 ASCII characters at the file boundary");
        for (String bad : new String[]{"", "display_v1=", "display_v1=" + DEFAULTS, "display_v1=\n#partial",
                "display_v1=\ndisplay_v1=x\n", "other=1\nother=1\n", "=bad\n", "display_v1\n", "display_v1=\nbad\n",
                " display_v1=\n", "display_v1 =x\n", "display_v1= x\n", "display_v1=x \n", "display_v1=x\ry\n",
                "display_v1=\0\n", "display_v1=é\n", "display_v1=" + max + "a\n", "-bad=1\n", "#\t\n"})
            reject("accepted malformed values file", () -> parse(bad));
        byte[] huge = new byte[65536];
        Arrays.fill(huge, (byte)'#');
        huge[huge.length - 1] = '\n';
        ByteArrayInputStream data = new ByteArrayInputStream(huge);
        reject("read oversized file", () -> NemesisDisplay.parse(data));
        check(huge.length - data.available() <= 4097, "input must be bounded before parsing");
        reject("invalid UTF-8", () -> NemesisDisplay.parse(new ByteArrayInputStream(new byte[]{'#', -1, '\n'})));
    }

    private static final class Fixture extends NemesisDisplay {
        String value;
        int reads;
        @Override String read() { reads++; return value; }
    }

    // Inspect argv without ever starting a process or reading a device path.
    private static void command() throws Exception {
        Fixture transport = new Fixture();
        for (String bad : new String[]{null, "private-value", "--help", DEFAULTS + "\n", DEFAULTS.replace("KMH", "BAR")})
            reject("unvalidated command argument", () -> transport.prepare(bad));
        check(transport.reads == 0, "reject invalid input before I/O");
        reject("saving an undeclared key", () -> transport.prepare(DEFAULTS));
        reject("clearing an undeclared key", () -> transport.prepare(""));
        check(transport.reads == 2, "preflight both save and clear");
        transport.value = "";
        for (String value : new String[]{DEFAULTS, ""}) {
            ProcessBuilder builder = transport.prepare(value);
            check(builder.command().equals(Arrays.asList("/system/xbin/nemesis", "setting", "set", "--quiet",
                    "one.ndash", "display_v1", value)), "only fixed quiet package setting argv");
            transport.value = value;
        }
        check(transport.reads == 4, "preflight even when key was previously available");
    }

    private static final class Child extends Process {
        final int status;
        int polls;
        boolean destroyed;
        Child(int status) { this.status = status; }
        @Override public int waitFor() { throw new AssertionError("unbounded wait"); }
        @Override public int exitValue() {
            if (++polls > 10) throw new AssertionError("missed deadline");
            if (status < 0 || polls == 1) throw new IllegalThreadStateException();
            return status;
        }
        @Override public void destroy() { destroyed = true; }
        @Override public OutputStream getOutputStream() { return new ByteArrayOutputStream(); }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream("private-value".getBytes(StandardCharsets.UTF_8));
        }
        @Override public InputStream getErrorStream() { return getInputStream(); }
    }

    private static void completion() throws Exception {
        Fixture transport = new Fixture();
        transport.value = DEFAULTS;
        for (int status : new int[]{1, 2}) {
            Child child = new Child(status);
            reject("nonzero exit", () -> transport.finish(child, DEFAULTS, System.nanoTime()));
            check(child.destroyed && transport.reads == 0, "failed command despite matching value");
        }
        for (String expected : new String[]{DEFAULTS, ""}) {
            transport.value = expected;
            int before = transport.reads;
            transport.finish(new Child(0), expected, System.nanoTime());
            check(transport.reads == before + 1, "success requires readback");
            for (String mismatch : new String[]{null, expected + "x", expected.isEmpty() ? DEFAULTS : ""}) {
                transport.value = mismatch;
                reject("missing or changed readback", () -> transport.finish(new Child(0), expected, System.nanoTime()));
            }
        }
        Child late = new Child(-1);
        reject("timeout", () -> transport.finish(late, DEFAULTS, System.nanoTime() - 60_000_000_000L));
        check(late.destroyed, "destroy on timeout");
        Child interrupted = new Child(-1);
        Thread.currentThread().interrupt();
        reject("interruption", () -> transport.finish(interrupted, DEFAULTS, System.nanoTime()));
        check(Thread.interrupted() && interrupted.destroyed, "restore interrupt and destroy");
    }

    public static void main(String[] args) throws Exception {
        Map<String,Object> prefs = new HashMap<>();
        check(DEFAULTS.equals(NemesisDisplay.encode(prefs)), "absent preferences must encode the default display, not clear it");
        prefs.put(MY, true);
        check(DEFAULTS.replace("-MY_DASH", "MY_DASH").equals(NemesisDisplay.encode(prefs)), "legacy My Dash alone must reveal the tab");
        prefs.put(DashboardPages.KEY, "-DRAG,-STREET,-MY_DASH,TRACK:TRACK");
        prefs.put("theme", "N_SLATE");
        prefs.put(InstrumentStyle.KEY, "PIT");
        prefs.put(InstrumentStyle.COLORS, false);
        prefs.put(InstrumentStyle.FACES, true);
        prefs.put(HIDDEN, false);
        prefs.put(CLOCK, false);
        prefs.put("unit.SPEED", "MPH");
        prefs.put("unit.BOOST", "BAR");
        prefs.put("unit.OIL_TEMP", "FAHRENHEIT");
        String saved = "v1.-DRAG,-STREET,-MY_DASH,TRACK:TRACK.N_SLATE.PIT.0100."
                + "MPH.RPM.BAR.HP.LB_FT.FAHRENHEIT.CELSIUS.PERCENT.DEGREES.RAW.RAW.SELECTOR.G.G";
        check(saved.equals(NemesisDisplay.encode(prefs)), "saved display and independent units override defaults");
        encodingBoundary();
        check(DEFAULTS.equals(roundTrip(defaults())), "default display");
        Map<String,Object> expected = defaults();
        expected.putAll(prefs);
        expected.put(MY, false);
        check(expected.equals(NemesisDisplay.decode(saved)), "page visibility wins over stale legacy flag");
        options();
        malformedWire();
        valuesFile();
        command();
        completion();
        System.out.println("PASS: NEMESIS basic display, 768 page configurations, 180-char maximum, values file, "
                + "fixed argv, simulated exit, timeout, interruption and readback.");
    }
}

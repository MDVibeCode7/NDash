package one.ndash;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** Host-only codec checks. No settings store, Android classes or transport. */
public final class DashboardSnapshotTest {
    private static final String HOME = "home.layout.v1", CANVAS = "mydash.layout.v1";
    private static final String GRAPH = "live.graph.window.v1", DIRECTION = "mydash.steering.direction.v1";
    private static final String HIDDEN = "dashboard.buttons.hidden.v1", MY = "mydash.enabled.v1";
    private static final int LIMIT = 13 * 255;

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private interface Attempt { void run() throws IOException; }

    private static void reject(String why, Attempt attempt) {
        try { attempt.run(); throw new AssertionError(why); }
        catch (IOException expected) {
            check(!expected.toString().contains("private-value"), "error exposed a preference");
        }
    }

    private static String roundTrip(Map<String,?> prefs) throws IOException {
        String wire = DashboardSnapshot.encode(prefs);
        check(wire != null && wire.length() <= LIMIT && wire.matches("v2\\.[A-Za-z0-9_-]+"), "bounded ASCII envelope");
        Map<String,Object> restored = DashboardSnapshot.decode(wire);
        check(restored.equals(prefs), "changed, missing or invented settings");
        check(wire.equals(DashboardSnapshot.encode(restored)), "unstable local encoding");
        return wire;
    }

    private static void scope() throws Exception {
        reject("null preferences", () -> DashboardSnapshot.encode(null));
        Map<String,Object> local = new LinkedHashMap<>();
        check(DashboardSnapshot.encode(local) == null, "no fabricated defaults");
        for (String key : new String[]{"mode", "source", "adapter", "classic", "wifi", "port", "obd_local",
                "lastGear", "park", "recording", "drive", "run", "report", "acceleration", "vin", "consent",
                "manual.gear.beta.v1", "manual.gear.estimate.v1", "mydash.manual.edit.v1", "welcome.skipped.v1",
                "backup.fingerprint", "unit.private", "driveModeLook.UNLISTED", "garage.profiles.v2", "theme.extra"})
            local.put(key, "private-value");
        check(DashboardSnapshot.encode(local) == null, "private settings alone created a copy");
        Map<String,Object> display = new LinkedHashMap<>();
        display.put(HIDDEN, false);
        display.put("theme", "CARBON");
        display.put("unit.SPEED", "MPH");
        String wire = roundTrip(display);
        local.putAll(display);
        check(wire.equals(DashboardSnapshot.encode(local)), "unrelated preferences affected bytes");
        for (Object bad : new Object[]{null, 1, "true", 0L}) {
            local.put(HIDDEN, bad);
            reject("wrong type was skipped", () -> DashboardSnapshot.encode(local));
        }
    }

    // Host-side reference framing. Decoder must accept a different zlib implementation/level.
    private static byte[] compress(byte[] data, int level) throws IOException {
        Deflater zlib = new Deflater(level);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream compressed = new DeflaterOutputStream(out, zlib)) {
            compressed.write(data);
        } finally { zlib.end(); }
        return out.toByteArray();
    }

    private static String wire(byte[] compressed) {
        return "v2." + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed);
    }

    private static final String[] NAMES = {
        "🏁 Nürburgring Nordschleife – 雨天", "日常通勤 · 東京湾岸線から横浜ベイブリッジまでの夜景と静かな朝",
        "📍 Québec – Charlevoix / Été ’26", "서울 야간 드라이브 · 한강 다리에서 보는 불빛과 별들🌙",
        "⛷️ Österreich | Großglockner ❄雪山"
    };

    private static GarageProfiles.Setup setup(int i, Random random) {
        DashboardTheme theme = DashboardTheme.values()[i];
        CustomLook look = CustomLook.defaults(theme);
        for (CustomLook.Channel channel : CustomLook.Channel.values())
            look = look.with(channel, random.nextInt(1 << 24));
        DashboardLayout layout = new DashboardLayout();
        DashboardLayout.Tile[] tiles = DashboardLayout.Tile.values();
        DashboardLayout.Focus[] panels = DashboardLayout.Focus.values();
        Collections.shuffle(Arrays.asList(tiles), random);
        Collections.shuffle(Arrays.asList(panels), random);
        for (int slot = 0; slot < DashboardLayout.SLOTS; slot++) layout.choose(slot, tiles[slot]);
        layout.chooseFocus(false, panels[0]);
        layout.chooseFocus(true, panels[1]);
        ShiftLab lab = ShiftLab.defaults().enable(i != 2).readyAt(36 + i * 4).shiftAt(85 + i * 5)
                .appearance(ShiftLab.Placement.values()[i % 3], ShiftPattern.Mode.values()[(i + 1) % 3],
                        ShiftLab.Level.values()[i % 2], ShiftLab.Ink.values()[i], ShiftLab.Ink.values()[5 - i]);
        return new GarageProfiles.Setup(theme, look, i != 3, layout.save(), 6200 + i * 300, lab);
    }

    private static Map<String,Object> full() {
        Map<String,Object> prefs = new LinkedHashMap<>();
        Random random = new Random(54);
        GarageProfiles garage = GarageProfiles.restore(null);
        for (int i = 0; i < NAMES.length; i++) {
            check(NAMES[i].length() == GarageProfiles.MAX_NAME_LENGTH, "exercise full length Unicode labels");
            garage = garage.add(NAMES[i], setup(i, random));
        }
        prefs.put(GarageProfiles.PREF, garage.assign(false, NAMES[1]).assign(true, NAMES[4]).save());
        GarageProfiles.Setup manual = setup(5, random);
        prefs.put("theme", manual.theme.name());
        prefs.put(CustomLook.PREF_LOOK, manual.customLook.encode());
        prefs.put(CustomLook.PREF_ACTIVE, manual.customActive);
        prefs.put(HOME, manual.layout);
        prefs.put(RpmRedline.PREF, manual.redline);
        prefs.put(ShiftLab.PREF, manual.shiftLab.save());
        prefs.put(ShiftLab.LEGACY_LIGHT, "on,7250");
        prefs.put(ShiftLab.LEGACY_MODE, "THREE");
        MyDashLayout grid = MyDashLayout.preset(MyDashLayout.Preset.PIT_WALL);
        check(grid.size() == 16, "dense full canvas");
        for (int i = 0; i < grid.size(); i++) {
            MyDashLayout.Tile tile = grid.tileAt(i);
            grid = grid.configure(i, tile.gauge, tile.face, tile.mode, MyDashLayout.Digits.values()[random.nextInt(4)],
                    MyDashLayout.Accent.values()[random.nextInt(5)], random.nextBoolean(), random.nextBoolean());
        }
        prefs.put(CANVAS, grid.encode());
        prefs.put(DIRECTION, -1);
        prefs.put(MY, true);
        prefs.put(HIDDEN, false);
        prefs.put(DashboardPages.KEY, "-DRAG,TRACK,MY_DASH,STREET:MY_DASH");
        prefs.put(GRAPH, "MINUTES_30");
        prefs.put(InstrumentStyle.KEY, "NIGHTSHIFT");
        prefs.put(InstrumentStyle.COLORS, false);
        prefs.put(InstrumentStyle.FACES, true);
        prefs.put("coldOilReminder", true);
        prefs.put("driveModeClock", false);
        prefs.put(DriveModeLink.BADGE, false);
        prefs.put(DriveModeLink.AUTO, true);
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values())
            prefs.put(mode.key, mode == DriveModeLink.Mode.ECO ? DriveModeLink.SAVED : mode.initial.name());
        for (PerformanceTelemetry.Metric metric : PerformanceTelemetry.Metric.values()) {
            PerformanceTelemetry.Unit[] options = metric.units();
            prefs.put("unit." + metric.name(), options[options.length - 1].name());
        }
        check(prefs.size() == 42, "complete Build 54 schema");
        return prefs;
    }

    private static void capacity() throws Exception {
        Map<String,Object> prefs = full();
        byte[] binary = RadioSnapshot.write(prefs);
        check(wire(binary).length() > LIMIT, "fixture must require compression");
        String saved = roundTrip(prefs);
        Map<String,Object> restored = DashboardSnapshot.decode(saved);
        GarageProfiles garage = GarageProfiles.restore((String)restored.get(GarageProfiles.PREF));
        check(garage.profiles().size() == 5 && NAMES[1].equals(garage.assignedName(false))
                && NAMES[4].equals(garage.assignedName(true)), "Garage bindings changed");
        check(MyDashLayout.parse((String)restored.get(CANVAS)).size() == 16, "lost canvas tile");
        System.out.println("Full dashboard: " + prefs.size() + " keys, " + binary.length + " binary bytes, "
                + saved.length() + "/" + LIMIT + " wire characters");
        Map<String,String> one = Collections.singletonMap("theme", "ARCTIC");
        String other = wire(compress(RadioSnapshot.write(one), Deflater.NO_COMPRESSION));
        check(one.equals(DashboardSnapshot.decode(other)), "do not require identical compressor output");
    }

    private static void invalidValue(String key, Object bad) throws IOException {
        // Deliberately create a correctly typed, checksummed and compressed bad value.
        Map<String,Object> prefs = new LinkedHashMap<>();
        prefs.put("coldOilReminder", false);
        prefs.put(key, bad);
        String forged = wire(compress(RadioSnapshot.write(prefs), Deflater.BEST_SPEED));
        reject("decoded invalid " + key, () -> DashboardSnapshot.decode(forged));
        reject("encoded invalid " + key, () -> DashboardSnapshot.encode(prefs));
    }

    private static void basicChoices() throws IOException {
        Map<String,Object> prefs = new LinkedHashMap<>();
        prefs.put(MY, true);
        roundTrip(prefs); // Legacy visibility without page order.
        prefs.put(DashboardPages.KEY, "TRACK,-STREET,-MY_DASH,-DRAG:TRACK");
        roundTrip(prefs); // A stale legacy flag is not a reason to invent or rewrite settings.
        for (PerformanceTelemetry.Metric metric : PerformanceTelemetry.Metric.values()) {
            String key = "unit." + metric.name();
            for (PerformanceTelemetry.Unit option : metric.units())
                roundTrip(Collections.singletonMap(key, option.name()));
            invalidValue(key, metric == PerformanceTelemetry.Metric.SPEED ? "BAR" : "KMH");
        }
        invalidValue("theme", "private-value");
        invalidValue(InstrumentStyle.KEY, "apex");
        invalidValue(DashboardPages.KEY, "TRACK,TRACK,DRAG,MY_DASH:TRACK");
        invalidValue(DashboardPages.KEY, "TRACK,-STREET,-MY_DASH,-DRAG:MY_DASH");
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            roundTrip(Collections.singletonMap(mode.key, DriveModeLink.SAVED));
            roundTrip(Collections.singletonMap(mode.key, "N_MODE_INSPIRED"));
            invalidValue(mode.key, "private-value");
        }
        for (LiveGraphWindow window : LiveGraphWindow.values()) roundTrip(Collections.singletonMap(GRAPH, window.name()));
        invalidValue(GRAPH, "SECONDS_21");
        for (int sign : new int[]{-1, 0, 1}) roundTrip(Collections.singletonMap(DIRECTION, sign));
        for (int bad : new int[]{-2, 2, Integer.MIN_VALUE}) invalidValue(DIRECTION, bad);
        for (int marker : new int[]{5000, 6700, 7800}) roundTrip(Collections.singletonMap(RpmRedline.PREF, marker));
        for (int bad : new int[]{4900, 6799, 7900}) invalidValue(RpmRedline.PREF, bad);
    }

    private static void layoutsAndGarage() throws IOException {
        String prior = "v1,TORQUE,COOLANT,CHARGE,EMPTY,ACCELERATOR,BRAKE,POWER,OIL,FORCE,TIMER";
        for (String saved : new String[]{prior, prior.replace("CHARGE,EMPTY", "EMPTY,CHARGE"),
                prior.replace("CHARGE", "EMPTY"), new DashboardLayout().save(), prior.replace("v1,", "v2,")})
            roundTrip(Collections.singletonMap(HOME, saved));
        for (String bad : new String[]{"v1", "v2", prior.replace("CHARGE", "PEAK_RPM"),
                prior.replace("EMPTY", "CHARGE"), prior.replace("TIMER", "FORCE"), prior.replace("OIL", "private-value"),
                new DashboardLayout().save().replace("OIL", "POWER"), prior + ",", prior.replace("v1", "v3")})
            invalidValue(HOME, bad);

        String v1 = "v1;STEERING,STEERING_ROAD,3,2,3,2;RPM,RETRO,0,0,2,2";
        roundTrip(Collections.singletonMap(CANVAS, v1));
        roundTrip(Collections.singletonMap(CANVAS, "v1"));
        for (MyDashLayout.Preset preset : MyDashLayout.Preset.values())
            roundTrip(Collections.singletonMap(CANVAS, MyDashLayout.preset(preset).encode()));
        for (String bad : new String[]{"v2", "v3", v1 + ";", v1.replace("RPM", "private-value"),
                v1.replace("0,0,2,2", "2,2,2,2"), "v2;RPM,RETRO,0,0,4,4,LIVE,AUTO,THEME,1,0",
                "v2;DCT,TURBINE,0,0,6,6,LIVE,LARGE,AMBER,1,1"}) invalidValue(CANVAS, bad);

        roundTrip(Collections.singletonMap(GarageProfiles.PREF, GarageProfiles.restore(null).save()));
        String garage = (String)full().get(GarageProfiles.PREF);
        for (String bad : new String[]{"", "v1\n0\n-1", garage.replace("v1\n1\n4", "v1\n1\n5"),
                garage.replace(NAMES[0], NAMES[1]), garage.replace(NAMES[0], "\ud800"),
                garage.replace(NAMES[0], " padded"), garage.replace(NAMES[0], "bad\u2028label"),
                garage.replace("\n6200\n", "\n6210\n"), garage.replace("\nCARBON\n", "\nprivate-value\n"),
                garage + "\nextra"}) invalidValue(GarageProfiles.PREF, bad);
    }

    private static void colorsAndShift() throws IOException {
        roundTrip(Collections.singletonMap(CustomLook.PREF_LOOK, "v1:N_MODE_INSPIRED:00AA00:FFFFFF:-"));
        roundTrip(Collections.singletonMap(CustomLook.PREF_LOOK, "v1:ORIGINAL:-:-:-"));
        roundTrip(Collections.singletonMap(CustomLook.PREF_ACTIVE, false));
        for (String bad : new String[]{"private-value", "v1:PURE:00000000:-:-", "v1:CARBON:-:00ffaa:-",
                "v1:CARBON:00FFAA:-", "v1:CARBON:GG0000:-:-", "v1:bad:-:-:-"}) invalidValue(CustomLook.PREF_LOOK, bad);
        invalidValue(CustomLook.PREF_ACTIVE, true); // An active override needs actual saved RGB.
        roundTrip(Collections.singletonMap(ShiftLab.LEGACY_LIGHT, "off,3000"));
        for (ShiftPattern.Mode mode : ShiftPattern.Mode.values())
            roundTrip(Collections.singletonMap(ShiftLab.LEGACY_MODE, mode.name()));
        invalidValue(ShiftLab.LEGACY_LIGHT, "on,6251");
        invalidValue(ShiftLab.LEGACY_LIGHT, "off,06000");
        invalidValue(ShiftLab.LEGACY_MODE, "private-value");
        String cue = "v1,on,6250,6500,HALO,ONE,DIM,ICE,VIOLET";
        roundTrip(Collections.singletonMap(ShiftLab.PREF, cue));
        for (String bad : new String[]{cue.replace("6250", "6350"), cue.replace("6250", "6251"),
                cue.replace("6500", "06500"), cue.replace("ONE", "TWO"), cue + ",", "private-value"})
            invalidValue(ShiftLab.PREF, bad);
    }

    private static void fingerprints() throws IOException {
        reject("null fingerprint", () -> DashboardSnapshot.fingerprint(null));
        String exact = "v2.Exact_wire-1";
        check("55e552e286451a5ba1fb60a6fa66fb4dd8cef4d19d32a9e6d7f473bf54244989"
                .equals(DashboardSnapshot.fingerprint(exact)), "expected SHA-256 of exact text");
        String saved = roundTrip(full());
        String id = DashboardSnapshot.fingerprint(saved);
        check(id.matches("[0-9a-f]{64}") && id.equals(DashboardSnapshot.fingerprint(saved)), "stable lowercase digest");
        check(!id.equals(DashboardSnapshot.fingerprint(saved + " ")), "must not trim a stale copy");
        Map<String,String> prefs = Collections.singletonMap("theme", "CARBON");
        String other = wire(compress(RadioSnapshot.write(prefs), Deflater.NO_COMPRESSION));
        check(!DashboardSnapshot.fingerprint(other).equals(DashboardSnapshot.fingerprint(roundTrip(prefs))),
                "different zlib streams of the same settings need different fingerprints");
    }

    private static void malformed(String text) {
        reject("accepted malformed wire", () -> DashboardSnapshot.decode(text));
    }

    private static void envelope() throws Exception {
        Map<String,String> prefs = Collections.singletonMap("theme", "ICE");
        byte[] binary = RadioSnapshot.write(prefs);
        byte[] zlib = compress(binary, Deflater.BEST_SPEED);
        String good = wire(zlib);
        check(prefs.equals(DashboardSnapshot.decode(good)), "independent zlib fixture");
        for (String bad : new String[]{null, "", "v2.", "v2.A", "v2.AA", "v2.00000", "V2." + good.substring(3),
                "v1." + good.substring(3), good + ".", good + "=", good + "==", good + "\r\n", good + "\0",
                " " + good, good + " ", good + "A", good + "☃", good + "+", good + "/", wire(binary)}) malformed(bad);
        for (int i = 0; i < good.length(); i++) malformed(good.substring(0, i));
        malformed(wire(Arrays.copyOf(zlib, zlib.length + 1)));
        byte[] twice = Arrays.copyOf(zlib, zlib.length * 2);
        System.arraycopy(zlib, 0, twice, zlib.length, zlib.length);
        malformed(wire(twice));
        zlib[zlib.length - 1] ^= 1;
        malformed(wire(zlib)); // Incorrect zlib checksum; valid inner SHA-256.
        malformed(wire(compress(new byte[0], Deflater.BEST_SPEED)));
        malformed(wire(new byte[]{0x78, 0x20, 0, 0, 0, 1})); // Requests a preset dictionary.

        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        boolean[] seen = new boolean[3];
        for (DashboardTheme theme : DashboardTheme.values()) {
            byte[] raw = RadioSnapshot.write(Collections.singletonMap("theme", theme.name()));
            byte[] packed = compress(raw, Deflater.NO_COMPRESSION);
            String canonical = wire(packed);
            DashboardSnapshot.decode(canonical);
            seen[packed.length % 3] = true;
            if (packed.length % 3 == 0) continue;
            int last = canonical.length() - 1;
            String alias = canonical.substring(0, last) + alphabet.charAt(alphabet.indexOf(canonical.charAt(last)) + 1);
            check(Arrays.equals(packed, Base64.getUrlDecoder().decode(alias.substring(3))), "same bytes, nonzero pad bits");
            malformed(alias);
        }
        check(seen[0] && seen[1] && seen[2], "all three Base64 endings");
    }

    private static void recheck(byte[] binary) throws Exception {
        int end = binary.length - 32;
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(Arrays.copyOf(binary, end));
        System.arraycopy(hash, 0, binary, end, hash.length);
        malformed(wire(compress(binary, Deflater.BEST_SPEED)));
    }

    private static void binaryAndBounds() throws Exception {
        byte[] data = RadioSnapshot.write(Collections.singletonMap("coldOilReminder", true));
        data[data.length - 1] ^= 1;
        malformed(wire(compress(data, Deflater.BEST_SPEED))); // Valid zlib, damaged inner checksum.
        data[data.length - 33] = 2;
        recheck(data); // Noncanonical true.
        data[data.length - 33] = 1;
        int record = data.length - 4 - 32;
        byte[] duplicate = Arrays.copyOf(data, data.length + record);
        System.arraycopy(data, 4, duplicate, 4 + record, record);
        recheck(duplicate);
        data[6] = 'z'; // Unknown key following version and two-byte key length.
        recheck(data);
        data[6] = 'c';
        data[3]++;
        recheck(data); // Unknown binary version.

        // Empty non-final stored blocks before an ordinary stream fill the wire exactly,
        // without invalidating the inner data, zlib checksum or frame boundaries.
        Map<String,String> one = Collections.singletonMap("theme", "ICE");
        byte[] plain = compress(RadioSnapshot.write(one), Deflater.NO_COMPRESSION);
        byte[] limit = new byte[(LIMIT - 3) * 6 / 8];
        int padding = limit.length - plain.length;
        check(padding > 0 && padding % 5 == 0, "stored-block fixture");
        System.arraycopy(plain, 0, limit, 0, 2);
        for (int i = 2; i < 2 + padding; i += 5) limit[i + 3] = limit[i + 4] = -1;
        System.arraycopy(plain, 2, limit, 2 + padding, plain.length - 2);
        check(wire(limit).length() == LIMIT && one.equals(DashboardSnapshot.decode(wire(limit))), "inclusive wire limit");
        String tooLong = wire(compress(RadioSnapshot.write(full()), Deflater.NO_COMPRESSION));
        check(tooLong.length() > LIMIT, "oversize but otherwise valid wire");
        malformed(tooLong);
        malformed("v2." + new String(new char[LIMIT - 2]).replace('\0', 'A'));
        String bomb = wire(compress(new byte[1024 * 1024], Deflater.BEST_COMPRESSION));
        check(bomb.length() <= LIMIT, "bomb must reach the inflater");
        malformed(bomb);
        reject("oversize single setting", () -> DashboardSnapshot.encode(Collections.singletonMap(CANVAS,
                new String(new char[8193]))));
        Map<String,Object> huge = new LinkedHashMap<>();
        for (String key : new String[]{CANVAS, HOME, GRAPH, GarageProfiles.PREF})
            huge.put(key, new String(new char[8192]).replace('\0', 'x'));
        reject("oversize aggregate", () -> DashboardSnapshot.encode(huge));
    }

    public static void main(String[] args) throws Exception {
        scope();
        capacity();
        basicChoices();
        layoutsAndGarage();
        colorsAndShift();
        fingerprints();
        envelope();
        binaryAndBounds();
        System.out.println("PASS: DashboardSnapshotTest");
    }
}

package one.ndash;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.io.IOException;

public final class RadioSnapshotTest {
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static void rejected(byte[] bytes) throws Exception {
        try { RadioSnapshot.read(bytes); throw new AssertionError("decoded invalid radio snapshot"); }
        catch (IOException expected) { }
    }
    private static void canvasAndGarage() throws Exception {
        GarageProfiles.Setup setup = new GarageProfiles.Setup(DashboardTheme.CARBON, null, false,
                new DashboardLayout().save(), RpmRedline.DEFAULT_RPM, ShiftLab.defaults());
        GarageProfiles garage = GarageProfiles.restore(null);
        for (int i = 0; i < GarageProfiles.MAX_PROFILES; i++) garage = garage.add("Setup " + i, setup);
        String profiles = garage.assign(true, "Setup 4").assign(false, "Setup 1").save();
        String legacy = "v1;STEERING,STEERING_ROAD,3,2,3,2;RPM,RETRO,0,0,2,2";
        String dense = MyDashLayout.preset(MyDashLayout.Preset.PIT_WALL).encode();
        for (String wire : new String[]{legacy, dense}) {
            Map<String,Object> settings = new LinkedHashMap<>();
            settings.put("mydash.layout.v1", wire);
            settings.put(GarageProfiles.PREF, profiles);
            settings.put("mydash.enabled.v1", false);
            Map<String,Object> restored = RadioSnapshot.read(RadioSnapshot.write(settings));
            check(settings.equals(restored), "saved layout and opt-in survive independently");
            check(MyDashLayout.parse((String) restored.get("mydash.layout.v1")).encode().equals(wire), "same layout key, exact bytes");
            GarageProfiles copy = GarageProfiles.restore((String) restored.get(GarageProfiles.PREF));
            check(copy.save().equals(profiles) && "Setup 4".equals(copy.assignedName(true))
                    && "Setup 1".equals(copy.assignedName(false)), "full Garage and both bindings stay separate from the canvas");
        }
    }

    private static void coldOilReminder() throws Exception {
        String key = "coldOilReminder";
        Map<String,Object> settings = new LinkedHashMap<>();
        for (boolean enabled : new boolean[]{true, false}) {
            settings.put(key, enabled);
            byte[] saved = RadioSnapshot.write(settings);
            check(saved != null, "cold oil reminder alone must create a backup");
            check(settings.equals(RadioSnapshot.read(saved)), "restore cold oil reminder: " + enabled);
        }
        check(RadioSnapshot.includes(key), "changing the reminder must trigger a backup");
        settings.put(key, "false");
        try { RadioSnapshot.write(settings); throw new AssertionError("saved a non-boolean reminder"); }
        catch (IOException expected) { }
    }

    public static void main(String[] args) throws Exception {
        Map<String,Object> settings = new LinkedHashMap<>();
        for (String key : new String[]{"driveModeClock", "driveModeTheme", "driveModeBadge", "dashboard.buttons.hidden.v1", "mydash.enabled.v1", "look.custom.active"}) settings.put(key, true);
        settings.put("rpm.redline.display.v1", 6900);
        settings.put("mydash.steering.direction.v1", -1);
        settings.put("theme", "CARBON");
        settings.put(DashboardPages.KEY, DashboardPages.defaults(false).onlyMyDash().encode());
        settings.put("unit.SPEED", "MPH");
        for (String key : new String[]{"home.layout.v1", "live.graph.window.v1", "garage.profiles.v1", "look.custom.v1", "shift.lab.v1", "mydash.layout.v1", "shift.light.v1", "shift.pattern.v1"}) settings.put(key, "v1;Été ❄");
        for (DriveModeLink.Mode m : DriveModeLink.Mode.values()) settings.put(m.key, "PURE");
        Map<String,Object> input = new LinkedHashMap<>(settings);
        for (String omitted : new String[]{"unit.private", "driveModeLook.UNLISTED", "lastGear", "park", "diagnostic", "recording", "report", "acceleration", "secret", "mode", "consent"}) input.put(omitted, "exclude");
        byte[] packed = RadioSnapshot.write(input);
        check(RadioSnapshot.read(packed).equals(settings), "exact preferences only");
        check(Arrays.equals(RadioSnapshot.write(settings), packed), "canonical snapshot");
        check(RadioSnapshot.write(new LinkedHashMap<String,Object>()) == null, "no backup from defaults");
        rejected(null); rejected(new byte[0]); rejected(Arrays.copyOf(packed, packed.length - 1));
        rejected(Arrays.copyOf(packed, packed.length + 1)); rejected(new byte[65537]);
        for (int i = 0; i < packed.length; i++) { packed[i] ^= 1; rejected(packed); packed[i] ^= 1; }
        for (Object bad : new Object[]{1L, true, new String(new char[9000])}) {
            input.put("theme", bad);
            try {RadioSnapshot.write(input);throw new AssertionError("saved invalid preference");} catch (IOException expected) { }
        }
        canvasAndGarage();
        coldOilReminder();
        System.out.println("PASS: radio snapshot allowlist, Unicode, empty, tampering, type and size bounds.");
    }
}

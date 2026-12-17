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
        System.out.println("PASS: radio snapshot allowlist, Unicode, empty, tampering, type and size bounds.");
    }
}

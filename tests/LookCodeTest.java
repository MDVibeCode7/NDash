package one.ndash;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.CRC32;

public final class LookCodeTest {
    private static final String CANVAS = "v1;RPM,ROUND,0,0,2,2";
    private static final LookCode.CanvasFormat FORMAT = value -> CANVAS.equals(value) || "v1".equals(value);

    public static void main(String[] args) {
        DashboardLayout layout = new DashboardLayout();
        layout.choose(0, DashboardLayout.Tile.BOOST);
        CustomLook look = CustomLook.restore("v1:CARBON:012345:336699:102030");
        String code = LookCode.encode(DashboardTheme.CARBON, look, layout, CANVAS);
        LookCode.Look restored = LookCode.decode("\n " + code + " \n", FORMAT);
        need(restored != null && restored.theme == DashboardTheme.CARBON && restored.custom.encode().equals(look.encode())
                && restored.layout.equals(layout.save()) && restored.canvas.equals(CANVAS), "exact colors, slots and face geometry round-trip");
        need(!code.contains("shift.lab.v1") && !code.contains("gear") && !code.contains("7200"), "output contains appearance only");
        need(LookCode.decode(code.substring(0, code.length()-1) + (code.endsWith("0") ? "1" : "0"), FORMAT) == null,
                "a mistyped checksum is rejected before applying anything");
        String base = "NDL1|CARBON|-|" + layout.save() + "|";
        need(LookCode.decode(seal(base + "broken-canvas"), FORMAT) == null, "a signed spelling is not valid geometry");
        need(LookCode.decode(seal("NDL1|CARBON|-|v2,BROKEN|v1"), FORMAT) == null, "a bad dashboard layout cannot silently restore defaults");
        need(LookCode.decode(seal("NDL1|UNRECOGNIZED|-|" + layout.save() + "|v1"), FORMAT) == null, "unknown themes do not get applied");
        need(LookCode.decode(seal(base + "v1|settings=secret"), FORMAT) == null, "extra fields cannot carry private configuration");
        need(LookCode.decode(seal("NDL1|CARBON|v1:ARCTIC:012345:-:-|" + layout.save() + "|v1"), FORMAT) == null,
                "a custom look based on a different theme is rejected");
        need(LookCode.decode(seal(base + new String(new char[2000]).replace('\0', 'a')), FORMAT) == null, "oversized clipboard contents are refused");
        for (String bad : new String[]{code + '\0', "\u0001" + code, code + "\u000c", code + "\u007f", "\u00a0" + code}) {
            need(LookCode.decode(bad, FORMAT) == null, "only ordinary clipboard whitespace may be trimmed");
        }
        LookCode.Look preset = LookCode.decode(LookCode.encode(DashboardTheme.ARCTIC, null, new DashboardLayout(), "v1"), FORMAT);
        need(preset != null && preset.theme == DashboardTheme.ARCTIC && preset.custom == null, "preset and empty canvas round-trip");
        System.out.println("PASS: exact cosmetic codes, checksum, canonical geometry and strict privacy field allowlist.");
    }

    private static String seal(String value) {
        CRC32 checksum = new CRC32();
        checksum.update(value.getBytes(StandardCharsets.US_ASCII));
        return value + '|' + String.format(Locale.ROOT, "%08X", checksum.getValue());
    }
    private static void need(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}

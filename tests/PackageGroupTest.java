package one.ndash;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;

/** Native command builder only: never start a process, call a device, or load a real setting. */
public final class PackageGroupTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private interface Job { void run() throws IOException; }
    private static void reject(Job job) throws IOException {
        try { job.run(); throw new AssertionError("accepted bad group"); }
        catch (IOException expected) { }
    }
    private static NemesisDisplay.Values parse(String text) throws IOException {
        return NemesisDisplay.parseValues(new ByteArrayInputStream(text.getBytes("UTF-8")));
    }
    private static String group(String payload) throws IOException {
        List<String> args = NemesisDisplay.command(payload).command();
        check(args.size() == 33 && args.subList(0, 7).equals(Arrays.asList(
                "/system/xbin/nemesis", "setting", "set", "--quiet", "one.ndash", "display_v1", "")));
        StringBuilder lines = new StringBuilder("#changed\ndisplay_v1=\n");
        for (int i = 0; i < 13; i++) {
            String key = args.get(7 + 2*i), value = args.get(8 + 2*i);
            check(key.equals("dash2_" + i) && value.length() <= 255);
            lines.append(key).append('=').append(value).append('\n');
        }
        String text = lines.toString();
        check(new NemesisDisplay.Values("", payload).same(parse(text)));
        return text;
    }
    public static void main(String[] args) throws Exception {
        String empty = group("");
        for (int n : new int[]{4,254,255,256,510,1024,3314,3315})
            group("v2." + new String(new char[n - 3]).replace('\0', 'z'));
        check(new NemesisDisplay.Values("v1.example", "").same(parse(empty.replace("display_v1=", "display_v1=v1.example"))));
        check(new NemesisDisplay.Values("", null).same(parse("display_v1=\n")));
        for (String bad : new String[]{null, "x", "v2.", "v1.notallowed", "v2.x=y", "v2.$(test)", "v2.x\ny", "v2.é", "v2." + new String(new char[3313]).replace('\0', 'x')})
            reject(() -> NemesisDisplay.command(bad));
        for (String bad : new String[]{"display_v1=\ndash2_0=v2.ABCD\ndash2_2=wrong\n", empty + "dash2_1=\n", empty + "dash2_13=\n",
                empty.replace("dash2_1=", "dash2_1=x"), empty.replace("dash2_2=", "dash2_02="), empty.replace("display_v1=\n", ""),
                empty.replace("dash2_12=\n", ""), empty.replace("dash2_0=", "dash2_0=é"), group("v2.t").replace("display_v1=", "display_v1=stale")})
            reject(() -> parse(bad));
        System.out.println("PASS: bounded 14-field package group, v1 migration, empty tails, malformed and oversize values.");
    }
}

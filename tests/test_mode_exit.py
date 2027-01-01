"""Run the real logo action and finish override against a simulated API 19 Activity."""
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
app = (root / 'ndash/src/main/java/one/ndash/NDashActivity.java').read_text()
# All three logo layouts use the same guarded callback. Extract its real action,
# not the call that registers it, for the KitKat denial and recovery harness.
assert app.count('bindDashboardExit(brand);') == 1
assert app.count('bindDashboardExit(modeBrand);') == 2
binding, = re.findall(r'    private void bindDashboardExit\(View brand\) \{(.*?)\n    \}', app, re.S)
assert 'style.listen(brand, v -> {' in binding
click, = re.findall(r'if \(page == Page\.DASH && v == modeBrand && '
                    r'\(recorder == null \|\| recorder == writer\)\) (\w+\(\));', binding)
method = re.findall(r'    @Override public void finish\(\) \{.*?\n    \}', app, re.S)
assert len(method) <= 1
assert 'GET_TASKS' not in (root / 'ndash/src/main/AndroidManifest.xml').read_text()

# The denial happens inside Android finishActivity, before normal pause handling.
# Back on KitKat and a tap on the logo both reach the same finish() method.
harness = '''
class Activity {
    int attempts, background, prompts, result;
    public void finish() {
        attempts++;
        if (result != 0) throw new SecurityException("Permission Denial: getTasks()");
    }
    public void onBackPressed() { finish(); }
    public boolean moveTaskToBack(boolean nonRoot) {
        if (nonRoot) throw new AssertionError("do not background the caller task");
        background++;
        if (result == 3) throw new SecurityException("background refused");
        return result == 1;
    }
    void toast(String text) {
        if (!text.contains("Home")) throw new AssertionError("missing recovery instruction");
        prompts++;
    }
}
public final class ModeExit extends Activity {
    void logo() { CLICK; }
    OVERRIDE
    public static void main(String[] args) {
        for (int r = 0; r <= 3; r++) for (int route = 0; route <= 1; route++) {
            ModeExit screen = new ModeExit();
            screen.result = r;
            if (route == 0) screen.logo(); else screen.onBackPressed();
            if (screen.attempts != 1 || screen.background != (r == 0 ? 0 : 1)
                    || screen.prompts != (r >= 2 ? 1 : 0)) throw new AssertionError("exit result " + r);
        }
        System.out.println("PASS: normal Exit, denied finish, refused and blocked backgrounding · logo and KitKat Back");
    }
}
'''.replace('CLICK', click).replace('OVERRIDE', ''.join(method))
with tempfile.TemporaryDirectory() as directory:
    probe = Path(directory) / 'ModeExit.java'
    probe.write_text(harness)
    subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-d', directory, str(probe)], check=True)
    subprocess.run(['java', '-cp', directory, 'ModeExit'], check=True)

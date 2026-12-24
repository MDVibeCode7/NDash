"""Host check of the actual opt-in and text binding against the receiver fixture, not Android layout."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / 'ndash/src/main/java/one/ndash'
app = (src / 'NDashActivity.java').read_text()
tile = (src / 'SelectorReadout.java').read_text()


def method(text, signature):
    assert text.count(signature) == 1, signature
    start = text.index(signature)
    return text[start:text.index('\n    }', start) + 6]


options = method(app, '    private void showPerformanceSettings(')
assert '6MT gear (beta)' in options and 'changeManualGear()' in options, 'missing RPM & Shift opt-in'
assert 'engine.setManualGearEnabled(preferences.getBoolean(MANUAL_GEAR, false));' in app
assert 'FactoryNModeFeed.manualGearSupported()' in options
present = method(app, '    private void present()')
assert 'engine.manualGear(now)' in present
assert 'token.display(now, selector, preview,' in present
for view, kind in [('live', 'Live'), ('track', 'Track')]:
    line = next(line for line in present.splitlines() if view + '.show(values,' in line)
    assert line.endswith('selector, manualGear);')
    assert 'selector.show(gear, manualGear);' in (src / (kind + 'Dashboard.java')).read_text()
assert 'engine.manualGearPoll(' in method(app, '    private void onFactoryReading(')

# Window, views, preferences and the supplied speed samples are stand-ins. The signal comes
# through FactoryNModeFeed, not a separate test decoder. Compile the exact setup and binding.
harness = '''package one.ndash;
import android.os.SystemClock;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static android.os.SystemClock.ms;
import static one.ndash.RecoveryTest.*;
import static com.hkmc.micom.NModeManager.current;
import static one.ndash.ConfirmedDctSelector.Readout.*;
import static one.ndash.DctSelectorPreview.Sample;
class ManualUi {
    final FactoryNModeFeed engine = feed;
    enum SettingsGroup { SHIFT, GENERAL }
    enum Page { SETTINGS, DASH }
    SettingsGroup settingsGroup = SettingsGroup.SHIFT;
    Page page = Page.SETTINGS;
    static final class FactoryTelemetryFeed { enum Status { LIVE, WAITING } }
    FactoryTelemetryFeed.Status carStatus = FactoryTelemetryFeed.Status.LIVE;
    boolean foreground = true, gearLastMoving;
    long stoppedGeneration, factorySpeedAt = -1, gearSpeedAt = -1;
    Frame hscan = PerformanceTelemetry.vehicleUnavailable();
    void speed(float value) {
        hscan = Frame.fromValues(new Metric[]{Metric.SPEED}, new float[]{value});
        factorySpeedAt = gearSpeedAt = ms;
    }
    void toast(String text) {} void render() {}
    static final String MANUAL_GEAR = "beta";
    boolean saved;
    final ManualUi preferences = this;
    ManualUi edit() { return this; }
    ManualUi putBoolean(String key, boolean on) { require(MANUAL_GEAR.equals(key), "only display flag"); saved = on; return this; }
    void apply() {}
    interface Tap { void tap(Window w, int which); }
    static class Window {
        Tap on; boolean showing = true;
        boolean isShowing() { return showing; }
        Window setTitle(String t) { return this; }
        Window setMessage(String m) { return this; }
        Window setNegativeButton(String t, Tap cb) { return this; }
        Window setPositiveButton(String t, Tap cb) { on = cb; return this; }
        void confirm() { on.tap(this, 1); showing = false; }
    }
    Window dialog;
    Window dialogBuilder() { return new Window(); }
    void showDialog(Window w) { dialog = w; }
    static class Text {
        String text; int color;
        void setText(String s) { text = s; }
        int getCurrentTextColor() { return color; }
        void setTextColor(int c) { color = c; }
    }
    Text value = new Text(), caption = new Text();
    String ordinaryCaption = "Selector position", description, shownManual;
    boolean clickable;
    ManualUi theme = this; int dim = 1;
    int selectorInk(boolean active) { return active ? 2 : 1; }
    void setContentDescription(String s) { description = s; }
    void setClickable(boolean enabled) { clickable = enabled; }
    ConfirmedDctSelector.Readout shown;
    Sample preview = Sample.OFF, shownPreview;
''' + method(app, '    private long currentManualStoppedAt(') + method(app, '    private void changeManualGear()') + method(app, '    private void saveManualGear(') + method(tile, '    void show(') + '''
    void check() {
        require(!engine.manualGearEnabled(), "off at launch");
        changeManualGear(); require(dialog == null, "missing speed");
        speed(10); changeManualGear(); require(dialog == null, "moving car");
        speed(0); changeManualGear(); Window old = dialog; stoppedGeneration++; old.confirm();
        require(!saved, "speed interrupted between taps");
        changeManualGear(); ms += 500; dialog.confirm(); require(!saved, "stale at confirm");
        speed(0); changeManualGear(); foreground = false; dialog.confirm(); require(!saved, "left app");
        foreground = true; changeManualGear(); Window left = dialog; changeManualGear(); left.confirm();
        require(!saved, "superseded dialog");
        ms += 499; dialog.confirm(); require(saved && engine.manualGearEnabled() && !reports.active(), "display without logging");
        show(UNAVAILABLE, engine.manualGear(ms)); require("—".equals(value.text) && !clickable, "no graph on missing code");
        for (int gear = 1; gear <= 6; gear++) {
            byte[] p = new byte[41]; p[4] = (byte) gear;
            for (int i = 0; i < 2; i++) {
                ms += 110; engine.manualGearPoll(ms, ms, 28, 0, Float.NaN); current.onNAddInfoReceived(p);
                show(UNAVAILABLE, engine.manualGear(ms));
                require((i == 0 ? "—" : gear + "?").equals(value.text) && !clickable, "text after packet " + i);
                require("6MT beta".equals(caption.text) && description.contains("6MT beta"), "qualifier");
            }
        }
        String label = engine.manualGear(ms);
        show(REVERSE, label); require("R".equals(value.text) && clickable, "reverse wins");
        preview = Sample.M3; show(UNAVAILABLE, label);
        require("M3".equals(value.text) && "DCT target".equals(caption.text), "automatic wins");
        preview = Sample.OFF; show(UNAVAILABLE, label); show(UNAVAILABLE, engine.manualGear(ms + 500));
        require("—".equals(value.text) && !clickable && description.contains("unavailable"), "expiry");
        changeManualGear(); show(UNAVAILABLE, engine.manualGear(ms));
        require(!saved && ordinaryCaption.equals(caption.text) && clickable, "restore ordinary selector");
        speed(0); changeManualGear(); speed(1); dialog.confirm(); require(!saved, "motion at confirm");
    }
    public static void main(String[] args) {
        android.os.Build.PRODUCT = "wp_daudioplus_cn7npe_us";
        android.os.Build.VERSION.INCREMENTAL = "eng.vmadmin.20260903.174430";
        begin(); new ManualUi().check(); feed.close(); android.os.Handler.drain();
        System.out.println("PASS: stopped opt-in, real N Mode listener, 6MT beta digits, accessibility, ordinary/DCT fallback");
    }
}
'''
with tempfile.TemporaryDirectory() as directory:
    probe = Path(directory) / 'ManualUi.java'
    probe.write_text(harness)
    subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-d', directory,
                    '-sourcepath', 'tests/receiver:ndash/src/main/java:ndash/src/compile-stubs/java',
                    'tests/receiver/RecoveryTest.java', str(probe)], cwd=root, check=True)
    subprocess.run(['java', '-cp', directory, 'one.ndash.ManualUi'], cwd=root, check=True)

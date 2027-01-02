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
assert 'engine.setManualGearEnabled(preferences.getBoolean(manualGearPreferenceKey(), false));' in app
present = method(app, '    private void present()')
assert 'engine.manualReading(now)' in present
assert 'manual.label' in present and 'manual.estimated' in present
assert '!FactoryNModeFeed.manualGearNativeProfile()' not in present, 'the firmware is not the displayed source'
assert 'engine.setManualFallbackEnabled(' in app and 'preferences.getBoolean(MANUAL_GEAR_FALLBACK, false)' in app
assert 'myDashView.show(myDashData, manualGear, manualEstimated)' in present
assert '!creatorView.my ? engine.manualGear' not in present and '!previewArt.my ? engine.manualGear' not in present
assert 'token.display(now, selector, preview,' in present
assert 'Frame visibleValues = myDashView != null || art != null ? fresh : values;' in present
assert 'if (fresh.stoppedForGDisplay()) visibleValues = visibleValues.withoutGForce();' in present
for view, kind in [('live', 'Live'), ('track', 'Track')]:
    line = next(line for line in present.splitlines() if view + '.show(visibleValues,' in line)
    assert line.endswith('selector, manualGear, manualEstimated);')
    assert 'selector.show(gear, manualGear, manualEstimated);' in (src / (kind + 'Dashboard.java')).read_text()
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
    enum Page { SETTINGS, DASH, RPM_REDLINE, SHIFT_LIGHT }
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
    static final class LinearLayout { Button manualGear, fallback; }
    void addManualStatus(LinearLayout body) {}
    interface Click { void click(Button view); }
    static final class Button {
        final String text;
        final Click click;
        Button(String text, Click click) { this.text = text; this.click = click; }
        void press() { click.click(this); }
    }
    final ManualUi style = this;
    int redlineRpm;
    static final String OCTANE_LOG = "Octane Learning monitor";
    Button settingsButton(String text, Click click) { return new Button(text, click); }
    Button layoutChoice(String text, String note, Runnable select) { return settingsButton(text, v -> select.run()); }
    void below(LinearLayout body, Button button, int margin, int height) {
        if (button.text.startsWith("6MT estimate fallback")) {
            require(body.fallback == null, "one fallback row"); body.fallback = button; return;
        }
        if (!button.text.startsWith("6MT gear (beta)")) return;
        require(body.manualGear == null, "one 6MT gear row");
        body.manualGear = button;
    }
    void showAssignedSettingsNote(LinearLayout body) {}
    void section(LinearLayout body, String title, String text) {}
    void coldOilSwitch(LinearLayout body) {}
    String rpmLabel(int rpm) { return Integer.toString(rpm); }
    void move(Page target) { page = target; }
    void openWarmup(Page back) {}
    void openOctaneLog(Page back) {}
    static final String MANUAL_GEAR = "beta", MANUAL_GEAR_ESTIMATE = "estimate", MANUAL_GEAR_FALLBACK = "fallback";
    boolean saved;
    String savedKey;
    int preferenceWrites;
    final ManualUi preferences = this;
    ManualUi edit() { return this; }
    boolean clearedFallback;
    ManualUi remove(String key) { require(MANUAL_GEAR_FALLBACK.equals(key), "remove only the opted-in fallback"); clearedFallback = true; return this; }
    ManualUi putBoolean(String key, boolean on) { savedKey = key; saved = on; preferenceWrites++; return this; }
    void apply() {}
    interface Tap { void tap(Window w, int which); }
    static class Window {
        Tap on; boolean showing = true;
        String message, positive;
        boolean isShowing() { return showing; }
        Window setTitle(String t) { return this; }
        Window setMessage(String m) { message = m; return this; }
        Window setNegativeButton(String t, Tap cb) { return this; }
        Window setPositiveButton(String t, Tap cb) { positive = t; on = cb; return this; }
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
    boolean clickable, shownEstimate;
    ManualUi theme = this; int dim = 1;
    int selectorInk(boolean active) { return active ? 2 : 1; }
    void setContentDescription(String s) { description = s; }
    void setClickable(boolean enabled) { clickable = enabled; }
    ConfirmedDctSelector.Readout shown;
    Sample preview = Sample.OFF, shownPreview;
''' + options + method(app, '    private long currentManualStoppedAt(') + method(app, '    private void changeManualGear()') + method(app, '    private void changeManualFallback(') + method(app, '    private void confirmManualGear(') + method(app, '    private void saveManualFallback(') + method(app, '    private void saveManualGear(') + method(app, '    private static String manualGearPreferenceKey(') + method(tile, '    void show(') + '''
    void show(ConfirmedDctSelector.Readout reading, String manualGear) {
        show(reading, manualGear, !FactoryNModeFeed.manualGearNativeProfile());
    }
    Button manualGearRow() {
        LinearLayout body = new LinearLayout();
        showPerformanceSettings(body);
        require(body.manualGear != null, "6MT gear row must be visible even on unknown firmware");
        return body.manualGear;
    }
    Button fallback() { LinearLayout body = new LinearLayout(); showPerformanceSettings(body); return body.fallback; }
    void checkFallback() {
        require(fallback() == null, "master off cannot enable fallback");
        speed(0); manualGearRow().press(); dialog.confirm(); dialog = null;
        require(engine.manualGearEnabled() && !engine.manualFallbackEnabled(), "native consent only");
        Button row = fallback(); require(row != null && row.text.endsWith("Off"), "default-off estimate on known profile");
        speed(10); row.press(); require(dialog == null, "no moving confirmation");
        speed(0); row.press(); Window old = dialog;
        require(old.message.contains("245/35R19") && old.message.contains("not a gear sensor"), "separate estimate consent");
        row.press(); old.confirm(); require(preferenceWrites == 1, "superseded fallback dialog");
        stoppedGeneration++; dialog.confirm(); require(preferenceWrites == 1, "interrupted factory stop");
        row.press(); ms += 500; dialog.confirm(); require(preferenceWrites == 1, "expired factory stop");
        speed(0); row.press(); foreground = false; dialog.confirm(); foreground = true;
        require(preferenceWrites == 1, "backgrounded");
        row.press(); settingsGroup = SettingsGroup.GENERAL; dialog.confirm(); settingsGroup = SettingsGroup.SHIFT;
        require(preferenceWrites == 1, "left settings");
        row.press(); dialog.confirm();
        require(engine.manualFallbackEnabled() && saved && MANUAL_GEAR_FALLBACK.equals(savedKey)
                && preferenceWrites == 2 && !reports.active(), "fallback on, no recording");
        fallback().press(); require(engine.manualGearEnabled() && !engine.manualFallbackEnabled() && !saved, "native only again");
        fallback().press(); dialog.confirm(); require(engine.manualFallbackEnabled(), "reconfirmed");
        manualGearRow().press();
        require(clearedFallback && !engine.manualGearEnabled() && !engine.manualFallbackEnabled() && fallback() == null,
                "disabling 6MT also withdraws fallback consent");
        row.press(); require(!dialog.showing, "stale row cannot re-enable");
    }
    void checkEstimateOptIn() {
        require(fallback() == null, "unknown firmware only needs one direct estimate consent");
        Button row = manualGearRow();
        require(row.text.endsWith("Off") && !engine.manualGearEnabled(), "any firmware still starts opted out");
        row.press(); require(dialog == null, "missing stopped speed cannot enable estimate");
        speed(2); row.press(); require(dialog == null, "motion cannot enable estimate");
        speed(0);
        row.press(); Window superseded = dialog;
        require(superseded != null && "Enable 6MT".equals(superseded.positive)
                && superseded.message.contains("245/35R19") && superseded.message.contains("not a gear sensor"), "explicit stock-car and estimate consent");
        row.press(); superseded.confirm();
        require(preferenceWrites == 0 && !engine.manualGearEnabled() && !reports.active(), "superseded dialog cannot opt in");
        gearLastMoving = true; dialog.confirm();
        require(preferenceWrites == 0, "late confirmation while moving cannot opt in");
        gearLastMoving = false; row.press(); foreground = false; dialog.confirm(); foreground = true;
        require(preferenceWrites == 0, "backgrounded confirmation cannot write a preference");
        row.press(); ms += 500; dialog.confirm();
        require(preferenceWrites == 0, "estimate confirmation also requires fresh stopped speed");
        speed(0); row.press(); dialog.confirm();
        require(preferenceWrites == 1 && MANUAL_GEAR_ESTIMATE.equals(savedKey) && saved && engine.manualGearEnabled()
                && !reports.active(), "estimate-specific consent, not recorded and not inherited from N Mode flag");
        show(UNAVAILABLE, engine.manualGear(ms));
        require("—".equals(value.text) && "6MT estimate".equals(caption.text), "no-data state has its own qualifier");
        for (int i = 0; i < 4; i++) {
            ms += 240;
            int speed = 41 + i, rpmWord = Math.round(speed * 43.7f * 4);
            current.onPowerTorqueTurboBoostReceived(new byte[]{0,(byte)(rpmWord >>> 8),(byte)rpmWord,0,0,0,0,0});
            engine.manualGearPoll(ms, ms, speed, Float.NaN, Float.NaN);
        }
        String estimate = engine.manualGear(ms);
        show(UNAVAILABLE, estimate);
        require("3?".equals(value.text) && "6MT estimate".equals(caption.text) && description.startsWith("6MT estimate, possible gear")
                && !clickable, "live estimate keeps its qualifier and never opens a graph");
        show(REVERSE, estimate); require("R".equals(value.text) && clickable, "ordinary selector wins over estimate");
        preview = Sample.M3; show(UNAVAILABLE, estimate);
        require("M3".equals(value.text) && "DCT target".equals(caption.text), "DCT wins over estimate");
        speed(0); manualGearRow().press();
        require(preferenceWrites == 2 && !saved && !engine.manualGearEnabled() && !reports.active(), "same option turns estimate off");
    }
    void check() {
        require(!engine.manualGearEnabled(), "off at launch");
        require(manualGearRow().text.endsWith("Off"), "supported firmware keeps the normal opt-in");
        changeManualGear(); require(dialog == null, "missing speed");
        speed(10); changeManualGear(); require(dialog == null, "moving car");
        speed(0); changeManualGear(); Window old = dialog; stoppedGeneration++; old.confirm();
        require(!saved, "speed interrupted between taps");
        changeManualGear(); ms += 500; dialog.confirm(); require(!saved, "stale at confirm");
        speed(0); changeManualGear(); foreground = false; dialog.confirm(); require(!saved, "left app");
        foreground = true; changeManualGear(); Window left = dialog; changeManualGear(); left.confirm();
        require(!saved, "superseded dialog");
        ms += 499; dialog.confirm(); require(saved && engine.manualGearEnabled() && !reports.active(), "display without logging");
        require(MANUAL_GEAR.equals(savedKey), "native factory beta keeps its existing preference");
        require(manualGearRow().text.endsWith("On"), "supported toggle displays its saved state");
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
        for (String[] pair : new String[][]{
                {"wp_daudioplus_cn7npe_us", "unrecognized-incremental"},
                {"other-product", "eng.vmadmin.20260903.174430"}}) {
            android.os.Build.PRODUCT = pair[0];
            android.os.Build.VERSION.INCREMENTAL = pair[1];
            begin(); new ManualUi().checkEstimateOptIn();
        }
        android.os.Build.PRODUCT = "wp_daudioplus_cn7npe_us";
        android.os.Build.VERSION.INCREMENTAL = "eng.vmadmin.20260903.174430";
        begin(); new ManualUi().check();
        begin(); new ManualUi().checkFallback(); feed.close(); android.os.Handler.drain();
        System.out.println("PASS: stopped opt-in on any firmware, separate estimate preference and qualifier, native beta, separate known-profile fallback, ordinary/DCT priority, no capture");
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

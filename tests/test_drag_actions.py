"""Host replay of Drag button callbacks, including delivery before the next draw. Not a touch test."""
import os
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
java = root / 'ndash/src/main/java'
src = java / 'one/ndash'
app = (src / 'NDashActivity.java').read_text(encoding='utf-8')
panel = (src / 'AccelerationPanel.java').read_text(encoding='utf-8')
drag = (src / 'DragDashboard.java').read_text(encoding='utf-8')
bind, = re.findall(r'drag = new DragDashboard\(.*?accelerationPanel = drag.timer;', app, re.S)
show, = re.findall(r'acceleration.tick\(now\);.*?accelerationPanel.present\(.*?;', app, re.S)
actions = app[app.index('    private void chooseAcceleration('):app.index('    private void leaveTimedView(')]

# Keep the actual panel, listeners, Activity actions and timer. Stand-ins retain the clicked
# object even after removal, as a queued performClick can do; they do not enforce any guards.
harness = '''package one.ndash;
import android.os.SystemClock;
import static android.os.SystemClock.ms;
import one.ndash.AccelerationTimer.*;
import one.ndash.PerformanceTelemetry.*;
class Context {}
class Gravity { static final int CENTER_VERTICAL = 0; }
class TextUtils { static boolean equals(String a, String b) { return java.util.Objects.equals(a, b); } }
class View {
    static final int VERTICAL = 1, VISIBLE = 0, GONE = 8;
    boolean enabled = true, focused, selected;
    LinearLayout parent;
    LinearLayout getParent() { return parent; }
    void setEnabled(boolean e) { enabled = e; }
    boolean isEnabled() { return enabled; }
    void setSelected(boolean s) { selected = s; }
    boolean isFocused() { return focused; }
    boolean requestFocus() { return focused = enabled; }
    void setVisibility(int v) {}
    void setPadding(int a, int b, int c, int d) {}
    interface OnClickListener { void onClick(View v); }
}
class LinearLayout extends View {
    LinearLayout(Context context) {}
    static class MeasureSpec {
        static final int UNSPECIFIED = 0, EXACTLY = 1 << 30;
        static int makeMeasureSpec(int size, int mode) { return size | mode; }
        static int getMode(int spec) { return spec & (3 << 30); }
    }
    int childHeightSpec;
    protected void onMeasure(int width, int height) { childHeightSpec = height; }
    int screenWidthDp = 1200;
    LinearLayout getResources() { return this; }
    LinearLayout getConfiguration() { return this; }
    void setGravity(int g) {} void setOrientation(int o) {}
    void addView(View v) { v.parent = this; }
    void removeView(View v) { if (v.parent != this) throw new AssertionError(); v.parent = null; }
}
class TextView extends View {
    String text, description;
    void setText(String s) { text = s; } String getText() { return text; }
    void setContentDescription(String s) { description = s; } String getContentDescription() { return description; }
    void setTextColor(int c) {}
}
class Button extends TextView {
    OnClickListener listener;
    void performClick() { listener.onClick(this); }
}
class DashStyle {
    DashStyle theme = this; int text, accent, dim, border;
    boolean compact;
    void fill(LinearLayout p, View v) { p.addView(v); }
    TextView fitted(String value, int size, int ink) { return label(value, size, ink); }
    Button action;
    Button button(String name, View.OnClickListener click) {
        Button b = new Button(); b.setText(name); b.listener = click;
        if (name.equals("Arm run") || name.equals("Cancel run")) action = b;
        return b;
    }
    int dp(int n) { return n; }
    LinearLayout row() { return new LinearLayout(null); }
    LinearLayout column() { return row(); } LinearLayout panel(int n) { return row(); }
    TextView label(Object... args) { return new TextView(); }
    TextView title(Object... args) { return new TextView(); }
    TextView number(Object... args) { return new TextView(); }
    View rule(int color) { return new View(); }
    void below(LinearLayout p, View v, int gap, int height) { p.addView(v); }
    void share(LinearLayout p, View v, int weight, int gap, int height) { p.addView(v); }
    void beside(LinearLayout p, View v, int gap) { p.addView(v); }
}
class DashboardReadout extends View {
    DashboardReadout(Object... args) {} void showShift(Object cue) {} void show(float value, boolean peak) {}
}
''' + panel[panel.index('final class AccelerationPanel'):panel.index('    private static final class Progress')] + '''
    void checkReading(TextView view, String label, String value) {
        DragActions.check(value.equals(view.getText()), label + " text: " + view.getText());
        String spoken = PerformanceTelemetry.UNAVAILABLE.equals(value) ? "unavailable" : value;
        String expected = style.compact ? label + ": " + spoken : null;
        DragActions.check(TextUtils.equals(expected, view.getContentDescription()),
                label + " expected " + expected + ", got " + view.getContentDescription());
    }
    void checkReadings(String current, long previousMs) {
        checkReading(speed, "FACTORY SPEED", current);
        checkReading(last, "LAST COMPLETED", DashTime.seconds(previousMs));
    }
    static class Progress extends View { Progress(Context c, DashStyle s) {} void setFraction(float f) {} }
}
''' + drag[drag.index('final class DragDashboard'):] + '''
public final class DragActions extends Context {
    boolean foreground = true, narrow;
    DashStyle style = new DashStyle();
    DashboardUnits units = new DashboardUnits();
    DragDashboard drag;
    AccelerationPanel accelerationPanel;
    AccelerationTimer acceleration = new AccelerationTimer();
    RunHistory.Capture runCapture;
    Target accelerationTarget = Target.MPH_60_130;
    long lastAcceleration = -1;
    DragActions preferences = this;
    long getLong(String key, long fallback) { return fallback; }
    String accelerationKey() { return accelerationTarget.name(); }
    void browseTimedRuns() {}
    Frame readFrame(long now) { return PerformanceTelemetry.vehicleUnavailable(); }
    void rebuild() { BIND present(); }
    void present() { long now = ms; SHOW }
    ACTIONS
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    Button button(String label) {
        Button b = style.action;
        check(b.parent != null && label.equals(b.text) && b.enabled, "unavailable " + label);
        return b;
    }
    void speed(int kmh) {
        ms += 200;
        acceleration.onSpeed(ms, kmh, ms);
        if (!acceleration.active()) runCapture = null;
    }
    void race(boolean finish, boolean queued) {
        rebuild(); speed(92); present();
        Button arm = button("Arm run"); arm.requestFocus(); arm.performClick();
        Button cancel = button("Cancel run");
        speed(96); present(); speed(100); present();
        check(acceleration.phase() == Phase.RUNNING && button("Cancel run") == cancel, "Cancel changed mid-run");
        if (finish) for (int v = 104; v <= 208; v += 4) { speed(v); present(); }
        speed(finish ? 212 : 96);
        Phase expected = finish ? Phase.COMPLETE : Phase.ABORTED;
        check(acceleration.phase() == expected && runCapture == null, "missing terminal phase");
        if (!queued) present();
        cancel.performClick();
        check(acceleration.phase() == expected && runCapture == null,
                (queued ? "queued" : "retired") + " Cancel after " + expected + " became " + acceleration.phase());
        present();
        Button retry = button("Arm run");
        check(arm.parent == null && cancel.parent == null && retry.focused, "replacement or keyboard focus");
        arm.performClick();
        check(acceleration.phase() == expected && runCapture == null, "retired Arm retried");
        retry.performClick();
        RunHistory.Capture fresh = runCapture;
        cancel.performClick(); retry.performClick();
        check(fresh != null && runCapture == fresh && acceleration.phase() == Phase.ARMED, "stale click canceled retry");
        button("Cancel run").performClick();
        check(acceleration.phase() == Phase.IDLE && runCapture == null, "fresh Cancel failed");
    }
    void controls() {
        rebuild(); check(!style.action.enabled, "Arm without speed");
        speed(92); style.action.performClick();
        check(!acceleration.active(), "disabled Arm"); present();
        Button retired = button("Arm run"); rebuild(); retired.performClick();
        check(!acceleration.active(), "Arm from old panel");
        foreground = false; button("Arm run").performClick(); foreground = true;
        check(!acceleration.active(), "background Arm");
        for (Target t : Target.values()) {
            chooseAcceleration(t); button("Arm run").performClick();
            check(acceleration.phase() == Phase.ARMED && runCapture != null, "failed Arm: " + t);
            Button cancel = button("Cancel run"); rebuild(); cancel.performClick();
            check(acceleration.active(), "Cancel from old panel");
            button("Cancel run").performClick();
            check(acceleration.phase() == Phase.IDLE && runCapture == null, "failed Cancel: " + t);
        }
    }
    void spokenReadings(boolean compact) {
        narrow = style.compact = compact;
        accelerationTarget = Target.KMH_100;
        rebuild();
        accelerationPanel.checkReadings(PerformanceTelemetry.UNAVAILABLE, -1);
        lastAcceleration = 8785;
        speed(118); present();
        accelerationPanel.checkReadings(Unit.KMH.displayWithUnit(118), 8785);
        ms += 501; present();
        accelerationPanel.checkReadings(PerformanceTelemetry.UNAVAILABLE, 8785);
        chooseAcceleration(Target.MPH_60_130);
        speed(96); present();
        accelerationPanel.checkReadings(Unit.MPH.displayWithUnit(96), -1);
    }
    public static void main(String[] args) {
        new DragActions().spokenReadings(false);
        new DragActions().spokenReadings(true);
        for (boolean finish : new boolean[]{false, true}) for (boolean queued : new boolean[]{false, true})
            new DragActions().race(finish, queued);
        new DragActions().controls();
        for (boolean finish : new boolean[]{false, true}) for (boolean queued : new boolean[]{false, true}) {
            DragActions compact = new DragActions();
            compact.narrow = compact.style.compact = true;
            compact.race(finish, queued);
        }
        DragActions compact = new DragActions();
        compact.narrow = compact.style.compact = true;
        compact.controls();
        // ScrollView first asks for an unbounded height. A wrap-content Drag timer was 346px
        // tall in a 308px viewport at 240dpi, so fillViewport never shrank it to fit.
        compact.rebuild();
        compact.drag.onMeasure(533, 0);
        int spec = compact.drag.childHeightSpec;
        check(LinearLayout.MeasureSpec.getMode(spec) == LinearLayout.MeasureSpec.EXACTLY
                && (spec & 0x3fffffff) >= 160 && (spec & 0x3fffffff) <= 190, "Drag unbounded height");
        int actual = LinearLayout.MeasureSpec.makeMeasureSpec(226, LinearLayout.MeasureSpec.EXACTLY);
        compact.drag.onMeasure(700, actual);
        check(compact.drag.childHeightSpec == actual, "fill the actual measured height");
        DragActions wide = new DragActions();
        wide.rebuild(); wide.drag.onMeasure(1280, 0);
        check(wide.drag.childHeightSpec == 0, "preserve natural wide measurement");
        System.out.println("PASS: Drag action identity, queued and retired Cancel, retry and panel guards");
    }
}
'''
harness = harness.replace('BIND', bind).replace('SHOW', show).replace('ACTIONS', actions)
with tempfile.TemporaryDirectory() as directory:
    probe = Path(directory) / 'DragActions.java'
    probe.write_text(harness, encoding='utf-8')
    subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-proc:none', '-d', directory,
                    '-sourcepath', os.pathsep.join(map(str, (root / 'tests/receiver', java))), str(probe)], check=True)
    subprocess.run(['java', '-cp', directory, 'one.ndash.DragActions'], check=True)

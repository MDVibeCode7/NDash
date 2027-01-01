// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import one.ndash.PerformanceTelemetry.Unit;
import one.ndash.ShiftLab.Ink;
import one.ndash.ShiftLab.Level;
import one.ndash.ShiftLab.Placement;
import one.ndash.ShiftPattern.Mode;

/** A draft editor: Back/Cancel never modifies the saved cue. */
final class ShiftLabEditor extends LinearLayout {
    interface Select { void at(int index); }
    interface Picker { void pick(String title, String[] labels, int current, Select select); }
    interface Save { void apply(ShiftLab draft); }

    private static final Placement[] PLACES = Placement.values();
    private static final Level[] LEVELS = Level.values();
    private static final Mode[] MODES = Mode.values();
    private static final Ink[] INKS = Ink.values();
    private static final String[] PLACEMENTS = {PLACES[0].label, PLACES[1].label, PLACES[2].label};
    private static final String[] PATTERNS = {"Steady (no flash)", "One pulse", "Three pulses"};
    private static final String[] BRIGHTNESS = {LEVELS[0].label, LEVELS[1].label};
    private static final String[] COLORS = new String[INKS.length];
    static { for (int i = 0; i < INKS.length; i++) COLORS[i] = INKS[i].label; }

    private final ShiftPreview preview;
    private final Button toggle, placement, pattern, brightness, readyColor, shiftColor;
    private final RpmControls ready, shift;
    private ShiftLab draft;
    private boolean syncing;

    ShiftLabEditor(Context context, DashStyle style, ShiftLab initial, boolean narrow, ShiftPreview.ParkGate park,
                   Picker picker, Save save, Runnable cancel) {
        super(context);
        draft = initial;
        setOrientation(VERTICAL);
        style.below(this, style.label("Display only. The cue does not change the redline or transmission. Park to play the preview.",
                15, style.theme.dim), 0, -2);

        LinearLayout meter = style.panel(10);
        style.below(meter, style.title("PARKED PREVIEW", 17), 0, -2);
        preview = new ShiftPreview(context, style, draft, park);
        style.below(meter, preview, 0, -2);
        style.below(this, meter, 8, -2);

        LinearLayout rpmPanel = style.panel(10);
        style.below(rpmPanel, style.title("RPM POINTS", 17), 0, -2);
        style.below(rpmPanel, style.label("50 RPM steps · Set each point separately", 14, style.theme.dim), 2, -2);
        ready = new RpmControls(context, style, true);
        shift = new RpmControls(context, style, false);
        style.below(rpmPanel, ready.container, 7, -2);
        style.below(rpmPanel, shift.container, 7, -2);
        toggle = style.button("", v -> change(draft.enable(!draft.enabled)));
        style.below(rpmPanel, toggle, 6, -2);

        LinearLayout lookPanel = style.panel(10);
        style.below(lookPanel, style.title("CUE STYLE", 17), 0, -2);
        placement = style.button("", v -> choose(picker, "Placement", PLACEMENTS, draft.placement.ordinal(),
                i -> change(draft.appearance(PLACES[i], draft.mode, draft.level, draft.readyInk, draft.shiftInk))));
        pattern = style.button("", v -> choose(picker, "Pattern", PATTERNS, draft.mode.ordinal(),
                i -> change(draft.appearance(draft.placement, MODES[i], draft.level, draft.readyInk, draft.shiftInk))));
        brightness = style.button("", v -> choose(picker, "Brightness", BRIGHTNESS, draft.level.ordinal(),
                i -> change(draft.appearance(draft.placement, draft.mode, LEVELS[i], draft.readyInk, draft.shiftInk))));
        readyColor = style.button("", v -> choose(picker, "Ready color", COLORS, draft.readyInk.ordinal(),
                i -> change(draft.appearance(draft.placement, draft.mode, draft.level, INKS[i], draft.shiftInk))));
        shiftColor = style.button("", v -> choose(picker, "Shift color", COLORS, draft.shiftInk.ordinal(),
                i -> change(draft.appearance(draft.placement, draft.mode, draft.level, draft.readyInk, INKS[i]))));
        style.below(lookPanel, placement, 5, -2);
        style.below(lookPanel, pattern, 4, -2);
        style.below(lookPanel, brightness, 4, -2);
        style.below(lookPanel, readyColor, 4, -2);
        style.below(lookPanel, shiftColor, 4, -2);
        style.below(lookPanel, style.label("Street and Track use your placement. Drag uses a badge beside RPM.",
                14, style.theme.dim), 5, -2);
        if (narrow) {
            style.below(this, rpmPanel, 8, -2);
            style.below(this, lookPanel, 8, -2);
        } else {
            LinearLayout panels = style.row();
            style.share(panels, rpmPanel, 1, 0, -1);
            style.share(panels, lookPanel, 1, 8, -1);
            style.below(this, panels, 8, -2);
        }
        LinearLayout actions = style.row();
        style.share(actions, style.button("Reset", v -> change(ShiftLab.defaults())), 1, 0, -2);
        style.share(actions, style.button("Cancel", v -> cancel.run()), 1, 6, -2);
        style.share(actions, style.button("Save Shift Lab", v -> save.apply(draft)), 2, 6, -2);
        style.below(this, actions, 10, -2);
        change(initial);
    }

    void stopPreview() { preview.stop(); }

    void losePreviewPark() { preview.losePark(); }

    private void choose(Picker picker, String title, String[] labels, int checked, Select listener) {
        stopPreview();
        picker.pick(title, labels, checked, listener);
    }

    private void change(ShiftLab next) {
        draft = next;
        syncing = true;
        ready.show(draft.readyRpm, ShiftLab.MIN_RPM, draft.shiftRpm - ShiftLab.MIN_GAP);
        shift.show(draft.shiftRpm, draft.readyRpm + ShiftLab.MIN_GAP, ShiftLab.MAX_RPM);
        syncing = false;
        toggle.setText(draft.enabled ? "Shift cue: On" : "Shift cue: Off");
        toggle.setSelected(draft.enabled);
        placement.setText("Placement · " + draft.placement.label);
        pattern.setText("Pattern · " + PATTERNS[draft.mode.ordinal()]);
        brightness.setText("Brightness · " + draft.level.label);
        readyColor.setText("Ready color · " + draft.readyInk.label);
        shiftColor.setText("Shift color · " + draft.shiftInk.label);
        preview.configure(next);
    }

    private final class RpmControls {
        final LinearLayout container;
        final SeekBar slider;
        final Button down, up;
        final TextView label;
        final String title;

        RpmControls(Context context, DashStyle style, boolean readyPoint) {
            title = readyPoint ? "Get ready" : "Shift now";
            container = style.column();
            label = style.title("", 18);
            style.below(container, label, 0, -2);
            LinearLayout steps = style.row();
            slider = new SeekBar(context);
            ThemeControls.slider(slider, style);
            slider.setContentDescription(title + " RPM slider");
            slider.setMax(ShiftLab.STEPS);
            slider.setKeyProgressIncrement(1);
            down = style.button("−50", v -> slider.setProgress(slider.getProgress() - 1));
            down.setContentDescription("Decrease " + title + " RPM by 50");
            up = style.button("+50", v -> slider.setProgress(slider.getProgress() + 1));
            up.setContentDescription("Increase " + title + " RPM by 50");
            style.beside(steps, down, 0);
            style.share(steps, slider, 1, 3, 48);
            style.beside(steps, up, 3);
            style.below(container, steps, 3, -2);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int index, boolean fromUser) {
                    if (!syncing) change(readyPoint ? draft.readyAt(index) : draft.shiftAt(index));
                }
                @Override public void onStartTrackingTouch(SeekBar bar) { }
                @Override public void onStopTrackingTouch(SeekBar bar) { }
            });
        }

        void show(int rpm, int low, int high) {
            slider.setProgress(ShiftLab.indexOf(rpm));
            label.setText(title + " · " + Unit.RPM.display(rpm) + " RPM");
            down.setEnabled(rpm > low);
            up.setEnabled(rpm < high);
        }
    }
}
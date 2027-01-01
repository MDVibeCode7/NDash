// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;

import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Grid;
import one.ndash.MyDashLayout.Preset;
import one.ndash.MyDashLayout.Slot;
import one.ndash.MyDashLayout.Tile;

/** Park-gated draft. Only Save hands a layout back to the owning page. */
final class MyDashEditor extends LinearLayout {
    interface ParkCheck { boolean allowed(); }
    interface Save { void accept(MyDashLayout layout); }
    private interface Choice { void pick(int index); }

    private static final String DRAFT = "Draft only. Save My Dash to keep your changes.";
    private static final String BLOCKED = "Park to edit My Dash. Draft not saved.";
    private static final String NO_MOVE = "No room there. Try a different spot or swap gauges.";
    private static final Gauge[] GAUGES = Gauge.values();
    private static final Adjust[] STEPS = Adjust.values();

    private final DashStyle style;
    private final DashboardUnits units;
    private final ParkCheck park;
    private final Runnable resetPeaks;
    private final MyDashView canvas;
    private final int slop;
    private final TextView status, selection;
    private final Button cancelButton, undo, reset, presets, add, saveButton, editGauge, remove, swap, split, splitPeak;
    private final Button[] adjust = new Button[STEPS.length];
    private final MyDashLayout saved;
    private final ArrayDeque<MyDashDraft.Past> history;
    private MyDashLayout draft;
    private int selected;
    private Dialog menu;
    private MyDashView preview;
    private MyDashData data;
    private int direction;
    private Gesture gesture;
    private boolean dismissed;

    MyDashEditor(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout,
                 ParkCheck park, Save save, Runnable cancel) {
        this(context, style, units, layout, park, save, cancel, null);
    }

    MyDashEditor(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout,
                 ParkCheck park, Save save, Runnable cancel, Runnable resetPeaks) {
        this(context, style, units, layout, park, save, cancel, resetPeaks, null);
    }

    MyDashEditor(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout,
                 ParkCheck park, Save save, Runnable cancel, Runnable resetPeaks, MyDashDraft resume) {
        super(context);
        this.style = style;
        this.units = units;
        this.park = park;
        this.resetPeaks = resetPeaks;
        data = new MyDashData(units);
        saved = layout == null ? MyDashLayout.EMPTY : layout;
        draft = resume == null ? saved : resume.layout;
        selected = resume == null ? (draft.size() == 0 ? -1 : 0) : resume.selected;
        history = resume == null ? new ArrayDeque<>() : resume.copyHistory();
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setMotionEventSplittingEnabled(false);
        cancelButton = style.button("Cancel", v -> {
            if (menu != null || !parked()) return;
            dismiss();
            cancel.run();
        });
        undo = action("Undo", this::undo);
        reset = action("Reset", () -> change(MyDashLayout.EMPTY, -1, "Draft cleared. Undo restores the gauges.", null));
        reset.setContentDescription("Reset draft layout · Remove all gauges");
        presets = action("Presets", this::choosePreset);
        add = action("+ Add Gauge", this::chooseGauge);
        add.setSelected(true);
        add.setTextColor(style.theme.accent);
        saveButton = action("Save My Dash", () -> {
            // Let the owner close us after its final check, including an expiry during Save.
            if (park.allowed()) save.accept(draft);
        });

        String hint = style.styledFaces ? "Editing saved faces. Styled faces return on the live dash. " : "";
        status = style.label(hint + "Tap a gauge to edit. Drag to move or drag its marked corner to resize. Swipe beside the grid to scroll.",
                15, style.theme.dim);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        style.below(this, status, 0, -2);
        canvas = new MyDashView(context, style, units, draft, MyDashView.Surface.EDITOR);
        canvas.setMotionEventSplittingEnabled(false);
        canvas.enableEditor(new MyDashView.EditTouch() {
            @Override public void select(int index) {
                if (!ready() || index < 0 || index >= draft.size()) return;
                selectTile(index);
                editTile();
            }
            @Override public boolean touch(int index, View tile, MotionEvent event) { return tileTouch(index, tile, event); }
        });
        style.below(this, canvas, 7, -2);

        LinearLayout controls = style.panel(8);
        selection = style.title("", 16);
        style.below(controls, selection, 0, -2);
        LinearLayout edit = style.row();
        style.share(edit, action("Select Gauge", this::chooseSelection), 1, 0, -2);
        editGauge = action("Edit Gauge", this::editTile);
        remove = action("Remove Gauge", () -> change(draft.remove(selected),
                Math.min(selected, draft.size() - 2), DRAFT, null));
        style.share(edit, editGauge, 1, 5, -2);
        style.share(edit, remove, 1, 5, -2);
        style.below(controls, edit, 5, -2);
        LinearLayout arrange = style.row();
        swap = action("Swap gauges", this::chooseSwap);
        split = action("Split tile", () -> split(false));
        splitPeak = action("Split live + peak", () -> split(true));
        style.share(arrange, swap, 1, 0, -2);
        style.share(arrange, split, 1, 5, -2);
        style.share(arrange, splitPeak, 1, 5, -2);
        style.below(controls, arrange, 5, -2);
        style.below(controls, style.label("Split needs room for two gauges. Move and resize can adjust nearby gauges.",
                14, style.theme.dim), 6, -2);
        LinearLayout move = style.row(), size = style.row();
        for (Adjust step : STEPS) {
            Button button = action(step.label, () -> change(adjusted(step), selected, DRAFT,
                    step.resize && selected >= 0 ? sizeRejection(selected) : NO_MOVE));
            adjust[step.ordinal()] = button;
            LinearLayout row = step.resize ? size : move;
            style.share(row, button, 1, row.getChildCount() == 0 ? 0 : 5, -2);
        }
        style.below(controls, move, 5, -2);
        style.below(controls, size, 5, -2);
        style.below(this, controls, 8, -2);
        if (resetPeaks != null) {
            LinearLayout peaks = style.row();
            style.share(peaks, style.label("Session highs and lows are separate from your layout.", 15, style.theme.dim), 1, 0, -2);
            style.beside(peaks, action("Reset peaks", this::confirmResetPeaks), 6);
            style.below(this, peaks, 8, -2);
        }
        canvas.setSelection(selected);
        refreshControls();
    }

    /** Sibling of the editor scroll view, so no action covers or moves with a grid cell. */
    LinearLayout toolbar(String title, boolean narrow) {
        LinearLayout row = style.row();
        if (narrow) {
            int pad = style.dp(6);
            for (Button button : new Button[]{cancelButton, undo, reset, presets, add, saveButton}) {
                button.setPadding(pad, 0, pad, 0);
                button.setTextSize(14);
            }
        }
        style.beside(row, cancelButton, 0);
        style.share(row, style.title(title, narrow ? 17 : 25), 1, narrow ? 7 : 12, -2);
        style.beside(row, undo, 5);
        style.beside(row, reset, 5);
        style.beside(row, presets, 5);
        style.beside(row, add, 5);
        style.beside(row, saveButton, 5);
        return row;
    }

    void show(MyDashData frame) {
        if (!parked()) return;
        data = frame == null ? new MyDashData(units) : frame;
        canvas.show(data);
        if (preview != null) preview.show(data);
    }

    void setSteeringGraphicDirection(int direction) {
        this.direction = direction;
        canvas.setSteeringGraphicDirection(direction);
        if (preview != null) preview.setSteeringGraphicDirection(direction);
    }

    MyDashDraft snapshot() { return new MyDashDraft(saved, draft, selected, history); }

    /** Final for this editor instance, even if a subsequent poll or page is parked again. */
    void dismiss() {
        dismissed = true;
        cancelGesture();
        closeMenu();
    }

    @Override protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        if (!focused) cancelGesture();
        super.onWindowFocusChanged(focused);
    }

    private boolean parked() {
        if (dismissed) return false;
        if (park != null && park.allowed()) return true;
        dismiss();
        status.setText(BLOCKED);
        return false;
    }

    private boolean ready() { return menu == null && gesture == null && parked(); }

    private Button action(String label, Runnable run) {
        return style.button(label, v -> { if (v.isEnabled() && ready()) run.run(); });
    }

    private void change(MyDashLayout next, int nextSelected, String message, String rejection) {
        if (!ready()) return;
        if (next == null) {
            if (rejection != null) status.setText(rejection);
            return;
        }
        if (next == draft || next.encode().equals(draft.encode())) return;
        MyDashDraft.remember(history, draft, selected);
        display(next, nextSelected, message);
    }

    private void undo() {
        if (history.isEmpty()) return;
        MyDashDraft.Past prior = history.removeFirst();
        display(prior.layout, prior.selected, "Undid the last change. Save My Dash to keep this draft.");
    }

    private void display(MyDashLayout next, int nextSelected, String message) {
        draft = next;
        selected = nextSelected;
        canvas.setDraft(next, selected);
        canvas.show(data);
        status.setText(message);
        refreshControls();
    }

    private void selectTile(int index) {
        if (index == selected || index < 0 || index >= draft.size()) return;
        selected = index;
        canvas.setSelection(index);
        refreshControls();
    }

    private void refreshControls() {
        Tile tile = selected < 0 ? null : draft.tileAt(selected);
        String text = tile == null ? "No gauge selected" : "Selected: " + tile.gauge.label + " · " + tile.face.label
                + " · " + tile.slot.width + " × " + tile.slot.height + " · Row " + (tile.slot.y + 1) + ", col " + (tile.slot.x + 1);
        selection.setText(text + "  ·  " + draft.size() + "/" + MyDashLayout.MAX_TILES + " gauges");
        enabled(editGauge, tile != null);
        enabled(remove, tile != null);
        enabled(swap, draft.size() > 1);
        enabled(split, tile != null && draft.split(selected, false) != null);
        enabled(splitPeak, tile != null && draft.split(selected, true) != null);
        enabled(undo, !history.isEmpty());
        enabled(reset, draft.size() != 0);
        for (Adjust step : STEPS) enabled(adjust[step.ordinal()], adjusted(step) != null);
    }

    private static void enabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .55f);
    }

    private MyDashLayout adjusted(Adjust step) {
        if (selected < 0) return null;
        Slot slot = draft.tileAt(selected).slot;
        return step.resize ? draft.smartResize(selected, slot.width + step.dx, slot.height + step.dy)
                : draft.smartMove(selected, slot.x + step.dx, slot.y + step.dy);
    }

    private static String name(Tile tile) {
        return tile.gauge.label + " · " + tile.face.label + " · Row " + (tile.slot.y + 1) + ", col " + (tile.slot.x + 1);
    }

    private void chooseSelection() {
        if (draft.size() == 0) { status.setText("Add a gauge first."); return; }
        String[] labels = new String[draft.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = name(draft.tileAt(i));
        choices("Select Gauge", labels, this::selectTile);
    }

    private void chooseSwap() {
        int source = selected;
        int[] targets = new int[draft.size()];
        int count = 0;
        for (int i = 0; i < draft.size(); i++) {
            if (i != source && draft.swap(source, i) != null) targets[count++] = i;
        }
        if (count == 0) { selection.setText("No other gauge fits this slot. Try a smaller style first."); return; }
        String[] names = new String[count];
        for (int i = 0; i < count; i++) names[i] = name(draft.tileAt(targets[i]));
        choices("Swap " + draft.tileAt(source).gauge.label + " with…", names,
                i -> change(draft.swap(source, targets[i]), source, DRAFT, NO_MOVE));
    }

    private void split(boolean peak) {
        change(draft.split(selected, peak), draft.size(), "Split into two gauges. Tap the new gauge to edit it.",
                "Not enough space to split this gauge.");
    }

    private void choosePreset() {
        Preset[] presets = Preset.values();
        String[] names = new String[presets.length];
        for (int i = 0; i < names.length; i++) names[i] = presets[i].label;
        choices("Presets", names, i -> {
            MyDashLayout next = MyDashLayout.preset(presets[i]);
            MyDashLayout before = draft;
            Dialog picker = sheet();
            LinearLayout panel = panel(picker, presets[i].label + " · Preview", "Use preset", () -> {
                if (finish(picker, before)) change(next, 0, DRAFT, null);
            });
            style.below(panel, style.label("Replaces this draft only. Undo restores it. Save My Dash to keep the preset.",
                    15, style.theme.dim), 6, -2);
            MyDashView sample = new MyDashView(getContext(), style, units, next, MyDashView.Surface.EDITOR);
            ScrollView scroll = new ScrollView(getContext());
            scroll.setFillViewport(true);
            scroll.addView(sample, new ScrollView.LayoutParams(-1, -2));
            style.fill(panel, scroll);
            open(picker, sample);
        });
    }

    private void chooseGauge() {
        if (draft.findSpace(Face.DIGITAL) == null) {
            status.setText(draft.size() == MyDashLayout.MAX_TILES
                    ? "My Dash holds up to " + MyDashLayout.MAX_TILES + " gauges. Remove one to add another."
                    : "No empty slot fits. Split a tile, or move, resize or remove an existing gauge first.");
            return;
        }
        String[] names = new String[GAUGES.length];
        for (int i = 0; i < names.length; i++) names[i] = GAUGES[i].label;
        choices("Add Gauge", names, i -> chooseFace(GAUGES[i]));
    }

    private void chooseFace(Gauge gauge) {
        MyDashLayout before = draft;
        Dialog picker = sheet();
        LinearLayout panel = panel(picker, gauge.label + " · Style previews", null, null);
        ScrollView scroll = new ScrollView(getContext());
        scroll.setScrollBarStyle(SCROLLBARS_OUTSIDE_INSET);
        scroll.addView(MyDashEditPanel.faces(style, canvas, before, -1, gauge, getWidth(), face -> {
            if (!finish(picker, before)) return;
            change(before.add(gauge, face), before.size(), "Gauge added. Tap it to customize or drag to move it.",
                    "This style needs " + MyDashEditPanel.minimumSize(face) + ".");
        }));
        style.fill(panel, scroll);
        open(picker, null);
    }

    private void editTile() {
        if (selected < 0) return;
        MyDashLayout before = draft;
        int index = selected;
        Dialog picker = sheet();
        MyDashEditPanel settings = new MyDashEditPanel(getContext(), style, units, before, index,
                () -> owns(picker, before) && selected == index, () -> data);
        LinearLayout panel = panel(picker, "Edit Gauge", "Apply to draft", () -> {
            if (selected != index || !finish(picker, before)) return;
            change(settings.layout(), index, DRAFT, null);
        });
        style.fill(panel, settings);
        picker.setOnKeyListener((dialog, key, event) -> {
            if (key != KeyEvent.KEYCODE_BACK || !settings.choosing()) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && owns(picker, before)) settings.overview();
            return true;
        });
        open(picker, settings.preview);
    }

    private String sizeRejection(int index) {
        Face face = draft.tileAt(index).face;
        return "That size doesn't fit. " + face.label + " needs at least " + MyDashEditPanel.minimumSize(face) + ".";
    }

    private void confirmResetPeaks() {
        MyDashLayout before = draft;
        AlertDialog confirm = builder().setTitle("Reset peaks?")
                .setMessage("Clear this session’s My Dash highs and lows now? This cannot be undone. "
                        + "Your layout, logs and saved runs will not change.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset peaks", (dialog, which) -> {
                    if (!finish(dialog, before)) return;
                    resetPeaks.run();
                    status.setText("My Dash peaks reset. Your draft has not changed.");
                }).create();
        open(confirm, null);
    }

    private AlertDialog.Builder builder() {
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        return new AlertDialog.Builder(new ContextThemeWrapper(getContext(), theme));
    }

    private void choices(String title, String[] labels, Choice choice) {
        MyDashLayout before = draft;
        AlertDialog picker = builder().setTitle(title).setItems(labels, (dialog, which) -> {
            if (which >= 0 && which < labels.length && finish(dialog, before)) choice.pick(which);
        }).setNegativeButton("Cancel", null).create();
        open(picker, null);
    }

    private Dialog sheet() {
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen
                : android.R.style.Theme_Holo_NoActionBar_Fullscreen;
        Dialog dialog = new Dialog(getContext(), theme);
        dialog.getWindow().getDecorView().setSystemUiVisibility(SYSTEM_UI_FLAG_FULLSCREEN
                | SYSTEM_UI_FLAG_HIDE_NAVIGATION | SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        dialog.getWindow().setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        return dialog;
    }

    private LinearLayout panel(Dialog dialog, String title, String accept, Runnable commit) {
        LinearLayout panel = style.column();
        panel.setBackground(style.backdrop());
        panel.setPadding(style.dp(10), style.dp(5), style.dp(10), style.dp(6));
        LinearLayout heading = style.row();
        style.beside(heading, style.button("Cancel", v -> { if (menu == dialog) closeMenu(); }), 0);
        style.share(heading, style.title(title, 20), 1, 12, -2);
        if (commit != null) {
            Button apply = style.button(accept, v -> commit.run());
            apply.setSelected(true);
            apply.setTextColor(style.theme.accent);
            style.beside(heading, apply, 8);
        }
        style.below(panel, heading, 0, -2);
        style.below(panel, style.rule(style.theme.border), 5, 1);
        dialog.setTitle(title);
        dialog.setContentView(panel);
        return panel;
    }

    private void open(Dialog dialog, MyDashView sample) {
        if (!ready()) return;
        menu = dialog;
        preview = sample;
        if (preview != null) {
            preview.setSteeringGraphicDirection(direction);
            preview.show(data);
        }
        dialog.setOnDismissListener(window -> {
            if (window == menu) { menu = null; preview = null; }
        });
        dialog.show();
        if (dialog instanceof AlertDialog) ThemeControls.dialog((AlertDialog) dialog, style);
    }

    private boolean owns(DialogInterface dialog, MyDashLayout before) {
        return menu != null && menu == dialog && menu.isShowing() && draft == before && parked();
    }

    /** Release the exact window before chaining another chooser or calling the activity. */
    private boolean finish(DialogInterface dialog, MyDashLayout before) {
        if (!owns(dialog, before)) return false;
        closeMenu();
        return ready();
    }

    private void closeMenu() {
        Dialog old = menu;
        menu = null;
        preview = null;
        if (old != null) old.dismiss();
    }

    private boolean tileTouch(int index, View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelGesture();
            if (!ready() || event.getPointerCount() != 1 || view.getParent() != canvas
                    || index < 0 || index >= draft.size()) return true;
            float grip = Math.min(style.dp(42), view.getHeight() * .66f);
            boolean resize = selected == index && event.getX() >= view.getWidth() - grip
                    && event.getY() >= view.getHeight() - grip;
            selectTile(index);
            gesture = new Gesture(draft, index, view, event, resize);
            canvas.requestDisallowInterceptTouchEvent(true);
            return true;
        }
        Gesture active = gesture;
        if (active == null || active.view != view) return true;
        if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || event.getPointerId(0) != active.pointer || draft != active.base || index != active.index
                || view.getParent() != canvas || selected != index) {
            cancelGesture();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            if (!parked() || gesture != active) return true;
            preview(active, event);
            if (action == MotionEvent.ACTION_UP) {
                cancelGesture();
                if (!active.dragging) view.performClick();
                else change(active.next, index, DRAFT, active.resize ? sizeRejection(index) : NO_MOVE);
            }
        }
        return true;
    }

    private void preview(Gesture active, MotionEvent event) {
        if (!active.isDrag(event, slop)) return;
        float dx = event.getRawX() - active.startX, dy = event.getRawY() - active.startY;
        Grid grid = canvas.grid();
        int x = grid.snapColumns(dx), y = grid.snapRows(dy);
        if (x == active.dx && y == active.dy) return;
        active.dx = x;
        active.dy = y;
        Slot slot = active.slot;
        active.next = active.resize ? draft.smartResize(active.index, slot.width + x, slot.height + y)
                : draft.smartMove(active.index, slot.x + x, slot.y + y);
        canvas.showPlacement(active.next == null ? slot : active.next == draft ? null
                : active.next.tileAt(active.index).slot, active.next == null);
    }

    private void cancelGesture() {
        if (gesture == null) return;
        gesture = null;
        canvas.requestDisallowInterceptTouchEvent(false);
        canvas.showPlacement(null, false);
    }

    private static final class Gesture {
        final MyDashLayout base;
        final Slot slot;
        final int index, pointer;
        final View view;
        final float startX, startY;
        final boolean resize;
        MyDashLayout next;
        boolean dragging;
        int dx, dy;

        Gesture(MyDashLayout base, int index, View view, MotionEvent event, boolean resize) {
            this.base = next = base;
            slot = base.tileAt(index).slot;
            this.index = index;
            this.view = view;
            this.resize = resize;
            pointer = event.getPointerId(0);
            startX = event.getRawX();
            startY = event.getRawY();
        }

        // A return to the starting cell isn't a tap, even within a single batched MOVE.
        boolean isDrag(MotionEvent event, int slop) {
            if (dragging) return true;
            float dx = event.getRawX() - startX, dy = event.getRawY() - startY;
            dragging = dx * dx + dy * dy > slop * slop;
            for (int i = 0; !dragging && i < event.getHistorySize(); i++) {
                float x = dx + event.getHistoricalX(i) - event.getX();
                float y = dy + event.getHistoricalY(i) - event.getY();
                dragging = x * x + y * y > slop * slop;
            }
            return dragging;
        }
    }

    private enum Adjust {
        LEFT("Move left", -1, 0, false), RIGHT("Move right", 1, 0, false), UP("Move up", 0, -1, false),
        DOWN("Move down", 0, 1, false), NARROWER("Narrower", -1, 0, true), WIDER("Wider", 1, 0, true),
        SHORTER("Shorter", 0, -1, true), TALLER("Taller", 0, 1, true);

        final String label;
        final int dx, dy;
        final boolean resize;

        Adjust(String label, int dx, int dy, boolean resize) {
            this.label = label;
            this.dx = dx;
            this.dy = dy;
            this.resize = resize;
        }
    }
}

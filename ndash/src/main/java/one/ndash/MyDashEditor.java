package one.ndash;

import android.app.AlertDialog;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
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
import one.ndash.MyDashLayout.Slot;
import one.ndash.MyDashLayout.Tile;

/** Park-gated draft. It does not persist anything or own the page's Park/lifecycle monitoring. */
final class MyDashEditor extends LinearLayout {
    interface ParkCheck { boolean allowed(); }
    interface Save { void accept(MyDashLayout layout); }
    private interface Choice { void pick(int index); }

    private static final int UNDO_LIMIT = 20;
    private static final String DRAFT = "Draft only. Save My Dash to keep your changes.";
    private static final String BLOCKED = "Park to edit My Dash. Draft not saved.";
    private static final String NO_MOVE = "A gauge can't overlap another gauge or leave the grid.";

    private static final Gauge[] GAUGES = Gauge.values();
    private static final Face[] FACES = Face.values();
    private static final Adjust[] STEPS = Adjust.values();

    private final DashStyle style;
    private final ParkCheck park;
    private final MyDashView canvas;
    private final int slop;
    private final TextView status, selection;
    private final Button cancelButton, undo, reset, add, saveButton, editGauge, remove;
    private final Button[] adjust = new Button[STEPS.length];
    private final ArrayDeque<Past> history = new ArrayDeque<>();
    private MyDashLayout draft;
    private int selected;
    private AlertDialog menu;
    private Gesture gesture;

    MyDashEditor(Context context, DashStyle style, DashboardUnits units, MyDashLayout layout,
                 ParkCheck park, Save save, Runnable cancel) {
        super(context);
        this.style = style;
        this.park = park;
        draft = layout == null ? MyDashLayout.EMPTY : layout;
        selected = draft.size() == 0 ? -1 : 0;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        cancelButton = style.button("Cancel", v -> { dismiss(); cancel.run(); });
        undo = style.button("Undo", v -> undo());
        reset = style.button("Reset", v -> change(MyDashLayout.EMPTY, -1, "Draft cleared. Undo restores the gauges.", null));
        add = style.button("+ Add Gauge", v -> chooseGauge(true));
        add.setSelected(true);
        add.setTextColor(style.theme.accent);
        saveButton = style.button("Save My Dash", v -> {
            dismiss();
            if (parked()) save.accept(draft);
        });

        status = style.label("Drag to move. Drag the marked corner to resize. Swipe beside the grid to scroll.", 15, style.theme.dim);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        style.below(this, status, 0, -2);
        canvas = new MyDashView(context, style, units, draft);
        canvas.enableEditor(new MyDashView.EditTouch() {
            @Override public void select(int index) { if (parked()) selectTile(index); }
            @Override public boolean touch(int index, View tile, MotionEvent event) { return tileTouch(index, tile, event); }
        });
        style.below(this, canvas, 7, -2);

        LinearLayout controls = style.panel(8);
        selection = style.title("", 16);
        style.below(controls, selection, 0, -2);
        LinearLayout edit = style.row();
        style.share(edit, style.button("Select Gauge", v -> chooseSelection()), 1, 0, -2);
        editGauge = style.button("Edit Gauge", v -> chooseGauge(false));
        remove = style.button("Remove Gauge", v -> change(draft.remove(selected),
                Math.min(selected, draft.size() - 2), DRAFT, null));
        style.share(edit, editGauge, 1, 5, -2);
        style.share(edit, remove, 1, 5, -2);
        style.below(controls, edit, 5, -2);
        LinearLayout move = style.row(), size = style.row();
        for (Adjust step : STEPS) {
            Button button = style.button(step.label, v -> change(adjusted(step), selected, DRAFT,
                    step.resize && selected >= 0 ? sizeRejection(selected) : NO_MOVE));
            adjust[step.ordinal()] = button;
            LinearLayout row = step.resize ? size : move;
            style.share(row, button, 1, row.getChildCount() == 0 ? 0 : 5, -2);
        }
        style.below(controls, move, 5, -2);
        style.below(controls, size, 5, -2);
        style.below(this, controls, 8, -2);
        canvas.setSelection(selected);
        refreshControls();
    }

    /** Sibling of the editor scroll view, so no action covers or moves with a grid cell. */
    LinearLayout toolbar(String title, boolean narrow) {
        LinearLayout row = style.row();
        if (narrow) {
            int pad = style.dp(8);
            for (Button button : new Button[]{cancelButton, undo, reset, add, saveButton}) {
                button.setPadding(pad, 0, pad, 0);
            }
        }
        style.beside(row, cancelButton, 0);
        style.share(row, style.title(title, narrow ? 18 : 25), 1, narrow ? 7 : 12, -2);
        style.beside(row, undo, 5);
        style.beside(row, reset, 5);
        style.beside(row, add, 5);
        style.beside(row, saveButton, 5);
        return row;
    }

    /** Close transient UI and drop any in-flight touch without saving or resetting the draft. */
    void dismiss() {
        cancelGesture();
        closeMenu();
    }

    @Override protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }

    private boolean parked() {
        if (park != null && park.allowed()) return true;
        dismiss();
        status.setText(BLOCKED);
        return false;
    }

    private void change(MyDashLayout next, int nextSelected, String message, String rejection) {
        if (!parked()) return;
        if (next == null) {
            if (rejection != null) status.setText(rejection);
            return;
        }
        if (next == draft) return;
        dismiss();
        if (history.size() == UNDO_LIMIT) history.removeLast();
        history.addFirst(new Past(draft, selected));
        display(next, nextSelected, message);
    }

    private void undo() {
        if (!parked() || history.isEmpty()) return;
        dismiss();
        Past prior = history.removeFirst();
        display(prior.layout, prior.selected, "Undid the last change. Save My Dash to keep this draft.");
    }

    private void display(MyDashLayout next, int nextSelected, String message) {
        draft = next;
        selected = nextSelected;
        canvas.setDraft(next, selected);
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
        String text = tile == null ? "No gauge selected" : "Selected: " + tile.gauge.label + " · " + tile.face.label;
        selection.setText(text + "  ·  " + draft.size() + "/" + MyDashLayout.MAX_TILES + " gauges");
        enabled(editGauge, tile != null);
        enabled(remove, tile != null);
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
        return step.resize ? draft.resize(selected, slot.width + step.dx, slot.height + step.dy)
                : draft.move(selected, slot.x + step.dx, slot.y + step.dy);
    }

    private void chooseSelection() {
        if (!parked()) return;
        if (draft.size() == 0) { status.setText("Add a gauge first."); return; }
        MyDashLayout before = draft;
        String[] names = new String[draft.size()];
        for (int i = 0; i < names.length; i++) {
            Tile tile = draft.tileAt(i);
            names[i] = tile.gauge.label + " · " + tile.face.label + " · Row " + (tile.slot.y + 1)
                    + ", col " + (tile.slot.x + 1);
        }
        choices("Select Gauge", names, i -> { if (draft == before) selectTile(i); });
    }

    private void chooseGauge(boolean adding) {
        if (!parked() || (!adding && selected < 0)) return;
        if (adding && draft.findSpace(Face.DIGITAL) == null) {
            status.setText(draft.size() == MyDashLayout.MAX_TILES
                    ? "My Dash holds up to eight gauges. Remove one to add another."
                    : "No empty slot fits. Move, resize or remove an existing gauge first.");
            return;
        }
        MyDashLayout before = draft;
        int index = adding ? -1 : selected;
        String[] names = new String[GAUGES.length];
        for (int i = 0; i < names.length; i++) names[i] = GAUGES[i].label;
        choices(adding ? "Add Gauge" : "Edit Gauge", names, i -> {
            if (draft == before) chooseFace(before, index, GAUGES[i]);
        });
    }

    private void chooseFace(MyDashLayout before, int index, Gauge gauge) {
        boolean adding = index < 0;
        Slot slot = adding ? null : before.tileAt(index).slot;
        dismiss();
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        LinearLayout panel = style.column();
        panel.setBackgroundColor(style.theme.background);
        int pad = style.dp(10);
        panel.setPadding(pad, 0, pad, pad);
        AlertDialog picker = new AlertDialog.Builder(new ContextThemeWrapper(getContext(), theme))
                .setView(panel).create();
        LinearLayout heading = style.row();
        style.share(heading, style.title(gauge.label + "  ·  Style previews", 18), 1, 0, -2);
        style.beside(heading, style.button("Cancel", v -> { if (menu == picker) closeMenu(); }), 6);
        style.below(panel, heading, 4, -2);
        ScrollView scroll = new ScrollView(getContext());
        LinearLayout grid = style.column();
        scroll.setScrollBarStyle(SCROLLBARS_OUTSIDE_INSET);
        scroll.addView(grid);
        style.below(panel, scroll, 0, -2);
        int width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int columns = Math.max(2, Math.min(5, width / style.dp(178)));
        for (int rows = 1; rows <= 2; rows++) {
            LinearLayout row = null;
            for (Face face : FACES) {
                if (!face.supports(gauge) || face.minRows != rows) continue;
                if (row == null) {
                    String section = rows == 1 ? "COMPACT   /   1 ROW" : "LARGE   /   2 ROWS";
                    style.below(grid, style.label(section, 13, style.theme.dim), 8, -2);
                }
                if (row == null || row.getChildCount() == columns) {
                    row = style.row();
                    row.setWeightSum(columns);
                    style.below(grid, row, 5, -2);
                }
                boolean fits = adding ? before.findSpace(face) != null : face.acceptsSpan(slot.width, slot.height);
                boolean current = !adding && before.tileAt(index).face == face;
                View card = styleCard(face, fits, current, v -> {
                    if (menu != picker || draft != before || !fits) return;
                    closeMenu();
                    if (!parked()) return;
                    MyDashLayout next = adding ? before.add(gauge, face) : before.edit(index, gauge, face);
                    change(next, adding ? before.size() : index, DRAFT, "This style needs " + minimumSize(face) + ".");
                });
                style.share(row, card, 1, row.getChildCount() == 0 ? 0 : 5, -2);
            }
        }
        menu = picker;
        picker.setOnDismissListener(dialog -> { if (menu == dialog) menu = null; });
        picker.show();
        picker.getWindow().setLayout(width, LayoutParams.WRAP_CONTENT);
    }

    private View styleCard(Face face, boolean fits, boolean current, OnClickListener pick) {
        LinearLayout card = style.column();
        style.action(card, pick);
        card.setSelected(current);
        card.setEnabled(fits);
        card.setFocusable(fits);
        card.setPadding(style.dp(4), style.dp(3), style.dp(4), style.dp(3));
        View icon = canvas.faceIcon(face);
        if (!fits) icon.setAlpha(.40f);
        style.below(card, icon, 0, 34);
        TextView label = style.title(face.label, 15);
        label.setGravity(Gravity.CENTER);
        style.below(card, label, 2, -2);
        String size = face.minColumns + " × " + face.minRows;
        String note = !fits ? "Needs " + size : current ? "Selected" : size;
        TextView hint = style.label(note, 13, style.theme.dim);
        hint.setGravity(Gravity.CENTER);
        style.below(card, hint, 1, -2);
        card.setContentDescription(face.label + (fits ? ", " : ", needs ") + minimumSize(face));
        return card;
    }

    private static String minimumSize(Face face) {
        return face.minColumns + " columns × " + face.minRows + (face.minRows == 1 ? " row" : " rows");
    }

    private String sizeRejection(int index) {
        Face face = draft.tileAt(index).face;
        return "That size doesn't fit. " + face.label + " needs at least " + minimumSize(face) + ".";
    }

    private void choices(String title, String[] labels, Choice choice) {
        dismiss();
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        menu = new AlertDialog.Builder(new ContextThemeWrapper(getContext(), theme)).setTitle(title)
                .setItems(labels, (dialog, which) -> {
                    if (menu != dialog) return; // Ignore a queued click from a dismissed chooser.
                    closeMenu();
                    if (parked()) choice.pick(which);
                })
                .setNegativeButton("Cancel", null).create();
        menu.setOnDismissListener(dialog -> { if (menu == dialog) menu = null; });
        menu.show();
    }

    private void closeMenu() {
        AlertDialog old = menu;
        menu = null;
        if (old != null) old.dismiss();
    }

    private boolean tileTouch(int index, View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelGesture();
            if (!parked()) return true;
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
                || event.getPointerId(0) != active.pointer || draft != active.base) {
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
        float dx = event.getRawX() - active.startX, dy = event.getRawY() - active.startY;
        if (!active.dragging && Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return;
        active.dragging = true;
        Grid grid = canvas.grid();
        int x = grid.snapColumns(dx), y = grid.snapRows(dy);
        if (x == active.dx && y == active.dy) return;
        active.dx = x;
        active.dy = y;
        Slot slot = active.slot;
        active.next = active.resize ? draft.resize(active.index, slot.width + x, slot.height + y)
                : draft.move(active.index, slot.x + x, slot.y + y);
        canvas.showPlacement(active.next == null ? slot : active.next == draft ? null
                : active.next.tileAt(active.index).slot, active.next == null);
    }

    private void cancelGesture() {
        if (gesture == null) return;
        gesture = null;
        canvas.requestDisallowInterceptTouchEvent(false);
        canvas.showPlacement(null, false);
    }

    private static final class Past {
        final MyDashLayout layout;
        final int selected;
        Past(MyDashLayout layout, int selected) { this.layout = layout; this.selected = selected; }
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

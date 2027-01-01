// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Collections;
import java.util.LinkedHashSet;

import one.ndash.MyDashLayout.Accent;
import one.ndash.MyDashLayout.Digits;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Slot;
import one.ndash.MyDashLayout.Tile;

/** A private, cancelable tile edit. The caller adopts the result as one undo step only on Apply. */
final class MyDashEditPanel extends LinearLayout {
    interface PickFace { void pick(Face face); }
    interface Frame { MyDashData current(); }

    private static final Mode[] MODES = Mode.values();
    private static final Digits[] DIGITS = Digits.values();
    private static final Accent[] ACCENTS = Accent.values();
    private static final LinkedHashSet<Face> FACES = new LinkedHashSet<>();
    static {
        // Keep the familiar first choice, and expose Auto and specialty faces without a long scroll.
        Collections.addAll(FACES, Face.DIGITAL, Face.AUTO, Face.RACE_TACH, Face.REV_LAMPS,
                Face.G_TRACE, Face.STEERING_ROAD, Face.BALANCE, Face.PIT_BOARD, Face.PEAK_BAR, Face.TRACE);
        Collections.addAll(FACES, Face.values());
    }

    private final DashStyle style;
    private final MyDashEditor.ParkCheck current;
    private final Frame frame;
    private final int index;
    private final ScrollView scroll;
    private final LinearLayout controls, modes;
    private final TextView summary, note, modeHeading;
    private final Button reading, face, back, label, marker;
    private final Button[] modeButtons = new Button[MODES.length];
    private final Button[] digitButtons = new Button[DIGITS.length];
    private final Button[] accentButtons = new Button[ACCENTS.length];
    final MyDashView preview;
    private MyDashLayout working;

    MyDashEditPanel(Context context, DashStyle style, DashboardUnits units, MyDashLayout base, int index,
                    MyDashEditor.ParkCheck current, Frame frame) {
        super(context);
        this.style = style;
        this.index = index;
        this.current = current;
        this.frame = frame;
        working = base;
        setPadding(0, style.dp(6), 0, 0);
        // Only options scroll: the chosen gauge, Cancel and Apply remain visible on a short radio.
        LinearLayout sample = style.column();
        summary = style.title("", 17);
        summary.setGravity(Gravity.CENTER);
        style.below(sample, summary, 2, -2);
        preview = new MyDashView(context, style, units, MyDashLayout.EMPTY, MyDashView.Surface.EDITOR);
        style.fill(sample, preview);
        note = style.label("", 14, style.theme.dim);
        note.setGravity(Gravity.CENTER);
        note.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        style.below(sample, note, 2, -2);
        style.share(this, sample, 2, 0, -1);

        LinearLayout options = style.column();
        back = button("‹ Back to gauge settings", this::overview);
        back.setVisibility(GONE);
        style.below(options, back, 0, -2);
        scroll = new ScrollView(context);
        scroll.setScrollBarStyle(SCROLLBARS_OUTSIDE_INSET);
        style.fill(options, scroll);
        style.share(this, options, 3, 12, -1);
        controls = style.column();
        scroll.addView(controls);
        LinearLayout source = row(0);
        reading = option(source, "", this::readings);
        face = option(source, "", this::styles);
        modeHeading = heading("Value shown");
        modes = row(3);
        for (Mode value : MODES) {
            modeButtons[value.ordinal()] = option(modes, value.label, () -> {
                Tile t = tile();
                configure(t.gauge, t.face, value, t.digits, t.accent, t.label, t.marker);
            });
        }
        heading("Number size");
        LinearLayout sizes = row(3);
        for (Digits value : DIGITS) {
            digitButtons[value.ordinal()] = option(sizes, value.label, () -> {
                Tile t = tile();
                configure(t.gauge, t.face, t.mode, value, t.accent, t.label, t.marker);
            });
        }
        heading("Accent color");
        LinearLayout colors = row(3);
        for (Accent value : ACCENTS) {
            accentButtons[value.ordinal()] = option(colors, value.label, () -> {
                Tile t = tile();
                configure(t.gauge, t.face, t.mode, t.digits, value, t.label, t.marker);
            });
        }
        LinearLayout flags = row(9);
        label = option(flags, "", () -> {
            Tile t = tile();
            configure(t.gauge, t.face, t.mode, t.digits, t.accent, !t.label, t.marker);
        });
        marker = option(flags, "", () -> {
            Tile t = tile();
            configure(t.gauge, t.face, t.mode, t.digits, t.accent, t.label, !t.marker);
        });
        heading("Tile size · nearby gauges may adjust");
        LinearLayout bounds = row(3);
        option(bounds, "Narrower", () -> resize(-1, 0));
        option(bounds, "Wider", () -> resize(1, 0));
        option(bounds, "Shorter", () -> resize(0, -1));
        option(bounds, "Taller", () -> resize(0, 1));
        style.below(controls, style.label("Move, swap or split gauges with the controls below the grid.",
                14, style.theme.dim), 7, -2);
        refresh();
    }

    MyDashLayout layout() { return working; }
    private Tile tile() { return working.tileAt(index); }

    private TextView heading(String caption) {
        TextView title = style.title(caption, 15);
        style.below(controls, title, 8, -2);
        return title;
    }

    private LinearLayout row(int gap) {
        LinearLayout row = style.row();
        style.below(controls, row, gap, -2);
        return row;
    }

    private Button button(String text, Runnable run) {
        Button button = style.button(text, v -> {
            if (v.isEnabled() && v.isShown() && current.allowed()) run.run();
        });
        button.setPadding(style.dp(4), 0, style.dp(4), 0);
        return button;
    }

    private Button option(LinearLayout row, String text, Runnable run) {
        Button b = button(text, run);
        style.share(row, b, 1, row.getChildCount() == 0 ? 0 : 4, -2);
        return b;
    }

    private void mark(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? style.theme.accent : style.theme.text);
    }

    boolean choosing() { return scroll.getChildAt(0) != controls; }

    void overview() { page(controls); }

    private void page(LinearLayout next) {
        scroll.removeAllViews();
        scroll.addView(next);
        scroll.scrollTo(0, 0);
        back.setVisibility(next == controls ? GONE : VISIBLE);
    }

    private void readings() {
        LinearLayout list = style.column();
        for (boolean saved : new boolean[]{false, true}) {
            style.below(list, style.title(saved ? "Saved runs" : "Live readings", 16), 6, -2);
            LinearLayout row = null;
            for (Gauge g : Gauge.values()) {
                if (g.saved() != saved) continue;
                if (row == null || row.getChildCount() == 2) {
                    row = style.row();
                    row.setWeightSum(2);
                    style.below(list, row, 4, -2);
                }
                Button item = option(row, g.label, () -> {
                    Tile t = tile();
                    Face compatible = t.face.supports(g) ? t.face : Face.DIGITAL;
                    configure(g, compatible, t.mode, t.digits, t.accent, t.label, t.marker);
                    overview();
                });
                mark(item, tile().gauge == g);
            }
        }
        page(list);
    }

    private void styles() {
        page(faces(style, preview, working, index, tile().gauge, scroll.getWidth(), f -> {
            if (!current.allowed()) return;
            Tile t = tile();
            configure(t.gauge, f, t.mode, t.digits, t.accent, t.label, t.marker);
            overview();
        }));
    }

    private void resize(int dx, int dy) {
        Slot s = tile().slot;
        MyDashLayout next = working.smartResize(index, s.width + dx, s.height + dy);
        if (next == null) {
            note.setText("That size doesn’t fit. " + tile().face.label + " needs at least " + minimumSize(tile().face) + ".");
            return;
        }
        working = next;
        refresh();
    }

    private void configure(Gauge g, Face f, Mode mode, Digits digits, Accent accent, boolean label, boolean marker) {
        if (!MyDashLayout.supports(g, f, mode)) mode = Mode.LIVE;
        MyDashLayout next = working.configure(index, g, f, mode, digits, accent, label, marker);
        if (next == null) { note.setText("This combination isn’t available for this gauge."); return; }
        working = next;
        refresh();
    }

    private void refresh() {
        Tile t = tile();
        // Resolve Auto at the real slot size, not at the enlarged preview's dimensions.
        Face rendered = t.effectiveFace();
        MyDashLayout sample = MyDashLayout.EMPTY.add(t.gauge, rendered, 0, 0, MyDashLayout.COLUMNS, MyDashLayout.ROWS);
        if (sample != null) sample = sample.configure(0, t.gauge, rendered, t.mode, t.digits, t.accent, t.label, t.marker);
        preview.setDraft(sample == null ? working : sample, -1);
        preview.show(frame.current());
        summary.setText(t.gauge.label + " · " + rendered.label + " · " + t.slot.width + " × " + t.slot.height);
        reading.setText("Reading: " + t.gauge.label);
        face.setText("Style: " + t.face.label);
        boolean numeric = t.gauge.numeric() && t.face != Face.STEERING_ROAD;
        modeHeading.setVisibility(numeric ? VISIBLE : GONE);
        modes.setVisibility(numeric ? VISIBLE : GONE);
        for (Mode value : MODES) {
            Button b = modeButtons[value.ordinal()];
            boolean enabled = MyDashLayout.supports(t.gauge, t.face, value);
            b.setEnabled(enabled);
            b.setAlpha(enabled ? 1f : .55f);
            mark(b, t.mode == value);
        }
        for (Digits value : DIGITS) mark(digitButtons[value.ordinal()], t.digits == value);
        for (Accent value : ACCENTS) mark(accentButtons[value.ordinal()], t.accent == value);
        label.setVisibility(t.canToggleLabel() ? VISIBLE : GONE);
        label.setText(t.label ? "Label: On" : "Label: Off");
        mark(label, t.label);
        marker.setVisibility(t.canToggleMarker() ? VISIBLE : GONE);
        marker.setText(t.marker ? "Peak marker: On" : "Peak marker: Off");
        mark(marker, t.marker);
        note.setText(hint(t));
    }

    private String hint(Tile t) {
        if (t.gauge.saved()) return "Saved runs only. A dash means no matching result.";
        if (t.gauge == Gauge.DCT) return "DCT selector or target. For 6MT, enable the tentative display under RPM & Shift. Not measured engagement.";
        if (t.mode == Mode.PEAK || t.mode == Mode.BOTH) return "Peak is the highest reading this session.";
        if (t.mode == Mode.RANGE) return "Current value with this session’s low and high.";
        if (t.face == Face.AUTO) return "Auto changes style as you resize this tile.";
        return "Live preview · A dash means no reading is available.";
    }

    /** The gallery shows illustrations, never substituted values on a dashboard or preview. */
    static LinearLayout faces(DashStyle style, MyDashView canvas, MyDashLayout base, int index,
                              Gauge gauge, int width, PickFace pick) {
        int columns = Math.max(2, Math.min(6, width / style.dp(135)));
        LinearLayout list = style.column();
        Tile tile = index < 0 ? null : base.tileAt(index);
        for (boolean available : new boolean[]{true, false}) {
            LinearLayout row = null;
            for (Face f : FACES) {
                if (!f.supports(gauge)) continue;
                boolean fits = tile == null ? base.findSpace(f) != null : f.acceptsSpan(tile.slot.width, tile.slot.height);
                if (fits != available) continue;
                if (row == null) style.below(list, style.label(available ? "Style illustrations · minimum size" : "Needs more space",
                        14, style.theme.dim), 7, -2);
                if (row == null || row.getChildCount() == columns) {
                    row = style.row();
                    row.setWeightSum(columns);
                    style.below(list, row, 5, -2);
                }
                boolean selected = tile != null && tile.face == f;
                LinearLayout card = style.column();
                style.action(card, v -> { if (fits && v.isShown()) pick.pick(f); });
                card.setSelected(selected);
                card.setEnabled(fits);
                card.setFocusable(fits);
                card.setPadding(style.dp(4), style.dp(3), style.dp(4), style.dp(3));
                View icon = canvas.faceIcon(f);
                if (!fits) icon.setAlpha(.4f);
                style.below(card, icon, 0, 34);
                TextView title = style.title(f.label, 15);
                title.setGravity(Gravity.CENTER);
                style.below(card, title, 2, -2);
                String size = f.minColumns + " × " + f.minRows;
                TextView detail = style.label(!fits ? "Needs " + size : selected ? "Selected" : size, 13, style.theme.dim);
                detail.setGravity(Gravity.CENTER);
                style.below(card, detail, 1, -2);
                card.setContentDescription(f.label + (fits ? ", " : ", needs ") + minimumSize(f));
                style.share(row, card, 1, row.getChildCount() == 0 ? 0 : 5, -2);
            }
        }
        return list;
    }

    static String minimumSize(Face face) {
        return face.minColumns + " columns × " + face.minRows + " rows";
    }
}

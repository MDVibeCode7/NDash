// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Palette only: keep the framework's Holo layout, controls and listeners. */
final class ThemeControls {
    private ThemeControls() {}

    static void dialog(AlertDialog dialog, DashStyle style) {
        View root = dialog.findViewById(android.R.id.content);
        if (root != null) color(root, style.theme);
        ListView list = dialog.getListView();
        if (list != null) choices(list, style.theme);
    }

    private static void color(View view, DashboardPalette p) {
        if (view instanceof EditText) {
            EditText input = (EditText) view;
            input.setTextColor(p.text);
            input.setHintTextColor(p.dim);
            input.setHighlightColor(p.accent & 0x40ffffff);
            tint(input.getBackground(), p.accent);
            return;
        }
        if (view instanceof ListView) return;
        // Match the framework resource package, not private Holo IDs or app titles.
        if ((view.getId() >>> 24) == (android.R.id.content >>> 24)) {
            if (view instanceof Button) {
                ((Button) view).setTextColor(new ColorStateList(
                        new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{p.dim, p.accent}));
                tint(view.getBackground(), p.accent);
            } else if (view instanceof TextView) {
                ((TextView) view).setTextColor(view.getId() == android.R.id.message ? p.text : p.accent);
            } else if (view instanceof ViewGroup) {
                tint(view.getBackground(), p.panel);
                if (view instanceof LinearLayout) tint(((LinearLayout) view).getDividerDrawable(), p.border);
            } else if (view.getClass() == View.class) {
                tint(view.getBackground(), p.accent);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); ++i) color(group.getChildAt(i), p);
        }
    }

    private static void choices(ListView list, DashboardPalette p) {
        tint(list.getBackground(), p.panel);
        tint(list.getDivider(), p.border);
        tint(list.getSelector(), p.accent);
        ColorStateList ink = new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}},
                new int[]{p.dim, p.accent, p.text});
        // Holo creates more rows as needed. Keep its adapter and selection intact;
        // the drawable and text states follow each checked row through recycling.
        ViewGroup.OnHierarchyChangeListener rows = new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View row) {
                View label = row instanceof TextView ? row : row.findViewById(android.R.id.text1);
                if (label instanceof TextView) ((TextView) label).setTextColor(ink);
                if (label instanceof CheckedTextView) tint(((CheckedTextView) label).getCheckMarkDrawable(), p.accent);
            }
            @Override public void onChildViewRemoved(View parent, View row) {}
        };
        list.setOnHierarchyChangeListener(rows);
        for (int i = 0; i < list.getChildCount(); ++i) rows.onChildViewAdded(list, list.getChildAt(i));
    }

    private static void tint(Drawable d, int color) {
        if (d != null) d.mutate().setColorFilter(color, PorterDuff.Mode.SRC_IN);
    }

    static void slider(SeekBar slider, DashStyle style) {
        DashboardPalette p = style.theme;
        LayerDrawable track = new LayerDrawable(new Drawable[]{
                line(p.dim, style.dp(2)),
                new ClipDrawable(line(p.accent, style.dp(4)), Gravity.LEFT, ClipDrawable.HORIZONTAL)});
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        slider.setProgressDrawable(track);

        StateListDrawable thumb = new StateListDrawable();
        thumb.addState(new int[]{-android.R.attr.state_enabled}, knob(style, p.dim));
        thumb.addState(new int[]{android.R.attr.state_pressed}, knob(style, p.text));
        thumb.addState(new int[]{android.R.attr.state_focused}, knob(style, p.text));
        thumb.addState(new int[0], knob(style, p.accent));
        slider.setThumb(thumb);
    }

    private static GradientDrawable line(int color, int thickness) {
        GradientDrawable line = new GradientDrawable();
        line.setShape(GradientDrawable.LINE);
        line.setStroke(thickness, color);
        return line;
    }

    private static GradientDrawable knob(DashStyle style, int color) {
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setSize(style.dp(22), style.dp(22));
        knob.setStroke(style.dp(2), style.theme.panel);
        knob.setColor(color);
        return knob;
    }
}

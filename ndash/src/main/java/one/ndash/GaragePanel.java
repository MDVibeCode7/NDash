// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import one.ndash.GarageProfiles.Profile;
import one.ndash.GarageProfiles.Setup;

/** Native Garage controls intended for the Settings page's existing ScrollView. */
final class GaragePanel extends LinearLayout {
    interface Actions {
        boolean ready();
        Setup current();
        void changed(GarageProfiles data);
        void use(Setup setup);
    }

    private final DashStyle style;
    private final Actions actions;
    private final Button save, street, track;
    private final TextView count;
    private final LinearLayout list;
    private GarageProfiles profiles;
    private AlertDialog dialog;
    private boolean moving, assigning;

    GaragePanel(Context context, DashStyle style, GarageProfiles profiles, boolean moving, Actions actions) {
        super(context);
        this.style = style;
        this.profiles = profiles;
        this.moving = moving;
        this.actions = actions;
        setOrientation(VERTICAL);

        style.below(this, caption("Profiles save colors, dashboard gauges, display redline and Shift Lab. Instrument designs are shared. "
                + "Drive logs, run history and units do not change."), 0, -2);
        style.below(this, caption("My Dash uses one shared canvas. Park to create or manage profiles."), 4, -2);
        save = style.button("Save current setup", view -> { if (ready(view)) editName(null); });
        style.below(this, save, 8, -2);

        LinearLayout bindings = style.panel(9);
        style.below(bindings, style.title("LOAD ON TAB ENTRY", 17), 0, -2);
        style.below(bindings, caption("Choose an optional profile for Street or Track. These are NDash tabs, not car modes."), 3, -2);
        street = style.button("", view -> { if (ready(view)) chooseBinding(false); });
        track = style.button("", view -> { if (ready(view)) chooseBinding(true); });
        if (getResources().getConfiguration().screenWidthDp < 600) {
            style.below(bindings, street, 6, -2);
            style.below(bindings, track, 5, -2);
        } else {
            LinearLayout row = style.row();
            style.share(row, street, 1, 0, -2);
            style.share(row, track, 1, 6, -2);
            style.below(bindings, row, 6, -2);
        }
        style.below(this, bindings, 9, -2);

        count = style.title("", 17);
        style.below(this, count, 12, -2);
        list = style.column();
        style.below(this, list, 4, -2);
        refresh();
    }

    private TextView caption(String message) { return style.label(message, 15, style.theme.dim); }

    // Only loading an existing setup and choosing tab assignments stay available in motion.
    void setMoving(boolean next) {
        if (moving == next) return;
        moving = next;
        if (moving && !assigning) dismiss();
        refresh();
    }

    private void refresh() {
        List<Profile> entries = profiles.profiles();
        count.setText("SAVED PROFILES · " + entries.size() + " / " + GarageProfiles.MAX_PROFILES);
        setEnabled(save, !moving && entries.size() < GarageProfiles.MAX_PROFILES);
        updateTabButton(street, false, !entries.isEmpty());
        updateTabButton(track, true, !entries.isEmpty());
        list.removeAllViews();
        if (entries.isEmpty()) style.below(list, caption("No saved profiles yet."), 2, -2);
        for (Profile profile : entries) style.below(list, profileCard(profile), 5, -2);
    }

    private void setEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setTextColor(enabled ? style.theme.text : style.theme.dim);
    }

    private void updateTabButton(Button button, boolean isTrack, boolean hasProfiles) {
        String name = profiles.assignedName(isTrack);
        button.setText(tabName(isTrack) + ": " + (name == null ? "Unassigned" : "“" + name + "”"));
        button.setSelected(name != null);
        setEnabled(button, hasProfiles);
    }

    private boolean ready(android.view.View view) {
        return view.isEnabled() && view.isAttachedToWindow() && actions.ready();
    }

    private boolean owns(android.content.DialogInterface window) {
        return dialog != null && window == dialog && dialog.isShowing() && isAttachedToWindow() && actions.ready();
    }

    private LinearLayout profileCard(Profile profile) {
        LinearLayout card = style.panel(9);
        style.below(card, style.title(profile.name, 18), 0, -2);
        Setup setup = profile.setup;
        String look = setup.customActive ? "Custom Look · " + setup.customLook.preset.title : setup.theme.title;
        style.below(card, caption(look + " · " + setup.redline + " RPM redline"), 3, -2);
        LinearLayout row = style.row();
        Button load = style.button("Load now", view -> {
            // A list refresh retires individual cards without replacing this panel.
            if (card.getParent() != list || !ready(view)) return;
            dismiss();
            actions.use(profile.setup);
        });
        load.setContentDescription("Load " + profile.name + " now");
        Button manage = style.button("Manage", view -> {
            if (card.getParent() == list && ready(view)) manage(profile);
        });
        setEnabled(manage, !moving);
        manage.setContentDescription("Manage " + profile.name);
        style.share(row, load, 1, 0, -2);
        style.share(row, manage, 1, 6, -2);
        style.below(card, row, 5, -2);
        return card;
    }

    private static String tabName(boolean track) { return track ? "Track" : "Street"; }

    private void chooseBinding(boolean isTrack) {
        List<Profile> entries = profiles.profiles();
        String current = profiles.assignedName(isTrack);
        String[] choices = new String[entries.size() + 1];
        choices[0] = "No profile (clear assignment)";
        int checked = 0;
        for (int i = 0; i < entries.size(); i++) {
            String name = entries.get(i).name;
            choices[i + 1] = "Profile: " + name;
            if (name.equals(current)) checked = i + 1;
        }
        show(builder().setTitle(tabName(isTrack) + " tab setup").setSingleChoiceItems(choices, checked, (window, item) -> {
            if (!owns(window)) return;
            dismiss();
            change(profiles.assign(isTrack, item == 0 ? null : entries.get(item - 1).name));
        }).setNegativeButton("Cancel", null).create());
        assigning = true;
    }

    private void manage(Profile profile) {
        if (moving) return;
        String[] choices = {"Update from current setup", "Rename", "Remove profile"};
        show(builder().setTitle(profile.name).setItems(choices, (window, item) -> {
            if (!owns(window)) return;
            dismiss();
            if (item == 0) {
                confirm("Update profile?", "Replace the saved setup for “" + profile.name + "” with the current settings. "
                        + "Its tab assignments stay in place.", "Update", () -> {
                    change(profiles.replace(profile.name, profile.name, actions.current()));
                    Toast.makeText(getContext(), "Profile updated", Toast.LENGTH_SHORT).show();
                });
            } else if (item == 1) {
                editName(profile);
            } else if (item == 2) {
                confirm("Remove profile?", "Remove “" + profile.name + "” and clear any of its tab assignments. "
                        + "This does not change the current setup.", "Remove", () -> change(profiles.remove(profile.name)));
            }
        }).setNegativeButton("Cancel", null).create());
    }

    private void editName(Profile profile) {
        if (moving) return;
        boolean creating = profile == null;
        AlertDialog.Builder builder = builder();
        EditText input = new EditText(builder.getContext());
        input.setHint("Profile name");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(GarageProfiles.MAX_NAME_LENGTH)});
        if (!creating) {
            input.setText(profile.name);
            input.selectAll();
        }
        LinearLayout field = new LinearLayout(builder.getContext());
        field.setPadding(style.dp(18), style.dp(6), style.dp(18), style.dp(3));
        field.addView(input, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog name = builder.setTitle(creating ? "Save current setup" : "Rename profile")
                .setView(field).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        name.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        show(name);
        input.requestFocus();
        Button commit = name.getButton(AlertDialog.BUTTON_POSITIVE);
        commit.setOnClickListener(view -> {
            if (!owns(name)) return;
            GarageProfiles next;
            String typed = input.getText().toString();
            try {
                next = creating ? profiles.add(typed, actions.current()) : profiles.replace(profile.name, typed, profile.setup);
            } catch (IllegalArgumentException invalid) {
                input.requestFocus();
                input.setError(invalid.getMessage());
                return;
            }
            dismiss();
            change(next);
        });
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            commit.performClick();
            return true;
        });
    }

    private void confirm(String title, String message, String label, Runnable action) {
        show(builder().setTitle(title).setMessage(message).setNegativeButton("Cancel", null)
                .setPositiveButton(label, (window, which) -> {
                    if (!owns(window)) return;
                    dismiss();
                    action.run();
                }).create());
    }

    private void change(GarageProfiles next) {
        if (next == profiles) return;
        profiles = next;
        refresh();
        actions.changed(next);
    }

    private AlertDialog.Builder builder() {
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        return new AlertDialog.Builder(new ContextThemeWrapper(getContext(), theme));
    }

    private void show(AlertDialog next) {
        dismiss();
        dialog = next;
        next.setOnDismissListener(window -> {
            if (dialog == window) { dialog = null; assigning = false; }
        });
        next.show();
        ThemeControls.dialog(next, style);
    }

    void dismiss() {
        AlertDialog open = dialog;
        dialog = null;
        assigning = false;
        if (open != null) open.dismiss();
    }

    @Override protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }
}
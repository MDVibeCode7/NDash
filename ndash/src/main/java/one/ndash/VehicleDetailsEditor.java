// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

/** Optional V10 owner notes. Draft text lives only in this dialog; no dashboard backup or consent keys. */
final class VehicleDetailsEditor {
    interface Guard { boolean current(); }

    final ScrollView view;
    private final DashStyle style;
    private final EditText year, make, model, engine;
    private final Spinner transmission;
    private View dropDownList;
    private Guard guard;

    static VehicleProfile load(SharedPreferences prefs) {
        try {
            return new VehicleProfile(prefs.getString("year", ""), prefs.getString("make", ""),
                    prefs.getString("model", ""), prefs.getString("transmission", ""), prefs.getString("engine", ""));
        } catch (IllegalArgumentException | ClassCastException invalid) {
            return VehicleProfile.EMPTY;
        }
    }

    VehicleDetailsEditor(Context context, DashStyle style, VehicleProfile saved) {
        this.style = style;
        view = new ScrollView(context);
        view.setFocusableInTouchMode(true);
        LinearLayout content = style.panel(12);
        view.addView(content);
        style.below(content, style.label("All fields are optional. Saved on this radio for new reports only. "
                + "Do not enter a VIN, plate or personal details.", 15, style.theme.dim), 0, -2);
        LinearLayout split = style.row(), yearCell = style.column(), makeCell = style.column();
        split.setBaselineAligned(false);
        style.share(split, yearCell, 1, 0, -2);
        style.share(split, makeCell, 2, 8, -2);
        style.below(content, split, 4, -2);
        year = field(yearCell, "Model year", "e.g. 2021", saved.year, true);
        make = field(makeCell, "Make", "e.g. Hyundai", saved.make, false);
        model = field(content, "Model / trim", "e.g. Veloster N", saved.model, false);
        transmission = new Spinner(context, Spinner.MODE_DROPDOWN) {
            @Override public boolean performClick() { return canChangeDraft() && super.performClick(); }
            @Override public void setSelection(int position) {
                if (canChangeDraft()) super.setSelection(position);
            }
            @Override public void setSelection(int position, boolean animate) {
                if (canChangeDraft()) super.setSelection(position, animate);
            }
        };
        transmission.setId(View.generateViewId());
        transmission.setSaveEnabled(false);
        transmission.setMinimumHeight(style.dp(44));
        ArrayAdapter<VehicleProfile.Transmission> choices = new ArrayAdapter<VehicleProfile.Transmission>(context,
                android.R.layout.simple_spinner_item, VehicleProfile.Transmission.values()) {
            @Override public View getDropDownView(int position, View recycled, ViewGroup parent) {
                // Spinner also measures rows against itself. Only the selectable list can own a window.
                if (parent instanceof ListView) dropDownList = parent;
                return super.getDropDownView(position, recycled, parent);
            }
        };
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        transmission.setAdapter(choices);
        transmission.setSelection(saved.transmission.ordinal());
        add(content, "Transmission (description only)", transmission);
        engine = field(content, "Engine", "e.g. 2.0T", saved.engine, false);
        view.requestFocus();
    }

    // Populate the initial values before binding. A queued IME edit or selection can beat the timer.
    void bind(Guard guard) { this.guard = guard; }
    private boolean canChangeDraft() { return guard == null || guard.current(); }

    // The list can already have a separate window parent before its first layout/attach callback.
    View dropDownRoot() {
        if (dropDownList == null || !dropDownList.isShown()) return null;
        View root = dropDownList.getRootView();
        return root != view.getRootView() && root.getParent() != null ? root : null;
    }

    private EditText field(LinearLayout parent, String name, String hint, String initial, boolean numeric) {
        EditText input = new EditText(view.getContext());
        input.setId(View.generateViewId());
        input.setSaveEnabled(false);
        input.setTextSize(16);
        input.setMinHeight(style.dp(44));
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(numeric ? 4 : VehicleProfile.MAX_LABEL),
                (src, start, end, dest, from, to) -> canChangeDraft() ? null : dest.subSequence(from, to)});
        input.setText(initial);
        add(parent, name, input);
        return input;
    }

    private void add(LinearLayout parent, String name, View input) {
        TextView caption = style.title(name, 14);
        caption.setLabelFor(input.getId());
        style.below(parent, caption, 5, -2);
        style.below(parent, input, 2, -2);
    }

    void clear() {
        year.setText(""); make.setText(""); model.setText(""); engine.setText("");
        transmission.setSelection(0);
    }

    void save(SharedPreferences prefs) {
        VehicleProfile.Transmission selected = (VehicleProfile.Transmission)transmission.getSelectedItem();
        VehicleProfile next = new VehicleProfile(year.getText().toString(), make.getText().toString(),
                model.getText().toString(), selected.id, engine.getText().toString());
        // Save each value separately: older Android XML writers can indent multiline strings.
        SharedPreferences.Editor settings = prefs.edit().clear();
        if (!next.isEmpty()) settings.putString("year", next.year).putString("make", next.make).putString("model", next.model)
                .putString("transmission", next.transmission.id).putString("engine", next.engine);
        if (guard.current()) settings.apply();
    }
}

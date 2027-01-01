// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;

/** A new target stays a draft until an actual reading is received and the user taps Apply. */
final class AdapterPanel {
    interface Actions {
        boolean current(AdapterPanel panel);
        void apply(ObdTarget target);
    }
    private final Actions actions;
    private final ObdSession session;
    private DashStyle s;
    private final LinearLayout wifi, bluetooth, devices;
    private final Button wifiTab, btTab, testButton, apply, paired;
    private final EditText ip, port;
    private final TextView status, device, tip, note;
    private final ObdGrid grid;
    private String selected;
    private ObdTarget tested;
    private boolean classic;
    private int request;

    AdapterPanel(LinearLayout body, DashStyle s, DashboardUnits units, ObdTarget initial, ObdSession session, Actions actions) {
        this.s = s; this.session = session; this.actions = actions;
        LinearLayout tabs = s.row();
        wifiTab = button("Wi-Fi", v -> transport(false));
        btTab = button("Bluetooth Classic", v -> transport(true));
        s.share(tabs, wifiTab, 1, 0, -2); s.share(tabs, btTab, 1, 6, -2);
        s.below(body, tabs, 0, -2);
        tip = s.label("", s.compact ? 13 : 16, s.theme.dim);
        s.below(body, tip, 6, -2);
        wifi = s.row();
        boolean hasWifi = initial != null && !initial.classic;
        ip = field(body.getContext(), "Adapter IP", hasWifi ? initial.address : "", true);
        port = field(body.getContext(), "Port", hasWifi ? Integer.toString(initial.port) : "", false);
        s.share(wifi, ip, 3, 0, 48); s.share(wifi, port, 1, 6, 48);
        s.below(body, wifi, 6, -2);
        bluetooth = s.column();
        LinearLayout pick = s.row();
        selected = initial != null && initial.classic ? initial.address : null;
        paired = button("Show paired devices", v -> listPaired());
        device = s.label(selected == null ? "No adapter selected" : selected, 15, s.theme.text);
        s.share(pick, device, 1, 0, -2); s.beside(pick, paired, 4);
        s.below(bluetooth, pick, 0, -2);
        devices = s.column(); s.below(bluetooth, devices, 0, -2);
        s.below(body, bluetooth, 6, -2);
        LinearLayout buttons = s.row();
        testButton = button("Test connection", v -> test());
        s.share(buttons, testButton, 1, 0, -2);
        apply = button("Apply source", v -> {
            if (actions.current(this) && tested != null && session.latest().liveCount(SystemClock.elapsedRealtime()) > 0)
                actions.apply(tested);
        });
        s.share(buttons, apply, 1, 6, -2);
        s.below(body, buttons, 7, -2);
        status = s.label("", s.compact ? 14 : 17, s.theme.text);
        status.setContentDescription("Connection status");
        s.below(body, status, 6, -2);
        grid = new ObdGrid(body, s, units, status);
        note = s.label("Set up while parked. Test for up to one minute. Apply saves this adapter on this radio only.",
                s.compact ? 13 : 15, s.theme.dim);
        s.below(body, note, 8, -2);
        show(selected != null);
    }

    private Button button(String title, View.OnClickListener click) {
        Button b = s.button(title, click); b.setContentDescription(title); return b;
    }

    private EditText field(Context context, String label, String value, boolean host) {
        EditText edit = new EditText(context);
        edit.setInputType(host ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI : InputType.TYPE_CLASS_NUMBER);
        edit.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
                | (host ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE));
        edit.setSingleLine(true); edit.setSelectAllOnFocus(true); edit.setSaveEnabled(false);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(host ? 32 : 10)});
        edit.setHint(label); edit.setContentDescription(label); edit.setText(value);
        edit.setTextColor(s.theme.text); edit.setTextSize(17); edit.setHintTextColor(s.theme.dim);
        edit.setGravity(Gravity.CENTER_VERTICAL); edit.setPadding(s.dp(10), 0, s.dp(10), 0);
        edit.setBackground(s.box(s.theme.panel, s.theme.border));
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence t, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable ignored) {
                if (actions.current(AdapterPanel.this)) reset("Test this address before applying.");
            }
        });
        return edit;
    }

    // Do not recreate fields, stop a running test, or change the tested target on a display restore.
    void restyle(DashStyle next) {
        s = next;
        for (Button b : new Button[]{wifiTab, btTab, testButton, apply, paired}) s.buttonColors(b);
        for (int i = 0; i < devices.getChildCount(); i++) s.buttonColors((Button)devices.getChildAt(i));
        for (EditText field : new EditText[]{ip, port}) {
            field.setTextColor(s.theme.text);
            field.setHintTextColor(s.theme.dim);
            field.setBackground(s.box(s.theme.panel, s.theme.border));
        }
        tip.setTextColor(s.theme.dim);
        note.setTextColor(s.theme.dim);
        device.setTextColor(s.theme.text);
        grid.restyle(s, SystemClock.elapsedRealtime());
    }

    private void show(boolean useClassic) {
        classic = useClassic;
        wifiTab.setSelected(!classic); btTab.setSelected(classic);
        wifi.setVisibility(classic ? View.GONE : View.VISIBLE);
        bluetooth.setVisibility(classic ? View.VISIBLE : View.GONE);
        tip.setText(classic ? "Pair an ELM327 serial adapter in the radio first. BLE is not supported."
                : "Join your ELM327 adapter’s Wi-Fi first. Enter its private IPv4 address and TCP port.");
        ready(false);
        status.setText("Only readings returned by the car will appear as live.");
    }

    private void transport(boolean next) {
        if (!actions.current(this) || classic == next) return;
        hideKeyboard(); reset(""); show(next);
    }

    private void hideKeyboard() {
        InputMethodManager ime = (InputMethodManager)ip.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) ime.hideSoftInputFromWindow(ip.getWindowToken(), 0);
        ip.clearFocus(); port.clearFocus();
    }

    private void ready(boolean enabled) {
        apply.setEnabled(enabled); apply.setAlpha(enabled ? 1f : .52f);
    }

    void reset(String message) {
        request++; tested = null; session.stop(); grid.clear(); ready(false);
        paired.setEnabled(true); devices.removeAllViews(); status.setText(message);
    }

    private void listPaired() {
        if (!actions.current(this) || !classic) return;
        reset("Checking paired devices…"); paired.setEnabled(false);
        int generation = request;
        boolean submitted = session.lookup(() -> {
            String[] list;
            try { list = ObdAndroid.paired(); }
            catch (IOException | RuntimeException denied) { list = null; }
            final String[] result = list;
            paired.post(() -> {
                if (!actions.current(this) || generation != request) return;
                paired.setEnabled(true);
                status.setText(result == null ? "Bluetooth serial access unavailable on this radio."
                        : result.length == 0 ? "No paired Classic devices found." : "Select your OBD adapter only.");
                if (result != null) for (String address : result) {
                    s.below(devices, button(address, v -> {
                        if (!actions.current(this) || generation != request) return;
                        selected = address; device.setText(address); reset("Test the selected adapter.");
                    }), 4, -2);
                }
            });
        });
        if (!submitted) { reset("Bluetooth is busy. Try again or use Wi-Fi."); return; }
        paired.postDelayed(() -> {
            if (generation == request && actions.current(this) && !paired.isEnabled()) reset("Bluetooth did not respond. Try again.");
        }, 5000);
    }

    private void test() {
        if (!actions.current(this)) return;
        hideKeyboard(); reset("Connecting to adapter…");
        if (classic) {
            tested = ObdTarget.classic(selected);
            if (tested == null) { status.setText("Select a paired adapter first."); return; }
        } else {
            int number = 0;
            try { number = Integer.parseInt(port.getText().toString()); }
            catch (NumberFormatException invalid) { /* invalid port stays zero */ }
            tested = ObdTarget.wifi(ip.getText().toString(), number);
            if (tested == null) { status.setText("Enter a private IPv4 address and a port from 1 to 65535."); return; }
        }
        session.start(tested, true);
    }

    void update(long now) {
        if (tested == null) return;
        ObdSample sample = session.latest();
        ready(sample.liveCount(now) > 0);
        grid.update(sample, now);
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Parked clipboard and USB sharing; preview is local and never changes settings without Apply. */
final class LookSharePanel extends LinearLayout {
    interface ParkCheck { boolean allowed(); }
    interface Apply { void use(DashPreset preset); }
    interface Usb {
        void save(LookSharePanel owner, DashPreset preset);
        void browse(LookSharePanel owner);
        void open(LookSharePanel owner, GearUsbExport.PresetSource source);
        void confirm(LookSharePanel owner, GearUsbExport.PresetSource source, DashPreset previewed);
    }

    /** UI-owned lease for one USB request. The worker reads only a published same-poll Park timestamp. */
    static final class UsbRequest implements GearUsbExport.SaveGuard {
        private volatile long parkedAt;
        private final boolean manualStopped;
        UsbRequest(long parkedAt) { this(parkedAt, false); }
        UsbRequest(long parkedAt, boolean manualStopped) { this.parkedAt = parkedAt; this.manualStopped = manualStopped; }
        void renew(long time) { if (parkedAt >= 0) parkedAt = time; }
        void cancel() { parkedAt = -1; }
        @Override public void check() throws GearUsbExport.Unavailable {
            long at = parkedAt, now = SystemClock.elapsedRealtime();
            boolean valid = manualStopped ? GearFeedback.manualTestStopped(0, at, now)
                    : at >= 0 && at <= now && now - at < ConfirmedDctSelector.DISPLAY_AGE_MS;
            if (!valid) throw new GearUsbExport.Unavailable(manualStopped
                    ? "Stopped speed no longer confirmed. USB transfer canceled."
                    : "Park signal unavailable. USB transfer canceled.");
        }
    }

    private final DashStyle style;
    private final DashboardUnits units;
    private final int redline;
    private final ParkCheck park;
    private final Apply apply;
    private final Usb usb;
    private final EditText input;
    private final LinearLayout preview;
    private final TextView status;
    private DashPreset candidate;
    private AlertDialog usbChooser;
    // A late USB result cannot restore the draft after any Park lapse, Back, or a manual edit.
    private UsbRequest usbRequest;

    LookSharePanel(Context context, DashStyle style, DashboardUnits units, int redline, String ownCode,
                   MyDashLayout ownCanvas, ParkCheck park, Apply apply, Usb usb) {
        super(context);
        this.style = style;
        this.units = units;
        this.redline = redline;
        this.park = park;
        this.apply = apply;
        this.usb = usb;
        setOrientation(VERTICAL);
        style.below(this, style.label("Codes include colors, standard tile choices and My Dash gauge faces and positions. Never logs, profiles, redline or shift RPM.",
                15, style.theme.dim), 0, -2);
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        style.below(this, style.button("Copy my look code", view -> {
            if (!park.allowed()) { statusText("Safely park with live stopped speed and factory Park to copy a code."); return; }
            if (clipboard == null) { statusText("Clipboard unavailable."); return; }
            clipboard.setPrimaryClip(ClipData.newPlainText("NDash look", ownCode));
            statusText("Look code copied. Nothing was uploaded.");
        }), 7, -2);
        input = new EditText(context);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LookCode.MAX_LENGTH)});
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        input.setMinLines(2);
        input.setMaxLines(3);
        input.setTextSize(14);
        input.setTextColor(style.theme.text);
        input.setHintTextColor(style.theme.dim);
        input.setHint("Paste a look code starting with NDL1");
        input.setContentDescription("Look code");
        input.setPadding(style.dp(8), style.dp(7), style.dp(8), style.dp(7));
        input.setBackground(style.box(style.theme.panel, style.theme.border));
        style.below(this, input, 7, -2);
        LinearLayout actions = style.row();
        style.share(actions, style.button("Paste code", view -> {
            if (!park.allowed()) { statusText("Safely park to paste a code."); return; }
            ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            if (text == null || text.length() > LookCode.MAX_LENGTH) { statusText("No supported look code in the clipboard."); return; }
            input.setText(text.toString());
            input.setSelection(input.length());
            statusText("Code pasted. Preview it before applying.");
        }), 1, 0, -2);
        style.share(actions, style.button("Preview look", view -> preview()), 1, 6, -2);
        style.below(this, actions, 7, -2);
        style.below(this, style.title("SHARE ON USB", 16), 10, -2);
        style.below(this, style.label("A look includes colors and layouts. My Dash only transfers the canvas. Use one storage-only USB stick.",
                14, style.theme.dim), 3, -2);
        LinearLayout transfer = style.row();
        style.share(transfer, style.button("Export look to USB", view -> {
            if (allowUsb()) usb.save(this, DashPreset.fromLook(ownCode));
        }), 1, 0, -2);
        style.share(transfer, style.button("Export My Dash to USB", view -> {
            if (allowUsb()) usb.save(this, DashPreset.fromCanvas(ownCanvas));
        }), 1, 6, -2);
        style.share(transfer, style.button("Import from USB", view -> {
            if (allowUsb()) usb.browse(this);
        }), 1, 6, -2);
        style.below(this, transfer, 5, -2);
        status = style.label("Preview and apply while safely parked.", 15, style.theme.dim);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        style.below(this, status, 7, -2);
        preview = style.column();
        style.below(this, preview, 7, -2);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                abandonUsb();
                clearPreview();
            }
            @Override public void afterTextChanged(Editable ignored) { }
        });
        setFocusableInTouchMode(true);
        requestFocus();
    }

    void statusText(String text) { status.setText(text); }

    private boolean allowUsb() {
        if (park.allowed()) return true;
        statusText("Safely park with live stopped speed and factory Park to share on USB.");
        return false;
    }

    UsbRequest beginUsb(String status, long parkedAt) {
        abandonUsb();
        clearPreview();
        usbRequest = new UsbRequest(parkedAt);
        statusText(status);
        return usbRequest;
    }

    /** Publish only the worker's Park lease here; defer any dialog/view cleanup to checkPark. */
    void updateUsbPark(long parkedAt) {
        if (usbRequest == null) return;
        if (parkedAt < 0) usbRequest.cancel();
        else usbRequest.renew(parkedAt);
    }

    boolean finishUsb(UsbRequest request) {
        if (usbRequest != request || !isAttachedToWindow()) return false;
        if (!park.allowed()) { checkPark(false); return false; }
        abandonUsb();
        return true;
    }

    void showUsbChoices(List<GearUsbExport.PresetSource> sources) {
        if (sources.isEmpty()) {
            statusText("No .ndashlook or .ndashdash preset found. Put a preset file at the USB root and retry.");
            return;
        }
        String[] labels = new String[sources.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = sources.get(i).name;
        int theme = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        usbChooser = new AlertDialog.Builder(new ContextThemeWrapper(getContext(), theme))
                .setTitle("Choose a USB preset")
                .setItems(labels, (window, which) -> {
                    if (usbChooser == null || usbChooser != window || !usbChooser.isShowing()) return;
                    closeUsbChooser();
                    if (allowUsb()) usb.open(this, sources.get(which));
                }).setNegativeButton("Cancel", null).create();
        usbChooser.setOnDismissListener(window -> { if (usbChooser == window) usbChooser = null; });
        usbChooser.show();
        ThemeControls.dialog(usbChooser, style);
        statusText("Choose a file to preview. Nothing has been applied.");
    }

    private void closeUsbChooser() {
        AlertDialog picker = usbChooser;
        usbChooser = null;
        if (picker != null) picker.dismiss();
    }

    private void abandonUsb() {
        if (usbRequest != null) usbRequest.cancel();
        usbRequest = null;
        closeUsbChooser();
    }

    @Override protected void onDetachedFromWindow() {
        abandonUsb();
        super.onDetachedFromWindow();
    }

    void checkPark(boolean allowed) {
        if (!allowed && (candidate != null || usbRequest != null || usbChooser != null)) {
            abandonUsb();
            clearPreview();
            statusText("Park signal unavailable. Look not applied.");
        }
        if (input.hasFocus() && !allowed) input.clearFocus();
        if (input.isEnabled() != allowed) input.setEnabled(allowed);
    }

    private void clearPreview() {
        candidate = null;
        preview.removeAllViews();
    }

    private void preview() {
        abandonUsb();
        clearPreview();
        if (!park.allowed()) { statusText("Safely park with live stopped speed and factory Park to preview a code."); return; }
        DashPreset preset = DashPreset.fromLook(input.getText().toString());
        if (preset == null) { statusText("Look code not recognized. Nothing changed."); return; }
        showPreview(preset, null);
    }

    void showPreview(DashPreset preset, GearUsbExport.PresetSource source) {
        clearPreview();
        if (!park.allowed()) return;
        candidate = preset;
        LookCode.Look look = preset.look;
        MyDashLayout canvas = preset.canvas;
        DashboardPalette colors = look == null ? style.theme : look.custom == null ? DashboardPalette.preset(look.theme) : look.custom.palette();
        DashStyle next = new DashStyle(getContext(), colors, redline);
        LinearLayout swatch = next.panel(12);
        swatch.setBackgroundColor(colors.background);
        next.below(swatch, next.title(look == null ? "MY DASH PREVIEW" : "LOOK PREVIEW · " + look.theme.title, 19), 0, -2);
        next.below(swatch, next.rule(colors.accent), 4, 3);
        LinearLayout card = next.panel(9);
        String scope = look == null ? "Replaces only the saved My Dash layout. Keeps your colors and Street tiles."
                : "Applies the colors and replaces the saved tile layouts.";
        next.below(card, next.label("My Dash gauges: " + canvas.size() + " · " + scope, 15, colors.text), 0, -2);
        next.below(swatch, card, 6, -2);
        next.below(preview, swatch, 0, -2);
        LinearLayout actions = style.row();
        style.share(actions, style.button("Cancel preview", view -> { clearPreview(); statusText("Look not applied."); }), 1, 0, -2);
        style.share(actions, style.button(look == null ? "Apply My Dash layout" : "Apply this look", view -> {
            if (!park.allowed()) checkPark(false);
            else if (candidate == preset) {
                if (source == null) apply.use(preset);
                else usb.confirm(this, source, preset);
            }
        }), 1, 6, -2);
        style.below(preview, actions, 7, -2);
        if (canvas.size() > 0) next.below(preview, new MyDashView(getContext(), next, units, canvas), 8, -2);
        statusText("Preview only. Your saved settings have not changed.");
        actions.post(() -> {
            if (candidate == preset && actions.isAttachedToWindow()) {
                actions.requestRectangleOnScreen(new android.graphics.Rect(0, 0, actions.getWidth(), actions.getHeight()));
            }
        });
    }
}

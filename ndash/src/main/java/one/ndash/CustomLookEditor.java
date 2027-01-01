// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import one.ndash.CustomLook.Channel;
import one.ndash.PerformanceTelemetry.Unit;

/** Local draft only. Preview uses the native tach, not the live vehicle feed. */
final class CustomLookEditor extends LinearLayout {
    private static final Channel[] CHANNELS = Channel.values();
    private static final String[] NAMES = {"Background", "Accent", "Panel"};
    private static final String[] COMPONENTS = {"Red", "Green", "Blue"};
    private static final int[] SWATCHES = {0x111720, 0x334960, 0x743d88, 0xeff2fa, 0xfb4e63, 0xffae43, 0x32e0ad, 0x77caff};
    private static final String[] SWATCH_NAMES = {"Ink", "Slate", "Violet", "Paper", "Rose", "Amber", "Mint", "Ice"};

    private final DashStyle controls;
    private final int redlineRpm;
    private final LinearLayout preview;
    private final TextView hex;
    private final Button base, inherit;
    private final Button[] channels = new Button[3];
    private final Button[] swatches = new Button[SWATCHES.length];
    private final SeekBar[] sliders = new SeekBar[3];
    private final TextView[] amounts = new TextView[3];
    private CustomLook draft;
    private Channel channel = Channel.ACCENT;
    private boolean updating, queued;
    private final Runnable redraw = () -> { queued = false; syncPreview(); };

    interface ChooseBase { void choose(CustomLookEditor editor); }

    CustomLookEditor(Context context, DashStyle style, boolean narrow, int redlineRpm, CustomLook initial, ChooseBase chooseBase) {
        super(context);
        controls = style;
        this.redlineRpm = redlineRpm;
        draft = initial;
        setOrientation(narrow ? VERTICAL : HORIZONTAL);
        LinearLayout left = controls.column();
        LinearLayout right = controls.panel(12);
        if (narrow) {
            controls.below(this, left, 0, -2);
            controls.below(this, right, 10, -2);
        } else {
            setBaselineAligned(false);
            controls.share(this, left, 4, 0, -2);
            controls.share(this, right, 6, 12, -2);
        }
        preview = controls.column();
        controls.below(left, preview, 0, -2);
        controls.below(left, controls.button("Reset colors", view -> { draft = CustomLook.defaults(draft.preset); refresh(); }), 6, -2);

        base = controls.button("", view -> chooseBase.choose(this));
        controls.below(right, base, 0, -2);
        LinearLayout tabBar = controls.row();
        for (int i = 0; i < CHANNELS.length; i++) {
            Channel selected = CHANNELS[i];
            channels[i] = controls.button(NAMES[i], view -> { channel = selected; refresh(); });
            controls.share(tabBar, channels[i], 1, i == 0 ? 0 : 5, -2);
        }
        controls.below(right, tabBar, 6, -2);
        hex = controls.label("", 15, controls.theme.text);
        controls.below(right, hex, 7, -2);
        int columns = narrow ? 4 : 8;
        for (int i = 0; i < swatches.length; i += columns) {
            LinearLayout row = controls.row();
            for (int j = i; j < i + columns; j++) {
                int color = SWATCHES[j];
                Button chip = controls.button(SWATCH_NAMES[j], view -> {
                    draft = draft.with(channel, color);
                    refresh();
                });
                chip.setPadding(0, 0, 0, 0);
                chip.setTextSize(14);
                chip.setContentDescription(SWATCH_NAMES[j] + " swatch #" + CustomLook.hex(color));
                swatches[j] = chip;
                controls.share(row, chip, 1, j == i ? 0 : 5, 48);
            }
            controls.below(right, row, 5, -2);
        }
        for (int i = 0; i < sliders.length; i++) {
            final int shift = (2 - i) * 8;
            LinearLayout row = controls.row();
            TextView component = controls.label(COMPONENTS[i], 15, controls.theme.text);
            component.setWidth(controls.dp(48));
            controls.beside(row, component, 0);
            SeekBar slider = new SeekBar(context);
            ThemeControls.slider(slider, controls);
            sliders[i] = slider;
            slider.setMax(255);
            slider.setKeyProgressIncrement(1);
            slider.setContentDescription(COMPONENTS[i] + " channel");
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    if (!fromUser || updating) return;
                    int initialColor = pickerColor();
                    int rgb = (initialColor & ~(255 << shift)) | (value << shift);
                    draft = draft.with(channel, rgb & CustomLook.RGB);
                    if (!queued) { queued = true; postOnAnimation(redraw); }
                }
                @Override public void onStartTrackingTouch(SeekBar bar) { }
                @Override public void onStopTrackingTouch(SeekBar bar) { refresh(); }
            });
            controls.share(row, slider, 1, 2, -1);
            amounts[i] = controls.number("", 15, controls.theme.dim);
            amounts[i].setWidth(controls.dp(36));
            controls.beside(row, amounts[i], 4);
            controls.below(right, row, 0, 42);
        }
        inherit = controls.button("", view -> { draft = draft.with(channel, CustomLook.AUTO); refresh(); });
        controls.below(right, inherit, 4, -2);
        refresh();
    }

    CustomLook look() { return draft; }
    void setBase(DashboardTheme preset) { draft = draft.withBase(preset); refresh(); }

    private int pickerColor() {
        // Editing the automatic panel starts from what's on screen, not the unaltered preset.
        return channel == Channel.PANEL && !draft.overridden(channel) ? draft.palette().panel : draft.requested(channel);
    }

    private void refresh() {
        if (queued) { removeCallbacks(redraw); queued = false; }
        syncPreview();
    }

    private void syncPreview() {
        DashboardPalette p = draft.palette();
        int chosen = pickerColor();
        int shown = channel == Channel.BACKGROUND ? p.background : channel == Channel.ACCENT ? p.accent : p.panel;
        base.setText("Reset defaults: " + draft.preset.title + "  ▾");
        String selected = "#" + CustomLook.hex(chosen);
        hex.setText(chosen == shown ? (channel == Channel.PANEL && !draft.overridden(channel) ? "Automatic panel · " : "Color · ") + selected
                : selected + "  ·  Display #" + CustomLook.hex(shown) + " for contrast");
        inherit.setText(channel == Channel.PANEL ? "Use automatic panel" : "Use preset color");
        updating = true;
        for (int i = 0; i < channels.length; i++) channels[i].setSelected(CHANNELS[i] == channel);
        for (int i = 0; i < sliders.length; i++) {
            int value = chosen >>> ((2 - i) * 8) & 255;
            if (sliders[i].getProgress() != value) sliders[i].setProgress(value);
            amounts[i].setText(String.valueOf(value));
        }
        updating = false;
        for (int i = 0; i < swatches.length; i++) {
            int color = 0xff000000 | SWATCHES[i];
            int ink = DashboardPalette.preferredText(color);
            swatches[i].setTextColor(ink);
            swatches[i].setBackground(controls.box(color, color == chosen ? ink : controls.theme.border));
            swatches[i].setSelected(color == chosen);
        }
        DashStyle sample = new DashStyle(getContext(), p, redlineRpm);
        preview.removeAllViews();
        preview.setPadding(sample.dp(12), sample.dp(10), sample.dp(12), sample.dp(10));
        preview.setBackground(sample.backdrop());
        sample.below(preview, sample.title("LIVE PREVIEW", 17), 0, -2);
        LinearLayout card = sample.panel(10);
        sample.below(preview, card, 6, -2);
        sample.below(card, sample.label("ENGINE · RPM", 16, p.accent), 0, -2);
        GaugeViews.Arc gauge = new GaugeViews.Arc(getContext(), sample, Unit.RPM, true);
        gauge.update(3400);
        sample.below(card, gauge, 3, 112);
        sample.below(preview, sample.label("Sample only · Back cancels unsaved edits", 14, p.dim), 6, -2);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(redraw);
        queued = false;
        super.onDetachedFromWindow();
    }
}

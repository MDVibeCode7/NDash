// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.ConfirmedDctSelector.Readout;

/** Render the real, detached native body once per selection. Nothing here observes or updates the live session. */
final class InstrumentPreview {
    enum Page { STREET("Street"), TRACK("Track"), MY_DASH("My Dash");
        final String label;
        Page(String label) { this.label = label; }
    }
    private static final Metric[] SAMPLE = {Metric.RPM, Metric.SPEED, Metric.BOOST, Metric.OIL_TEMP, Metric.COOLANT_TEMP,
            Metric.STEERING_ANGLE, Metric.PEDAL_INPUT, Metric.BRAKE_INPUT, Metric.POWER, Metric.TORQUE,
            Metric.G_LATERAL, Metric.G_LONGITUDINAL, Metric.BATTERY_CHARGE};
    private static final int NOW = 20000;
    private final Context context;
    private final DashboardUnits units;
    private final DashboardLayout home;
    private final MyDashLayout canvas;
    private final int redline, steeringDirection;
    private final ShiftLab lab;
    private final Frame sample;
    private final TemperatureSamples temperatures;
    private final Timeline.Peaks peaks = new Timeline.Peaks();
    private final PerformanceHistory history = new PerformanceHistory();
    private final MyDashData data, standardData;
    private final Timeline.Peaks cornerPeaks = new Timeline.Peaks();
    private final PerformanceHistory cornerHistory = new PerformanceHistory();
    final boolean example;

    InstrumentPreview(Context context, DashboardUnits units, DashboardLayout home, MyDashLayout layout,
                      int redline, ShiftLab lab, int steeringDirection) {
        this.context = context;
        this.units = units;
        this.home = home;
        this.redline = redline;
        this.lab = lab;
        this.steeringDirection = steeringDirection;
        example = layout.size() == 0;
        canvas = example ? MyDashLayout.preset(MyDashLayout.Preset.DAILY) : layout;
        data = new MyDashData(units);
        standardData = new MyDashData(units);
        for (int ms = 0; ms <= NOW; ms += PerformanceHistory.SAMPLE_INTERVAL_MS) {
            float x = ms / (float) NOW;
            float load = 1 - Math.abs(.65f - x);
            Frame f = Frame.fromValues(SAMPLE, new float[]{1800 + 5200 * load, 34 + 70 * x, 6 + 16 * load,
                    93 + 5 * x, 85 + 2 * x, -23, 52, 0, 380 * load, 250, -.46f * x, .32f, 65});
            history.add(ms, f);
            peaks.add(ms, f);
            standardData.update(f, TemperatureSamples.EMPTY, ms, Readout.DRIVE);
            // The design study stops at the corner. The later upshift must not inflate
            // its displayed peaks. Preview-only inputs never enter a vehicle session.
            float phase = x * 2;
            float first = Math.min(1,phase), second = Math.max(0,phase - 1);
            Frame corner = Frame.fromValues(SAMPLE, new float[]{1780 + 1370*first + 2030*second,
                    35 + 28*first + 41*second, 1.2f + 8.1f*first + 7.1f*second,
                    98, 87, 1 + 7*first - 31*second, 17 + 21*first + 14*second, 0,
                    19 + 86*first + 142*second, 55 + 120*first + 75*second, -.46f*x, .32f*x, 65});
            cornerHistory.add(ms, corner);
            cornerPeaks.add(ms, corner);
            data.update(corner, TemperatureSamples.EMPTY, ms, Readout.DRIVE);
        }
        sample = streetSample();
        temperatures = TemperatureSamples.EMPTY.accept(sample, NOW);
    }

    static Frame streetSample() {
        return Frame.fromValues(SAMPLE, new float[]{5180, 104, 16.4f, 98, 87, -23, 52, 0, 247, 250, -.46f, .32f, 65});
    }

    private static final LiveDashboard.Actions DETACHED = new LiveDashboard.Actions() {
        @Override public void metric(Metric metric) { }
        @Override public void allPeaks() { }
        @Override public void gForceGraphs() { }
        @Override public void openTile(DashboardLayout.Focus item) { }
        @Override public void openOctaneLearning() { }
    };

    // Detached single-line TextViews have their own observers. Deliver the pre-draw
    // that normally scrolls their virtual layout back to the centered text.
    private static void prepareText(View view) {
        if (view instanceof android.widget.TextView) view.getViewTreeObserver().dispatchOnPreDraw();
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) prepareText(group.getChildAt(i));
        }
    }

    Bitmap thumbnail(AppTheme choice) {
        return render(Page.STREET,choice.style,choice.colors,false,448);
    }

    Bitmap photo(Page page, InstrumentStyle look, DashboardPalette palette, boolean faces) {
        return render(page,look,palette,faces,1024);
    }

    private Bitmap render(Page page, InstrumentStyle look, DashboardPalette palette, boolean faces, int limit) {
        DashStyle style = new DashStyle(context, palette, redline, lab, false, look, faces, steeringDirection);
        View panel;
        PerformanceHistory samples = look.original() ? cornerHistory : history;
        Timeline.Peaks highs = look.original() ? cornerPeaks : peaks;
        int w = style.dp(style.compact ? 680 : 1236), h = style.dp(style.compact ? 261 : 396);
        if (look.original()) {
            // The concepts include the corner controls; capture the full design space.
            w = 1920;
            h = 720;
        }
        switch (page) {
            case MY_DASH:
                MyDashView my = new MyDashView(context, style, units, canvas);
                my.setSteeringGraphicDirection(steeringDirection);
                my.show(look.original() ? data : standardData);
                panel = my;
                break;
            case TRACK:
                TrackDashboard track = new TrackDashboard(context, style, units, samples, DETACHED);
                track.show(sample, highs, temperatures, NOW, ShiftPattern.Cue.NORMAL, Readout.DRIVE, null, false);
                track.updateTraces(NOW);
                track.useViewport(h);
                panel = track;
                break;
            default:
                LiveDashboard street = new LiveDashboard(context, style, units, samples, home, DETACHED);
                street.show(sample, highs, temperatures, NOW, ShiftPattern.Cue.NORMAL, Readout.DRIVE, null, false);
                street.updateTraces(NOW);
                street.useViewport(h);
                panel = street;
        }
        if (look.original()) {
            android.widget.TextView time = new android.widget.TextView(context);
            time.setText("8:22 PM");
            StudioHeader top = new StudioHeader(context, style, page, time);
            top.mode.setText(DriveModeLink.Mode.CUSTOM_2.title);
            android.widget.FrameLayout stage = new android.widget.FrameLayout(context);
            android.widget.FrameLayout.LayoutParams fit = new android.widget.FrameLayout.LayoutParams(-1,-1);
            if (page == Page.MY_DASH) {
                fit.setMargins(33,106,33,10);
                if (look.signature(palette)) {
                    stage.setBackground(StudioPlate.myDash(context, look));
                    panel.setBackground(null);
                }
            }
            stage.addView(panel,fit);
            stage.addView(top,new android.widget.FrameLayout.LayoutParams(-1,-2));
            panel = stage;
        }
        panel.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        panel.layout(0, 0, w, h);
        prepareText(panel);
        int pixels = Math.min(limit, w);
        Bitmap image = Bitmap.createBitmap(pixels, Math.round(h * (float)pixels / w), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(image);
        c.drawColor(palette.background);
        c.scale(pixels / (float)w, pixels / (float)w);
        panel.draw(c);
        return image;
    }
}

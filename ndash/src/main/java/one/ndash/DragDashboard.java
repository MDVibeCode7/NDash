// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.widget.LinearLayout;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Standing and rolling timers with live drivetrain readings on the Drag dashboard. */
final class DragDashboard extends LinearLayout {
    final AccelerationPanel timer;
    private final int compactHeight;
    private final DashboardReadout engine, boost, acceleration;

    DragDashboard(Context context, DashStyle style, DashboardUnits units, boolean narrow,
                  AccelerationPanel.ChooseTarget choose, AccelerationPanel.RunAction action, Runnable history) {
        super(context);
        setOrientation(VERTICAL);
        compactHeight = style.compact ? style.dp(180) : 0;
        timer = new AccelerationPanel(context, style, units.get(Metric.SPEED), narrow, choose, action, history);
        if (style.compact) style.fill(this, timer);
        else style.below(this, timer, 0, -2);
        LinearLayout strip = style.row();
        int rpmSize = narrow ? 25 : 33;
        int digits = narrow ? 33 : 43;
        engine = new DashboardReadout(context, style, Metric.RPM, units.get(Metric.RPM), "ENGINE SPEED",
                null, null, rpmSize, null);
        boost = new DashboardReadout(context, style, Metric.BOOST, units.get(Metric.BOOST), "TURBO BOOST",
                null, null, digits, null);
        acceleration = new DashboardReadout(context, style, Metric.G_LONGITUDINAL, units.get(Metric.G_LONGITUDINAL),
                "LONGITUDINAL G", null, null, digits, null);
        style.share(strip, engine, 1, 0, -1);
        style.share(strip, boost, 1, 7, -1);
        style.share(strip, acceleration, 1, 7, -1);
        if (style.compact) style.below(this, strip, 1, 44);
        else style.below(this, strip, 8, narrow ? 80 : 91);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // ScrollView first probes with no height limit. Otherwise the weighted panels
        // request wrap-content and the viewport never gets its exact-height second pass.
        // Keep both rows of 48dp controls; split the remaining space between readings.
        if (compactHeight > 0 && MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED)
            heightSpec = MeasureSpec.makeMeasureSpec(compactHeight, MeasureSpec.EXACTLY);
        super.onMeasure(widthSpec, heightSpec);
    }

    void show(Frame frame, ShiftPattern.Cue shift) {
        engine.showShift(shift);
        engine.show(frame.get(Metric.RPM), false);
        boost.show(frame.get(Metric.BOOST), false);
        acceleration.show(frame.get(Metric.G_LONGITUDINAL), false);
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import one.ndash.PerformanceTelemetry.Unit;

/** In-app only. All bitmaps are prepared in Settings, never on the live update path. */
final class TributeLayer extends FrameLayout {
    private final TextView speed, rpm, recording;
    private final ShiftLamp lamp;
    private float lastSpeed, lastRpm;
    private Unit lastUnit;
    private ShiftLab lastLab;

    private final Panel still;

    TributeLayer(Context context, DashStyle style, boolean preparePulse) {
        super(context);
        setClickable(true); // Never forward a tap to a concealed dashboard action.
        setBackgroundColor(0xff000000);
        still = new Panel(context);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setImageResource(R.drawable.manifold);
        preparePulse(preparePulse);
        addView(still, new LayoutParams(-1, -1));
        TextView title = style.title("MOVIE TRIBUTE", 15);
        title.setTextColor(0xfff1f5fa);
        title.setGravity(Gravity.CENTER);
        title.setBackgroundColor(0xed10151a);
        title.setPadding(style.dp(16), style.dp(5), style.dp(16), style.dp(5));
        addView(title, new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        LinearLayout strip = style.row();
        strip.setGravity(Gravity.CENTER);
        strip.setBackgroundColor(0xfa090e14);
        recording = style.title("● REC", 14);
        recording.setTextColor(0xffff8177);
        style.beside(strip, recording, 0);
        speed = style.number("", 23, 0xfff5f8ff);
        speed.setGravity(Gravity.CENTER);
        strip.addView(speed, new LinearLayout.LayoutParams(style.dp(152), -2));
        strip.addView(style.rule(0xff667382), new LinearLayout.LayoutParams(style.dp(1), style.dp(21)));
        rpm = style.number("", 23, 0xfff5f8ff);
        rpm.setGravity(Gravity.CENTER);
        strip.addView(rpm, new LinearLayout.LayoutParams(style.dp(170), -2));
        lamp = new ShiftLamp(context, style);
        strip.addView(lamp, new LinearLayout.LayoutParams(-2, style.dp(33)));
        addView(strip, new LayoutParams(-1, style.dp(40), Gravity.BOTTOM));
    }

    void preparePulse(boolean enabled) {
        if (!enabled) still.mask = null;
        else if (still.mask == null) {
            Bitmap mask = BitmapFactory.decodeResource(getResources(), R.drawable.panel_mask);
            if (mask != null) still.mask = mask.extractAlpha();
        }
    }

    void startPulse(long now) { still.started = now; }
    void setPulseDeadline(long until) { still.pulseUntil = until; }

    private static final class Panel extends ImageView {
        // Mask bounds in the original 1920 x 720 artwork. Leave the lettering and live strip intact.
        private final Rect area = new Rect(460, 96, 1420, 576);
        private final Paint ink = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix crop = new Matrix();
        private Bitmap mask;
        private long started = -1, pulseUntil;

        Panel(Context context) { super(context); }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            crop.set(getImageMatrix());
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (started < 0 || mask == null) return;
            // A stalled UI turn can draw before the dismissal callback gets to run.
            long now = SystemClock.elapsedRealtime();
            if (now >= pulseUntil) return;
            ink.setColor(RpmTribute.pulseColor(now - started));
            int save = canvas.save();
            canvas.concat(crop);
            canvas.drawBitmap(mask, null, area, ink);
            canvas.restoreToCount(save);
            postInvalidateDelayed(32);
        }
    }

    void display(Unit unit, float kmh, float revs, ShiftLab lab, ShiftPattern.Cue cue, boolean logging) {
        if (unit != lastUnit || Float.compare(lastSpeed, kmh) != 0) {
            speed.setText(unit.displayWithUnit(kmh));
            lastSpeed = kmh;
        }
        if (lastUnit == null || Float.compare(lastRpm, revs) != 0) {
            rpm.setText(Unit.RPM.displayWithUnit(revs));
            lastRpm = revs;
        }
        lastUnit = unit;
        if (lastLab != lab) {
            lamp.configure(lab);
            lastLab = lab;
        }
        lamp.show(cue);
        recording.setVisibility(logging ? View.VISIBLE : View.INVISIBLE);
    }
}

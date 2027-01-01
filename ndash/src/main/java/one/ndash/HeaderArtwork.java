// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageButton;

/** API 19-compatible header artwork. No external logo asset or icon font is needed. */
final class HeaderArtwork {
    static final class PerformanceMark extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path silhouette = polygon(1, 29, 14, 3, 25, 3, 36, 18, 44, 3,
                57, 3, 43, 29, 32, 29, 21, 14, 13, 29);
        private final Path slash = polygon(43, 3, 48, 3, 39, 20, 36, 16);
        private final int foreground;

        PerformanceMark(Context context, int foreground) {
            super(context);
            this.foreground = foreground;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth() / 58f, getHeight() / 32f);
            canvas.save();
            canvas.translate((getWidth() - 58 * scale) / 2, (getHeight() - 32 * scale) / 2);
            canvas.scale(scale, scale);
            ink.setColor(foreground);
            canvas.drawPath(silhouette, ink);
            ink.setColor(0xffee3848);
            canvas.drawPath(slash, ink);
            canvas.restore();
        }
    }

    /** Mechanical parking brake: a ringed P with two brake shoes, not a selector letter. */
    static final class ParkingBrake extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path symbol = new Path();
        private long visibleUntil = -1;
        private final Runnable checkExpiry = new Runnable() {
            @Override public void run() {
                long remaining = visibleUntil - SystemClock.elapsedRealtime();
                if (remaining > 0) postDelayed(this, remaining);
                else showUntil(-1);
            }
        };

        ParkingBrake(Context context, DashStyle bar) {
            super(context);
            // Keep the warning red even if a custom header uses that exact color.
            int red = 0xffff434b;
            if (!DashboardPalette.hasSignalContrast(red, bar.theme.background)) {
                setBackground(bar.box(0xff150d10, 0xff150d10));
            }
            setContentDescription("Parking brake applied");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setVisibility(GONE);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(2.15f);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
            ink.setColor(red);
            symbol.addCircle(0, 0, 9.6f, Path.Direction.CW);
            symbol.moveTo(-10.5f, -8.5f);
            symbol.cubicTo(-14.6f, -3.6f, -14.6f, 3.6f, -10.5f, 8.5f);
            symbol.moveTo(10.5f, -8.5f);
            symbol.cubicTo(14.6f, -3.6f, 14.6f, 3.6f, 10.5f, 8.5f);
            symbol.moveTo(-2.3f, 4.8f);
            symbol.lineTo(-2.3f, -4.8f);
            symbol.lineTo(.6f, -4.8f);
            symbol.cubicTo(4.6f, -4.8f, 4.6f, .7f, .6f, .7f);
            symbol.lineTo(-2.3f, .7f);
        }

        void showUntil(long deadline) {
            if (deadline == visibleUntil) return;
            long now = SystemClock.elapsedRealtime();
            if (deadline <= now || !isAttachedToWindow()) {
                visibleUntil = -1;
                removeCallbacks(checkExpiry);
                setVisibility(GONE);
                return;
            }
            // A renewal can reuse the one pending wakeup; it checks the latest deadline.
            long previous = visibleUntil;
            visibleUntil = deadline;
            if (previous > now && deadline > previous) return;
            if (previous >= 0) removeCallbacks(checkExpiry);
            setVisibility(VISIBLE);
            invalidate();
            checkExpiry.run();
        }

        @Override protected void onDetachedFromWindow() {
            showUntil(-1);
            super.onDetachedFromWindow();
        }

        @Override public void draw(Canvas canvas) {
            // A draw can beat a delayed timer. Gate the contrast backing as well as the ink.
            if (SystemClock.elapsedRealtime() < visibleUntil) super.draw(canvas);
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth() / 30f, getHeight() / 24f);
            canvas.save();
            canvas.translate(getWidth() * .5f, getHeight() * .5f);
            canvas.scale(scale, scale);
            canvas.drawPath(symbol, ink);
            canvas.restore();
        }
    }

    static final class SettingsGear extends ImageButton {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path gear = gearPath();
        private final float size;

        SettingsGear(Context context, DashStyle style) {
            super(context);
            size = style.dp(29);
            ink.setColor(style.theme.text);
            setContentDescription("Settings");
        }

        static Path gearPath() {
            Path gear = new Path();
            for (int tooth = 0; tooth < 8; tooth++) {
                float middle = tooth * 45;
                corner(gear,middle - 22.5f, 8.6f, tooth == 0);
                corner(gear,middle - 13, 8.6f, false);
                corner(gear,middle - 10, 12, false);
                corner(gear,middle + 10, 12, false);
                corner(gear,middle + 13, 8.6f, false);
            }
            gear.close();
            gear.addCircle(0, 0, 4.2f, Path.Direction.CW);
            gear.setFillType(Path.FillType.EVEN_ODD);
            return gear;
        }

        private static void corner(Path gear, float degrees, float radius, boolean first) {
            double angle = Math.toRadians(degrees);
            float x = (float) Math.cos(angle) * radius;
            float y = (float) Math.sin(angle) * radius;
            if (first) gear.moveTo(x, y);
            else gear.lineTo(x, y);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate(getWidth() * .5f, getHeight() * .5f);
            canvas.scale(size / 24f, size / 24f);
            canvas.drawPath(gear, ink);
            canvas.restore();
        }
    }

    private static Path polygon(float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        return path;
    }

    private HeaderArtwork() {}
}

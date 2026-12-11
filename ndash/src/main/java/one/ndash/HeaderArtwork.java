package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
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

    static final class SettingsGear extends ImageButton {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path gear = new Path();
        private final float size;

        SettingsGear(Context context, DashStyle style) {
            super(context);
            size = style.dp(29);
            ink.setColor(style.theme.text);
            setContentDescription("Settings");
            for (int tooth = 0; tooth < 8; tooth++) {
                float middle = tooth * 45;
                corner(middle - 22.5f, 8.6f, tooth == 0);
                corner(middle - 13, 8.6f, false);
                corner(middle - 10, 12, false);
                corner(middle + 10, 12, false);
                corner(middle + 13, 8.6f, false);
            }
            gear.close();
            gear.addCircle(0, 0, 4.2f, Path.Direction.CW);
            gear.setFillType(Path.FillType.EVEN_ODD);
        }

        private void corner(float degrees, float radius, boolean first) {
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

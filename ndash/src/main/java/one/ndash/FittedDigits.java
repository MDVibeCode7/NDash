// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Paint;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.TextView;

/** Keep a full, single-line reading legible within the tile's measured space on API 19. */
final class FittedDigits extends TextView {
    private final float maxSp;
    private final TextPaint probe = new TextPaint();
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private int fitWidth, fitHeight;

    FittedDigits(Context context, float maxSp, int colour) {
        super(context);
        this.maxSp = maxSp;
        setIncludeFontPadding(false);
        setTypeface(DashStyle.DIGITS);
        setTextColor(colour);
        setTextSize(maxSp);
        setSingleLine(true);
        setEllipsize(TextUtils.TruncateAt.END);
        setText(PerformanceTelemetry.UNAVAILABLE);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        fitWidth = room(widthSpec, getCompoundPaddingLeft() + getCompoundPaddingRight());
        fitHeight = room(heightSpec, getCompoundPaddingTop() + getCompoundPaddingBottom());
        fit(getText());
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onTextChanged(CharSequence text, int start, int before, int count) {
        super.onTextChanged(text, start, before, count);
        // A TextView with fixed bounds can update its text without remeasuring.
        if (fitWidth > 0 && fitHeight > 0) fit(text);
    }

    private void fit(CharSequence text) {
        if (fitWidth <= 0 || fitHeight <= 0) return;
        float max = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, maxSp, getResources().getDisplayMetrics());
        float size = max;
        probe.set(getPaint());
        if (text.length() > 0 && !fits(text, size, fitWidth, fitHeight)) {
            float low = 1, high = max;
            // Bounded search handles full-size digits with a separately sized unit suffix.
            for (int i = 0; i < 9 && high - low > .25f; i++) {
                float mid = (low + high) * .5f;
                if (fits(text, mid, fitWidth, fitHeight)) low = mid;
                else high = mid;
            }
            size = low;
        }
        if (Math.abs(getTextSize() - size) > .1f) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    private boolean fits(CharSequence text, float size, int width, int height) {
        probe.setTextSize(size);
        probe.getFontMetrics(metrics);
        return Math.ceil(metrics.descent - metrics.ascent) <= height
                && Math.ceil(Layout.getDesiredWidth(text, probe)) <= width;
    }

    private static int room(int spec, int padding) {
        return MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(spec) - padding;
    }
}

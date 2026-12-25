// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.widget.FrameLayout;

/** Paints over the edge of a tach card without moving its readings or taking touches. */
final class ShiftAccent extends View {
    private static final int CELLS = 8;
    private final DashStyle style;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private ShiftLab lab;
    private ShiftPattern.Cue cue = ShiftPattern.Cue.NORMAL;

    ShiftAccent(Context context, DashStyle style) {
        super(context);
        this.style = style;
        lab = style.shiftLab;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    FrameLayout layer(View card, int cardHeight) {
        FrameLayout surface = new FrameLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                // A wrap-content tach owns the height; the overlay must not take space from the gauges below.
                measureChildWithMargins(card, widthSpec, 0, heightSpec, 0);
                setMeasuredDimension(resolveSize(card.getMeasuredWidth(), widthSpec), resolveSize(card.getMeasuredHeight(), heightSpec));
                ShiftAccent.this.measure(MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
            }
        };
        surface.addView(card, new FrameLayout.LayoutParams(-1, cardHeight));
        surface.addView(this, new FrameLayout.LayoutParams(-1, -1));
        return surface;
    }

    void configure(ShiftLab settings) {
        lab = settings;
        cue = ShiftPattern.Cue.NORMAL;
        invalidate();
    }

    void show(ShiftPattern.Cue next) {
        if (cue == next || lab == null || lab.placement == ShiftLab.Placement.BADGE) return;
        cue = next;
        invalidate();
    }

    static boolean ready(ShiftPattern.Cue cue) { return cue == ShiftPattern.Cue.GREEN || cue == ShiftPattern.Cue.YELLOW; }

    static int tint(ShiftLab lab, ShiftPattern.Cue cue, int background) {
        int color = (ready(cue) ? lab.readyInk : lab.shiftInk).argb;
        int strength = cue == ShiftPattern.Cue.GAP ? lab.level.alpha / 3 : lab.level.alpha;
        return 0xff000000 | (channel(background >> 16, color >> 16, strength) << 16)
                | (channel(background >> 8, color >> 8, strength) << 8) | channel(background, color, strength);
    }

    private static int channel(int background, int color, int strength) {
        return (((background & 255) * (255 - strength)) + ((color & 255) * strength) + 127) / 255;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (lab == null || cue == ShiftPattern.Cue.NORMAL || lab.placement == ShiftLab.Placement.BADGE) return;
        int width = getWidth(), height = getHeight();
        boolean ready = ready(cue);
        int surface = style.theme.panel;
        int color = tint(lab, cue, surface);
        boolean outline = !DashboardPalette.hasSignalContrast(color, surface);
        int edge = DashboardPalette.preferredText(surface), stroke = style.dp(1);
        if (cue == ShiftPattern.Cue.GAP) {
            int strength = lab.level.alpha / 3;
            edge = 0xff000000 | channel(surface >> 16, edge >> 16, strength) << 16
                    | channel(surface >> 8, edge >> 8, strength) << 8 | channel(surface, edge, strength);
        }
        if (lab.placement == ShiftLab.Placement.HALO) {
            float inset = style.dp(3);
            if (width <= inset * 2 || height <= inset * 2) return;
            bounds.set(inset, inset, width - inset, height - inset);
            ink.setStyle(Paint.Style.STROKE);
            int weight = style.dp(ready ? 2 : 4);
            if (outline) {
                ink.setStrokeWidth(weight + 2 * stroke);
                ink.setColor(edge);
                canvas.drawRoundRect(bounds, style.dp(8), style.dp(8), ink);
            }
            ink.setStrokeWidth(weight);
            ink.setColor(color);
            canvas.drawRoundRect(bounds, style.dp(8), style.dp(8), ink);
        } else if (width >= style.dp(70)) {
            float strip = Math.min(width * .72f, style.dp(166));
            float x = (width - strip) / 2f, step = strip / CELLS;
            float y = style.dp(3), gap = style.dp(3);
            ink.setStyle(Paint.Style.FILL);
            for (int i = 0; i < CELLS; i++) {
                boolean active = !ready || (i >= 2 && i <= 4);
                bounds.set(x + i * step, y, x + (i + 1) * step - gap, y + style.dp(5));
                if (active && outline) {
                    ink.setColor(edge);
                    canvas.drawRoundRect(bounds, style.dp(2), style.dp(2), ink);
                    bounds.inset(stroke, stroke);
                }
                ink.setColor(active ? color : style.theme.track);
                canvas.drawRoundRect(bounds, style.dp(2), style.dp(2), ink);
            }
        }
    }
}

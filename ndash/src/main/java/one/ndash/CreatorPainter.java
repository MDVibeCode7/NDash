// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import java.util.List;
import one.ndash.CreatorTheme.Layer;
import one.ndash.CreatorTheme.Source;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Unit;

/** UI-thread, page-local display list. The application owns controls and the status overlay. */
final class CreatorPainter {
    private final Part[] parts;
    final FreeformPainter freeform;
    private final Reading[] readings = new Reading[Source.values().length];
    private final DashboardUnits units;

    CreatorPainter(Context context, CreatorTheme theme, String page, DashboardUnits units, float redlineRpm) {
        this.units = units;
        if (theme.freeform != null) {
            parts = new Part[0];
            freeform = new FreeformPainter(context,theme.freeform.page(page),readings,redlineRpm);
            update(null,null,null,null);
            return;
        }
        freeform = null;
        List<Layer> layers = theme.page(page);
        parts = new Part[layers.size()];
        for (int i = 0; i < parts.length; i++) {
            Layer layer = layers.get(i);
            Reading reading = null;
            // A scale uses only the source's maximum and unit, never a live or peak reading.
            if (layer.source != null && layer.mark == null) {
                int index = layer.source.ordinal();
                if (readings[index] == null) readings[index] = new Reading(layer.source);
                reading = readings[index];
                if (layer.type.equals("value")) reading.format = true;
            }
            if (layer.type.equals("label") || layer.mark != null || layer.type.equals("value"))
                parts[i] = new CreatorArtText(context, layer, reading, units);
            else if (layer.instrument()) parts[i] = CreatorArtMeter.create(context,layer,reading,redlineRpm);
            else parts[i] = new Shape(layer);
        }
        update(null,null,null,null);
    }

    boolean hasGear() { return readings[Source.GEAR.ordinal()] != null; }

    void update(Frame frame, Timeline.Peaks peaks, String gear, String kind) {
        update(frame, frame, peaks, gear, kind);
    }

    void update(Frame frame, Frame graphSamples, Timeline.Peaks peaks, String gear, String kind) {
        if (frame == null) frame = PerformanceTelemetry.vehicleUnavailable();
        for (Reading reading : readings)
            if (reading != null) reading.update(frame,peaks,gear,kind,units);
        long now = SystemClock.elapsedRealtime();
        for (Part part : parts) part.update(frame,graphSamples,now);
    }

    /** Share one native conversion per source. Never synthesize gear from a raw field,
     * substitute old values, or promote this page's samples to application peaks. */
    static final class Reading {
        final Source source;
        boolean format;
        float raw = Float.NaN;
        Unit unit;
        String text, caption;

        Reading(Source source) { this.source = source; }

        float fraction() { return fraction(raw); }
        float fraction(float value) {
            return Float.isInfinite(value) ? Float.NaN : Math.min(1,Math.abs(value) / source.max);
        }

        void update(Frame frame, Timeline.Peaks peaks, String gear, String kind, DashboardUnits units) {
            if (source == Source.GEAR) {
                boolean qualified = kind != null && !kind.isEmpty();
                text = qualified && gear != null && !gear.isEmpty() ? gear : PerformanceTelemetry.UNAVAILABLE;
                caption = qualified ? kind : "Selector";
                return;
            }
            float next = source.peak() ? (peaks == null ? Float.NaN : peaks.high(source.metric))
                    : frame.get(source.metric);
            if (Float.isInfinite(next)) next = Float.NaN;
            Unit selected = units.get(source.metric);
            if (unit == selected && Float.compare(next,raw) == 0) return;
            raw = next;
            if (format) {
                if (unit != selected) {
                    String qualifier = source.peak() ? "PEAK · "
                            : source == Source.POWER || source == Source.TORQUE ? "EST. · " : "";
                    caption = qualifier + selected.label;
                }
                if (source == Source.X || source == Source.Y) {
                    String signed = GForceCard.signed(selected,raw);
                    int space = signed.indexOf(' ');
                    text = space < 0 ? signed : signed.substring(0,space);
                } else text = selected.display(raw).replace('-', '−');
            }
            unit = selected;
        }
    }

    void draw(Canvas canvas, int width, int height) {
        draw(canvas,width,height,true);
    }

    void draw(Canvas canvas, int width, int height, boolean preview) {
        if (width <= 0 || height <= 0) return;
        int save = canvas.save();
        try {
            canvas.scale(width / 1920f, height / 720f);
            if (freeform != null) {
                freeform.draw(canvas,preview);
                return;
            }
            for (Part part : parts) {
                Layer l = part.layer;
                int local = canvas.save();
                canvas.translate(l.x,l.y);
                if (canvas.clipRect(0,0,l.w,l.h)) {
                    // Opacity belongs to the composed layer, not each overlapping stroke.
                    if (part.composite) canvas.saveLayerAlpha(0,0,l.w,l.h,l.alpha,Canvas.ALL_SAVE_FLAG);
                    part.draw(canvas);
                }
                canvas.restoreToCount(local);
            }
        } finally { canvas.restoreToCount(save); }
    }

    static abstract class Part {
        final Layer layer;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        final boolean composite;

        Part(Layer layer) {
            this.layer = layer;
            // A single path or disjoint text runs can carry alpha directly. Only
            // overlapping translucent strokes need an off-screen compositing pass.
            composite = layer.alpha < 255 && (layer.instrument() || !layer.texture.equals("solid"));
        }

        final int ink(int rgb) { return composite ? rgb : (layer.alpha << 24) | (rgb & 0xffffff); }

        // Only a V2 graph consumes the separate series. All other parts see the live display frame.
        void update(Frame frame, Frame graphSamples, long now) { update(frame,now); }
        void update(Frame frame, long now) { }
        abstract void draw(Canvas canvas);
    }

    private static final class Shape extends Part {
        private final Path outline = new Path();
        private final Shader fill, texture;

        Shape(Layer l) {
            super(l);
            float w = l.w, h = l.h;
            paint.setColor(ink(l.color));
            boolean ellipse = l.type.equals("ellipse");
            if (ellipse) {
                float inset = 0;
                if (l.stroke > 0 && 2*l.stroke < Math.min(w,h)) {
                    inset = l.stroke / 2f;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(l.stroke);
                }
                outline.addOval(new RectF(inset,inset,w-inset,h-inset),Path.Direction.CW);
            } else if (l.type.equals("polygon")) {
                outline.moveTo(l.px(0),l.py(0));
                for (int i = 1; i < l.pointCount(); i++) outline.lineTo(l.px(i),l.py(i));
                outline.close();
            } else {
                float r = Math.min(l.radius,Math.min(w,h)/2);
                outline.addRoundRect(new RectF(0,0,w,h),r,r,Path.Direction.CW);
            }
            if (l.color == l.end) fill = null;
            else if (ellipse) {
                fill = new RadialGradient(.5f,.5f,.5f,l.color,l.end,Shader.TileMode.CLAMP);
                Matrix stretch = new Matrix();
                stretch.setScale(w,h);
                fill.setLocalMatrix(stretch);
            } else fill = new LinearGradient(0,0,0,h,l.color,l.end,Shader.TileMode.CLAMP);
            // Repeat a small procedural hatch in the same path, not a page-sized bitmap.
            if (l.texture.equals("carbon")) {
                texture = new LinearGradient(0,0,4,4,new int[]{0x35000000,0x35000000,0x20ffffff,0,0},
                        new float[]{0,.33f,.36f,.6f,1},Shader.TileMode.REPEAT);
            } else if (l.texture.equals("scan")) {
                texture = new LinearGradient(0,0,0,4,new int[]{0x39000000,0x39000000,0,0},
                        new float[]{0,.23f,.28f,1},Shader.TileMode.REPEAT);
            } else texture = null;
        }

        @Override void draw(Canvas c) {
            paint.setShader(fill);
            c.drawPath(outline,paint);
            if (texture != null) {
                paint.setShader(texture);
                c.drawPath(outline,paint);
            }
        }
    }
}

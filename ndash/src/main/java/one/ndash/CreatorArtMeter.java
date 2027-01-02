// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import one.ndash.CreatorArtText.Run;
import one.ndash.CreatorPainter.Reading;
import one.ndash.CreatorTheme.Layer;
import one.ndash.CreatorTheme.Source;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** Dynamic geometry uses raw magnitudes. Only the application supplies the RPM boundary. */
abstract class CreatorArtMeter extends CreatorPainter.Part {
    static final int HOT = 0xffff394e, HOT_RAIL = 0xff762536;
    final Reading reading;
    final float limit;

    static CreatorArtMeter create(Context context, Layer layer, Reading reading, float redlineRpm) {
        float limit = reading != null && reading.source.metric == Metric.RPM
                ? RpmRedline.fraction(Math.round(redlineRpm)) : 1;
        switch (layer.type) {
            case "radial": return new Radial(context,layer,reading,limit);
            case "bar": return new Bar(layer,reading,limit);
            case "graph": return new Graph(layer,reading);
            case "force": return new Force(layer);
            default: throw new IllegalArgumentException("Unknown V2 instrument");
        }
    }

    CreatorArtMeter(Layer layer, Reading reading, float limit) {
        super(layer);
        this.reading = reading;
        this.limit = limit;
    }

    final Paint stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        return paint;
    }

    final Paint fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        return paint;
    }

    private static final class Radial extends CreatorArtMeter {
        private final float radius, majorLength, numberSize;
        private final RectF arc;
        private final float[] ticks;
        private final int stride;
        private final Run[] labels;
        private final Path blade = new Path();
        private Unit scale;

        Radial(Context context, Layer l, Reading reading, float limit) {
            super(l,reading,limit);
            radius = (Math.min(l.w,l.h)-l.stroke)/2f;
            arc = new RectF(-radius,-radius,radius,radius);
            stride = l.source.metric == Metric.RPM ? 10 : 5;
            int count = l.ticks == 0 ? 0 : l.ticks + (l.sweep == 360 ? 0 : 1);
            ticks = new float[4*count];
            labels = new Run[l.numbers ? (count+stride-1)/stride : 0];
            float outer = Math.max(1,radius-l.stroke*.5f-3);
            majorLength = Math.min(outer*.32f,radius*.1f);
            float distance = Math.max(1,outer-majorLength-radius*.1f);
            float radians = (float) Math.toRadians(l.sweep * (float) stride / Math.max(l.ticks,1));
            numberSize = Math.max(1,Math.min(radius*.28f,distance*radians*.9f));
            Typeface face = l.numbers ? StudioFonts.get(context,StudioFonts.OXB) : null;
            for (int i = 0; i < count; i++) {
                float f = i / (float) l.ticks;
                double a = Math.toRadians(l.start+l.sweep*f);
                float dx = (float) Math.sin(a), dy = -(float) Math.cos(a);
                ticks[4*i] = dx*outer;
                ticks[4*i+1] = dy*outer;
                ticks[4*i+2] = dx*distance;
                ticks[4*i+3] = dy*distance;
                if (l.numbers && i % stride == 0) {
                    int color = limit < 1 && f >= limit ? HOT : l.color;
                    labels[i/stride] = new Run(face,Math.max(10,radius*.136f),color,false);
                }
            }
            float base = radius*.8f, halfWidth = Math.max(3,radius*.05f);
            blade.moveTo(0,-radius-l.stroke*.44f);
            blade.lineTo(halfWidth,-base);
            blade.lineTo(-halfWidth,-base);
            blade.close();
        }

        @Override void update(Frame frame, long now) {
            if (scale == reading.unit) return;
            scale = reading.unit;
            for (int i = 0; i < labels.length; i++) {
                float raw = layer.source.max*i*stride/layer.ticks;
                labels[i].set(CreatorArtText.scaleNumber(scale,raw),paint);
            }
        }

        private void arc(Canvas c, float start, float end, int color, float width) {
            if (end > start) c.drawArc(arc,layer.start-90+layer.sweep*start,
                    layer.sweep*(end-start),false,stroke(color,width));
        }

        @Override void draw(Canvas c) {
            Layer l = layer;
            c.translate(l.w*.5f,l.h*.5f);
            float progress = reading.fraction();
            boolean live = !Float.isNaN(progress);
            arc(c,0,limit,l.rail,l.stroke);
            arc(c,limit,1,HOT_RAIL,l.stroke);
            if (live) {
                if (l.glow) {
                    float wide = l.stroke + Math.min(20, l.stroke*.75f);
                    arc(c,0,Math.min(progress,limit),l.color & 0xffffff | 0x34000000,wide);
                    arc(c,limit,progress,HOT & 0xffffff | 0x34000000,wide);
                }
                arc(c,0,Math.min(progress,limit),l.color,l.stroke);
                arc(c,limit,progress,HOT,l.stroke);
            }
            if (limit < 1) {
                // Keep the threshold visible even if the designer chose red for the normal range.
                int save = c.save();
                c.rotate(l.start+l.sweep*limit);
                c.drawLine(0,-radius+l.stroke/2f,0,-radius-l.stroke/2f,stroke(0xff18090e,4));
                c.drawLine(0,-radius+l.stroke/2f,0,-radius-l.stroke/2f,stroke(HOT,2));
                c.restoreToCount(save);
            }
            for (int i = 0; i < ticks.length/4; i++) {
                boolean major = i % stride == 0;
                float x = ticks[4*i], y = ticks[4*i+1];
                float inner = 1-majorLength*(major ? 1 : .5f)/Math.max(1,radius-l.stroke*.5f-3);
                boolean hot = limit < 1 && i >= l.ticks*limit;
                int color = hot ? HOT : major ? l.color : l.color & 0xffffff | 0xa8000000;
                c.drawLine(x,y,x*inner,y*inner,stroke(color,major ? 2.8f : 1.4f));
                if (major && l.numbers) {
                    float cx = ticks[4*i+2], cy = ticks[4*i+3];
                    labels[i/stride].box(c,paint,cx-numberSize/2,cy-numberSize/2,numberSize,numberSize,"center");
                }
            }
            if (!live || l.needle.equals("none")) return;
            c.rotate(l.start+l.sweep*progress);
            if (l.needle.equals("blade")) c.drawPath(blade,fill(l.needleColor));
            else c.drawLine(0,-radius*.8f,0,-radius-l.stroke*.44f,stroke(l.needleColor,Math.max(2,radius*.022f)));
        }
    }

    private static final class Bar extends CreatorArtMeter {
        private final Path shape = new Path();
        private final boolean vertical;

        Bar(Layer l, Reading reading, float limit) {
            super(l,reading,limit);
            vertical = l.style.equals("vertical");
            boolean ramp = l.style.equals("ramp");
            float pitch = (vertical ? l.h : l.w)/(float) l.segments;
            float gap = l.segments == 1 ? 0 : Math.min(4,pitch*.17f);
            for (int i = 0; i < l.segments; i++) {
                float start = i*pitch+(i == 0 ? 0 : gap/2);
                float end = (i+1)*pitch-(i+1 == l.segments ? 0 : gap/2);
                if (vertical) shape.addRect(0,l.h-end,l.w,l.h-start,Path.Direction.CW);
                else {
                    float height = ramp ? l.h*(.2f+.8f*(i+1)/l.segments) : l.h;
                    shape.addRect(start,l.h-height,end,l.h,Path.Direction.CW);
                }
            }
        }

        private void portion(Canvas c,float start,float end,int color) {
            if (end <= start) return;
            int save = c.save();
            if (vertical) c.clipRect(0,layer.h*(1-end),layer.w,layer.h*(1-start));
            else c.clipRect(layer.w*start,0,layer.w*end,layer.h);
            c.drawPath(shape,fill(color));
            c.restoreToCount(save);
        }

        @Override void draw(Canvas c) {
            c.drawPath(shape,fill(layer.rail));
            float progress = reading.fraction();
            if (Float.isNaN(progress)) return;
            portion(c,limit,1,HOT_RAIL);
            portion(c,0,Math.min(progress,limit),layer.color);
            portion(c,limit,progress,HOT);
            if (limit < 1) {
                float half = Math.min(.01f,1.5f/(vertical ? layer.h : layer.w));
                portion(c,limit-half,limit+half,0xff18090e);
                portion(c,limit,limit+half,HOT);
            }
        }
    }

    private static final class Force extends CreatorArtMeter {
        private final float radius, marker;
        private float x = Float.NaN, y = Float.NaN;
        private GForceSignal.Dot dot;

        Force(Layer l) {
            super(l,null,1);
            marker = Math.max(4,Math.min(l.w,l.h)*.03f);
            radius = Math.min(l.w,l.h)*.5f-marker-2;
        }

        @Override void update(Frame frame, long now) {
            float lateral = frame.get(Metric.G_LATERAL), longitudinal = frame.get(Metric.G_LONGITUDINAL);
            if (Float.compare(x,lateral) == 0 && Float.compare(y,longitudinal) == 0) return;
            x = lateral;
            y = longitudinal;
            dot = GForceSignal.project(x,y);
        }

        @Override void draw(Canvas c) {
            c.translate(layer.w*.5f,layer.h*.5f);
            stroke(layer.grid,2);
            for (int i = 1; i <= 3; i++) c.drawCircle(0,0,radius*i/3,paint);
            c.drawLine(-radius,0,radius,0,paint);
            c.drawLine(0,-radius,0,radius,paint);
            if (dot != null) c.drawCircle(radius*dot.x,radius*dot.y,marker,fill(layer.color));
        }
    }

    /** Fixed-cost page history. Store only this raw-normalized series, never the
     * sensor frame, selector, or app history. Gaps must not interpolate as zero. */
    private static final class Graph extends CreatorArtMeter {
        private static final int WINDOW = PerformanceHistory.WINDOW_MS;
        private static final int STEP = PerformanceHistory.SAMPLE_INTERVAL_MS;
        private static final int CAP = WINDOW/STEP + 2;
        private final long[] time = new long[CAP];
        private final float[] samples = new float[CAP];
        private final boolean[] start = new boolean[CAP];
        private final Path trace = new Path();
        private final float left, top, right, bottom;
        private int next, count;
        private boolean gap = true;
        private float last = Float.NaN;

        Graph(Layer l, Reading reading) {
            super(l,reading,1);
            left = Math.min(l.w,l.stroke)*.5f;
            top = Math.min(l.h,l.stroke)*.5f;
            right = l.w-left;
            bottom = l.h-top;
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override void update(Frame frame, Frame graphSamples, long now) {
            trace.rewind();
            float f = graphSamples != null && (layer.source == Source.X || layer.source == Source.Y)
                    ? reading.fraction(graphSamples.get(layer.source.metric)) : reading.fraction();
            while (count > 0 && now-time[(next+CAP-count)%CAP] > WINDOW) count--;
            if (Float.isNaN(f)) {
                gap = true;
                last = Float.NaN;
                return;
            }
            float sample = bottom-f*(bottom-top);
            long age = count == 0 ? Long.MAX_VALUE : now-time[(next+CAP-1)%CAP];
            if (gap || age >= STEP) {
                samples[next] = sample;
                time[next] = now;
                start[next] = gap || age > Timeline.BREAK_MS;
                next = (next+1)%CAP;
                count = Math.min(count+1,CAP);
                gap = false;
            }
            for (int i = 0; i < count; i++) {
                int index = (next+CAP-count+i)%CAP;
                float x = right-(right-left)*(now-time[index])/WINDOW;
                if (i == 0 || start[index]) trace.moveTo(x,samples[index]);
                else trace.lineTo(x,samples[index]);
            }
            // Keep the sampled history, but never extend it to a hidden live value or mark that endpoint.
            last = Float.isNaN(reading.raw) ? Float.NaN : sample;
            if (!Float.isNaN(last)) trace.lineTo(right,last);
        }

        @Override void draw(Canvas c) {
            stroke(layer.grid,2);
            for (int i = 0; i <= 4; i++) {
                float x = i*layer.w/4f, y = i*layer.h/4f;
                c.drawLine(x,0,x,layer.h,paint);
                c.drawLine(0,y,layer.w,y,paint);
            }
            if (gap) return;
            c.drawPath(trace,stroke(layer.color,layer.stroke));
            if (!Float.isNaN(last)) c.drawCircle(right,last,layer.stroke*.5f,fill(layer.color));
        }
    }
}

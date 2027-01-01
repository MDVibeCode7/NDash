// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import one.ndash.CreatorPainter.Reading;
import one.ndash.CreatorTheme.Layer;
import one.ndash.CreatorTheme.Mark;
import one.ndash.CreatorTheme.Source;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Unit;

/** Measure actual glyph ink, including italic overhangs, before fitting to a layer. */
final class CreatorArtText extends CreatorPainter.Part {
    private final Run main, title, caption;
    private final Reading reading;
    private final DashboardUnits units;
    private Unit scaleUnit;

    CreatorArtText(Context context, Layer l, Reading reading, DashboardUnits units) {
        super(l);
        this.reading = reading;
        this.units = units;
        main = new Run(StudioFonts.get(context,face(l.font)),l.size,ink(l.color),l.font.equals("segment"));
        if (reading == null) {
            if (l.text != null) main.set(l.text,paint);
            title = caption = null;
        } else {
            Typeface ui = StudioFonts.get(context, StudioFonts.UIB);
            if (l.layout.equals("tile")) {
                title = new Run(ui,Math.max(14,Math.min(30,l.size*.32f)),ink(l.accent),false);
                title.set(l.source.title,paint);
            } else title = null;
            caption = new Run(ui,Math.max(14,Math.min(36,l.size*.34f)),ink(l.accent),false);
        }
    }

    @Override void update(Frame frame, long now) {
        if (layer.mark != null) {
            Unit selected = units.get(layer.source.metric);
            if (selected == scaleUnit) return;
            scaleUnit = selected;
            main.set(markText(selected),paint);
        } else if (reading != null) {
            main.set(reading.text,paint);
            caption.set(reading.caption,paint);
        }
    }

    private String markText(Unit unit) {
        if (layer.mark == Mark.UNIT) return unit == Unit.RPM ? "RPM × 1000" : unit.label;
        float raw = layer.source.max * layer.mark.fraction;
        if (unit == Unit.PSI && raw == (int) raw) return Integer.toString((int) raw);
        return scaleNumber(unit,raw);
    }

    // Numbered dials and independent marks share the tach's thousands convention.
    static String scaleNumber(Unit unit, float raw) {
        if (unit != Unit.RPM) return unit.display(raw);
        float thousands = raw/1000;
        return thousands == (int) thousands ? Integer.toString((int) thousands)
                : Float.toString(Math.round(thousands*10)/10f);
    }

    private static int face(String font) {
        switch (font) {
            case "ox": return StudioFonts.OX;
            case "ui": return StudioFonts.UI;
            case "cond": return StudioFonts.COND;
            case "sport": return StudioFonts.ITALIC;
            default: return StudioFonts.MONO;
        }
    }

    @Override void draw(Canvas c) {
        Layer l = layer;
        if (reading == null) {
            main.box(c,paint,0,0,l.w,l.h,l.align);
            return;
        }
        float pad = Math.min(5,l.h*.035f), w = l.w-2*pad, h = l.h-2*pad, y = pad;
        if (title != null) {
            float band = Math.min(40,h*.24f);
            title.box(c,paint,pad,y,w,band,l.align);
            h -= band+pad;
            y += band+pad;
        }
        if (l.layout.equals("stack") || l.source == Source.GEAR) {
            // Keep the caller's full selector / target / manual qualifier below the digits.
            float band = Math.min(44,h*.31f);
            main.box(c,paint,pad,y,w,h-band-pad,l.align);
            caption.box(c,paint,pad,y+h-band,w,band,l.align);
        } else {
            float gap = Math.min(12,w*.045f);
            float unit = caption.fit(w*.43f,h*.55f);
            float digits = main.fit(w-caption.w*unit-gap,h);
            float x = pad+offset(l.align,w-main.w*digits-gap-caption.w*unit);
            float top = y+(h-main.h*digits)/2;
            main.draw(c,paint,x,top,digits);
            float bottom = title == null ? y+(h+caption.h*unit)/2 : top+main.h*digits;
            caption.draw(c,paint,x+main.w*digits+gap,bottom-caption.h*unit,unit);
        }
    }

    private static float offset(String align, float space) {
        return align.equals("left") ? 0 : align.equals("right") ? space : space * .5f;
    }

    static final class Run {
        private final Typeface font;
        private final float size;
        private final int color;
        private final Rect ink = new Rect();
        private String words;
        private float w, h, left, top;

        private final Path segments;
        private boolean digital;

        Run(Typeface font, float size, int color, boolean segment) {
            segments = segment ? new Path() : null;
            this.font = font;
            this.size = size;
            this.color = color;
        }

        private void configure(Paint p) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            p.setTypeface(font);
            p.setTextSize(size);
        }

        void set(String text, Paint paint) {
            if (text.equals(words)) return;
            words = text;
            digital = segments != null && buildSegments(text);
            if (digital) return;
            configure(paint);
            paint.getTextBounds(text,0,text.length(),ink);
            left = Math.min(0,ink.left) - 1;
            top = ink.top - 1;
            w = Math.max(ink.right,paint.measureText(text)) - left + 1;
            h = ink.height() + 2;
        }

        float fit(float width, float height) { return Math.min(1,Math.min(width/w,height/h)); }

        void box(Canvas c, Paint p, float x, float y, float width, float height, String align) {
            float scale = fit(width,height);
            draw(c,p,x+offset(align,width-w*scale),y+(height-h*scale)/2,scale);
        }

        void draw(Canvas c, Paint p, float x, float y, float scale) {
            int save = c.save();
            c.translate(x,y);
            c.scale(scale,scale);
            configure(p);
            if (digital) {
                c.scale(size/100,size/100);
                c.drawPath(segments,p);
            } else c.drawText(words,-left,-top,p);
            c.restoreToCount(save);
        }

        // Clockwise from the top, then the center bar. Punctuation has its own
        // advance, so native decimal precision and thousands separators survive.
        private static final int[] MASK = {63,6,91,79,102,109,125,7,127,111};
        private boolean buildSegments(String number) {
            segments.rewind();
            float x = 0;
            boolean comma = false;
            for (int i = 0; i < number.length(); i++) {
                char ch = number.charAt(i);
                if (ch == '.' || ch == ',') {
                    segments.addRect(x,88,x+12,100,Path.Direction.CW);
                    if (ch == ',') {
                        segments.moveTo(x+6,99); segments.lineTo(x+12,99);
                        segments.lineTo(x+3,109); segments.lineTo(x-2,109); segments.close();
                        comma = true;
                    }
                    x += 22;
                    continue;
                }
                int bits;
                if (ch >= '0' && ch <= '9') bits = MASK[ch-'0'];
                else if (ch == '−' || ch == '-' || ch == '+') bits = 64;
                else return false; // Includes missing em dash, DCT labels and experimental '?'.
                if (ch == '+') segments.addRect(x+22,30,x+32,70,Path.Direction.CW);
                if ((bits & 1) != 0) bar(x+6,5,42,false);
                if ((bits & 2) != 0) bar(x+49,7,41,true);
                if ((bits & 4) != 0) bar(x+49,52,41,true);
                if ((bits & 8) != 0) bar(x+6,95,42,false);
                if ((bits & 16) != 0) bar(x+5,52,41,true);
                if ((bits & 32) != 0) bar(x+5,7,41,true);
                if ((bits & 64) != 0) bar(x+6,50,42,false);
                x += 65;
            }
            w = (x-11)*size/100;
            h = (comma ? 109 : 100)*size/100;
            return true;
        }

        private void bar(float x,float y,float length,boolean vertical) {
            segments.moveTo(x,y);
            if (vertical) {
                segments.lineTo(x+5,y+5); segments.lineTo(x+5,y+length-5);
                segments.lineTo(x,y+length); segments.lineTo(x-5,y+length-5); segments.lineTo(x-5,y+5);
            } else {
                segments.lineTo(x+5,y-5); segments.lineTo(x+length-5,y-5);
                segments.lineTo(x+length,y); segments.lineTo(x+length-5,y+5); segments.lineTo(x+5,y+5);
            }
            segments.close();
        }
    }
}

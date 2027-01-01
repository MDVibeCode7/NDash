// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.Calendar;
import java.util.Locale;
import one.ndash.CreatorPainter.Reading;
import one.ndash.CreatorTheme.Source;
import one.ndash.Freeform.Layer;
import one.ndash.PerformanceTelemetry.Unit;

/** One page of Lab drawing commands. Native readings, units, limits and
 * qualifications come from the same snapshot as Full Custom, not the file. */
final class FreeformPainter {
    private static final int RED = 0xffff4259, ICE = 0xffa9e3ff, CAPTION = 0xffb6cde1;
    private static final int LEFT = -1, MID = 0, RIGHT = 1;
    private final Freeform.Page page;
    private final Part[] parts;
    private final float band;
    private final FreeformCog cog = new FreeformCog();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Rect bounds = new Rect();
    private final RectF dest = new RectF();
    private final Path pointer = new Path();
    private final Typeface ui;
    private final Shader dial = new RadialGradient(0,-60,340,
            new int[]{0xff1b3045,0xff101e2e,0xff070e18},new float[]{0,.68f,1},Shader.TileMode.CLAMP);
    private final String[] ticks = new String[9];
    private Unit scale;
    private long minute = -1;
    private String time, period;
    private DriveModeLink.Mode mode;
    private long brakeUntil = -1;

    void mode(DriveModeLink.Mode current) { mode = current; }
    void brake(long deadline) { brakeUntil = deadline; }

    FreeformPainter(Context context, Freeform.Page page, Reading[] readings, float redline) {
        this.page = page;
        band = redline / 8000f;
        ui = StudioFonts.get(context,StudioFonts.UIB);
        parts = new Part[page.layers.size()];
        for (int i = 0; i < parts.length; i++) {
            Layer layer = page.layers.get(i);
            Reading value = null;
            if (layer.source != null) {
                int index = layer.source.ordinal();
                if (readings[index] == null) readings[index] = new Reading(layer.source);
                value = readings[index];
                value.format = true;
            }
            parts[i] = new Part(context,layer,value);
        }
    }

    private static int font(String id) {
        switch (id) {
            case "UI": return StudioFonts.UIB;
            case "Mono": return StudioFonts.MONO;
            case "Sport": return StudioFonts.ITALIC;
            case "Cond": return StudioFonts.COND;
            default: return StudioFonts.OXB;
        }
    }

    private static String name(Source source) {
        switch (source) {
            case RPM: return "RPM";
            case PEAK: return "PEAK RPM";
            case PSPEED: return "PEAK SPEED";
            case PBOOST: return "PEAK BOOST";
            case OIL: return "ENGINE OIL";
            case BRAKE: return "BRAKE INPUT";
            case POWER: return "POWER EST.";
            case TORQUE: return "TORQUE EST.";
            case X: return "LATERAL G";
            case Y: return "LONGITUDINAL G";
            default: return source.title;
        }
    }

    private static final class Part {
        final Layer layer;
        final Reading value;
        final Typeface face;
        final Bitmap atlas, image;
        final Path outline;
        final String title;
        Unit lastUnit;
        String caption, qualifier;

        Part(Context context, Layer layer, Reading value) {
            this.layer = layer;
            this.value = value;
            face = StudioFonts.get(context,font(layer.font));
            atlas = layer.atlas == null ? null : layer.atlas.bitmap();
            image = layer.image == null ? null : layer.image.bitmap();
            title = value == null ? null : name(layer.source);
            outline = outline(layer);
        }

        private static Path outline(Layer l) {
            if (!l.key.equals("box") && !l.key.equals("path") && !l.key.equals("ellipse")) return null;
            float gap = l.fill ? 0 : Math.min(l.stroke/2f,Math.min(l.w,l.h)/2f-.1f);
            Path p = new Path();
            if (l.key.equals("ellipse")) p.addOval(new RectF(gap,gap,l.w-gap,l.h-gap),Path.Direction.CW);
            else if (l.key.equals("box")) p.addRect(gap,gap,l.w-gap,l.h-gap,Path.Direction.CW);
            else {
                for (int i=0; i<l.points.length; i+=2) {
                    float x = gap + l.points[i] * (l.w-2*gap) / 1000f;
                    float y = gap + l.points[i+1] * (l.h-2*gap) / 1000f;
                    if (i == 0) p.moveTo(x,y); else p.lineTo(x,y);
                }
                if (l.fill) p.close();
            }
            return p;
        }
    }

    void draw(Canvas c, boolean preview) {
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(page.background);
        c.drawRect(0,0,Freeform.WIDTH,Freeform.HEIGHT,ink);
        for (Part p : parts) {
            Layer l = p.layer;
            int save = c.save();
            c.translate(l.x,l.y);
            if (c.clipRect(0,0,l.w,l.h)) {
                if (l.alpha < 255 && p.outline == null && p.image == null)
                    c.saveLayerAlpha(0,0,l.w,l.h,l.alpha,Canvas.ALL_SAVE_FLAG);
                drawPart(c,p);
            }
            c.restoreToCount(save);
        }
        if (preview) cog.draw(c,page.settingsX,page.settingsY,Freeform.COG,false);
    }

    private void drawPart(Canvas c, Part p) {
        Layer l = p.layer;
        float w = l.w, h = l.h;
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(l.color);
        if (p.outline != null) {
            ink.setAlpha(l.alpha);
            if (!l.fill) {
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeCap(Paint.Cap.ROUND);
                ink.setStrokeJoin(Paint.Join.ROUND);
                ink.setStrokeWidth(l.stroke);
            }
            c.drawPath(p.outline,ink);
            ink.setStrokeCap(Paint.Cap.BUTT);
        } else if (p.image != null) {
            float sx = w/p.image.getWidth(), sy = h/p.image.getHeight();
            float ratio = l.style.equals("cover") ? Math.max(sx,sy) : Math.min(sx,sy);
            float x = (w-ratio*p.image.getWidth())/2, y = (h-ratio*p.image.getHeight())/2;
            dest.set(x,y,w-x,h-y);
            ink.setAlpha(l.alpha);
            c.drawBitmap(p.image,null,dest,ink);
        } else if (l.key.equals("bar")) {
            c.drawRect(0,0,w,h,ink);
            ink.setColor(0xff566577);
            c.drawRect(0,h-2,w,h,ink);
        } else if (l.key.equals("text")) {
            word(c,p,l.text,w/2,h*.48f,w*.985f,Math.min(h*.96f,l.size),l.color,MID);
        } else if (l.key.equals("mode")) {
            word(c,null,mode == null ? "MODE" : "LAST MODE",0,h*.17f,w,h*.285f,0xffa8b9ca,LEFT);
            word(c,p,mode == null ? PerformanceTelemetry.UNAVAILABLE : mode.title,
                    0,h*.676f,w,Math.min(h*.624f,l.size),l.color,LEFT);
        } else if (l.key.equals("clock")) {
            clock(c,p);
        } else if (l.key.equals("park")) {
            // Never infer the lever from a selector, independent Park, pedal or speed.
            if (android.os.SystemClock.elapsedRealtime() < brakeUntil) {
                float r = Math.min(w/2.72f,h/2.1f);
                c.translate(w/2,h/2);
                ink.setStrokeCap(Paint.Cap.ROUND);
                ring(c,r*.89f,l.color,r*.102f);
                dest.set(-1.25f*r,-1.25f*r,1.25f*r,1.25f*r);
                c.drawArc(dest,-36,72,false,ink);
                c.drawArc(dest,144,72,false,ink);
                ink.setStrokeCap(Paint.Cap.BUTT);
                word(c,null,"P",0,0,r*1.14f,r*1.34f,l.color,MID);
            }
        } else if (l.source == Source.GEAR) {
            if (!p.value.caption.equals(p.qualifier)) {
                p.qualifier = p.value.caption;
                p.caption = p.qualifier.toUpperCase(Locale.US);
            }
            word(c,p,p.value.text,w/2,h*.38f,w*.96f,Math.min(h*.83f,l.size),l.color,MID);
            word(c,null,p.caption,w/2,h*.9f,w,Math.min(32,h*.166f),0xffb6cee1,MID);
        } else if (p.value != null) metric(c,p);
    }

    private void clock(Canvas c, Part p) {
        Layer l = p.layer;
        float w = l.w, h = l.h;
        boolean twelve = l.style.equals("12h");
        long now = System.currentTimeMillis();
        if (time == null || minute != now/60000) {
            minute = now/60000;
            Calendar system = Calendar.getInstance();
            system.setTimeInMillis(now);
            int hour = system.get(Calendar.HOUR_OF_DAY);
            period = hour < 12 ? "AM" : "PM";
            time = String.format(Locale.US,twelve ? "%d:%02d" : "%02d:%02d",
                    twelve ? (hour+11)%12+1 : hour,system.get(Calendar.MINUTE));
        }
        if (twelve) {
            word(c,p,time,w*.389f,h*.48f,w*.72f,Math.min(h*.95f,l.size),l.color,MID);
            word(c,p,period,w*.875f,h*.57f,w*.219f,Math.min(h*.47f,l.size*.52f),l.color,MID);
        } else word(c,p,time,w/2,h*.49f,w*.98f,Math.min(h*.95f,l.size),l.color,MID);
    }

    private void metric(Canvas c, Part p) {
        Layer l = p.layer;
        Reading r = p.value;
        float w = l.w, h = l.h;
        if (l.style.equals("dial") || l.style.equals("ribbon")) {
            if (scale != r.unit) {
                scale = r.unit;
                for (int i=0; i<ticks.length; i++) ticks[i] = CreatorArtText.scaleNumber(scale,i*1000);
            }
            if (l.style.equals("dial")) tach(c,p); else ribbon(c,p);
            return;
        }
        if (l.style.equals("meter")) {
            word(c,null,p.title,0,h*.092f,w,h*.186f,0xffa9c3d9,LEFT);
            word(c,p,r.text,0,h*.525f,w*.72f,Math.min(h*.59f,l.size),l.color,LEFT);
            word(c,null,r.unit.label,w,h*.64f,w*.255f,h*.218f,0xffbee8ff,RIGHT);
            float max = l.source == Source.X || l.source == Source.Y ? 2 : r.source.max;
            float progress = 27 * Math.abs(r.raw)/max;
            for (int i=0; i<27; i++) {
                float x = i*w/27;
                ink.setColor(i < progress ? i == 26 ? RED : ICE : 0xff324356);
                c.drawRect(x,h*.901f,x+Math.max(1,w/27-3),h*.976f,ink);
            }
            return;
        }
        boolean small = l.style.equals("short");
        if (r.unit != p.lastUnit) {
            p.lastUnit = r.unit;
            boolean unitOnly = !small && (l.source == Source.SPEED || l.source == Source.RPM);
            p.caption = unitOnly ? r.unit.label : small && r.unit == Unit.RPM ? p.title : p.title+" · "+r.unit.label;
        }
        word(c,p,r.text,w/2,h*(small ? .35f : .377f),w*.965f,Math.min(h*(small ? .64f : .827f),l.size),l.color,MID);
        word(c,null,p.caption,w/2,h*(small ? .84f : .861f),w*.97f,
                small ? Math.min(h*.238f,35) : Math.min(h*.224f,40),CAPTION,MID);
    }

    private void ribbon(Canvas c, Part p) {
        Layer l = p.layer;
        float w = l.w, h = l.h;
        for (int i=0; i<64; i++) {
            boolean hot = i >= 64*band, lit = i < p.value.raw*64/8000;
            float x = w*i/64;
            ink.setColor(lit ? hot ? RED : l.color : hot ? 0xff67313f : 0xff293746);
            c.drawRect(x,0,x+Math.max(.5f,w/64-3),h*.59f,ink);
        }
        for (int i=0; i<=8; i++) word(c,p,ticks[i],w*(.014f+.972f*i/8),h*.715f,w/12,h*.18f,
                i >= 8*band ? 0xffff667a : 0xffacc0d4,i == 0 ? LEFT : i == 8 ? RIGHT : MID);
        // A ribbon may be the only reading on a page. An unlit band by itself
        // would incorrectly make missing RPM indistinguishable from a real zero.
        word(c,null,scale == Unit.RPM ? "RPM × 1000" : scale.label,w/2,h*.909f,w*.72f,h*.162f,CAPTION,MID);
        if (Float.isNaN(p.value.raw))
            word(c,null,PerformanceTelemetry.UNAVAILABLE,w*.94f,h*.909f,w*.09f,h*.17f,CAPTION,RIGHT);
    }

    private void arc(Canvas c, float r, float from, float to, int color, float width) {
        if (to <= from) return;
        ink.setStyle(Paint.Style.STROKE);
        ink.setColor(color);
        ink.setStrokeWidth(width);
        dest.set(-r,-r,r,r);
        c.drawArc(dest,-220+260*from,260*(to-from),false,ink);
    }

    private void ring(Canvas c, float r, int color, float width) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setColor(color);
        ink.setStrokeWidth(width);
        c.drawCircle(0,0,r,ink);
    }

    private void tach(Canvas c, Part p) {
        Layer l = p.layer;
        float s = Math.min(l.w,l.h)/630f;
        c.translate(l.w/2f,l.h/2f);
        c.scale(s,s);
        ink.setShader(dial);
        c.drawCircle(0,0,311,ink);
        ink.setShader(null);
        ring(c,311,0xff293a4d,4);
        ring(c,305,0xff627083,1);
        ring(c,297,0xff172636,8);
        ring(c,285,0xff314151,2);
        arc(c,278,0,band,0xff38495c,11);
        arc(c,278,band,1,0xff913046,11);
        arc(c,224,0,1,0xff354657,1.5f);
        float f = Math.min(1,Math.max(0,p.value.raw/8000));
        if (!Float.isNaN(f)) {
            arc(c,278,0,Math.min(f,band),l.color,11);
            arc(c,278,band,f,RED,11);
        }
        for (int i=0; i<=80; i++) {
            boolean major = i % 10 == 0;
            int color = i >= 80*band ? 0xffff6073 : major ? 0xffeff8ff : 0xff7c99b4;
            double angle = Math.toRadians(-220+260*i/80f);
            float x = (float)Math.cos(angle), y = (float)Math.sin(angle);
            int radius = major ? 232 : i % 5 == 0 ? 244 : 254;
            ink.setStrokeWidth(major ? 4 : 1.9f);
            ink.setColor(color);
            c.drawLine(x*272,y*272,x*radius,y*radius,ink);
            if (major) word(c,p,ticks[i/10],x*197,y*197,scale == Unit.RPM ? 44 : 61,34,color,MID);
        }
        if (!Float.isNaN(f)) {
            c.save();
            c.rotate(-220+260*f);
            pointer.rewind();
            pointer.moveTo(295,0);
            pointer.lineTo(222,-13);
            pointer.lineTo(222,13);
            pointer.close();
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(f >= band ? RED : l.color);
            c.drawPath(pointer,ink);
            c.restore();
        }
        word(c,null,scale == Unit.RPM ? "RPM × 1000" : scale.label,0,-130,191,22,0xffa6bed3,MID);
    }

    private static boolean supported(String text) {
        for (int i=0; i<text.length(); i++) {
            char c = text.charAt(i);
            if ((c < 32 || c > 126) && c != '°') return false;
        }
        return true;
    }

    /** Keep the whole run in one face, including the missing-value em dash. */
    private void word(Canvas c, Part p, String text, float x, float y, float max, float px, int color, int align) {
        if (text.isEmpty()) return;
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(color);
        if (p != null && p.atlas != null && supported(text)) {
            float em = Math.min(px,max/(.74f*text.length()+.33f));
            float advance = em*.74f, half = em*32/60, tall = em*40/60;
            float width = 2*half+advance*(text.length()-1);
            x += half - (align == MID ? width/2 : align == RIGHT ? width : 0);
            for (int i=0; i<text.length(); i++, x+=advance) {
                int slot = text.charAt(i) == '°' ? 95 : text.charAt(i)-32;
                int u = (slot % 16)*64, v = (slot / 16)*80;
                bounds.set(u,v,u+64,v+80);
                dest.set(x-half,y-tall,x+half,y+tall);
                c.drawBitmap(p.atlas,bounds,dest,ink);
            }
        } else {
            ink.setTypeface(p == null ? ui : p.face);
            ink.setTextSize(100);
            ink.getTextBounds(text,0,text.length(),bounds);
            float left = Math.min(0,bounds.left)-1;
            float width = Math.max(bounds.right,ink.measureText(text))-left+1;
            float factor = Math.min(px/100,max/width);
            c.save();
            c.translate(x,y);
            c.scale(factor,factor);
            c.drawText(text,-left - (align == MID ? width/2 : align == RIGHT ? width : 0),-bounds.exactCenterY(),ink);
            c.restore();
        }
    }
}

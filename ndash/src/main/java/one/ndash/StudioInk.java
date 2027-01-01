// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** A small subset of the original vector paint operations. All distances are design pixels.
 * Reuse buffers; API 19 has no native letter-spacing or SVG support. */
abstract class StudioInk {
    static final int OX = StudioFonts.OX, OXB = StudioFonts.OXB, UI = StudioFonts.UI, UIB = StudioFonts.UIB,
            COND = StudioFonts.COND, ITALIC = StudioFonts.ITALIC, MONO = StudioFonts.MONO,
            GRO = StudioFonts.GRO, GROB = StudioFonts.GROB;
    static final int LEFT = 0, MID = 1, RIGHT = 2;
    final DashStyle style;
    final InstrumentStyle look;
    final boolean signature, track;
    final float redline;
    final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint plateInk = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint type = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface[] fonts = new Typeface[9];
    private final float[] advances = new float[96];
    private final RectF bounds = new RectF();
    private final Path polygon = new Path();
    private final Bitmap plate;
    boolean compact, dimSelector;
    Canvas c;

    StudioInk(Context context, DashStyle style, boolean track) {
        this.style = style;
        this.look = style.instruments;
        this.track = track;
        signature = look.signature(style.theme);
        compact = style.compact;
        redline = Math.round(style.redline * PerformanceTelemetry.RPM_SCALE);
        for (int i = 0; i < fonts.length; ++i) fonts[i] = StudioFonts.get(context, i);
        plate = StudioPlate.face(context, look, track);
        if (!signature) tintMaterial(style.theme);
    }

    // Map the luminance of the etching to the saved palette, independent of the
    // selected face. Paperwhite has a light surface with dark engraved lines.
    private void tintMaterial(DashboardPalette p) {
        float[] matrix = new float[20];
        boolean paper = look == InstrumentStyle.PAPER;
        for (int i = 0; i < 3; i++) {
            int shift = 16 - i*8;
            int base = (p.background >> shift) & 255;
            int panel = (p.panel >> shift) & 255;
            int highlight = (p.dim >> shift) & 255;
            float delta = (highlight * .20f + panel * .80f - base) / 255f;
            if (paper) delta = -delta;
            matrix[i*5] = .27f * delta;
            matrix[i*5+1] = .63f * delta;
            matrix[i*5+2] = .10f * delta;
            matrix[i*5+4] = base - (paper ? 255f * delta : 0);
        }
        matrix[18] = 1;
        plateInk.setColorFilter(new ColorMatrixColorFilter(matrix));
    }

    final void material() {
        bounds.set(0, 0, 1920, 720);
        c.drawBitmap(plate, null, bounds, plateInk);
    }

    int color(int rgb) {
        if ((rgb & 0xff000000) == 0) rgb |= 0xff000000;
        if (signature) return rgb;
        DashboardPalette p = style.theme;
        int red = Color.red(rgb), green = Color.green(rgb), blue = Color.blue(rgb);
        int level = (red + 2*green + blue)/4;
        int chroma = Math.max(red, Math.max(green,blue)) - Math.min(red, Math.min(green,blue));
        int mapped;
        if (look == InstrumentStyle.TWIN && ((rgb & 0xffffff) == 0x191d1a || (rgb & 0xffffff) == 0x393831))
            mapped = p.text; // Engraving on the face, not a dark panel or a shadow.
        else if (red > 162 && red > green * 2 && red > blue * 1.35f) mapped = style.redFill();
        else if (look == InstrumentStyle.PAPER) {
            mapped = level < 64 ? p.text : level < 134 ? p.dim : level < 205 ? p.border : p.panel;
        } else if (level < 54) mapped = p.panel;
        else if (level < 108 && chroma < 82) mapped = p.border;
        else if (chroma >= 59) mapped = p.accent;
        else mapped = level >= 216 ? p.text : p.dim;
        return (rgb & 0xff000000) | (mapped & 0xffffff);
    }

    void fill(int rgb) {
        brush.setShader(null);
        brush.setColor(color(rgb));
        brush.setStyle(Paint.Style.FILL);
    }

    void stroke(int rgb, float width) {
        fill(rgb);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(width);
        brush.setStrokeCap(Paint.Cap.BUTT);
        brush.setStrokeJoin(Paint.Join.MITER);
    }

    void box(float x,float y,float w,float h,int rgb) {
        fill(rgb); c.drawRect(x,y,x+w,y+h,brush);
    }
    void line(float x,float y,float x2,float y2,int rgb,float width) {
        stroke(rgb,width); c.drawLine(x,y,x2,y2,brush);
    }
    void dot(float x,float y,float r,int rgb) {
        fill(rgb); c.drawCircle(x,y,r,brush);
    }
    void ring(float x,float y,float r,int rgb,float width) {
        stroke(rgb,width); c.drawCircle(x,y,r,brush);
    }
    void arc(float x,float y,float r,float from,float to,int rgb,float width) {
        if (!(to > from)) return;
        bounds.set(x-r,y-r,x+r,y+r);
        stroke(rgb,width); c.drawArc(bounds,from-90,to-from,false,brush);
    }
    static float px(float x,float r,float a) { return x + r * (float)Math.sin(Math.toRadians(a)); }
    static float py(float y,float r,float a) { return y - r * (float)Math.cos(Math.toRadians(a)); }
    void tick(float x,float y,float a,float r1,float r2,int rgb,float width) {
        float dx = px(0,1,a), dy = py(0,1,a);
        line(x+dx*r1,y+dy*r1,x+dx*r2,y+dy*r2,rgb,width);
    }
    static float clamp(float v) { return Math.max(0,Math.min(1,v)); }
    void tri(float x,float y,float x2,float y2,float x3,float y3,int rgb) {
        quad(x,y,x2,y2,x3,y3,x3,y3,rgb);
    }
    void quad(float x,float y,float x2,float y2,float x3,float y3,float x4,float y4,int rgb) {
        polygon.rewind(); polygon.moveTo(x,y); polygon.lineTo(x2,y2);
        polygon.lineTo(x3,y3); polygon.lineTo(x4,y4); polygon.close();
        fill(rgb); c.drawPath(polygon,brush);
    }
    void icon(int icon,float x,float y,float size,int rgb) {
        int saved = c.save();
        c.translate(x-size/2,y-size/2); c.scale(size/32,size/32);
        stroke(rgb,2.1f); brush.setStrokeCap(Paint.Cap.ROUND); brush.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(StudioIcons.get(icon),brush); c.restoreToCount(saved);
    }

    float width(int font,String value,float size,float spacing) {
        type.setTypeface(fonts[font]); type.setTextSize(size);
        return type.measureText(value) + Math.max(0,value.length()-1)*spacing;
    }
    void text(int font,float x,float y,String value,float size,int rgb,int anchor,float spacing,float limit) {
        scaleText(font,x,y,value,size,rgb,anchor,spacing,limit,1);
    }
    private int textInk(int rgb) {
        if (!signature && look == InstrumentStyle.SPLIT && (rgb & 0xffffff) == 0x111512) return style.theme.text;
        return color(rgb);
    }
    void scaleText(int font,float x,float y,String value,float size,int rgb,int anchor,float spacing,float limit,float sx) {
        type.setColor(textInk(rgb));
        drawType(font,x,y,value,size,anchor,spacing,limit,sx);
    }
    void selectorText(int font, float x, float y, String value, float size, int rgb, float spacing, float limit) {
        type.setColor(!signature && look == InstrumentStyle.PAPER
                ? DashboardPalette.preferredText(style.redFill()) : textInk(rgb));
        // Dim after palette mapping, even when accent and dim coincide. Keep more contrast
        // on custom surfaces and on Vector's bright red shield.
        if (dimSelector) type.setAlpha(!signature ? 204 : look == InstrumentStyle.VECTOR ? 230 : 168);
        drawType(font, x, y, value, size, MID, spacing, limit, 1);
    }
    private void drawType(int font,float x,float y,String value,float size,int anchor,float spacing,float limit,float sx) {
        if (limit <= 0 || value == null || value.isEmpty()) return;
        if (compact && size < 28) size = Math.min(28, size*1.15f);
        type.setTypeface(fonts[font]); type.setTextSize(size);
        int n = value.length();
        if (n > advances.length) spacing = 0;
        float w = 0;
        if (spacing != 0) {
            type.getTextWidths(value, advances);
            for (int i = 0; i < n; i++) w += advances[i] + spacing;
        } else w = type.measureText(value);
        if (w <= 0) return;
        sx = Math.min(sx, limit / (w + (font == ITALIC ? .06f*size : 0)));
        int saved = c.save();
        c.translate(x, y); c.scale(sx, 1);
        float pos = anchor == MID ? -w/2 : anchor == RIGHT ? -w : 0;
        if (spacing == 0) c.drawText(value,pos,0,type);
        else for (int i = 0; i < n; ++i) {
            c.drawText(value,i,i+1,pos,0,type);
            pos += advances[i] + spacing;
        }
        c.restoreToCount(saved);
    }
    void neon(float x,float y,String value,float size,int rgb,float limit) {
        int saved = c.save();
        c.translate(x,y); c.skew(-.176327f,0);
        text(OXB,4,6,value,size,0xce1d88,MID,-5,limit);
        type.setStyle(Paint.Style.STROKE); type.setStrokeWidth(5);
        text(OXB,0,0,value,size,0x180b2b,MID,-5,limit);
        type.setStyle(Paint.Style.FILL);
        text(OXB,0,0,value,size,rgb,MID,-5,limit);
        c.restoreToCount(saved);
    }

    private static final int[] LED = {63,6,91,79,102,109,125,7,127,111};
    private static final Path[] SEGMENTS = makeSegments();
    private static Path[] makeSegments() {
        float[] horizontal = {10,0,44,0,49,5,42,12,12,12,5,5};
        float[] vertical = {4,7,12,15,12,41,5,48,0,43,0,12};
        float[] center = {6,50,13,44,41,44,48,50,41,56,13,56};
        Path[] shapes = new Path[7];
        for (int i=0; i<7; i++) {
            Path p = shapes[i] = new Path();
            float[] a = i==6 ? center : i==0 || i==3 ? horizontal : vertical;
            for (int j=0; j<a.length; j+=2) {
                float x = i==1 || i==2 ? 54-a[j] : a[j];
                float y = i>=2 && i<=4 ? 100-a[j+1] : a[j+1];
                if (j==0) p.moveTo(x,y); else p.lineTo(x,y);
            }
            p.close();
        }
        return shapes;
    }
    void segments(float cx,float cy,String value,float height,int rgb,int slots,int ghost,float maxWidth) {
        int count=0, decimals=0;
        for (int i=0; i<value.length(); i++) {
            char ch = value.charAt(i);
            if (ch=='.') decimals++; else if (ch!=',') count++;
        }
        int pad = value.equals(PerformanceTelemetry.UNAVAILABLE) ? 0 : Math.max(0,slots-count);
        float w = (count+pad)*65 + decimals*15 - 11;
        int saved = c.save();
        c.translate(cx,cy-height/2); c.scale(Math.min(height/100,maxWidth/(w+9)),height/100);
        c.skew(-.087489f,0); c.translate(4.4f-w/2,0);
        for (int i=-pad; i<value.length(); i++) {
            char ch = i<0 ? ' ' : value.charAt(i);
            if (ch==',') continue;
            if (ch=='.') { box(-5,88,12,12,rgb); c.translate(15,0); continue; }
            int mask = ch>='0' && ch<='9' ? LED[ch-'0'] : ch==' ' ? 0 : 64;
            for (int j=0; j<7; j++) {
                fill((mask & (1<<j))==0 ? ghost : rgb);
                c.drawPath(SEGMENTS[j],brush);
            }
            c.translate(65,0);
        }
        c.restoreToCount(saved);
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import one.ndash.MyDashLayout.Face;

/** Stateless with respect to readings. A canvas shares its drawing tools between tiles. */
final class GaugeArt {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics font = new Paint.FontMetrics();
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final DashboardPalette colors;
    private int accent;
    private MyDashArt design;
    private final float dp;

    GaugeArt(DashStyle style, int signal) {
        colors = style.theme;
        accent = signal;
        dp = style.dp(10) / 10f;
        pen.setTextAlign(Paint.Align.CENTER);
    }

    // A configured tile temporarily borrows the shared pens. Never leak its colour into another tile or icon.
    void draw(Canvas c, Face face, float w, float h, float level, boolean signed,
              String number, String unit, String reading, MyDashArt design) {
        int original = accent;
        this.design = design;
        if (design != null) accent = design.accent;
        try {
            draw(c, face, w, h, level, signed, number, unit, reading);
        } finally {
            this.design = null;
            accent = original;
        }
    }

    /** Level is normalized in base units, NaN means no sample. Signed scales start at center. */
    void draw(Canvas c, Face face, float w, float h, float level, boolean signed,
              String number, String unit, String reading) {
        if (w < 1 || h < 1) return;
        float origin = signed ? .5f : 0f;
        switch (face) {
            case LED: led(c, w, h, number, unit); break;
            case CHEVRONS: case RULER: case DOTS: case WEDGE:
                strip(c, face, w, h, origin, level, reading); break;
            case TWIN: case TOWER: upright(c, face, w, h, origin, level, reading); break;
            case HALO: case TURBINE: ring(c, face, w, h, origin, level, number, unit); break;
            case NEEDLE: needle(c, w, h, level, reading); break;
            case HEX: hex(c, w, h, origin, level, reading); break;
            case POD: pod(c, w, h, origin, level, number, unit); break;
            default: throw new IllegalArgumentException("Not a custom gauge face");
        }
    }

    // Picker icons only: isolated artwork, no frame, unit or data source.
    void icon(Canvas c, Face face, float w, float h) {
        if (w <= 0 || h <= 0) return;
        float x = w * .5f, y = h * .5f, r = Math.min(x, y) * .9f;
        switch (face) {
            case AUTO:
                arc(c, x-r, y-r, x+r, y+r, 145, 250, dp*2, 0, .71f);
                label(c, "A", x, y, r, r, false);
                break;
            case PIT_BOARD:
                for (int i = -1; i <= 1; i += 2) {
                    float dx = x + i*r*.67f;
                    fill(colors.track);
                    c.drawRect(dx-r*.6f, y-r, dx+r*.6f, y+r, pen);
                    fill(accent);
                    c.drawRect(dx-r*.5f, y+r*.80f, dx+r*.5f, y+r*.92f, pen);
                    label(c, "8", dx, y, r, r*1.42f, false);
                }
                break;
            case PEAK_BAR: case BALANCE:
                fill(colors.track);
                c.drawRect(0, h*.35f, w, h*.65f, pen);
                fill(accent);
                c.drawRect(face == Face.BALANCE ? x : 0, h*.35f, w*.73f, h*.65f, pen);
                line(colors.text, dp*2);
                float mark = face == Face.BALANCE ? x : w*.86f;
                c.drawLine(mark, h*.17f, mark, h*.83f, pen);
                break;
            case TRACE:
                line(colors.border, dp);
                c.drawLine(0, h*.90f, w, h*.90f, pen);
                line(accent, dp*2);
                path.rewind();
                path.moveTo(0, h*.70f);
                path.lineTo(w*.23f, h*.38f);
                path.lineTo(w*.43f, h*.62f);
                path.lineTo(w*.72f, h*.15f);
                path.lineTo(w*.95f, h*.41f);
                c.drawPath(path, pen);
                break;
            case RACE_TACH:
                float pitch = w/14;
                for (int i = 0; i < 13; i++) {
                    line(i < 9 ? accent : colors.track, pitch*.64f);
                    c.drawLine((i+.5f)*pitch, h*.88f, (i+1)*pitch, h*(.65f - .04f*i), pen);
                }
                break;
            case REV_LAMPS:
                for (int i = 0; i < 8; i++) {
                    fill(i == 3 || i == 4 ? colors.track : accent);
                    c.drawCircle((i+.5f)*w/8, y, Math.min(r*.5f, w*.047f), pen);
                }
                break;
            case G_TRACE:
                line(colors.dim, dp);
                c.drawCircle(x, y, r, pen);
                c.drawCircle(x, y, r*.5f, pen);
                c.drawLine(x-r, y, x+r, y, pen);
                c.drawLine(x, y-r, x, y+r, pen);
                fill(accent);
                c.drawCircle(x+r*.41f, y-r*.49f, r*.21f, pen);
                break;
            case DIGITAL:
                fill(accent);
                c.drawRect(0, h*.12f, dp*2, h*.88f, pen);
                label(c,"88",x,y,w,h*.77f,false);
                break;
            case SEGMENTS: case MOTORSPORT:
                label(c,"88",x,h*.38f,w,h*.62f,false);
                int n = face == Face.SEGMENTS ? 12 : 1;
                for (int i=0; i<n; i++) {
                    float left = w*i/n, right = w*(i+1)/n - (n > 1 ? dp*2 : 0);
                    fill(colors.track);
                    c.drawRect(left,h*.80f,right,h*.97f,pen);
                    fill(accent);
                    if (left < w*.66f) c.drawRect(left,h*.80f,Math.min(w*.66f,right),h*.97f,pen);
                }
                break;
            case SWEEP:
                arc(c,w*.08f,h*.12f,w*.92f,h*1.28f,200,140,dp*3,0,.66f);
                label(c,"88",x,h*.65f,w*.6f,h*.57f,false);
                break;
            case RETRO:
                arc(c,x-r,y-r,x+r,y+r,138,264,dp*2,0,Float.NaN);
                line(accent,dp*2);
                c.drawLine(x+r*.42f,y-r*.55f,x+r*.68f,y-r*.9f,pen);
                label(c,"88",x,y,r*1.35f,r*.80f,false);
                break;
            case STEERING_ROAD:
                line(colors.dim,dp*2);
                c.drawLine(w*.14f,h,w*.41f,0,pen);
                c.drawLine(w*.86f,h,w*.59f,0,pen);
                line(accent,dp*2);
                c.drawLine(x,h,x,h*.6f,pen);
                c.drawLine(x,h*.38f,x,h*.15f,pen);
                break;
            default:
                draw(c,face,w,h,.66f,false,"88","","88");
        }
    }

    private void fill(int color) {
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(color);
    }

    private void line(int color, float width) {
        pen.setStyle(Paint.Style.STROKE);
        pen.setColor(color);
        pen.setStrokeWidth(Math.max(1, width));
    }

    private void label(Canvas c, String s, float x, float y, float width, float size, boolean small) {
        if (s.isEmpty() || width <= 0 || size <= 0) return;
        fill(small ? colors.dim : colors.text);
        pen.setTypeface(small ? DashStyle.LABEL : DashStyle.DIGITS);
        pen.setTextSize(Math.min(size, dp * (small ? 17 : 54)));
        float px = pen.measureText(s);
        if (px > width) pen.setTextSize(pen.getTextSize() * width / px);
        if (!small && design != null) pen.setTextSize(pen.getTextSize() * design.scale);
        pen.getFontMetrics(font);
        c.drawText(s, x, y - (font.ascent + font.descent) * .5f, pen);
    }

    // A real seven-segment typeface. Keep the formatter's sign, decimal and grouping marks.
    private static final int[] MASK = {0x3f,0x06,0x5b,0x4f,0x66,0x6d,0x7d,0x07,0x7f,0x6f};
    private static final float[] BARS = {
        .08f,0,.49f,0, .55f,.06f,.55f,.44f, .55f,.56f,.55f,.94f, .08f,1,.49f,1,
        .02f,.56f,.02f,.94f, .02f,.06f,.02f,.44f, .08f,.5f,.49f,.5f
    };

    private void led(Canvas c, float w, float h, String digits, String unit) {
        float span = 0;
        for (int i=0; i<digits.length(); i++) {
            char ch = digits.charAt(i);
            span += ch == '.' || ch == ',' ? .21f : .76f;
        }
        float unitSpace = unit.isEmpty() ? 0 : Math.min(dp*72, Math.min(w * .26f, h * 1.4f));
        float scale = Math.min(Math.min(68*dp, h*.73f), (w-unitSpace)/(span+.10f));
        if (design != null) scale *= design.scale;
        float x = (w - unitSpace - scale*span)*.5f;
        int save = c.save();
        c.translate(x+scale*.06f, h*.48f-scale*.50f);
        c.scale(scale,scale);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(.093f);
        for (int i=0; i<digits.length(); i++) {
            char ch = digits.charAt(i);
            pen.setColor(accent);
            if (ch == '.' || ch == ',') {
                c.drawLine(.04f,.91f,.04f,1,pen);
                if (ch == ',') c.drawLine(.04f,.99f,-.02f,1.11f,pen);
                c.translate(.21f,0);
                continue;
            }
            int mask = ch >= '0' && ch <= '9' ? MASK[ch-'0'] : 0x40;
            for (int b=0; b<7; b++) {
                pen.setColor(accent);
                if ((mask & (1 << b)) == 0) pen.setAlpha(38);
                int j = b * 4;
                c.drawLine(BARS[j], BARS[j+1], BARS[j+2], BARS[j+3], pen);
            }
            c.translate(.76f,0);
        }
        c.restoreToCount(save);
        float suffix = design == null ? scale*.46f : Math.max(scale*.46f, Math.min(dp*8,h*.4f));
        label(c,unit,x+span*scale+unitSpace*.5f,h*.68f,unitSpace*.94f,suffix,true);
    }

    private static boolean lit(float pos, float origin, float level) {
        return pos >= Math.min(origin,level) && pos <= Math.max(origin,level);
    }

    private void strip(Canvas c, Face face, float w, float h, float origin, float level, String value) {
        float rail = Math.min(dp * (face == Face.WEDGE ? 30 : 20), h * .32f);
        float bottom = h - Math.min(dp*3, h*.06f), top = bottom - rail;
        label(c,value,w*.5f,top*.47f,w,top*.82f,false);
        int count = face == Face.CHEVRONS ? 14 : face == Face.DOTS ? 24 : 32;
        float pitch = w/count;
        if (face == Face.RULER) {
            line(colors.track,2*dp);
            c.drawLine(0,bottom,w,bottom,pen);
            for (int i=0; i<=count; i++) {
                float x = pitch*i;
                line(lit((float)i/count,origin,level) ? accent : colors.dim, i%4 == 0 ? 2*dp : dp);
                c.drawLine(x,bottom,x,bottom-rail*(i%8==0 ? 1 : i%4==0 ? .7f : .36f),pen);
            }
        } else {
            for (int i=0; i<count; i++) {
                float mid=(i+.5f)/count, x=i*pitch;
                fill(lit(mid,origin,level) ? accent : colors.track);
                if (face == Face.DOTS) {
                    float radius=Math.min(pitch*.33f,rail*.20f);
                    c.drawCircle(x+pitch*.5f,top+rail*.25f,radius,pen);
                    c.drawCircle(x+pitch*.5f,top+rail*.75f,radius,pen);
                } else if (face == Face.WEDGE) {
                    float amount = origin == 0 ? mid : Math.abs(mid-.5f)*2;
                    c.drawRect(x+pitch*.08f,bottom-rail*(.18f+.82f*amount),x+pitch*.92f,bottom,pen);
                } else {
                    float tip = Math.min(rail*.40f,pitch*.42f);
                    if (mid < origin) { x+=pitch; tip=-tip; }
                    float end=x+(mid<origin ? -pitch : pitch)*.89f-tip;
                    path.rewind();path.moveTo(x,top);path.lineTo(end,top);
                    path.lineTo(end+tip,top+rail*.5f);path.lineTo(end,bottom);
                    path.lineTo(x,bottom);path.lineTo(x+tip,top+rail*.5f);path.close();
                    c.drawPath(path,pen);
                }
            }
        }
        if (origin > 0) {
            line(colors.dim,dp);
            c.drawLine(w*.5f,top,w*.5f,bottom,pen);
        }
        if (design != null) design.railMarks(c, w, top, bottom);
        if (Float.isNaN(level)) return;
        float x=w*level;
        if (face == Face.RULER) {
            float d=Math.min(dp*5,rail*.36f);
            path.rewind();path.moveTo(x-d,top);path.lineTo(x+d,top);path.lineTo(x,top+d*1.4f);path.close();
            fill(accent);c.drawPath(path,pen);
        }
        line(colors.text,dp*1.6f);
        c.drawLine(x,top,x,bottom,pen);
    }

    private void upright(Canvas c, Face face, float w, float h, float origin, float level, String value) {
        float inset=h*.07f, range=h-inset*2, start=h-inset-range*origin, y=h-inset-range*level;
        if (face == Face.TWIN) {
            float bar=Math.min(w*.16f,h*.7f);
            int count = h > dp*72 ? 14 : 8;
            float row=range/count;
            for (int i=0; i<count; i++) {
                float top=inset+(count-i-1)*row;
                fill(lit((i+.5f)/count,origin,level) ? accent : colors.track);
                c.drawRect(0,top+row*.10f,bar,top+row*.85f,pen);
                c.drawRect(w-bar,top+row*.10f,w,top+row*.85f,pen);
            }
            if (!Float.isNaN(level)) {
                line(colors.text,dp*2);c.drawLine(0,y,bar,y,pen);c.drawLine(w-bar,y,w,y,pen);
            }
            if (design != null) {
                twinMark(c, w, bar, h - inset - range * design.low);
                twinMark(c, w, bar, h - inset - range * design.high);
            }
            float gap = design == null ? dp*8 : Math.min(dp*8, w*.06f);
            label(c,value,w*.5f,h*.49f,w-bar*2-gap,h*.7f,false);
        } else {
            float x=w*.15f, half=Math.min(w*.055f,dp*16);
            fill(colors.track);c.drawRect(x-half,inset,x+half,h-inset,pen);
            for (int i=0;i<=10;i++) {
                float at=inset+i*range/10;
                line(colors.dim,dp);c.drawLine(x-half*(i%5==0?2.2f:1.7f),at,x-half*1.2f,at,pen);
            }
            if (!Float.isNaN(level)) {
                fill(accent);c.drawRect(x-half,Math.min(y,start),x+half,Math.max(y,start),pen);
                line(colors.text,dp*2);c.drawLine(x-half*1.25f,y,x+half*1.6f,y,pen);
            }
            label(c,value,w*.63f,h*.5f,w*.70f,h*.55f,false);
        }
    }

    private void twinMark(Canvas c, float w, float bar, float y) {
        if (Float.isNaN(y)) return;
        design.mark(c, 0, y, bar, y);
        design.mark(c, w - bar, y, w, y);
    }

    private void arc(Canvas c, float left, float top, float right, float bottom, float start,
                     float sweep, float weight, float origin, float level) {
        box.set(left,top,right,bottom);
        line(colors.track,weight);c.drawArc(box,start,sweep,false,pen);
        if (!Float.isNaN(level)) {
            line(accent,weight);
            c.drawArc(box,start+sweep*Math.min(origin,level),sweep*Math.abs(level-origin),false,pen);
        }
    }

    private void ring(Canvas c, Face face, float w, float h, float origin, float level, String number, String unit) {
        float x=w*.5f,y=h*.52f,r=Math.min(w*.46f,h*.46f);
        float start=120, travel=300;
        if (face==Face.HALO) {
            arc(c,x-r,y-r,x+r,y+r,start,travel,r*.126f,origin,level);
            line(colors.border,dp);c.drawCircle(x,y,r*.82f,pen);
        } else {
            int save=c.save();c.translate(x,y);c.rotate(start);
            for (int i=0;i<48;i++) {
                line(lit((i+.5f)/48,origin,level)?accent:colors.track, r*.064f);
                c.drawLine(r*.78f,0,r*.995f,r*.09f,pen);c.rotate(travel/48);
            }
            c.restoreToCount(save);
        }
        if (!Float.isNaN(level)) {
            int save=c.save();c.rotate(start+travel*level,x,y);
            fill(colors.text);c.drawCircle(x+r,y,r*.083f,pen);
            fill(accent);c.drawCircle(x+r,y,r*.044f,pen);c.restoreToCount(save);
        }
        if (design != null) design.radialMarks(c, x, y, r, start, travel);
        label(c,number,x,y-r*.10f,r*1.36f,r*.60f,false);
        label(c,unit,x,y+r*.39f,r*1.05f,r*(design == null ? .27f : .33f),true);
    }

    private void needle(Canvas c, float w, float h, float level, String value) {
        float r=Math.min(w*.46f,h*.57f), x=w*.5f, y=h*.61f;
        int save=c.save();c.translate(x,y);c.rotate(200);
        for (int i=0; i<=28; i++) {
            line(i%4==0 ? colors.text : colors.dim, i%4==0 ? dp*2 : dp);
            c.drawLine(r*(i%4==0 ? .78f : .91f),0,r,0,pen);c.rotate(5);
        }
        c.restoreToCount(save);
        if (!Float.isNaN(level)) {
            save=c.save();c.translate(x,y);c.rotate(200+140*level);
            path.rewind();path.moveTo(0,-r*.053f);path.lineTo(r*.97f,0);path.lineTo(0,r*.053f);path.close();
            fill(accent);c.drawPath(path,pen);c.restoreToCount(save);
        }
        fill(colors.text);c.drawCircle(x,y,r*.085f,pen);fill(colors.panel);c.drawCircle(x,y,r*.045f,pen);
        label(c,value,x,h*.83f,w,h*.30f,false);
    }

    // Straight facets leave the central readout clear even on a wide, short tile.
    private static final float[] OUTLINE={.30f,.93f,.12f,.93f, .12f,.93f,.02f,.50f,
        .02f,.50f,.12f,.07f, .12f,.07f,.50f,.07f, .50f,.07f,.88f,.07f, .88f,.07f,.98f,.50f,
        .98f,.50f,.88f,.93f, .88f,.93f,.70f,.93f};
    private void hex(Canvas c, float w, float h, float origin, float level, String value) {
        float width=Math.min(w,h*2.65f), x=(w-width)*.5f, weight=Math.min(dp*6,h*.062f);
        for (int i=0; i<8; i++) {
            int j=i*4;
            float sx=x+width*OUTLINE[j],sy=h*OUTLINE[j+1],dx=x+width*OUTLINE[j+2]-sx,dy=h*OUTLINE[j+3]-sy;
            line(colors.track,weight);c.drawLine(sx,sy,sx+dx,sy+dy,pen);
            if (Float.isNaN(level)) continue;
            float a=Math.max(0,Math.min(level,origin)*8-i), b=Math.min(1,Math.max(level,origin)*8-i);
            if (b>a) { line(accent,weight);c.drawLine(sx+dx*a,sy+dy*a,sx+dx*b,sy+dy*b,pen); }
            float t=level*8-i;
            if (t>=0 && t<=1) { fill(colors.text);c.drawCircle(sx+dx*t,sy+dy*t,weight*.85f,pen); }
        }
        if (design != null) {
            hexMark(c, x, width, h, design.low);
            hexMark(c, x, width, h, design.high);
        }
        label(c,value,w*.5f,h*.50f,width*.70f,h*.47f,false);
    }

    private void hexMark(Canvas c, float left, float w, float h, float pos) {
        if (Float.isNaN(pos)) return;
        int segment = Math.min(7, (int)(pos * 8)), j = segment * 4;
        float f = pos * 8 - segment;
        float x = left + w * (OUTLINE[j] + f * (OUTLINE[j + 2] - OUTLINE[j]));
        float y = h * (OUTLINE[j + 1] + f * (OUTLINE[j + 3] - OUTLINE[j + 1]));
        float d = Math.min(5 * dp, h * .055f);
        if (segment == 1 || segment == 2 || segment == 5 || segment == 6) design.mark(c, x - d, y, x + d, y);
        else design.mark(c, x, y - d, x, y + d);
    }

    private void pod(Canvas c, float w, float h, float origin, float level, String number, String unit) {
        float r=Math.min(w*.28f,h*.46f),x=r*1.16f,y=h*.5f;
        arc(c,x-r,y-r,x+r,y+r,105,150,r*.20f,origin,level);
        int save=c.save();c.translate(x,y);c.rotate(105);
        for (int i=0; i<=10; i++) {
            line(colors.dim,dp);c.drawLine(r*(i%5==0?.59f:.72f),0,r*.84f,0,pen);c.rotate(15);
        }
        c.restoreToCount(save);
        if (!Float.isNaN(level)) {
            save=c.save();c.translate(x,y);c.rotate(105+150*level);line(colors.text,r*.05f);
            c.drawLine(r*.52f,0,r*1.12f,0,pen);c.restoreToCount(save);
        }
        if (design != null) design.radialMarks(c, x, y, r, 105, 150);
        label(c,number,(x+w)*.5f,h*.41f,(w-x)*.92f,h*.54f,false);
        label(c,unit,(x+w)*.5f,h*.78f,(w-x)*.9f,h*.19f,true);
    }
}
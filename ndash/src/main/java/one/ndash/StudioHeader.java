// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import one.ndash.InstrumentPreview.Page;

/** Native corner controls. They sit over the empty wings, not above a shortened dial.
 * The settings target and local clock are independent of the Exit mark. */
final class StudioHeader extends ViewGroup {
    final LinearLayout brand;
    final TextView mode, caption;
    final HeaderArtwork.ParkingBrake brake;
    final View settings;
    private final View divider;
    private final TextView clock, title;
    private final InstrumentStyle look;
    private final boolean canvasPage, sport, wedge;
    private final int split, start, logoInk, cogInk, modeSize, pageSize;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark = new Path(), slash = new Path();

    StudioHeader(Context context, DashStyle style, Page page, TextView localTime) {
        super(context);
        look = style.instruments;
        DashboardPalette p = style.theme;
        boolean signature = look.signature(p);
        canvasPage = page == Page.MY_DASH;
        wedge = look == InstrumentStyle.SPLIT || look == InstrumentStyle.VECTOR;
        sport = wedge || look == InstrumentStyle.GLOW && !canvasPage;
        boolean digital = look == InstrumentStyle.FLIGHT || look == InstrumentStyle.PULSE || look == InstrumentStyle.NIGHTSHIFT;
        int font = sport ? StudioFonts.ITALIC : digital ? StudioFonts.MONO
                : look == InstrumentStyle.APEX ? (canvasPage ? StudioFonts.OX : StudioFonts.UIB)
                : canvasPage && look == InstrumentStyle.TWIN ? StudioFonts.COND : StudioFonts.GRO;
        int fg = p.text, secondary = p.dim;
        if (signature && !canvasPage) switch (look) {
            case APEX: secondary = 0xffb5d1e7; break;
            case SPLIT: secondary = 0xffbfc6c9; break;
            case NIGHTSHIFT: fg = secondary = 0xffffd694; break;
            case TWIN: fg = 0xfffff2d3; secondary = 0xffeacd91; break;
            case GLOW: fg = 0xfffff1f9; secondary = 0xff63eff4; break;
            case VECTOR: secondary = 0xffbfbdc2; break;
            case PAPER: fg = 0xff121513; secondary = 0xff48504f; break;
            case PULSE: secondary = 0xffa1b7c2; break;
            case FLIGHT: fg = 0xffa1ffab; secondary = 0xff5ddc94; break;
            default: break;
        }
        logoInk = wedge && signature ? 0xff111415 : fg;
        cogInk = look == InstrumentStyle.VECTOR && !canvasPage && signature ? 0xffff6b4a : fg;
        start = canvasPage ? (wedge ? 205 : 158) : look == InstrumentStyle.APEX ? 143
                : look == InstrumentStyle.VECTOR ? 217 : look == InstrumentStyle.SPLIT ? 172
                : look == InstrumentStyle.NIGHTSHIFT ? 154 : 149;
        split = canvasPage ? start + 238 : look == InstrumentStyle.APEX ? 356
                : look == InstrumentStyle.VECTOR ? 448 : look == InstrumentStyle.SPLIT ? 400
                : look == InstrumentStyle.NIGHTSHIFT ? 390 : 382;
        modeSize = canvasPage ? 36 : sport ? 39 : digital ? 32 : 34;
        pageSize = look == InstrumentStyle.APEX ? 25 : sport ? 36 : digital ? 28 : 30;
        // The two original paths are painted under the real Exit target.
        mark.moveTo(1,29); mark.lineTo(14,3); mark.lineTo(25,3); mark.lineTo(36,18);
        mark.lineTo(44,3); mark.lineTo(57,3); mark.lineTo(43,29); mark.lineTo(32,29);
        mark.lineTo(21,14); mark.lineTo(13,29); mark.close();
        slash.moveTo(43,3); slash.lineTo(48,3); slash.lineTo(39,20); slash.lineTo(36,16); slash.close();
        setWillNotDraw(false);
        brand = style.column();
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setFocusable(true);
        int modeInk = (canvasPage && look != InstrumentStyle.PAPER || look == InstrumentStyle.APEX
                || look == InstrumentStyle.NIGHTSHIFT) ? p.accent : fg;
        mode = new TextView(context);
        mode.setTextColor(modeInk);
        mode.setIncludeFontPadding(false);
        mode.setSingleLine(true);
        mode.setTypeface(StudioFonts.get(context,font));
        mode.setAllCaps(!canvasPage && (sport || digital));
        mode.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        caption = style.label("",10,p.dim);
        caption.setSingleLine(true);
        brand.addView(caption,new LinearLayout.LayoutParams(-1,-2));
        brand.addView(mode,new LinearLayout.LayoutParams(-1,-1));
        addView(brand);
        divider = new View(context);
        divider.setBackgroundColor(canvasPage ? p.border : secondary);
        addView(divider);
        clock = localTime;
        clock.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        clock.setTypeface(StudioFonts.get(context,look == InstrumentStyle.APEX ? StudioFonts.OX : font));
        clock.setTextColor(fg);
        clock.setIncludeFontPadding(false);
        addView(clock);
        brake = new HeaderArtwork.ParkingBrake(context,style);
        addView(brake);
        title = new TextView(context);
        title.setTextColor(wedge ? fg : secondary);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setText(canvasPage ? "" : page == Page.TRACK ? "TRACK" : "STREET");
        title.setTypeface(StudioFonts.get(context,font));
        title.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        addView(title);
        // No platform button background: the original cog is drawn on the same artboard.
        settings = new android.widget.ImageButton(context);
        settings.setBackground(feedback(p.accent));
        brand.setBackground(feedback(p.accent));
        settings.setContentDescription("Settings");
        addView(settings);
    }

    private static android.graphics.drawable.StateListDrawable feedback(int accent) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        int wash = 0x33000000 | (accent & 0xffffff);
        states.addState(new int[]{android.R.attr.state_pressed},new android.graphics.drawable.ColorDrawable(wash));
        states.addState(new int[]{android.R.attr.state_focused},new android.graphics.drawable.ColorDrawable(wash));
        return states;
    }

    @Override protected void onDraw(Canvas c) {
        int save = c.save();
        c.scale(getWidth()/1920f,getHeight()/(canvasPage ? 92f : 88f));
        int x = canvasPage ? 39 : look == InstrumentStyle.APEX ? 33 : look == InstrumentStyle.SPLIT ? 32
                : look == InstrumentStyle.VECTOR ? 39 : 40;
        int y = canvasPage ? 21 : look == InstrumentStyle.VECTOR ? 19 : look == InstrumentStyle.APEX || wedge ? 22 : 21;
        float s = canvasPage ? 1.58f : look == InstrumentStyle.VECTOR ? 1.37f : wedge ? 1.4f
                : look == InstrumentStyle.APEX || look == InstrumentStyle.NIGHTSHIFT ? 1.47f : 1.45f;
        c.save(); c.translate(x,y); c.scale(s,s);
        pen.setStyle(Paint.Style.FILL); pen.setColor(logoInk); c.drawPath(mark,pen);
        pen.setColor(0xffee3848); c.drawPath(slash,pen);
        c.restore();
        float size = canvasPage ? 44 : 42;
        c.translate((canvasPage ? 1843 : 1857)-size/2, (canvasPage ? 46 : 44)-size/2);
        c.scale(size/32,size/32);
        pen.setColor(cogInk); pen.setStyle(Paint.Style.STROKE); pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND); pen.setStrokeWidth(canvasPage ? 2.8f : 2.7f);
        c.drawPath(StudioIcons.get(10),pen);
        c.restoreToCount(save);
    }

    @Override protected void onMeasure(int ws,int hs) {
        int w = MeasureSpec.getSize(ws);
        int h = resolveSize(Math.max(w*(canvasPage ? 92 : 88)/1920, Math.min(58,w/16)),hs);
        setMeasuredDimension(w,h);
        float scale = Math.min(w/1920f,h/88f);
        brand.setPadding(start*w/1920,0,0,0);
        // Only live headers supply a qualifier. Keep the preview's full-height centered value.
        boolean qualified = caption.length() != 0;
        caption.setVisibility(qualified ? VISIBLE : GONE);
        mode.getLayoutParams().height = qualified ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT;
        int badgeWidth = (split-8-start)*w/1920;
        if (qualified) fit(caption, scale*20, badgeWidth, "LAST MODE");
        // Reserve the longest title before the first reading, including its uppercase form.
        fit(mode, scale*modeSize, badgeWidth, "N CUSTOM 2");
        fit(title, scale*pageSize, w*140/1920, "STREET");
        exact(brand,(split-8)*w/1920,h);
        exact(divider,Math.max(1,w/960),h*45/100);
        clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(14,scale*(sport ? 41 : 37)));
        float need = Math.max(clock.getPaint().measureText("88:88 PM"),
                clock.getPaint().measureText(clock.getText().toString())) / clock.getTextScaleX();
        clock.setTextScaleX(Math.min(1, Math.max(1,w*154/1920-3) / need));
        exact(clock,w*154/1920,h);
        exact(brake,w*50/1920,h*5/9);
        exact(title,w*140/1920,h);
        exact(settings,w*(canvasPage ? 150 : 124)/1920,h);
    }

    private static void fit(TextView label, float px, int width, String longest) {
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(13,px));
        float need = Math.max(label.getPaint().measureText(longest),
                label.getPaint().measureText(label.getText().toString())) / label.getTextScaleX();
        label.setTextScaleX(Math.min(1, Math.max(1,width-2) / need));
    }
    private static void exact(View child,int w,int h) {
        child.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
    }
    private static void place(View child,int x,int h) {
        int y = (h-child.getMeasuredHeight())/2;
        child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        int w = r-l, h = b-t;
        place(brand,0,h);
        place(divider,split*w/1920,h);
        place(clock,(split+28)*w/1920,h);
        place(brake,(split+184)*w/1920,h);
        place(title,1624*w/1920,h);
        place(settings,w-settings.getMeasuredWidth(),h);
    }
}
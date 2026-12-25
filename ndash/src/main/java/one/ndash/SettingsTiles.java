// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Native category cards. The Activity owns navigation and preference changes. */
final class SettingsTiles {
    enum Icon { TUNE, GARAGE, RPM, LOGS, SIGNAL, GENERAL, COLOR, PAGES, GAUGES, CLOCK, MODES, CANVAS, WHEEL, GRAPH }
    private final LinearLayout body;
    private final DashStyle style;
    private final boolean compact, detail;
    private final int columns;
    private LinearLayout row;
    private int slot;

    SettingsTiles(LinearLayout body, DashStyle style, boolean detail) {
        this.body = body;
        this.style = style;
        this.detail = detail;
        int width = body.getResources().getConfiguration().screenWidthDp;
        compact = width < 820;
        columns = width < 540 ? 1 : detail || width < 1040 ? 2 : 3;
    }

    void add(Icon icon, String title, String hint, Runnable action) {
        if (slot == 0) {
            row = style.row();
            style.below(body, row, body.getChildCount() == 0 ? 0 : compact ? 6 : 10, -2);
        }
        LinearLayout card = style.row();
        style.action(card, v -> action.run());
        card.setContentDescription(title + ". " + hint);
        int x = style.dp(compact ? 11 : 20), y = style.dp(compact ? 6 : 12);
        card.setPadding(x, y, x, y);
        card.setMinimumHeight(style.dp(detail ? (compact ? 59 : 77) : (compact ? 77 : 128)));
        int size = style.dp(compact ? 27 : detail ? 32 : 40);
        card.addView(new Symbol(card.getContext(), icon, style.theme.accent), new LinearLayout.LayoutParams(size, size));
        LinearLayout words = style.column();
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        style.below(words, style.title(title, compact ? 19 : detail ? 22 : 25), 0, -2);
        style.below(words, style.label(hint, compact ? 14 : 16, style.theme.dim), compact ? 2 : 4, -2);
        style.share(card, words, 1, compact ? 12 : 18, -2);
        TextView arrow = style.title("›", 25);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setTextColor(style.theme.dim);
        style.beside(card, arrow, 6);
        style.share(row, card, 1, slot == 0 ? 0 : compact ? 7 : 10, -1);
        slot = (slot + 1) % columns;
    }

    interface Change { void set(boolean enabled); }

    /** Use a single native checkable touch target, not an icon and a separate button. */
    static Switch toggle(LinearLayout body, DashStyle style, String title, String hint, boolean on, Change change) {
        Switch control = new Switch(body.getContext());
        DashboardPalette p = style.theme;
        SpannableString label = new SpannableString(title + "\n" + hint);
        label.setSpan(new ForegroundColorSpan(p.dim), title.length() + 1, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new RelativeSizeSpan(.80f), title.length() + 1, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        control.setText(label);
        control.setTextSize(19);
        control.setTypeface(DashStyle.TITLE);
        control.setTextColor(p.text);
        control.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        control.setBackground(style.box(p.panel, p.border));
        control.setPadding(style.dp(16), style.dp(9), style.dp(16), style.dp(9));
        control.setMinHeight(style.dp(70));
        control.setSwitchPadding(style.dp(16));
        control.setSwitchMinWidth(style.dp(58));
        control.setTextOn("");
        control.setTextOff("");
        GradientDrawable rail = new GradientDrawable();
        rail.setSize(style.dp(58), style.dp(28));
        rail.setCornerRadius(style.dp(14));
        rail.setColor(on ? p.accent : p.track);
        rail.setStroke(style.dp(1), on ? p.accent : p.dim);
        control.setTrackDrawable(rail);
        GradientDrawable knob = new GradientDrawable();
        knob.setShape(GradientDrawable.OVAL);
        knob.setSize(style.dp(28), style.dp(28));
        knob.setColor(DashboardPalette.preferredText(on ? p.accent : p.track));
        knob.setStroke(style.dp(2), on ? p.accent : p.dim);
        control.setThumbDrawable(knob);
        control.setChecked(on);
        control.setContentDescription(title + (on ? ": On" : ": Off"));
        control.setOnCheckedChangeListener((v, enabled) -> change.set(enabled));
        return control;
    }

    /** One consistent, scalable line weight without an icon font or framework vector support. */
    private static final class Symbol extends View {
        private final Icon icon;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        Symbol(Context context, Icon icon, int color) {
            super(context);
            this.icon = icon;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ink.setColor(color);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(1.7f);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
        }
        private void line(Canvas c, float x, float y, float r, float b) { c.drawLine(x, y, r, b, ink); }
        private void rect(Canvas c, int l, int t, int r, int b) {
            box.set(l,t,r,b);
            c.drawRoundRect(box, 1.5f, 1.5f, ink);
        }
        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth() / 24f, getHeight() / 24f);
            switch (icon) {
                case TUNE:
                    for (int i = 0; i < 3; i++) {
                        int y = 5 + i * 7, x = i == 1 ? 16 : 8;
                        line(c,2,y,x-2,y); c.drawCircle(x,y,2,ink); line(c,x+2,y,22,y);
                    }
                    break;
                case GARAGE:
                    line(c,2,8,12,2); line(c,12,2,22,8); line(c,3,8,3,21); line(c,21,8,21,21);
                    rect(c,6,10,18,21); line(c,6,14,18,14); line(c,6,17,18,17); break;
                case RPM: case GAUGES:
                    box.set(2,4,22,24); c.drawArc(box,155,230,false,ink);
                    line(c,12,14,18,8); c.drawCircle(12,14,1.5f,ink); line(c,8,20,16,20); break;
                case LOGS:
                    rect(c,4,3,20,21); for(int y=8;y<=16;y+=4)line(c,8,y,16,y); break;
                case SIGNAL:
                    line(c,2,13,7,13); line(c,7,13,10,4); line(c,10,4,14,20);
                    line(c,14,20,17,10); line(c,17,10,19,13); line(c,19,13,22,13); break;
                case GENERAL:
                    c.drawCircle(12,12,7,ink); c.drawCircle(12,12,2.5f,ink);
                    for(int i=0;i<8;i++){ line(c,12,2,12,5);c.rotate(45,12,12); } break;
                case COLOR:
                    c.drawCircle(9,9,6,ink);c.drawCircle(15,9,6,ink);c.drawCircle(12,15,6,ink);break;
                case PAGES:
                    rect(c,3,3,17,17);line(c,7,21,21,21);line(c,21,21,21,7);line(c,6,8,14,8);line(c,6,12,11,12);break;
                case CLOCK:
                    c.drawCircle(12,12,9.5f,ink);line(c,12,6,12,12);line(c,12,12,17,15);break;
                case MODES:
                    for(int i=0;i<2;i++){int x=5+8*i;line(c,x,5,x+6,12);line(c,x+6,12,x,19);}break;
                case CANVAS:
                    rect(c,3,3,10,10);rect(c,14,3,21,10);rect(c,3,14,10,21);rect(c,14,14,21,21);break;
                case WHEEL:
                    c.drawCircle(12,12,9.5f,ink);c.drawCircle(12,12,2.5f,ink);line(c,3,10,10,11);line(c,14,11,21,10);line(c,12,15,12,21);break;
                case GRAPH:
                    line(c,3,3,3,21);line(c,3,21,22,21);line(c,6,15,11,9);line(c,11,9,15,12);line(c,15,12,21,5);break;
            }
            c.restore();
        }
    }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import one.ndash.DashboardPages.Dashboard;

/** One draft for both the My Dash switch and the page list. Only Finish applies it. */
final class WelcomeSetup {
    interface Host {
        boolean active(WelcomeSetup view);
        void close(boolean save);
    }

    private static final String[] STEPS = {"Welcome", "My Dash", "Pages"};
    private final Host host;
    private final DashStyle s;
    private final DashboardPalette ink;
    private final boolean small;
    private final Context context;
    private final InstrumentPreview example;
    private Bitmap mySample;
    final LinearLayout root;
    DashboardPages pages;
    boolean buttons;
    private int step;

    WelcomeSetup(Context context, DashStyle style, InstrumentPreview example, Host host, Bundle state) {
        this.context = context;
        this.host = host;
        this.example = example;
        s = style;
        ink = s.theme;
        small = s.compact;
        root = s.column();
        root.setBackground(s.backdrop());
        int x = s.dp(small ? 13 : 36), y = s.dp(small ? 6 : 17);
        root.setPadding(x, y, x, y);
        pages = DashboardPages.defaults(false);
        if (state != null) {
            step = Math.max(0, Math.min(2, state.getInt("welcome.step", 0)));
            pages = DashboardPages.restore(state.getString("welcome.pages"), false);
            buttons = state.getBoolean("welcome.buttons", false);
        }
        build();
    }

    void remember(Bundle state) {
        state.putInt("welcome.step", step);
        state.putString("welcome.pages", pages.encode());
        state.putBoolean("welcome.buttons", buttons);
    }

    boolean atIntro() { return step == 0; }

    void back() {
        if (!host.active(this)) return;
        if (atIntro()) host.close(false);
        else { step--; build(); }
    }

    private Button action(String label, String speech, Runnable act) {
        Button b = s.button(label, v -> {
            if (v.getWindowToken() != null && host.active(this)) act.run();
        });
        b.setContentDescription(speech);
        b.setMinHeight(s.dp(48));
        b.setMinimumHeight(s.dp(48));
        b.setPadding(s.dp(4), 0, s.dp(4), 0);
        b.setTextSize(small ? 15 : 19);
        return b;
    }

    private void highlight(Button b, int fill) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, s.box(fill, ink.text));
        bg.addState(new int[]{android.R.attr.state_focused}, s.box(fill, ink.text));
        bg.addState(new int[0], s.box(fill, ink.accent));
        b.setBackground(bg);
        b.setTextColor(DashboardPalette.preferredText(fill));
    }

    private LinearLayout progress() {
        LinearLayout strip = s.row();
        strip.addView(new HeaderArtwork.PerformanceMark(context, ink.text),
                new LinearLayout.LayoutParams(s.dp(small ? 37 : 64), s.dp(small ? 22 : 36)));
        if (!small) s.beside(strip, s.title("SETUP", 22), 12);
        for (int i = 0; i < STEPS.length; i++) {
            boolean here = i == step, done = i < step;
            TextView name = s.title((done ? "✓" : "0" + (i + 1)) + "   " + STEPS[i], small ? 15 : 21);
            name.setGravity(Gravity.CENTER);
            // Reserve the taller checkmark line even before a step is complete.
            name.setMinHeight(s.dp(small ? 20 : 28));
            name.setTextColor(here ? ink.text : ink.dim);
            name.setSelected(here);
            name.setContentDescription("Step " + (i + 1) + " of 3, " + STEPS[i]);
            LinearLayout stage = s.column();
            s.below(stage, name, 0, -2);
            s.below(stage, s.rule(here ? ink.accent : done ? ink.dim : ink.border), small ? 3 : 6, small ? 2 : 3);
            s.share(strip, stage, 1, i == 0 ? (small ? 14 : 44) : (small ? 5 : 10), -2);
        }
        s.beside(strip, s.label("Set up while parked", small ? 14 : 19, ink.dim), small ? 14 : 44);
        return strip;
    }

    private void build() {
        root.removeAllViews();
        if (step != 1) mySample = null;
        s.below(root, progress(), 0, -2);
        if (step == 2) arrange(); else introduce();
        LinearLayout nav = s.row();
        Button back = action(atIntro() ? "Skip setup" : "‹  Back", atIntro() ? "Skip setup" : "Back", this::back);
        s.share(nav, back, 2, 0, small ? 48 : 56);
        if (small && step == 2) s.share(nav, tabButton(), 3, 6, 48);
        else {
            TextView tip = s.label(footerHint(), small ? 14 : 18, ink.dim);
            tip.setGravity(Gravity.CENTER);
            s.share(nav, tip, 4, 4, -2);
        }
        String label = step == 2 ? "Finish" : "Next";
        Button next = action(label + "   ›", label, () -> {
            if (step == 2) host.close(true);
            else { step++; build(); }
        });
        highlight(next, ink.accent);
        next.setTextSize(small ? 18 : 23);
        s.share(nav, next, 2, 6, small ? 48 : 56);
        s.below(root, nav, small ? 5 : 11, -2);
    }

    private String footerHint() {
        if (atIntro()) return "Change pages later in" + (small ? "\n" : " ") + "Settings → Customization";
        if (step == 1) return "Finish saves your choices";
        if (pages.count() == 1) return "Page buttons need at least two visible pages";
        return "Opens on " + pages.start.label + "   ·   " + (buttons ? "Swipe or tap a page button" : "Swipe to switch pages");
    }

    private TextView headline(String prefix, String name, int size) {
        SpannableString title = new SpannableString(prefix + name);
        title.setSpan(new ForegroundColorSpan(ink.accent), prefix.length(), title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView view = s.fitted("", size, ink.text);
        view.setTypeface(StudioFonts.get(context, StudioFonts.ITALIC));
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        view.setText(title);
        view.setContentDescription(title.toString());
        return view;
    }

    private ScrollView centered(LinearLayout column) {
        column.setGravity(Gravity.CENTER_VERTICAL);
        ScrollView scroller = new ScrollView(context);
        scroller.setFillViewport(true);
        scroller.addView(column, new ScrollView.LayoutParams(-1, -2));
        return scroller;
    }

    private void introduce() {
        boolean my = step == 1;
        LinearLayout body = s.row();
        LinearLayout copy = s.column();
        s.below(copy, headline(my ? "Meet " : "Welcome to ", my ? "My Dash" : "NDash", small ? 29 : 54), 0, -2);
        String detail = my ? "Add, move and resize gauges on a blank page." : "Swipe to switch dashboards.";
        s.below(copy, s.label(detail, small ? 16 : 23, ink.text), small ? 7 : 15, -2);
        if (my) {
            String hint = "When parked, hold the page" + (small ? "\n" : " ") + "for 3 seconds to edit.";
            s.below(copy, s.label(hint, small ? 15 : 20, ink.dim), small ? 7 : 12, -2);
            boolean enabled = pages.index(Dashboard.MY_DASH) >= 0;
            LinearLayout options = s.row();
            for (boolean on : new boolean[]{false, true}) {
                Button b = action(on ? "On" : "Off", on ? "My Dash on" : "My Dash off", () -> {
                    if (on == enabled) return;
                    if (!on && pages.count() == 1) pages = pages.primary(Dashboard.STREET);
                    pages = pages.toggle(Dashboard.MY_DASH);
                    build();
                });
                b.setSelected(on == enabled);
                if (b.isSelected()) { highlight(b, ink.track); b.setText("✓   " + b.getText()); }
                s.share(options, b, 1, on ? 6 : 0, small ? 48 : 54);
            }
            s.below(copy, options, small ? 9 : 20, -2);
        } else {
            guide(copy, Dashboard.STREET, "Speed & boost");
            guide(copy, Dashboard.TRACK, "Temps & G-force");
            guide(copy, Dashboard.DRAG, "Timed runs");
        }
        s.share(body, centered(copy), 42, 0, -1);
        s.share(body, preview(my), 58, small ? 14 : 45, -2);
        s.fill(root, body);
    }

    private View preview(boolean my) {
        LinearLayout art = s.panel(small ? 6 : 12);
        LinearLayout caption = s.row();
        icon(caption, my ? Dashboard.MY_DASH : Dashboard.STREET, small ? 19 : 25, ink.accent);
        String label = my ? "MY DASH   /   SAMPLE LAYOUT" : "STREET   /   SAMPLE READINGS";
        TextView title = s.title(label, small ? 13 : 17);
        title.setContentDescription(my ? "My Dash example with sample readings" : "Street example with sample readings");
        s.beside(caption, title, small ? 6 : 10);
        s.share(caption, s.rule(ink.border), 1, small ? 8 : 14, 1);
        s.below(art, caption, 0, -2);
        ImageView photo = new ImageView(context);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setAdjustViewBounds(true);
        // The switch changes only the draft, not the detached example. Reuse it until we leave this step.
        if (my && mySample == null) {
            mySample = example.photo(InstrumentPreview.Page.MY_DASH, InstrumentStyle.CLASSIC, ink, false);
        }
        photo.setImageBitmap(my ? mySample
                : example.photo(InstrumentPreview.Page.STREET, InstrumentStyle.CLASSIC, ink, false));
        photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        s.below(art, photo, small ? 6 : 10, -2);
        return art;
    }

    private void guide(LinearLayout parent, Dashboard page, String hint) {
        LinearLayout row = s.row();
        icon(row, page, small ? 22 : 32, ink.accent);
        TextView name = s.title(page.label, small ? 17 : 23);
        name.setMinWidth(s.dp(small ? 51 : 85));
        s.beside(row, name, small ? 8 : 14);
        s.share(row, s.label(hint, small ? 15 : 21, ink.dim), 1, small ? 4 : 9, -2);
        s.below(parent, row, small ? 9 : 15, -2);
    }

    private void icon(LinearLayout row, Dashboard page, int dp, int color) {
        int size = s.dp(dp);
        row.addView(new PageIcon(context, page, color), new LinearLayout.LayoutParams(size, size));
    }

    /** Decorative page keys. No live values, bitmap assets or frame callbacks. */
    private static final class PageIcon extends View {
        private final Dashboard page;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dial = new RectF(3, 4, 21, 22);

        PageIcon(Context context, Dashboard page, int color) {
            super(context);
            this.page = page;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            pen.setColor(color);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(1.8f);
            pen.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(getWidth() / 24f, getHeight() / 24f);
            switch (page) {
                case STREET:
                    c.drawLine(3, 20, 8, 4, pen);
                    c.drawLine(21, 20, 16, 4, pen);
                    c.drawLine(12, 5, 12, 8, pen);
                    c.drawLine(12, 13, 12, 19, pen);
                    break;
                case TRACK:
                    c.drawArc(dial, 150, 240, false, pen);
                    c.drawLine(12, 14, 16, 9, pen);
                    c.drawCircle(12, 14, 1, pen);
                    c.drawLine(7, 19, 17, 19, pen);
                    break;
                case DRAG:
                    c.drawLine(4, 4, 4, 21, pen);
                    pen.setStyle(Paint.Style.FILL);
                    for (int y = 0; y < 3; y++) {
                        for (int x = y % 2; x < 4; x += 2) {
                            c.drawRect(5 + x * 4, 4 + y * 4, 9 + x * 4, 8 + y * 4, pen);
                        }
                    }
                    pen.setStyle(Paint.Style.STROKE);
                    break;
                case MY_DASH:
                    c.drawRect(3, 4, 11, 20, pen);
                    c.drawRect(15, 4, 21, 10, pen);
                    c.drawRect(15, 14, 21, 20, pen);
                    break;
            }
            c.restore();
        }
    }

    private Button tabButton() {
        Button tabs = action(buttons ? "Page buttons: On" : "Page buttons: Off",
                buttons ? "Hide page buttons" : "Show page buttons", () -> { buttons = !buttons; build(); });
        tabs.setSelected(buttons);
        if (buttons) highlight(tabs, ink.track);
        return tabs;
    }

    private void arrange() {
        // The preview follows the visible swipe order, not the positions of hidden editor rows.
        String[] names = new String[pages.count()];
        for (int i = 0; i < names.length; i++) names[i] = pages.at(i).label;
        boolean solo = names.length == 1;
        TextView title = headline("Dashboard ", "pages", small ? 20 : 50);
        TextView caption = s.label(solo ? "Only page" : "Swipe in this order", small ? 14 : 18, ink.dim);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView order = s.fitted(TextUtils.join("  ›  ", names), small ? 15 : 24, ink.text);
        order.setContentDescription((solo ? "Only page: " : "Swipe order: ") + TextUtils.join(", ", names));
        order.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (small) {
            LinearLayout summary = s.row();
            s.share(summary, title, 1, 0, -2);
            s.beside(summary, caption, 4);
            s.beside(summary, order, 9);
            s.below(root, summary, 2, -2);
            s.fill(root, pageList());
        } else {
            LinearLayout summary = s.column();
            s.below(summary, title, 0, -2);
            s.below(summary, s.label("Use the arrows to reorder pages. Choose which one opens first.", 22, ink.text), 12, -2);
            s.below(summary, caption, 22, -2);
            s.below(summary, order, 4, -2);
            s.below(summary, tabButton(), 22, 54);
            LinearLayout body = s.row();
            s.share(body, centered(summary), 35, 0, -1);
            s.share(body, pageList(), 65, 34, -1);
            s.fill(root, body);
        }
    }

    private View pageList() {
        LinearLayout list = s.column();
        Dashboard[] all = Dashboard.values();
        for (int i = 0; i < all.length; i++) {
            Dashboard d = pages.row(i);
            int index = pages.index(d);
            boolean visible = index >= 0, start = pages.start == d;
            boolean last = visible && pages.count() == 1;
            LinearLayout row = s.row();
            row.setBackground(s.box(ink.panel, ink.panel));
            LinearLayout identity = s.row();
            identity.setPadding(s.dp(small ? 8 : 12), 0, 0, 0);
            icon(identity, d, small ? 23 : 30, visible ? ink.accent : ink.dim);
            TextView name = s.title(d.label, small ? 17 : 23);
            name.setTextColor(visible ? ink.text : ink.dim);
            name.setContentDescription(d.label + (visible ? ", page " + (index + 1) + " of " + pages.count() : ", hidden"));
            s.share(identity, name, 1, small ? 8 : 12, -2);
            s.share(row, identity, 5, 0, -2);
            control(row, "↑", "Move " + d.label + " up", 2, i > 0, false, pages.move(d, -1));
            control(row, "↓", "Move " + d.label + " down", 2, i + 1 < all.length, false, pages.move(d, 1));
            control(row, last ? "Only page" : visible ? "Hide" : "Show",
                    last ? "Keep " + d.label + " visible" : (visible ? "Hide " : "Show ") + d.label,
                    3, !last, false, pages.toggle(d));
            control(row, start ? "✓   Start" : "Set as start",
                    start ? d.label + " is the start page" : "Make " + d.label + " start page",
                    4, visible && !start, start, pages.primary(d));
            s.below(list, row, i == 0 ? 0 : small ? 2 : 9, -2);
        }
        return centered(list);
    }

    private void control(LinearLayout row, String label, String speech, int weight, boolean enabled,
                         boolean selected, DashboardPages next) {
        Button b = action(label, speech, () -> { pages = next; build(); });
        b.setEnabled(enabled);
        b.setSelected(selected);
        if (selected) highlight(b, ink.track);
        else if (!enabled) {
            b.setTextColor(ink.dim);
            b.setBackground(s.box(ink.background, ink.panel));
        }
        if (weight == 2) b.setTextSize(small ? 22 : 28);
        s.share(row, b, weight, small ? 3 : 6, small ? 48 : 57);
    }
}

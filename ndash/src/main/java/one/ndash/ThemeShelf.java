// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashSet;
import java.util.Set;

/** The Studio radio chrome. No catalogue I/O or permission decisions live in a card. */
final class ThemeShelf {
    enum Tab {
        OFFICIAL("Official"), COMMUNITY("Community"), DOWNLOADED("Downloaded"), FAVOURITES("Favourites");
        final String label;
        Tab(String label) { this.label = label; }
    }
    interface Actions { void select(Tab tab); }
    interface Check { boolean allowed(); }
    Check allowed = () -> true;
    final FrameLayout root;
    final LinearLayout header, top;
    final DashStyle style;
    final int columns;
    private final Context context;
    private final TextView title, connection, counter;
    private final LinearLayout tabs, pager, syncSlot;
    private final Button previous, next, exit;
    private final SharedPreferences stars;
    private final View screen;
    private int connected = -1;
    private Runnable shrink;
    private TextView zoomLabel;

    ThemeShelf(View screen, DashStyle style, Runnable back) {
        this.style = style;
        this.screen = screen;
        context = screen.getContext();
        stars = favourites(context);
        columns = style.compact ? 2 : 3;
        root = new FrameLayout(context);
        root.addView(screen, new FrameLayout.LayoutParams(-1,-1));
        header = style.column();
        top = row();
        exit = button("‹ Back", "Back", back);
        style.beside(top,exit,0);
        if (!style.compact) {
            LinearLayout.LayoutParams logo = new LinearLayout.LayoutParams(style.dp(56),style.dp(34));
            logo.leftMargin = style.dp(21);
            top.addView(new HeaderArtwork.PerformanceMark(context,style.theme.text),logo);
        }
        title = label("Themes & Colors", style.compact ? 21 : 29, style.theme.text);
        style.share(top,title,1,style.compact ? 8 : 15,48);
        connection = style.label("", style.compact ? 15 : 19, style.theme.dim);
        connection.setSingleLine(true);
        style.beside(top, connection, 4);
        syncSlot = row();
        style.beside(top, syncSlot, 10);
        style.below(header,top,0,style.compact ? 48 : 58);
        style.below(header,style.rule(style.theme.border),style.compact ? 2 : 5,1);
        LinearLayout strip = row();
        tabs = row();
        style.share(strip,tabs,1,0,48);
        pager = row();
        previous = button("❮", "Previous themes", null);
        next = button("❯", "Next themes", null);
        previous.setTypeface(android.graphics.Typeface.DEFAULT);
        next.setTypeface(android.graphics.Typeface.DEFAULT);
        counter = style.fitted("",style.compact ? 14 : 18,style.theme.dim);
        style.beside(pager,previous,0);
        pager.addView(counter,new LinearLayout.LayoutParams(style.dp(style.compact ? 52 : 76),style.dp(44)));
        style.beside(pager,next,0);
        style.beside(strip,pager,style.compact ? 3 : 12);
        style.below(header,strip,style.compact ? 0 : 5,style.compact ? 48 : 57);
        network();
    }

    static boolean wifi(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
            return n != null && n.getType() == ConnectivityManager.TYPE_WIFI && n.isConnected();
        } catch (RuntimeException denied) { return false; }
    }

    void network() {
        int state = wifi(context) ? 1 : 0;
        if (state == connected) return;
        connected = state;
        connection.setText(state == 1 ? "Wi-Fi · Connected" : "Wi-Fi · Offline");
        connection.setTextColor(state == 1 ? style.theme.text : style.theme.dim);
    }

    int cardHeight() {
        int height = context.getResources().getConfiguration().screenHeightDp;
        return style.compact ? Math.max(132,Math.min(177,height - 190)) : Math.max(202,Math.min(292,height - 210));
    }

    LinearLayout row() {
        LinearLayout row = style.row();
        row.setBaselineAligned(false);
        return row;
    }

    TextView label(String text, int size, int color) {
        TextView view = style.fitted(text,size,color);
        view.setTypeface(StudioFonts.get(context,StudioFonts.COND));
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }

    Button button(String text, String description, Runnable callback) {
        Button button = style.button(text,null);
        button.setContentDescription(description);
        button.setMinHeight(style.dp(48));
        button.setMinimumHeight(style.dp(48));
        button.setIncludeFontPadding(false);
        button.setTextSize(style.compact ? 14 : 18);
        int padding = style.dp(style.compact ? 5 : 12);
        button.setPadding(padding,0,padding,0);
        if (callback != null) bind(button,callback);
        return button;
    }

    // A queued release must not cross a screen or a reused navigation control.
    void bind(View button, Runnable callback) {
        long born = SystemClock.uptimeMillis();
        button.setOnTouchListener((v,e) -> e.getDownTime() < born);
        button.setOnClickListener(v -> {
            if (v.isEnabled() && belongs(v) && shrink == null && (v == exit || allowed.allowed())) callback.run();
        });
    }

    private boolean belongs(View view) {
        while (view != screen) {
            if (view.getVisibility() != View.VISIBLE || !(view.getParent() instanceof View)) return false;
            view = (View) view.getParent();
        }
        return screen.getParent() == root && screen.getVisibility() == View.VISIBLE && root.getParent() != null;
    }

    Button primary(Button button) {
        StateListDrawable colors = new StateListDrawable();
        colors.addState(new int[]{android.R.attr.state_pressed},style.box(style.theme.text,style.theme.text));
        colors.addState(new int[]{android.R.attr.state_focused},style.box(style.theme.accent,style.theme.text));
        colors.addState(new int[0],style.box(style.theme.accent,style.theme.accent));
        button.setBackground(colors);
        button.setTextColor(DashboardPalette.preferredText(style.theme.accent));
        return button;
    }

    Button tabs(Tab current, Actions actions, Button sync, boolean test) {
        title.setText(test ? "Themes & Colors · Emulator test" : "Themes & Colors");
        tabs.removeAllViews();
        syncSlot.setVisibility(View.VISIBLE);
        ((View)tabs.getParent()).setVisibility(View.VISIBLE);
        return entryButtons(current,actions,sync);
    }

    // Retire the old touch target, but keep its slot tappable until the next parent layout.
    static Button replaceEntry(View old, Button fresh) {
        ViewGroup parent = (ViewGroup)old.getParent();
        int index = parent.indexOfChild(old);
        ViewGroup.LayoutParams params = old.getLayoutParams();
        int left = old.getLeft(), top = old.getTop(), right = old.getRight(), bottom = old.getBottom();
        boolean laidOut = old.isLaidOut() && right > left && bottom > top;
        parent.removeViewAt(index);
        parent.addView(fresh,index,params);
        if (laidOut && fresh.isAttachedToWindow()) {
            fresh.measure(View.MeasureSpec.makeMeasureSpec(right - left, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(bottom - top, View.MeasureSpec.EXACTLY));
            fresh.layout(left,top,right,bottom);
        }
        return fresh;
    }

    // On a Park transition leave the purely local first tab and the pager alone.
    Button entryButtons(Tab current, Actions actions, Button sync) {
        boolean keepOfficial = tabs.getChildCount() > 0;
        if (keepOfficial) replaceEntry(syncSlot.getChildAt(0),primary(sync));
        else {
            syncSlot.removeAllViews();
            syncSlot.addView(primary(sync),new LinearLayout.LayoutParams(style.dp(style.compact ? 65 : 122),style.dp(48)));
        }
        Button community = null;
        for (Tab tab : Tab.values()) {
            if (keepOfficial && tab == Tab.OFFICIAL) continue;
            Button pick = button(tab.label,tab == Tab.COMMUNITY ? "Community themes" : tab.label,() -> actions.select(tab));
            pick.setPadding(0,0,0,0);
            pick.setTypeface(StudioFonts.get(context,StudioFonts.COND));
            pick.setTextSize(style.compact ? 15 : 22);
            boolean selected = tab == current;
            pick.setSelected(selected);
            pick.setTextColor(selected ? style.theme.accent : style.theme.dim);
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_pressed},style.box(style.theme.panel,style.theme.accent));
            bg.addState(new int[]{android.R.attr.state_focused},style.box(style.theme.panel,style.theme.border));
            pick.setBackground(bg);
            if (selected) {
                GradientDrawable line = new GradientDrawable();
                line.setColor(style.theme.accent);
                line.setBounds(0,0,style.dp(style.compact ? 58 : 102),style.dp(3));
                pick.setCompoundDrawables(null,null,null,line);
            }
            if (keepOfficial) replaceEntry(tabs.getChildAt(tab.ordinal()),pick);
            else if (style.compact) style.share(tabs,pick,tab == Tab.OFFICIAL ? 8 : tab == Tab.DOWNLOADED ? 12 : 11,0,48);
            else {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(style.dp(tab == Tab.OFFICIAL ? 122 : 158),style.dp(48));
                p.leftMargin = tab == Tab.OFFICIAL ? 0 : style.dp(12);
                tabs.addView(pick,p);
            }
            if (tab == Tab.COMMUNITY) community = pick;
        }
        return community;
    }

    void detail(boolean test) {
        title.setText(test ? "Theme preview · Emulator test" : "Theme preview");
        syncSlot.removeAllViews();
        syncSlot.setVisibility(View.GONE);
        ((View)tabs.getParent()).setVisibility(View.GONE);
    }

    void pager(int page, int pages, Runnable prev, Runnable advance) {
        pager.setVisibility(pages > 1 ? View.VISIBLE : View.GONE);
        counter.setText((page + 1) + " / " + pages);
        previous.setEnabled(page > 0); next.setEnabled(page + 1 < pages);
        previous.setAlpha(previous.isEnabled() ? 1 : .38f);
        next.setAlpha(next.isEnabled() ? 1 : .38f);
        bind(previous,prev); bind(next,advance);
    }

    static String key(AppTheme theme) {
        return "official/" + (theme.style == InstrumentStyle.CLASSIC ? theme.colors.preset.name() : theme.style.name());
    }

    static String key(CommunityCatalog.Row row) { return "studio/" + row.localId() + "/" + row.revision; }

    static SharedPreferences favourites(Context context) {
        return context.getSharedPreferences("theme_favourites_v1", Context.MODE_PRIVATE);
    }

    static boolean validFavourite(String key) {
        if (key == null || key.length() > 160) return false;
        for (AppTheme theme : AppTheme.CHOICES) if (key.equals(key(theme))) return true;
        // A star may refer to a revision that is no longer in the local catalogue.
        return key.matches("studio/(?::v3_)?[a-zA-Z0-9_-]{1,128}/[a-zA-Z0-9]{20}");
    }

    private Set<String> keys() { return stars.getStringSet("stars",java.util.Collections.<String>emptySet()); }
    boolean liked(String key) { return keys().contains(key); }

    Button heart(String key, String name, Runnable changed) {
        boolean liked = liked(key);
        Button b = button(liked ? "♥" : "♡", (liked ? "Unfavourite " : "Favourite ") + name, () -> {
            Set<String> values = new HashSet<>(keys());
            if (liked) values.remove(key); else values.add(key);
            stars.edit().putStringSet("stars",values).apply();
            changed.run();
        });
        b.setTypeface(android.graphics.Typeface.DEFAULT);
        b.setPadding(0,0,0,0);
        b.setTextSize(style.compact ? 22 : 27);
        b.setTextColor(liked ? style.theme.accent : style.theme.text);
        b.setSelected(liked);
        return b;
    }

    LinearLayout card(View image, Button open, String by, String flag, Button heart, boolean active) {
        LinearLayout card = style.column();
        int inset = style.dp(style.compact ? 4 : 7);
        card.setPadding(inset,inset,inset,inset);
        card.setBackground(style.box(style.theme.panel,active ? style.theme.accent : style.theme.border));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bind(image,open::performClick);
        style.fill(card,image);
        LinearLayout caption = row();
        open.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        open.setMinHeight(0); open.setMinimumHeight(0);
        open.setTextSize(style.compact ? 17 : 25);
        open.setTypeface(StudioFonts.get(context,StudioFonts.COND));
        open.setEllipsize(android.text.TextUtils.TruncateAt.END);
        open.setPadding(style.dp(5),0,0,0);
        StateListDrawable highlight = new StateListDrawable();
        highlight.addState(new int[]{android.R.attr.state_pressed},style.box(style.theme.panel,style.theme.accent));
        highlight.addState(new int[]{android.R.attr.state_focused},style.box(style.theme.panel,style.theme.accent));
        open.setBackground(highlight);
        // Draw the caption lines inside one full-height, accessible hit target.
        android.text.SpannableString text = new android.text.SpannableString(open.getText()+"\n"+by);
        int split = open.getText().length()+1;
        text.setSpan(new android.text.style.RelativeSizeSpan(.72f),split,text.length(),0);
        text.setSpan(new android.text.style.ForegroundColorSpan(style.theme.dim),split,text.length(),0);
        open.setMaxLines(2); open.setText(text);
        style.share(caption,open,1,0,style.compact ? 48 : 72);
        if (!flag.isEmpty()) {
            TextView badge = label(flag,style.compact ? 11 : 15,style.theme.accent);
            badge.setGravity(Gravity.CENTER);
            bind(badge,open::performClick);
            caption.addView(badge,new LinearLayout.LayoutParams(style.dp(style.compact ? 44 : 75),style.dp(48)));
        }
        style.beside(caption,heart,style.compact ? 2 : 7);
        style.below(card,caption,style.compact ? 1 : 5,-2);
        return card;
    }

    boolean enlarged() { return shrink != null; }

    void zoom(View image, String label) {
        if (shrink != null || !belongs(image)) return;
        ViewGroup parent = (ViewGroup)image.getParent();
        ViewGroup.LayoutParams original = image.getLayoutParams();
        int slot = parent.indexOfChild(image);
        parent.removeView(image);
        FrameLayout stage = new FrameLayout(context);
        stage.setBackgroundColor(0xff090a0c);
        int headerHeight = style.dp(48);
        FrameLayout.LayoutParams art = new FrameLayout.LayoutParams(-1,-1);
        // Freeform Settings can sit under either corner, so keep both controls above the artwork.
        if (image instanceof CommunityView && ((CommunityView)image).isFreeform()) art.topMargin = headerHeight;
        stage.addView(image,art);
        Button close = button("‹ Back", "Close enlarged preview", null);
        // A queued close belongs to this stage, not the next enlargement on the same shelf.
        View.OnClickListener dismiss = v -> {
            if (stage.getParent() == root && v.isAttachedToWindow() && v.isEnabled()) unzoom();
        };
        close.setOnClickListener(dismiss);
        stage.addView(close,new FrameLayout.LayoutParams(style.dp(95),headerHeight,Gravity.TOP | Gravity.START));
        zoomLabel = label(label,17,0xffffffff);
        zoomLabel.setGravity(Gravity.CENTER);
        zoomLabel.setBackgroundColor(0xe0090a0c);
        stage.addView(zoomLabel,new FrameLayout.LayoutParams(style.dp(style.compact ? 175 : 265),style.dp(38),Gravity.TOP | Gravity.END));
        stage.setOnClickListener(dismiss);
        screen.setVisibility(View.INVISIBLE);
        root.addView(stage,new FrameLayout.LayoutParams(-1,-1));
        shrink = () -> {
            root.removeView(stage);stage.removeView(image);
            parent.addView(image,slot,original);
            screen.setVisibility(View.VISIBLE);
            zoomLabel = null;
        };
    }

    void source(String label) { if (zoomLabel != null) zoomLabel.setText(label); }

    boolean unzoom() {
        if (shrink == null) return false;
        shrink.run(); shrink = null;
        return true;
    }
}

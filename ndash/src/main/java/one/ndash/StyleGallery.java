// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.util.LruCache;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import one.ndash.InstrumentPreview.Page;
import one.ndash.ThemeShelf.Tab;

/** The local part of the radio gallery. A selection is a draft until Apply. */
final class StyleGallery extends LinearLayout {
    interface Samples { InstrumentPreview get(); }

    interface Actions {
        void apply(StyleGallery owner, AppTheme theme, boolean faces);
        boolean open(Tab tab, boolean sync);
        void testGesture(Button community);
    }
    private final ThemeShelf ui;
    private final DashStyle chrome;
    private final Samples samples;
    private InstrumentPreview renderer;
    private final Actions actions;
    private final AppTheme applied;
    private final boolean appliedFaces;
    private final String status, communityName;
    private final ScrollView scroll;
    private final LinearLayout inspector;
    private final List<AppTheme> items = new ArrayList<>();
    private final List<Button> cards = new ArrayList<>();
    private final List<View> rows = new ArrayList<>();
    private AppTheme preview;
    private Button apply;
    private boolean parked;
    private Tab tab = Tab.OFFICIAL;
    private boolean faces, facesEdited, returnToMixed;
    private Page page = Page.STREET;
    private int pageIndex, previousY, restorePage = -1;
    private final ViewTreeObserver.OnScrollChangedListener scrollChanged = this::position;

    StyleGallery(ThemeShelf ui, ScrollView scroll, Samples samples, AppTheme applied,
                 boolean faces, DashboardTheme modeOverride, String communityName, boolean parked, Actions actions) {
        super(scroll.getContext());
        this.ui = ui;
        this.scroll = scroll;
        chrome = ui.style;
        this.samples = samples;
        this.actions = actions;
        this.applied = applied;
        this.appliedFaces = faces;
        this.communityName = communityName;
        this.parked = parked;
        status = communityName != null ? "Community: " + communityName
                : modeOverride == null ? "Applied: " + applied.title : "Drive mode: " + modeOverride.title;
        setOrientation(VERTICAL);
        inspector = chrome.column();
        inspector.setVisibility(GONE);
        chrome.below(this,inspector,0,-2);
        browse(Tab.OFFICIAL);
        if (!AppTheme.CHOICES.contains(applied)) select(applied);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnScrollChangedListener(scrollChanged);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(scrollChanged);
        super.onDetachedFromWindow();
    }

    // Only measured rows have meaningful tops. Restore the pager after Back or a heart changes the list.
    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed,left,top,right,bottom);
        int restore = restorePage;
        restorePage = -1;
        if (restore >= 0) go(Math.min(restore,rows.size()-1));
        else position();
    }

    private void selectTab(Tab next) {
        if (next == Tab.OFFICIAL || !actions.open(next,false)) browse(next);
    }

    private Button syncButton() {
        return ui.button("Sync","Sync approved themes",() -> actions.open(Tab.COMMUNITY,true));
    }

    private void browse(Tab shelf) {
        restorePage = -1;
        tab = shelf;
        preview = null;
        apply = null;
        faces = appliedFaces;
        facesEdited = false;
        page = Page.STREET;
        inspector.removeAllViews(); inspector.setVisibility(GONE);
        removeViews(1,getChildCount()-1);
        scroll.scrollTo(0,0);
        actions.testGesture(ui.tabs(tab,this::selectTab,syncButton(),false));
        cards.clear(); items.clear(); rows.clear();
        for (AppTheme choice : AppTheme.CHOICES)
            if (tab == Tab.OFFICIAL || ui.liked(ThemeShelf.key(choice))) items.add(choice);
        int count = ui.columns;
        for (int at = 0; at < items.size(); at += count) {
            LinearLayout group = chrome.column();
            LinearLayout row = ui.row();
            rows.add(group);
            for (int j = 0; j < count; j++) {
                int index = at + j;
                View card = index < items.size() ? card(items.get(index)) : new android.widget.Space(getContext());
                chrome.share(row,card,1,j == 0 ? 0 : chrome.compact ? 8 : 15,-1);
            }
            chrome.below(group,row,0,ui.cardHeight());
            if (at == 0) {
                LinearLayout footer = ui.row();
                chrome.beside(footer,ui.button("‹","Previous theme",() -> step(-1)),0);
                TextView active = ui.label(status,chrome.compact ? 15 : 19,chrome.theme.text);
                chrome.share(footer,active,3,9,45);
                chrome.share(footer,ui.label(tab == Tab.FAVOURITES ? "Park to include Community favourites"
                        : "Simulated previews · Tap a theme to explore",chrome.compact ? 14 : 17,chrome.theme.dim),4,6,45);
                chrome.beside(footer,ui.button("›","Next theme",() -> step(1)),5);
                chrome.below(group,footer,chrome.compact ? 4 : 11,48);
            }
            chrome.below(this,group,at == 0 ? 0 : 14,-2);
        }
        if (items.isEmpty()) {
            chrome.below(this,chrome.fitted("No official favourites yet",23,chrome.theme.text),24,45);
            chrome.below(this,chrome.fitted("Tap a heart on Official. Park to include Community favourites.",17,chrome.theme.dim),2,34);
            chrome.below(this,ui.button("Browse Official","Browse Official",() -> browse(Tab.OFFICIAL)),12,48);
        }
        pager(0);
    }

    // Building an inspector also simulates the history displayed in its graphs.
    // Do that only for a full preview or a missing illustration, once per visit.
    private InstrumentPreview renderer() {
        if (renderer == null) renderer = samples.get();
        return renderer;
    }

    private LinearLayout card(AppTheme choice) {
        boolean active = communityName == null && choice == applied;
        Button pick = ui.button(choice.title,"Preview " + choice.title,() -> select(choice));
        cards.add(pick);
        pick.setSelected(active);
        return ui.card(thumbnail(getContext(),this::renderer,choice,chrome.compact),pick,"NDash · " + (choice.style == InstrumentStyle.CLASSIC ? "Classic" : choice.style.detail),
                active ? "ACTIVE" : "",ui.heart(ThemeShelf.key(choice),choice.title,() -> {
                    int current = pageIndex;
                    browse(tab);
                    restorePage = current;
                }),active);
    }

    // The native Street illustrations use an isolated stock layout. Keep only one
    // row between visits. Opening a card still renders the driver's actual setup.
    private static final LruCache<String,Bitmap> posters = new LruCache<>(3);

    private static Bitmap illustration(android.content.Context context, AppTheme choice, boolean compact) {
        String path = ThemeShelf.key(choice) + (compact ? "-compact.webp" : ".webp");
        Bitmap bitmap = posters.get(path);
        if (bitmap != null) return bitmap;
        try (InputStream stream = context.getAssets().open(path)) {
            bitmap = BitmapFactory.decodeStream(stream);
            if (bitmap != null) posters.put(path,bitmap);
            return bitmap;
        } catch (IOException missing) {
            return null; // A new theme without a poster can still use its native preview.
        }
    }

    static View thumbnail(android.content.Context context, Samples fallback, AppTheme choice, boolean compact) {
        return new View(context) {
            private final Rect box = new Rect();
            private Bitmap bitmap;
            @Override protected void onDraw(Canvas canvas) {
                if (getWidth() == 0 || getHeight() == 0) return;
                if (bitmap == null) bitmap = illustration(getContext(),choice,compact);
                if (bitmap == null) bitmap = fallback.get().thumbnail(choice);
                float scale = Math.min(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight());
                int w = Math.round(bitmap.getWidth()*scale), h = Math.round(bitmap.getHeight()*scale);
                box.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()-w)/2+w,(getHeight()-h)/2+h);
                canvas.drawColor(choice.colors.background);
                canvas.drawBitmap(bitmap,null,box,null);
            }
        };
    }

    private void position() {
        if (preview != null || rows.isEmpty() || !rows.get(0).isLaidOut()) return;
        int at = 0;
        while (at+1 < rows.size() && rows.get(at+1).getTop() <= scroll.getScrollY()+chrome.dp(15)) at++;
        if (scroll.getScrollY() > 0 && !scroll.canScrollVertically(1)) at = rows.size()-1;
        if (at != pageIndex) pager(at);
    }

    private void go(int at) {
        if (preview != null || at < 0 || at >= rows.size()) return;
        scroll.scrollTo(0,rows.get(at).getTop());
        pager(at);
    }

    private void pager(int at) {
        pageIndex = at;
        ui.pager(at,rows.size(),() -> go(at-1),() -> go(at+1));
    }

    private void step(int delta) {
        int index = items.indexOf(preview == null ? applied : preview);
        if (index < 0) index = delta > 0 ? -1 : 0;
        select(items.get((index+delta+items.size()) % items.size()));
    }

    boolean back() {
        if (preview == null) return false;
        int y = previousY;
        browse(tab);
        scroll.scrollTo(0,y);
        if (returnToMixed) {
            returnToMixed = false;
            // The original Community session ended on departure. Re-check eligibility for a new visit.
            actions.open(Tab.FAVOURITES,false);
        }
        return true;
    }

    // Repaint with fresh data without applying a browsed theme or keeping old controls.
    void restorePreview(StyleGallery previous) {
        if (tab != previous.tab || preview != null) browse(previous.tab);
        if (previous.preview == null) return;
        AppTheme choice = previous.preview;
        // A custom/assigned combination is a view of the active setup, not a named preset.
        if (!AppTheme.CHOICES.contains(choice)) choice = applied;
        page = previous.page;
        if (previous.facesEdited) {
            faces = previous.faces;
            facesEdited = true;
        }
        returnToMixed = previous.returnToMixed;
        select(choice, previous.ui.enlarged());
        previousY = previous.previousY;
    }

    void selectFavourite(AppTheme choice) {
        browse(Tab.FAVOURITES);
        returnToMixed = true;
        select(choice);
    }

    void select(AppTheme next) { select(next, false); }

    private Button applyButton(AppTheme choice) {
        return ui.primary(ui.button(communityName == null ? "Apply theme" : "Apply built-in",
                "Apply dashboard appearance",() -> actions.apply(this,choice,faces)));
    }

    boolean parked() { return parked; }

    // A new grant needs new entry views: a posted performClick still targets the
    // original button even if Android cancelled the touch. Keep the list and draft.
    void park(boolean ready, boolean continuous) {
        boolean renew = ready && (!parked || !continuous);
        parked = ready;
        // Back (including system Back) may only return to mixed Favourites on the
        // original grant. After a lapse it returns locally; tap Favourites to re-enter.
        if (!ready || renew) returnToMixed = false;
        if (!renew) return;
        if (preview == null) {
            actions.testGesture(ui.entryButtons(tab,this::selectTab,syncButton()));
            return;
        }
        if (apply == null || communityName == null) return;
        apply = ThemeShelf.replaceEntry(apply,applyButton(preview));
    }

    private void select(AppTheme next, boolean enlarge) {
        if (preview == null) previousY = scroll.getScrollY();
        preview = next;
        ui.detail(false);
        inspector.removeAllViews();
        inspector.setVisibility(VISIBLE);
        for (int i=0;i<cards.size();i++) cards.get(i).setSelected(items.get(i) == next);
        boolean small = chrome.compact, classic = next.style == InstrumentStyle.CLASSIC;
        LinearLayout row = ui.row();
        LinearLayout left = chrome.column();
        ImageView photo = new ImageView(getContext());
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setBackgroundColor(next.colors.background);
        photo.setContentDescription(next.title + " · " + page.label + " · Simulated preview");
        InstrumentPreview previewData = renderer();
        photo.setImageBitmap(previewData.photo(page,next.style,next.colors,faces));
        chrome.below(left,photo,0,small ? 136 : 289);
        LinearLayout nav = ui.row();
        chrome.beside(nav,ui.button("‹","Previous theme",() -> step(-1)),0);
        String kind = page == Page.MY_DASH && previewData.example ? "Daily example" : page.label;
        chrome.share(nav,chrome.fitted("Simulated · " + kind,small ? 14 : 17,chrome.theme.dim),1,4,36);
        chrome.beside(nav,ui.button("›","Next theme",() -> step(1)),4);
        chrome.below(left,nav,small ? 3 : 8,48);
        chrome.share(row,left,small ? 55 : 65,0,-2);
        LinearLayout info = chrome.column();
        LinearLayout name = ui.row();
        chrome.share(name,ui.label(next.title,small ? 20 : 30,chrome.theme.text),1,0,45);
        if (AppTheme.CHOICES.contains(next))
            chrome.beside(name,ui.heart(ThemeShelf.key(next),next.title,() -> select(next)),3);
        chrome.below(info,name,0,48);
        if (!small) chrome.below(info,ui.label("NDash · Official   /   " + status,18,chrome.theme.dim),0,34);
        LinearLayout modes = ui.row();
        for (Page p : Page.values()) {
            Button button = option(p.label,"Preview " + p.label,p == page,() -> {page = p;select(next);});
            chrome.share(modes,button,p == Page.MY_DASH ? 4 : 3,p == Page.STREET ? 0 : 3,48);
        }
        chrome.below(info,modes,small ? 1 : 13,48);
        LinearLayout treatment = ui.row();
        Button keep = option("Keep faces","Keep My Dash faces",classic || !faces,() -> treatment(false));
        Button styled = option("Styled faces","Style My Dash faces",!classic && faces,() -> treatment(true));
        keep.setEnabled(!classic); styled.setEnabled(!classic);
        chrome.share(treatment,keep,1,0,48);chrome.share(treatment,styled,1,3,48);
        chrome.below(info,treatment,small ? 3 : 7,48);
        apply = applyButton(next);
        String caption = "Simulated · " + page.label;
        Button zoom = ui.button("Enlarge","Enlarge",() -> ui.zoom(photo,caption));
        if (small) {
            LinearLayout buttons = ui.row();
            chrome.share(buttons,apply,3,0,48);chrome.share(buttons,zoom,2,4,48);
            chrome.below(info,buttons,4,48);
        } else {
            chrome.below(info,apply,15,54);chrome.below(info,zoom,8,50);
        }
        chrome.share(row,info,small ? 45 : 35,small ? 8 : 22,-2);
        chrome.below(inspector,row,0,-2);
        chrome.below(inspector,chrome.fitted(small ? status : "Preview only · Apply changes the app. Back returns to themes.",
                small ? 14 : 17,chrome.theme.dim),4,small ? 25 : 33);
        chrome.below(inspector,chrome.rule(chrome.theme.border),small ? 9 : 14,1);
        inspector.setPadding(0,0,0,chrome.dp(15));
        scroll.scrollTo(0,0);
        // Rebuild the stage with the new inspector's artwork and return slot.
        if (enlarge) ui.zoom(photo,caption);
    }

    private Button option(String text,String description,boolean selected,Runnable action) {
        Button b = ui.button(text,description,action);
        b.setPadding(chrome.dp(1),0,chrome.dp(1),0);
        b.setSelected(selected);
        b.setTextColor(selected ? chrome.theme.accent : chrome.theme.text);
        return b;
    }

    private void treatment(boolean value) { facesEdited = true; faces = value; page = Page.MY_DASH; select(preview); }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import one.ndash.ThemeShelf.Tab;
import one.ndash.CommunityCatalog.Check;
import one.ndash.CommunityCatalog.Design;
import one.ndash.CommunityCatalog.Row;
import one.ndash.CommunityLibrary.Stage;
import static one.ndash.CommunityCatalog.require;

/** One foreground visit, not a service. A lost Park lease cannot be restored by a later good poll. */
final class CommunityPanel {
    interface Host {
        long parkedAt();
        boolean testEligible();
        void selected(Design choice);
        AppTheme applied();
        InstrumentPreview samples();
        void official(AppTheme choice);
    }
    private static final Executor IO = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler();
    private final LinearLayout body;
    private final DashStyle style;
    private final ThemeShelf shelf;
    private final CommunityPosters posters;
    private Tab tab;
    private int offset;
    private final Set<String> justAdded = new HashSet<>();
    private Map<String,Bitmap> first = Collections.emptyMap();
    private final DashboardUnits units;
    private final int redline;
    private final Host host;
    private final CommunityUnlock.Visit test;
    private final CommunityCatalog remote;
    private final CommunityLibrary library;
    private final Design active;
    private final Context context;
    private volatile long park;
    private volatile int generation;
    private boolean busy, online, openFailed;
    private TextView notice, source;
    private String page = "street";
    CommunityView preview;
    private Design inspected;
    private boolean downloaded, menuChoice;

    // Appearance only. Never retain the old window, its Park lease, a pending
    // operation, or an emulator unlock across a system overlay.
    static final class Bookmark {
        final Tab tab;
        final int offset;
        final Set<String> added;
        final Design design;
        final String page;
        final boolean saved, menus, enlarged;

        Bookmark(CommunityPanel panel) {
            tab = panel.tab;
            offset = panel.offset;
            added = new HashSet<>(panel.justAdded);
            design = panel.inspected;
            page = panel.page;
            saved = panel.downloaded;
            menus = panel.menuChoice;
            enlarged = panel.shelf.enlarged();
        }
    }

    Bookmark interrupt(long stoppedAt) {
        boolean keep = test == null && park == stoppedAt && permittedAt(SystemClock.elapsedRealtime());
        close();
        return keep ? new Bookmark(this) : null;
    }

    void restore(Bookmark place) {
        if (!current()) return;
        tab = place.tab;
        offset = place.offset;
        justAdded.addAll(place.added);
        if (place.design == null) {
            list(guide());
        } else {
            page = place.page;
            detail(place.design,place.saved,place.menus);
            if (place.enlarged) shelf.zoom(preview,source.getText().toString());
        }
    }

    CommunityPanel(LinearLayout body, ThemeShelf shelf, Tab start, DashboardUnits units, int redline,
                   CommunityCatalog remote, CommunityLibrary library, Design active, CommunityUnlock.Visit test, Host host) {
        this.body = body; this.shelf = shelf; style = shelf.style; this.units = units; this.redline = redline;
        this.remote = remote; this.library = library; this.active = active; this.host = host;
        context = body.getContext().getApplicationContext();
        this.test = test;
        posters = new CommunityPosters(context,redline);
        shelf.allowed = () -> !busy && body.isAttachedToWindow() && body.isShown() && current();
        tab = start == Tab.COMMUNITY && library.index().isEmpty() && !library.downloads().isEmpty()
                ? Tab.DOWNLOADED : start;
        park = test == null ? host.parkedAt() : -1;
        list(guide());
    }

    void close() {
        if (test != null) test.close();
        park = -1;
        generation++;
    }

    // Worker threads only observe the time limit and revocation; never touch Activity state.
    private boolean permittedAt(long now) {
        return test == null ? DctSelectorPreview.freshAt(park, now) : test.valid(now);
    }

    void renew(long at, long now) {
        if (test != null) {
            if (!test.valid(now) || !host.testEligible()) close();
            return;
        }
        if (at < park || !DctSelectorPreview.freshAt(park, now) || !DctSelectorPreview.freshAt(at, now)) close();
        else park = at;
    }

    boolean current() {
        if (permittedAt(SystemClock.elapsedRealtime()) && (test == null ? host.parkedAt() == park : host.testEligible())) return true;
        close();
        return false;
    }

    // Consult Android's current default route, not a saved SSID or radio setting.
    private boolean wifi() { return ThemeShelf.wifi(context); }

    private Button button(String text, String label, Runnable action) {
        int owner = generation;
        return shelf.button(text,label,() -> { if (owner == generation) action.run(); });
    }

    private void reset() {
        generation++;
        busy = online = openFailed = false;
        preview = null;
        inspected = null;
        body.removeAllViews();
        if (body.getParent() instanceof ScrollView) ((ScrollView) body.getParent()).scrollTo(0, 0);
    }

    void sync() {
        if (!busy && current() && body.isAttachedToWindow()) start(Action.SYNC,null);
    }

    private void select(Tab target) {
        if (target == Tab.OFFICIAL) { host.official(null); return; }
        tab = target;
        offset = 0;
        list(guide());
    }

    private String guide() {
        return tab == Tab.DOWNLOADED ? "Saved offline · Tap a theme to preview or remove it."
                : tab == Tab.FAVOURITES ? "Tap a heart to remove a favourite."
                : "Sync refreshes the catalogue. Download a theme to use it offline.";
    }

    private void list(String message) {
        reset();
        shelf.tabs(tab,this::select,button("Sync","Sync over Wi-Fi",this::sync),test != null);
        List<Row> saved = library.downloads();
        List<Row> catalogue = library.index();
        List<AppTheme> builtins = new ArrayList<>();
        List<Row> items = new ArrayList<>();
        if (tab == Tab.FAVOURITES) {
            for (AppTheme choice : AppTheme.CHOICES) if (shelf.liked(ThemeShelf.key(choice))) builtins.add(choice);
            for (Row row : saved) if (shelf.liked(ThemeShelf.key(row))) items.add(row);
            for (Row row : catalogue)
                if (shelf.liked(ThemeShelf.key(row)) && !contains(saved,row)) items.add(row);
        } else if (tab == Tab.DOWNLOADED) items.addAll(saved);
        else {
            items.addAll(catalogue);
            Collections.sort(items,(left,right) -> priority(right)-priority(left));
        }
        int size = builtins.size() + items.size();
        int columns = shelf.columns;
        int pages = (size+columns-1)/columns;
        offset = Math.max(0,Math.min(pages-1,offset));
        shelf.pager(offset,pages,() -> { offset--; list(guide()); },() -> { offset++; list(guide()); });
        if (items.isEmpty() && builtins.isEmpty()) empty();
        else {
            LinearLayout cards = shelf.row();
            for (int slot=0;slot<columns;slot++) {
                int i = offset*columns+slot;
                View card;
                if (i >= size) card = new android.widget.Space(body.getContext());
                else if (i < builtins.size()) card = official(builtins.get(i));
                else {
                    Row row = items.get(i-builtins.size());
                    card = card(row,contains(saved,row));
                }
                style.share(cards,card,1,slot == 0 ? 0 : style.compact ? 8 : 15,-1);
            }
            style.below(body,cards,0,shelf.cardHeight());
        }
        LinearLayout bar = shelf.row();
        notice = shelf.label(message,style.compact ? 14 : 17,style.theme.dim);
        style.share(bar,notice,1,0,48);
        if (active != null) style.beside(bar,button("Use built-in theme","Use built-in theme",() -> {
            try { library.revert(this::permit); host.selected(null); }
            catch (IOException error) { notice.setText("Could not revert. Check Park and local storage."); }
        }),7);
        style.below(body,bar,style.compact ? 4 : 11,48);
    }

    private int priority(Row row) {
        return (justAdded.contains(ThemeShelf.key(row)) ? 2 : 0) + (row.featured ? 1 : 0);
    }

    private static boolean contains(List<Row> rows, Row wanted) {
        for (Row row : rows) if (row.matches(wanted)) return true;
        return false;
    }

    private void empty() {
        boolean saved = tab == Tab.DOWNLOADED, stars = tab == Tab.FAVOURITES;
        String heading = saved ? "No downloads yet" : stars ? "No favourites yet" : "No themes in your catalogue yet";
        String action = saved ? "Download a Community theme to use it offline." : stars
                ? "Tap the heart on a theme to save it here." : "Connect to Wi-Fi and tap Sync to check for approved designs.";
        style.below(body,style.fitted(heading,style.compact ? 21 : 30,style.theme.text),style.compact ? 4 : 56,43);
        style.below(body,style.fitted(action,style.compact ? 15 : 19,style.theme.dim),2,36);
        if (tab != Tab.COMMUNITY) style.below(body,button("Browse community","Browse community",() -> select(Tab.COMMUNITY)),6,48);
    }

    private LinearLayout official(AppTheme choice) {
        boolean selected = active == null && host.applied() == choice;
        return shelf.card(StyleGallery.thumbnail(body.getContext(),host::samples,choice,style.compact),
                button(choice.title,"Preview " + choice.title,() -> host.official(choice)),"NDash · Official",
                selected ? "ACTIVE" : "",shelf.heart(ThemeShelf.key(choice),choice.title,() -> list(guide())),selected);
    }

    private static String title(Row row) { return row.name + " · r" + row.rev; }

    private LinearLayout card(Row row, boolean local) {
        boolean selected = active != null && row.matches(active.row);
        boolean fresh = tab == Tab.COMMUNITY && justAdded.contains(ThemeShelf.key(row));
        String badge = selected ? "ACTIVE" : local ? "ON RADIO" : fresh ? "NEW" : row.featured ? "FEATURED" : "";
        Button open = button(row.name,"Preview " + title(row),() -> {
            page = "street";
            start(local ? Action.OPEN : Action.PREVIEW,row);
        });
        ImageView image = new ImageView(body.getContext());
        image.setContentDescription("Street artwork " + title(row));
        image.setBackgroundColor(0xff090e15);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap available = first.get(row.digest);
        if (available != null) image.setImageBitmap(available);
        else load(image,row,local);
        return shelf.card(image,open,row.by + " · r" + row.rev,badge,
                shelf.heart(ThemeShelf.key(row),title(row),() -> list(guide())),selected);
    }

    // Page changes cancel pending reads. A cache miss on a pre-gallery index never fetches a design.
    private void load(ImageView image, Row row, boolean local) {
        int ticket = generation;
        IO.execute(() -> {
            if (ticket != generation || !permittedAt(SystemClock.elapsedRealtime())) return;
            Bitmap cover = null;
            try { cover = posters.read(row); }
            catch (IOException | RuntimeException brokenCache) { /* Rebuild from the private copy below. */ }
            if (cover == null && local && ticket == generation && permittedAt(SystemClock.elapsedRealtime())) {
                try { cover = posters.draw(library.open(row)); }
                catch (IOException | RuntimeException damaged) { /* Opening still validates the original download. */ }
            }
            Bitmap ready = cover;
            ui.post(() -> {
                if (ticket != generation || !image.isAttachedToWindow() || !current()) return;
                if (ready != null) image.setImageBitmap(ready);
                else notice.setText(local ? "Artwork unavailable. Check your download." : "Tap Sync to refresh card artwork.");
            });
        });
    }

    private void detail(Design design, boolean saved) {
        boolean matched = saved && active != null && active.row.matches(design.row) && active.matchMenus;
        detail(design,saved,matched);
    }

    private void detail(Design design, boolean saved, boolean matchMenus) {
        reset();
        inspected = design;
        downloaded = saved;
        menuChoice = matchMenus;
        shelf.detail(test != null);
        boolean small = style.compact, applied = saved && active != null && active.row.matches(design.row);
        LinearLayout row = shelf.row();
        LinearLayout left = style.column();
        preview = new CommunityView(body.getContext(),design.theme,page,units,redline,null);
        // Keep the feedback line visible below both columns, without shrinking touch targets.
        boolean choices = saved && design.row.freeform();
        int previewHeight = choices ? (small ? 122 : 263) : (small ? 128 : 289);
        style.below(left,preview,0,previewHeight);
        source = style.fitted(test != null ? "Emulator · no vehicle data" : "Live preview",small ? 14 : 17,style.theme.accent);
        style.below(left,source,4,small ? 25 : 32);
        if (choices) menuChoices(left,design,matchMenus);
        style.share(row,left,small ? 54 : 65,0,-2);
        LinearLayout controls = style.column();
        LinearLayout name = shelf.row();
        style.share(name,shelf.label(design.row.name,small ? 20 : 30,style.theme.text),1,0,48);
        style.beside(name,shelf.heart(ThemeShelf.key(design.row),title(design.row),() -> detail(design,saved,matchMenus)),3);
        style.below(controls,name,0,48);
        style.below(controls,shelf.label(design.row.by + " · Revision " + design.row.rev,small ? 14 : 18,style.theme.dim),0,small ? (choices ? 18 : 24) : 34);
        LinearLayout pages = shelf.row();
        for (String key : new String[]{"street", "track", "my"}) {
            String label = key.equals("street") ? "Street" : key.equals("track") ? "Track" : "My Dash";
            Button pick = button(label,"Preview " + label,() -> { page = key; detail(design,saved,matchMenus); });
            pick.setSelected(key.equals(page));
            pick.setPadding(0,0,0,0);
            if (pick.isSelected()) pick.setTextColor(style.theme.accent);
            style.share(pages,pick,key.equals("my") ? 4 : 3,key.equals("street") ? 0 : 3,48);
        }
        style.below(controls,pages,small ? 2 : 13,48);
        boolean unchanged = applied && active.matchMenus == matchMenus;
        Button use = shelf.primary(button(unchanged ? "Active theme" : saved ? "Apply" : "Download",
                saved ? "Apply Community theme" : "Download",() -> {
            if (!preview.painted()) { notice.setText("Wait for the preview, then try again."); return; }
            start(saved ? Action.APPLY : Action.DOWNLOAD,design.row,matchMenus);
        }));
        use.setEnabled(!unchanged);
        if (unchanged) use.setAlpha(.66f);
        Button zoom = button("Enlarge","Enlarge",() -> shelf.zoom(preview,source.getText().toString()));
        if (small) {
            LinearLayout line = shelf.row();
            style.share(line,use,3,0,48); style.share(line,zoom,2,4,48);
            style.below(controls,line,4,48);
        } else {
            style.below(controls,use,14,54);
            style.below(controls,zoom,8,50);
        }
        if (saved) style.below(controls,removeDownload(design.row),small ? 4 : 8,48);
        style.share(row,controls,small ? 46 : 35,small ? 8 : 22,-2);
        style.below(body,row,0,-2);
        notice = style.fitted(saved ? "Saved offline · Removing a download leaves your dashboard unchanged."
                : "Download over Wi-Fi to keep this revision. Missing readings stay blank.",small ? 14 : 17,style.theme.dim);
        style.below(body,notice,small ? 2 : 6,small ? (choices ? 22 : 26) : 32);
        if (!design.theme.desc.isEmpty()) style.below(body,style.label(design.theme.desc,16,style.theme.text),6,-2);
    }

    private void menuChoices(LinearLayout left, Design design, boolean matchMenus) {
        LinearLayout line = shelf.row();
        TextView caption = shelf.label("Settings & menus",style.compact ? 14 : 18,style.theme.text);
        if (style.compact) style.below(left,caption,1,20);
        else style.share(line,caption,3,0,48);
        for (boolean match : new boolean[]{false,true}) {
            String label = match ? "Match theme" : "Keep my colours";
            boolean selected = match == matchMenus;
            Button pick = button(selected ? "✓  " + label : label,label,() -> detail(design,true,match));
            pick.setSelected(selected);
            pick.setPadding(0,0,0,0);
            if (selected) pick.setTextColor(style.theme.accent);
            style.share(line,pick,match ? 4 : 5,match ? 5 : 0,48);
        }
        style.below(left,line,style.compact ? 2 : 6,48);
    }

    private Button removeDownload(Row row) {
        return button("Remove download","Remove download " + title(row),() -> {
            try { library.remove(row,this::permit); list("Download removed. The active dashboard is unchanged."); }
            catch (IOException error) { notice.setText("Could not remove the download."); }
        });
    }

    private void failedOpen(int owner, Row row, Check valid) {
        try { valid.check(); permit(); }
        catch (IOException invalid) { fail(owner); return; }
        reset();
        shelf.detail(test != null);
        openFailed = true;
        boolean small = style.compact;
        style.below(body,style.fitted(title(row),small ? 21 : 30,style.theme.text),small ? 4 : 56,43);
        notice = style.fitted("Could not open this download.",small ? 17 : 21,style.theme.text);
        style.below(body,notice,2,36);
        style.below(body,style.fitted("Removing it leaves your active dashboard unchanged.",small ? 15 : 19,style.theme.dim),2,36);
        style.below(body,removeDownload(row),6,48);
    }

    void source(String status) {
        if (test != null) status = "Emulator · no vehicle data";
        if (source.getContentDescription() == null || !status.contentEquals(source.getText())) {
            source.setText(status);
            shelf.source(status);
            source.setContentDescription("Preview data source: " + status);
        }
    }

    boolean back() {
        if ((preview == null && !openFailed) || !current()) return false;
        list("Select a theme to preview. Sync refreshes the list only.");
        return true;
    }

    private enum Action { SYNC, PREVIEW, OPEN, DOWNLOAD, APPLY }

    private void permit() throws IOException { require(body.isAttachedToWindow() && current()); }

    void checkNetwork() {
        // Reconnection cannot resurrect an interrupted request even if its delayed response looks valid.
        if (online && !wifi()) list("Wi-Fi disconnected. Reconnect and try again.");
    }

    private void start(Action action, Row row) {
        start(action,row,false);
    }

    private void start(Action action, Row row, boolean matchMenus) {
        boolean network = action == Action.SYNC || action == Action.PREVIEW || action == Action.DOWNLOAD;
        if (network && !wifi()) { notice.setText("Connect to Wi-Fi first, then try again."); return; }
        if (action == Action.DOWNLOAD && library.downloads().size() >= CommunityLibrary.MAX_DOWNLOADS) {
            notice.setText("Offline library full. Remove a download first."); return;
        }
        int owner = ++generation;
        busy = true;
        online = network;
        notice.setText(network ? "Checking the official catalogue…" : "Checking local copy…");
        long until = SystemClock.elapsedRealtime() + 45000;
        Check valid = () -> {
            long now = SystemClock.elapsedRealtime();
            require(owner == generation && now < until && permittedAt(now));
            if (network) require(wifi());
            require(owner == generation && permittedAt(SystemClock.elapsedRealtime()));
        };
        IO.execute(() -> {
            Stage staged = null;
            Design design = null;
            CommunityPosters.Batch batch = action == Action.SYNC ? posters.new Batch() : null;
            boolean delivered = false;
            try {
                valid.check();
                switch (action) {
                    case SYNC:
                        staged = library.index(remote.sync(valid,batch),valid);
                        batch.finish();
                        break;
                    case PREVIEW: design = remote.fetch(row, valid); break;
                    case DOWNLOAD:
                        design = remote.fetch(row, valid);
                        staged = library.download(design, valid);
                        break;
                    case OPEN:
                        try { design = library.open(row); }
                        catch (IOException | RuntimeException unreadable) {
                            ui.post(() -> failedOpen(owner,row,valid));
                            return;
                        }
                        break;
                    case APPLY: staged = library.apply(row,matchMenus,valid); break;
                }
                valid.check();
                Stage pending = staged;
                Design ready = design;
                delivered = ui.post(() -> finish(owner,action,pending,ready,valid,batch));
            } catch (IOException | RuntimeException failure) {
                ui.post(() -> fail(owner));
            } finally {
                if (!delivered) {
                    if (staged != null) staged.discard();
                    if (batch != null) batch.discard();
                }
            }
        });
    }

    private void finish(int owner, Action action, Stage staged, Design design, Check valid, CommunityPosters.Batch batch) {
        try {
            valid.check();
            permit();
            List<Row> previous = action == Action.SYNC ? library.index() : null;
            if (staged != null) staged.publish(() -> { valid.check(); permit(); });
            if (action == Action.SYNC) {
                justAdded.clear();
                for (Row row : library.index()) if (!contains(previous,row)) justAdded.add(ThemeShelf.key(row));
                first = batch.publish(() -> { valid.check(); permit(); });
                tab = Tab.COMMUNITY;
                offset = 0;
                list("Catalogue refreshed. Preview a revision before downloading.");
            }
            else if (action == Action.APPLY) host.selected(library.active());
            else detail(design, action != Action.PREVIEW);
        } catch (IOException | RuntimeException invalid) { fail(owner); }
        finally {
            if (staged != null) staged.discard();
            if (batch != null) batch.discard();
        }
    }

    private void fail(int owner) {
        if (generation == owner && current()) list("Could not verify this request. Check Wi-Fi or storage, then sync again.");
    }
}

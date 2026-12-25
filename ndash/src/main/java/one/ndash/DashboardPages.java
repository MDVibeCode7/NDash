// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.EnumSet;

/** One immutable source of truth for the tab strip, swipes, cold start and Back. */
final class DashboardPages {
    static final String KEY = "dashboard.pages.v1";
    enum Dashboard {
        STREET("Street"), TRACK("Track"), DRAG("Drag"), MY_DASH("My Dash");
        final String label;
        Dashboard(String label) { this.label = label; }
    }

    private final Dashboard[] order, visible;
    final Dashboard start;

    private DashboardPages(Dashboard[] order, EnumSet<Dashboard> shown, Dashboard preferred) {
        this.order = order;
        visible = new Dashboard[shown.size()];
        int i = 0;
        for (Dashboard d : order) if (shown.contains(d)) visible[i++] = d;
        start = shown.contains(preferred) ? preferred : visible[0];
    }

    static DashboardPages defaults(boolean myDash) {
        EnumSet<Dashboard> shown = EnumSet.allOf(Dashboard.class);
        if (!myDash) shown.remove(Dashboard.MY_DASH);
        return new DashboardPages(Dashboard.values(), shown, Dashboard.STREET);
    }

    Dashboard row(int index) { return order[index]; }
    int count() { return visible.length; }
    Dashboard at(int index) { return visible[index]; }
    int index(Dashboard d) {
        for (int i=0; i<visible.length; i++) if (visible[i] == d) return i;
        return -1;
    }

    private EnumSet<Dashboard> shown() {
        EnumSet<Dashboard> set = EnumSet.noneOf(Dashboard.class);
        for (Dashboard d : visible) set.add(d);
        return set;
    }

    DashboardPages primary(Dashboard d) {
        EnumSet<Dashboard> next = shown();
        next.add(d);
        return new DashboardPages(order, next, d);
    }

    DashboardPages onlyMyDash() {
        return new DashboardPages(order, EnumSet.of(Dashboard.MY_DASH), Dashboard.MY_DASH);
    }

    DashboardPages toggle(Dashboard d) {
        EnumSet<Dashboard> next = shown();
        if (!next.remove(d)) next.add(d);
        return next.isEmpty() ? this : new DashboardPages(order, next, start);
    }

    DashboardPages move(Dashboard d, int step) {
        if (step != 1 && step != -1) return this;
        for (int i=0; i<order.length; i++) {
            if (order[i] != d) continue;
            int to = i + step;
            if (to < 0 || to >= order.length) return this;
            Dashboard[] next = order.clone();
            next[i] = order[to];
            next[to] = d;
            return new DashboardPages(next, shown(), start);
        }
        return this;
    }

    // Keep hidden rows in place. Store stable names, never view positions or a last-visited tab.
    String encode() {
        StringBuilder text = new StringBuilder();
        for (Dashboard d : order) {
            if (text.length() > 0) text.append(',');
            if (index(d) < 0) text.append('-');
            text.append(d.name());
        }
        return text.append(':').append(start.name()).toString();
    }

    static DashboardPages restore(String text, boolean oldMyDash) {
        if (text == null || text.length() > 96) return defaults(oldMyDash);
        String[] parts = text.split(":", -1);
        if (parts.length != 2) return defaults(oldMyDash);
        String[] rows = parts[0].split(",", -1);
        if (rows.length != Dashboard.values().length) return defaults(oldMyDash);
        Dashboard[] order = new Dashboard[rows.length];
        EnumSet<Dashboard> seen = EnumSet.noneOf(Dashboard.class), shown = EnumSet.noneOf(Dashboard.class);
        try {
            for (int i=0; i<rows.length; i++) {
                boolean hidden = rows[i].startsWith("-");
                Dashboard d = Dashboard.valueOf(hidden ? rows[i].substring(1) : rows[i]);
                if (!seen.add(d)) return defaults(oldMyDash);
                if (!hidden) shown.add(d);
                order[i] = d;
            }
            Dashboard start = Dashboard.valueOf(parts[1]);
            return shown.contains(start) ? new DashboardPages(order, shown, start) : defaults(oldMyDash);
        } catch (IllegalArgumentException malformed) { return defaults(oldMyDash); }
    }
}

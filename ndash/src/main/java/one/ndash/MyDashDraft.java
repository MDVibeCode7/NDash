// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.ArrayDeque;

/** Completed edits only. The immutable layouts can be shared; each editor owns its Undo stack. */
final class MyDashDraft {
    private static final int UNDO_LIMIT = 20;

    static final class Past {
        final MyDashLayout layout;
        final int selected;
        Past(MyDashLayout layout, int selected) { this.layout = layout; this.selected = selected; }
    }

    final MyDashLayout saved, layout;
    final int selected;
    private final ArrayDeque<Past> history;

    MyDashDraft(MyDashLayout saved, MyDashLayout layout, int selected, ArrayDeque<Past> history) {
        this.saved = saved;
        this.layout = layout;
        this.selected = selected;
        this.history = new ArrayDeque<>(history);
    }

    static void remember(ArrayDeque<Past> history, MyDashLayout layout, int selected) {
        if (history.size() == UNDO_LIMIT) history.removeLast();
        history.addFirst(new Past(layout, selected));
    }

    boolean recoverableFor(MyDashLayout current) {
        // Undo can exhaust a trimmed stack before reaching the saved layout.
        if (saved != current) return false;
        return !history.isEmpty() || (layout != saved && !layout.encode().equals(saved.encode()));
    }

    ArrayDeque<Past> copyHistory() { return new ArrayDeque<>(history); }
}

// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Optional gauge sources, available only from Settings → Diagnostics. */
final class SourcePanel {
    static final String EARLY_TESTING = "Early testing";
    static final String OBD_SUFFIX = "  ·  " + EARLY_TESTING;

    interface Choice { void choose(ObdMode mode); }
    static void show(LinearLayout body, DashStyle s, ObdMode active, Choice choice) {
        int pad = s.compact ? 6 : 14;
        for (ObdMode mode : ObdMode.values()) {
            boolean current = mode == active;
            LinearLayout row = s.row();
            row.setPadding(s.dp(14), s.dp(pad), s.dp(14), s.dp(pad));
            row.setMinimumHeight(s.dp(56));
            boolean obd = mode != ObdMode.FACTORY;
            row.setContentDescription("Use " + mode.label + (obd ? ", " + EARLY_TESTING : ""));
            s.action(row, v -> choice.choose(mode));
            LinearLayout copy = s.column();
            s.below(copy, s.title("Use " + mode.label, s.compact ? 17 : 21), 0, -2);
            s.below(copy, s.label(mode.hint, s.compact ? 13 : 16, s.theme.dim), 3, -2);
            s.share(row, copy, 1, 0, -2);
            if (obd) {
                TextView testing = s.title(EARLY_TESTING, s.compact ? 13 : 16);
                testing.setBackground(s.box(s.theme.background, s.theme.border));
                testing.setPadding(s.dp(8), s.dp(3), s.dp(8), s.dp(3));
                s.beside(row, testing, 6);
            }
            String tag = current ? "Current" : "›";
            TextView badge = s.title(tag, current ? (s.compact ? 13 : 16) : 22);
            badge.setGravity(Gravity.CENTER); badge.setTextColor(s.theme.accent);
            s.beside(row, badge, 6);
            s.below(body, row, s.compact ? 4 : 9, -2);
        }
        s.below(body, s.label("Park checks, Drag timing and saved drives always use factory data.",
                s.compact ? 13 : 16, s.theme.dim), s.compact ? 6 : 14, -2);
    }
}

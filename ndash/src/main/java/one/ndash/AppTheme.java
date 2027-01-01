// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A picker entry couples the instrument geometry and the colors used by every screen.
 * Keep the original preference keys: existing custom combinations need not be migrated. */
final class AppTheme {
    static final List<AppTheme> CHOICES;
    static {
        List<AppTheme> entries = new ArrayList<>();
        entries.add(classic(DashboardTheme.CARBON));
        for (InstrumentStyle style : InstrumentStyle.values()) {
            if (style != InstrumentStyle.CLASSIC)
                entries.add(new AppTheme(style, style.signaturePalette(), style.title));
        }
        for (DashboardTheme preset : DashboardTheme.values()) {
            if (preset != DashboardTheme.CARBON) entries.add(classic(preset));
        }
        CHOICES = Collections.unmodifiableList(entries);
    }

    final InstrumentStyle style;
    final DashboardPalette colors;
    final String title;

    private AppTheme(InstrumentStyle style, DashboardPalette colors, String title) {
        this.style = style;
        this.colors = colors;
        this.title = title;
    }

    private static AppTheme classic(DashboardTheme preset) {
        return new AppTheme(InstrumentStyle.CLASSIC, DashboardPalette.preset(preset), preset.title);
    }

    static AppTheme resolve(InstrumentStyle style, boolean signature, DashboardTheme preset, CustomLook active) {
        boolean classic = style == InstrumentStyle.CLASSIC;
        if (classic ? active == null : signature) {
            for (AppTheme choice : CHOICES) {
                if (choice.style == style && (!classic || choice.colors.preset == preset)) return choice;
            }
        }
        // A custom look, Garage assignment or saved Build 50 mix stays as-is until a named theme is chosen.
        DashboardPalette colors = active == null ? DashboardPalette.preset(preset) : active.palette();
        String colorName = active == null ? preset.title : "Custom Look";
        return new AppTheme(style, colors, classic ? colorName : style.title + " · " + colorName);
    }

    // Old Garage profiles and look codes support RGB but not instrument styles. Save the
    // selected colors in that format, not an inactive preset or a temporary drive mode.
    CustomLook savedColors(CustomLook active) {
        return style.signature(colors) ? style.signatureLook : active;
    }

    DashboardPalette palette(DashboardTheme modeOverride) {
        return modeOverride == null ? colors : DashboardPalette.preset(modeOverride);
    }
}

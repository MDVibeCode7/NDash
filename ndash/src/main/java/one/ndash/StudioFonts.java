// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Typeface;

/** Static instances of the concept fonts. KitKat cannot load WOFF2 or variable weights. */
final class StudioFonts {
    static final int OX = 0, OXB = 1, UI = 2, UIB = 3, COND = 4, ITALIC = 5, MONO = 6, GRO = 7, GROB = 8;
    private static final String[] NAMES = {"ox", "oxb", "ui", "uib", "cond", "italic", "mono", "gro", "grob"};
    private static final Typeface[] faces = new Typeface[NAMES.length];

    static synchronized Typeface get(Context context, int id) {
        if (faces[id] == null) {
            faces[id] = Typeface.createFromAsset(context.getAssets(), "studio/" + NAMES[id] + ".ttf");
        }
        return faces[id];
    }

    private StudioFonts() { }
}

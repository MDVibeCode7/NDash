// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** Only materials, bezels and dividers. No type, needles, signal lamps or sample data.
 * Decode on view construction. Retain at most one plate in addition to attached views. */
final class StudioPlate {
    private static String last;
    private static Bitmap cached;

    static Drawable myDash(Context context, InstrumentStyle look) {
        BitmapDrawable d = new BitmapDrawable(context.getResources(), load(context, "my_" + key(look)));
        d.setFilterBitmap(true);
        return d;
    }

    // When the standard tab bar or separate clock is visible only the tile area
    // belongs in the grid. Clip the very same texture instead of decoding a second copy.
    static Drawable grid(Context context, InstrumentStyle look) {
        return new BitmapDrawable(context.getResources(), load(context, "my_" + key(look))) {
            private final android.graphics.Rect source = new android.graphics.Rect(0,106,1920,710);
            @Override public void draw(android.graphics.Canvas canvas) {
                canvas.drawBitmap(getBitmap(), source, getBounds(), getPaint());
            }
        };
    }

    static Bitmap face(Context context, InstrumentStyle look, boolean track) {
        boolean distinct = look != InstrumentStyle.TWIN && look != InstrumentStyle.PAPER && look != InstrumentStyle.PULSE;
        return load(context, key(look) + (track && distinct ? "_track" : ""));
    }

    private static String key(InstrumentStyle look) { return look.name().toLowerCase(Locale.US); }

    private static synchronized Bitmap load(Context context, String name) {
        if (name.equals(last)) return cached;
        try (InputStream stream = context.getAssets().open("studio/" + name + ".png")) {
            Bitmap bitmap = BitmapFactory.decodeStream(stream);
            if (bitmap == null) throw new IOException("Invalid studio artwork");
            cached = bitmap;
            last = name;
            return bitmap;
        } catch (IOException missing) {
            throw new IllegalStateException("Missing packaged material: " + name, missing);
        }
    }

    private StudioPlate() { }
}

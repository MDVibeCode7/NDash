// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Same fixed ink in an inert preview and on the native Settings control. */
final class FreeformCog {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF(-47,-47,47,47);
    private final Path gear = HeaderArtwork.SettingsGear.gearPath();

    void draw(Canvas c, float x, float y, float side, boolean highlighted) {
        int save = c.save();
        c.translate(x + side/2, y + side/2);
        c.scale(side/Freeform.COG,side/Freeform.COG);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(highlighted ? 0xff344964 : 0xff101926);
        c.drawRoundRect(box,21,21,ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(2);
        ink.setColor(0xffc7d7e9);
        c.drawRoundRect(box,21,21,ink);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0xffffffff);
        c.scale(2.4f,2.4f);
        c.drawPath(gear,ink);
        c.restoreToCount(save);
    }
}

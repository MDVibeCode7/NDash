// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.view.Gravity;
import android.widget.TextView;

/** Small status badge with fixed width so the cue never moves the RPM digits. */
final class ShiftLamp extends TextView {
    private final DashStyle style;
    private final boolean fallback;
    private ShiftLab lab;
    private ShiftPattern.Cue cue;

    ShiftLamp(Context context, DashStyle style) {
        this(context, style, true);
    }

    ShiftLamp(Context context, DashStyle style, boolean fallback) {
        super(context);
        this.style = style;
        this.fallback = fallback;
        lab = style.shiftLab;
        setText("SHIFT");
        setTextSize(13);
        setTypeface(DashStyle.TITLE);
        setIncludeFontPadding(false);
        setSingleLine(true);
        setGravity(Gravity.CENTER);
        setPadding(style.dp(7), 0, style.dp(7), 0);
        float width = Math.max(getPaint().measureText("SHIFT"),
                Math.max(getPaint().measureText("READY"), getPaint().measureText("SOON")));
        setWidth((int) Math.ceil(width) + style.dp(14) + 1);
        show(ShiftPattern.Cue.NORMAL);
    }

    void configure(ShiftLab settings) {
        lab = settings;
        cue = null;
        show(ShiftPattern.Cue.NORMAL);
    }

    void show(ShiftPattern.Cue next) {
        if (cue == next) return;
        cue = next;
        if (next == ShiftPattern.Cue.NORMAL || lab != null && !fallback && lab.placement != ShiftLab.Placement.BADGE) {
            setVisibility(INVISIBLE);
            return;
        }
        if (lab != null) {
            boolean ready = ShiftAccent.ready(next);
            int fill = ShiftAccent.tint(lab, next, style.theme.panel);
            setBadge(ready ? "READY" : "SHIFT", ready ? "Get ready RPM reached" : "Shift now RPM reached",
                    fill, (ready ? lab.readyInk : lab.shiftInk).argb, DashboardPalette.preferredText(fill));
            return;
        }
        String text = "SHIFT", description = "Shift RPM reached";
        int fill, edge, ink;
        switch (next) {
            case GREEN:
                text = "NEAR"; description = "Approaching shift RPM";
                fill = 0xff1c493a; edge = 0xff46906d; ink = 0xffa3eac9;
                break;
            case YELLOW:
                text = "SOON"; description = "Near shift RPM";
                fill = 0xff69531e; edge = 0xffbb9a47; ink = 0xffffe3a1;
                break;
            case AMBER:
                fill = 0xffffc765; edge = 0xffffbf48; ink = 0xff2b1803;
                break;
            case GAP:
                fill = 0xff52202a; edge = 0xff8b3d48; ink = 0xffffd8df;
                break;
            default:
                fill = 0xffc12d45; edge = 0xfff06572; ink = 0xffffffff;
        }
        setBadge(text, description, fill, edge, ink);
    }

    private void setBadge(String text, String description, int fill, int edge, int ink) {
        if (!text.contentEquals(getText())) setText(text);
        if (!description.contentEquals(getContentDescription() == null ? "" : getContentDescription())) setContentDescription(description);
        setTextColor(ink);
        setBackground(style.box(fill, edge));
        setVisibility(VISIBLE);
    }
}

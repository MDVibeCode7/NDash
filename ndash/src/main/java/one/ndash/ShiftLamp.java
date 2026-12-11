package one.ndash;

import android.content.Context;
import android.view.Gravity;
import android.widget.TextView;

/** Small status badge with fixed width so the cue never moves the RPM digits. */
final class ShiftLamp extends TextView {
    private final DashStyle style;
    private ShiftPattern.Cue cue;

    ShiftLamp(Context context, DashStyle style) {
        super(context);
        this.style = style;
        setText("SHIFT");
        setTextSize(13);
        setTypeface(DashStyle.TITLE);
        setIncludeFontPadding(false);
        setSingleLine(true);
        setGravity(Gravity.CENTER);
        setPadding(style.dp(7), 0, style.dp(7), 0);
        float width = Math.max(getPaint().measureText("SHIFT"),
                Math.max(getPaint().measureText("NEAR"), getPaint().measureText("SOON")));
        setWidth((int) Math.ceil(width) + style.dp(14) + 1);
        show(ShiftPattern.Cue.NORMAL);
    }

    void show(ShiftPattern.Cue next) {
        if (cue == next) return;
        cue = next;
        if (next == ShiftPattern.Cue.NORMAL) { setVisibility(INVISIBLE); return; }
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
        if (!text.contentEquals(getText())) setText(text);
        if (!description.contentEquals(getContentDescription() == null ? "" : getContentDescription())) setContentDescription(description);
        setTextColor(ink);
        setBackground(style.box(fill, edge));
        setVisibility(VISIBLE);
    }
}

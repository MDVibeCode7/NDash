// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Local install history only. Never part of a display backup, Studio theme or setup draft. */
final class ChangeLogs {
    private static final String BUILD = "installed", PENDING = "pending";
    private final SharedPreferences history;
    private final int build;
    private boolean offered, pending;

    ChangeLogs(Context context, int build, boolean clean) {
        this.build = build;
        history = context.getSharedPreferences("change_logs_install_v1", Context.MODE_PRIVATE);
        int previous = history.getInt(BUILD, 0);
        if (build > previous) {
            // Zero means Welcome on a fresh install, still eligible for a delayed radio
            // restore. A missing pending key means Okay, which a restore must not undo.
            int notice = clean && previous == 0 ? 0 : build;
            history.edit().putInt(BUILD, build).putInt(PENDING, notice).apply();
        }
    }

    void resume() {
        // Another Activity can acknowledge the update while this one is stopped.
        // Refresh here, not on the live factory polling path.
        pending = build > 0 && history.getInt(PENDING, -1) == build;
    }

    void restored() {
        // Manager can remove install times. Require an actual successful recovery,
        // even if the backup arrived only after Skip setup and a later launch.
        if (build > 0 && history.getInt(BUILD, 0) == build && history.getInt(PENDING, -1) == 0) {
            history.edit().putInt(PENDING, build).apply();
            pending = true;
        }
    }

    boolean due() { return pending && !offered; }
    void shown() { offered = true; }
    void acknowledge() {
        if (build > 0 && history.getInt(BUILD, 0) == build) history.edit().remove(PENDING).apply();
        pending = false;
    }

    private static final String LINK = "ndash.ca/changelog";

    static View screen(Context context, DashStyle style, View.OnClickListener accept) {
        boolean small = style.compact;
        DashboardPalette palette = style.theme;
        LinearLayout screen = style.row();
        screen.setBackground(style.backdrop());
        screen.setGravity(Gravity.CENTER);
        int x = style.dp(small ? 18 : 76);
        screen.setPadding(x, 0, x, 0);
        LinearLayout copy = style.column();
        int pad = style.dp(small ? 8 : 24);
        copy.setPadding(pad, 0, pad, 0);
        style.share(screen, copy, 3, 0, -2);
        LinearLayout banner = style.row();
        banner.setGravity(Gravity.CENTER_VERTICAL);
        View stripe = new View(context);
        stripe.setBackgroundColor(palette.accent);
        banner.addView(stripe, new LinearLayout.LayoutParams(style.dp(small ? 22 : 36), style.dp(4)));
        TextView version = style.title("NDASH   /   " + GearFeedback.APP_VERSION, small ? 14 : 19);
        version.setTextColor(palette.accent);
        style.beside(banner, version, 9);
        style.below(copy, banner, 0, -2);
        line(style, copy, "Change Logs", small ? 38 : 62, palette.text, small ? 9 : 15, small ? 53 : 83);
        line(style, copy, "Scan me for change logs", small ? 19 : 29, palette.text, small ? 4 : 9, small ? 28 : 40);
        TextView hint = style.label("Use your phone’s camera while parked.", small ? 14 : 19, palette.dim);
        style.below(copy, hint, 4, -2);
        Button okay = style.button("Okay", accept);
        okay.setContentDescription("Okay");
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pill(style, palette.text));
        states.addState(new int[]{android.R.attr.state_focused}, pill(style, palette.text));
        states.addState(new int[0], pill(style, palette.accent));
        okay.setBackground(states);
        int pressed = DashboardPalette.preferredText(palette.text);
        okay.setTextColor(new android.content.res.ColorStateList(new int[][]{
                {android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}},
                new int[]{pressed, pressed, DashboardPalette.preferredText(palette.accent)}));
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(style.dp(small ? 146 : 214), style.dp(small ? 50 : 58));
        action.topMargin = style.dp(small ? 17 : 29);
        copy.addView(okay, action);

        LinearLayout code = style.column();
        code.setGravity(Gravity.CENTER_HORIZONTAL);
        View qr = new Code(context);
        qr.setContentDescription("https://" + LINK);
        style.below(code, qr, 0, small ? 172 : 298);
        TextView address = style.fitted(LINK, small ? 15 : 21, palette.text);
        style.below(code, address, small ? 5 : 10, small ? 26 : 34);
        style.share(screen, code, 2, small ? 9 : 24, -2);
        return screen;
    }

    private static GradientDrawable pill(DashStyle style, int fill) {
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(style.dp(8));
        box.setColor(fill);
        return box;
    }

    private static void line(DashStyle s, LinearLayout parent, String text, int sp, int color, int gap, int height) {
        TextView line = s.fitted(text, sp, color);
        line.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        s.below(parent, line, gap, height);
    }

    /** Static QR for https://ndash.ca/changelog. Generated once with CIQRCodeGenerator (Q).
     * One row per int, bit 0 on the left. Paint full pixels with a four-module quiet zone;
     * no radio network connection, bitmap filtering, WebView or QR SDK required. */
    private static final class Code extends View {
        private static final int[] ROWS = {
            0x1fce267f, 0x10544541, 0x1750e25d, 0x175b8b5d, 0x174bcd5d,
            0x10470a41, 0x1fd5557f, 0x00092d00, 0x0b6d7b7a, 0x0d90f716,
            0x0264ece6, 0x131a728e, 0x0a79f8d3, 0x15477c1f, 0x12cbd7cc,
            0x0f6e6b07, 0x129b4745, 0x051d5a3d, 0x168ee2db, 0x14e4689b,
            0x0ff7b177, 0x07148500, 0x0d5fbe7f, 0x1b1baf41, 0x19ffe35d,
            0x0e83635d, 0x19b3685d, 0x17249941, 0x01b8627f
        };
        private final Paint ink = new Paint();
        Code(Context context) { super(context); ink.setColor(Color.BLACK); }
        @Override protected void onDraw(Canvas canvas) {
            int side = ROWS.length + 8;
            int pixel = Math.min(getHeight(), getWidth()) / side;
            int size = side * pixel, left = (getWidth() - size) / 2, top = (getHeight() - size) / 2;
            ink.setColor(Color.WHITE);
            canvas.drawRect(left, top, left + size, top + size, ink);
            ink.setColor(Color.BLACK);
            for (int y = 0; y < ROWS.length; y++) {
                int bottom = top + (y + 5) * pixel;
                for (int x = 0; x < ROWS.length; x++) if ((ROWS[y] & (1 << x)) != 0) {
                    int right = left + (x + 5) * pixel;
                    canvas.drawRect(right - pixel, bottom - pixel, right, bottom, ink);
                }
            }
        }
    }
}

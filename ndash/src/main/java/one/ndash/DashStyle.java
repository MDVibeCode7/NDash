// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class DashStyle {
    interface ActionOwner { boolean accepts(View source); }

    static final Typeface DIGITS = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface LABEL = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    static final Typeface TITLE = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private final Context context;
    private final ActionOwner owner;
    final DashboardPalette theme;
    final InstrumentStyle instruments;
    final int steeringDirection;
    final boolean styledFaces, compact;
    final ShiftLab shiftLab;
    final float redline;
    private final float density;
    private final boolean nMode, settingsControls;

    DashStyle(Context context, DashboardTheme theme) {
        this(context, theme, RpmRedline.DEFAULT_RPM);
    }

    DashStyle(Context context, DashboardTheme theme, int redlineRpm) {
        this(context, DashboardPalette.preset(theme), redlineRpm);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm) {
        this(context, theme, redlineRpm, null);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm, ShiftLab shiftLab) {
        this(context, theme, redlineRpm, shiftLab, false);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm, ShiftLab shiftLab, boolean settingsControls) {
        this(context, theme, redlineRpm, shiftLab, settingsControls, InstrumentStyle.CLASSIC, false);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm, ShiftLab shiftLab, boolean settingsControls,
              InstrumentStyle instruments, boolean styledFaces) {
        this(context, theme, redlineRpm, shiftLab, settingsControls, instruments, styledFaces, 0);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm, ShiftLab shiftLab, boolean settingsControls,
              InstrumentStyle instruments, boolean styledFaces, int steeringDirection) {
        this(context, theme, redlineRpm, shiftLab, settingsControls, instruments, styledFaces, steeringDirection, null);
    }

    DashStyle(Context context, DashboardPalette theme, int redlineRpm, ShiftLab shiftLab, boolean settingsControls,
              InstrumentStyle instruments, boolean styledFaces, int steeringDirection, ActionOwner owner) {
        this.owner = owner;
        this.instruments = instruments;
        this.steeringDirection = SteeringVisual.directionOrUnset(steeringDirection);
        this.styledFaces = styledFaces && instruments != InstrumentStyle.CLASSIC;
        android.content.res.Configuration size = context.getResources().getConfiguration();
        compact = size.screenWidthDp < 900 || size.screenHeightDp < 420;
        this.settingsControls = settingsControls;
        this.context = context;
        this.theme = theme;
        this.shiftLab = shiftLab;
        redline = RpmRedline.fraction(redlineRpm);
        nMode = !theme.custom && theme.preset == DashboardTheme.N_MODE_INSPIRED;
        density = context.getResources().getDisplayMetrics().density;
    }

    DashStyle header(DashboardPalette colors, int redlineRpm) {
        return new DashStyle(context, colors, redlineRpm, null, false, InstrumentStyle.CLASSIC, false, 0, owner);
    }

    boolean useInstrumentPanel() { return compact || instruments != InstrumentStyle.CLASSIC; }

    boolean lightChrome() { return theme.custom ? theme.text == 0xff000000 : theme.preset == DashboardTheme.ARCTIC; }
    int redGuide() {
        if (lightChrome()) return 0xffa02c3d;
        return theme.preset == DashboardTheme.N_MODE_INSPIRED ? DashboardTheme.RpmStripe.RED_GUIDE : DashboardTheme.SlateDial.RED_TRACK;
    }
    int redFill() { return lightChrome() ? 0xff751426 : DashboardTheme.SlateDial.RED_FILL; }
    int redlineNotch() { return DashboardPalette.preferredText(redFill()); }

    int dp(float n) { return Math.round(n * density); }

    TextView label(String value, float size, int color) {
        TextView text = new TextView(context);
        text.setIncludeFontPadding(false);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(LABEL);
        text.setText(value);
        return text;
    }

    TextView title(String value, float size) {
        TextView view = label(value, size, theme.text);
        view.setTypeface(TITLE);
        return view;
    }

    TextView fitted(String value, int size, int ink) {
        FittedDigits text = new FittedDigits(context, size, ink);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(TITLE);
        text.setText(value);
        return text;
    }

    TextView number(String value, float size, int color) {
        TextView text = label(value, size, color);
        text.setTypeface(DIGITS);
        text.setSingleLine(true);
        return text;
    }

    Button button(String value, View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(settingsControls ? 17 : 15);
        button.setTypeface(TITLE);
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setMinimumWidth(dp(48));
        button.setMinWidth(dp(48));
        int height = dp(settingsControls ? 54 : 48);
        button.setMinimumHeight(height);
        button.setMinHeight(height);
        button.setGravity(Gravity.CENTER);
        buttonColors(button);
        listen(button, listener);
        return button;
    }

    // A posted click can reach its listener after removal. Check the actual target at
    // delivery, including non-button cards. Standalone views keep their own listeners.
    void listen(View target, View.OnClickListener listener) {
        if (owner == null || listener == null) {
            target.setOnClickListener(listener);
            return;
        }
        target.setOnClickListener(v -> {
            if (v == target && v.isClickable() && owner.accepts(v)) listener.onClick(v);
        });
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout column() {
        LinearLayout v = new LinearLayout(context);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout panel(int inset) {
        LinearLayout panel = column();
        int pad = dp(inset);
        panel.setPadding(pad, pad, pad, pad);
        panel.setBackground(box(theme.panel, theme.border));
        return panel;
    }

    void action(View view, View.OnClickListener onClick) {
        view.setBackground(selectable());
        view.setFocusable(true);
        listen(view, onClick);
    }

    void below(LinearLayout parent, View view, int gap, int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height));
        lp.topMargin = dp(gap);
        parent.addView(view, lp);
    }

    void beside(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(gap);
        parent.addView(child, lp);
    }

    void share(LinearLayout row, View child, int weight, int gap, int height) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height < 0 ? height : dp(height), weight);
        lp.leftMargin = dp(gap);
        row.addView(child, lp);
    }

    void fill(LinearLayout column, View child) {
        column.addView(child, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    View rule(int color) {
        View line = new View(context);
        if (nMode && color == theme.accent) {
            line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{DashboardTheme.RpmStripe.BLUE, color}));
        } else line.setBackgroundColor(!theme.custom && theme.preset == DashboardTheme.N_SLATE && color == theme.accent ? theme.border : color);
        return line;
    }

    GradientDrawable box(int fill, int line) {
        GradientDrawable box;
        if (nMode && fill == theme.panel) {
            box = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{fill, theme.background, DashboardTheme.N_MODE_PANEL_EDGE});
        } else if (!theme.custom && theme.preset == DashboardTheme.N_SLATE && fill == theme.panel) {
            box = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{DashboardTheme.SLATE_PANEL_TOP, fill});
        } else {
            box = new GradientDrawable();
            box.setColor(fill);
        }
        box.setCornerRadius(dp(3));
        box.setStroke(Math.max(1, dp(1)), line);
        return box;
    }

    Drawable backdrop() {
        if (nMode) {
            return new LayerDrawable(new Drawable[]{new ColorDrawable(theme.background),
                    slantedBand(DashboardTheme.N_MODE_FIELD_BAND, 83, 64, 16),
                    slantedBand(DashboardTheme.N_MODE_FIELD_RAIL, 86, 67, 1.4f)});
        }
        if (theme.custom || !theme.preset.carbon) return new ColorDrawable(theme.background);
        int step = Math.max(3, dp(3));
        Bitmap tile = Bitmap.createBitmap(step * 4, step * 4, Bitmap.Config.ARGB_8888);
        tile.setDensity(context.getResources().getDisplayMetrics().densityDpi);
        Canvas canvas = new Canvas(tile);
        Paint p = new Paint();
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                boolean along = (x - y + 4) % 4 < 2;
                p.setColor(along ? 0xff131215 : 0xff0e0e11);
                canvas.drawRect(x * step, y * step, (x + 1) * step, (y + 1) * step, p);
                p.setColor(along ? 0xff18171a : 0xff141317);
                canvas.drawRect(x * step, y * step, x * step + (along ? step : 1),
                        y * step + (along ? 1 : step), p);
            }
        }
        BitmapDrawable result = new BitmapDrawable(context.getResources(), tile);
        result.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return result;
    }

    private static ShapeDrawable slantedBand(int color, float top, float bottom, float width) {
        Path path = new Path();
        path.moveTo(top, 0);
        path.lineTo(top + width, 0);
        path.lineTo(bottom + width, 100);
        path.lineTo(bottom, 100);
        path.close();
        ShapeDrawable band = new ShapeDrawable(new PathShape(path, 100, 100));
        band.getPaint().setColor(color);
        band.getPaint().setAntiAlias(true);
        return band;
    }

    void buttonColors(Button button) {
        button.setTextColor(theme.text);
        button.setBackground(selectable());
    }

    private StateListDrawable selectable() {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, box(theme.custom ? theme.background : theme.track, theme.accent));
        states.addState(new int[]{android.R.attr.state_focused}, box(theme.panel, theme.accent));
        states.addState(new int[]{android.R.attr.state_selected}, box(theme.panel, theme.accent));
        states.addState(new int[0], box(theme.panel, theme.border));
        return states;
    }
}

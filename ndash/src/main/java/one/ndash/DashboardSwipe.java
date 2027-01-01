// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;

/** Single-finger paging on the dashboard only. Vertical scrolling stays with ScrollView. */
final class DashboardSwipe extends ScrollView {
    interface Step { void move(int direction); }
    interface EditHold {
        boolean allowed();
        void open();
    }
    private static final long EDIT_HOLD_MS = 3000;
    static final int MAX_SLIDE_DP = 32;
    private EditHold edit;
    private View progress;
    private boolean holding;
    private int finger;
    private final Runnable finishHold = () -> {
        if (!holding) return;
        cancelHold();
        if (isShown() && hasWindowFocus() && edit.allowed()) edit.open();
    };
    private enum Axis { UNDECIDED, VERTICAL, HORIZONTAL, CANCELLED }
    private final int index, count, slop;
    private final float minDistance, flickDistance, slide;
    private final Step step;
    private final Runnable scrolled;
    private Axis axis = Axis.UNDECIDED;
    private float startX, startY;
    private long pressedAt;

    DashboardSwipe(Context context, DashStyle style, int index, int count, Step step, Runnable scrolled) {
        super(context);
        this.index = index;
        this.count = count;
        this.step = step;
        this.scrolled = scrolled;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        minDistance = style.dp(48);
        flickDistance = style.dp(36);
        slide = style.dp(MAX_SLIDE_DP);
    }

    // Opt in only on the live My Dash body, never on its header or in the editor.
    void enableEditHold(View line, EditHold action) {
        progress = line;
        edit = action;
        progress.setPivotX(0);
        progress.setScaleX(0);
    }

    void cancelHold() {
        if (!holding) return;
        holding = false;
        removeCallbacks(finishHold);
        progress.animate().cancel();
        progress.setScaleX(0);
    }

    private void watchHold(MotionEvent event, int action) {
        if (action == MotionEvent.ACTION_DOWN) {
            cancelHold();
            if (event.getPointerCount() != 1 || !hasWindowFocus() || !edit.allowed()) return;
            finger = event.getPointerId(0);
            holding = true;
            progress.animate().scaleX(1).setStartDelay(0).setDuration(EDIT_HOLD_MS)
                    .setInterpolator(new android.view.animation.LinearInterpolator()).start();
            postDelayed(finishHold, EDIT_HOLD_MS);
        } else if (holding) {
            if (action != MotionEvent.ACTION_MOVE || event.getPointerCount() != 1 || event.getPointerId(0) != finger) {
                cancelHold();
                return;
            }
            // A coalesced move that left the slop radius and came back still cancels.
            for (int i = 0; i < event.getHistorySize(); i++) {
                if (moved(event.getHistoricalX(i), event.getHistoricalY(i))) { cancelHold(); return; }
            }
            if (moved(event.getX(), event.getY())) cancelHold();
        }
    }

    private boolean moved(float x, float y) {
        float dx = x - startX, dy = y - startY;
        return dx * dx + dy * dy > slop * slop;
    }

    @Override protected void onScrollChanged(int l, int t, int oldL, int oldT) {
        if (l != oldL || t != oldT) {
            cancelHold();
            if (scrolled != null) scrolled.run();
        }
        super.onScrollChanged(l, t, oldL, oldT);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (edit != null) watchHold(event, action);
        if (action == MotionEvent.ACTION_DOWN) {
            settle(0);
            axis = Axis.UNDECIDED;
            startX = event.getX();
            startY = event.getY();
            pressedAt = event.getEventTime();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (axis == Axis.HORIZONTAL || axis == Axis.CANCELLED) {
                axis = Axis.CANCELLED;
                settle(80);
                return true;
            }
            axis = Axis.VERTICAL; // Multi-touch is never a page change.
        } else if (action == MotionEvent.ACTION_MOVE && axis == Axis.UNDECIDED) {
            float x = Math.abs(event.getX() - startX), y = Math.abs(event.getY() - startY);
            if (x > slop && x > 1.35f * y) {
                axis = Axis.HORIZONTAL;
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                try { super.dispatchTouchEvent(cancel); } finally { cancel.recycle(); }
            } else if (y > slop) axis = Axis.VERTICAL;
        }

        if (axis == Axis.CANCELLED) return true;
        if (axis == Axis.HORIZONTAL) {
            float delta = event.getX() - startX;
            int direction = delta < 0 ? 1 : -1;
            boolean canMove = index + direction >= 0 && index + direction < count;
            if (action == MotionEvent.ACTION_MOVE) {
                float drift = canMove ? Math.min(slide, Math.abs(delta) * .25f) : 0;
                // Translation doesn't trigger onScrollChanged and can reverse before the next frame.
                getChildAt(0).setTranslationX(Math.copySign(drift, delta));
                if (scrolled != null) scrolled.run();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                axis = Axis.UNDECIDED;
                float travel = Math.abs(delta);
                long elapsed = event.getEventTime() - pressedAt;
                boolean flick = elapsed > 0 && elapsed <= 125 && travel >= Math.max(flickDistance, getWidth() * .038f);
                boolean drag = travel >= Math.max(minDistance, getWidth() * .065f);
                boolean horizontal = travel > 1.35f * Math.abs(event.getY() - startY);
                if (action == MotionEvent.ACTION_UP && canMove && horizontal && (drag || flick)) {
                    step.move(direction);
                } else settle(80);
            }
            return true;
        }
        // Keep the terminal UP/CANCEL even when the blank canvas has no touch target.
        return super.dispatchTouchEvent(event) || edit != null;
    }

    void slideIn(int direction) {
        getChildAt(0).setTranslationX(direction * slide);
        if (scrolled != null) scrolled.run();
        settle(90);
    }

    private void settle(long ms) {
        View body = getChildAt(0);
        if (body == null) return;
        body.animate().cancel();
        if (ms == 0) body.setTranslationX(0);
        else body.animate().translationX(0).setDuration(ms).setInterpolator(new DecelerateInterpolator(1.4f)).start();
    }

    @Override protected void onDetachedFromWindow() {
        cancelHold();
        settle(0);
        super.onDetachedFromWindow();
    }
}

package com.tokyonight.hud.live;

import android.view.MotionEvent;
import android.view.View;

/**
 * Paged screens, the same everywhere: one title (the page you're on) that decodes into the next page's name, the
 * content sliding in with a little parallax, and a sideways swipe anywhere to change page. Feed an Activity's
 * dispatchTouchEvent through onTouch: once a drag is clearly sideways (64 dp, twice as far as it went up or down) the
 * views underneath get a cancel, so a swipe that starts on a button never presses it.
 */
final class PageSwipe {
    interface Pages { int page(); int count(); void go(int page, int dir); }

    /** Canonical TN-HUD gesture constants shared across hubs, drawer, switcher, and panel */
    static final float EDGE_GUARD_DP = 28f;
    static final float TAP_SLOP_DP = 12f;
    static final float SWIPE_DP = 68f;
    static final float DISMISS_FRAC = 0.32f;
    static final long HOLD_MS = 480L;

    static boolean isEdge(float rawX, float screenW, float dp) {
        return rawX < EDGE_GUARD_DP * dp || rawX > screenW - EDGE_GUARD_DP * dp;
    }

    final Pages p; final float dp;
    float x0, y0; boolean taken, ignored;

    PageSwipe(android.content.Context c, Pages p) { this.p = p; dp = c.getResources().getDisplayMetrics().density; }

    /** true when the swipe took the event (do not pass it on); yields 28 dp screen edges to Android system Back */
    boolean onTouch(MotionEvent e, View root) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX(); y0 = e.getY(); taken = false;
                ignored = root != null && isEdge(e.getRawX(), root.getResources().getDisplayMetrics().widthPixels, dp);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (ignored) return false;
                if (!taken && Math.abs(e.getX() - x0) > SWIPE_DP * dp && Math.abs(e.getX() - x0) > 1.6f * Math.abs(e.getY() - y0)) {
                    taken = true;
                    MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); root.dispatchTouchEvent(c); c.recycle();
                }
                return taken;
            case MotionEvent.ACTION_UP:
                if (taken) {
                    taken = false;
                    int d = e.getX() < x0 ? 1 : -1, n = p.page() + d;
                    if (n >= 0 && n < p.count()) {
                        if (root != null) MetroFx.haptic(root, MetroFx.TICK);
                        p.go(n, d);
                    }
                    return true;
                }
                return false;
            case MotionEvent.ACTION_CANCEL: { boolean t = taken; taken = false; ignored = false; return t; }
        }
        return taken;
    }

    /** the pair of motions every page change uses: the title decodes, the content slides in (parallax) */
    static void change(android.widget.TextView title, CharSequence name, View content, int dir, float dp) {
        if (title != null) Metro.decode(title, name, 0);
        if (content != null && dir != 0) {
            content.setTranslationX(dir * 56 * dp);
            content.animate().translationX(0).setDuration(Motion.dur(content.getContext(), 280)).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        }
    }
}

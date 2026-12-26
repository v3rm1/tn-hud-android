package com.tokyonight.hud.live;

import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * The home's thread under a finger. Along it: the ring goes to the time it stands for there, with what comes next. Pulled aside: it
 * stretches out, and let go past a point something new starts at that time. A tap shows the time for a moment, a hold plans the free
 * time there or opens the event. Let go, it springs back.
 */
final class HomeThread extends Threaded {
    private static final int NONE = 0, ALONG = 1, ASIDE = 2;
    private static final float ENOUGH = 64;                        // dp pulled aside before letting go does something
    private final MetroStart ms; private final HomeDial dial; HomeTimeline day; private final float dp; private float x0, y0; private int mode, quarter = -1; private boolean spent, ready;

    HomeThread(MetroStart ms, HomeDial dial) { super(ms.l); this.ms = ms; this.dial = dial; under = dial; dp = ms.dp; }

    /** today's time at a height, to five minutes */
    private long time(float y) { return HomeData.dayStart() + Math.round(thread.hourAt(y) * 12) * 300000L; }

    private final Runnable back = new Runnable() { public void run() { dial.follow(-1, null); } };
    private final Runnable hold = new Runnable() { public void run() {
        spent = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); float a = dial.degAt(time(y0)); HomeData.Item e = a < 0 ? null : dial.eventAt(a);
        if (e != null && e.open != null) e.open.run(); else if (a >= 0) dial.planAt(a);
    } };

    private void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        return e.getActionMasked() == MotionEvent.ACTION_DOWN && !bare() && e.getX() < (ROOM - 4) * dp && e.getY() > dial.getBottom() && (day == null || day.dayOff == 0) || super.onInterceptTouchEvent(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = Math.max(dial.getBottom() + 1, Math.min(getHeight() - 1, e.getY())), dx = x - x0, dy = e.getY() - y0;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (bare() || x >= (ROOM - 4) * dp || e.getY() <= dial.getBottom()) return false;
                x0 = x; y0 = y; mode = NONE; spent = ready = false; quarter = -1; busy(true); removeCallbacks(back); postDelayed(hold, ViewConfiguration.getLongPressTimeout()); return true;
            case MotionEvent.ACTION_MOVE: {
                if (spent) return true;
                if (mode == NONE) { if (Math.hypot(dx, dy) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) return true; removeCallbacks(hold); mode = Math.abs(dx) > Math.abs(dy) ? ASIDE : ALONG; }
                if (mode == ALONG) { thread.hold(y, 9 * dp); go(time(y), null); }
                else {
                    boolean was = ready; ready = dx > ENOUGH * dp; if (was != ready) performHapticFeedback(ready ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.CLOCK_TICK);
                    thread.hold(y0, reach(dx, dp)); dim(1 - 0.65f * Math.max(0, Math.min(1, dx / (ENOUGH * dp)))); go(quarter(time(y0)), ready ? "let go: something new" : "pull: something new");
                }
                invalidate(); return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                removeCallbacks(hold); busy(false); thread.hold(-1, 0); dim(1); boolean up = e.getActionMasked() == MotionEvent.ACTION_UP; invalidate();
                if (up && mode == NONE && !spent) { go(time(y0), null); postDelayed(back, 2500); return true; }
                dial.follow(-1, null); if (up && mode == ASIDE && ready) { MetroFx.sound(ms.l, MetroFx.TICK); dial.openSchedAt(quarter(time(y0))); }
                return true;
            }
            default: return true;
        }
    }

    /** how far the thread comes along with a finger so far aside: ever less (pure) */
    static float reach(float dx, float dp) { return dx <= 0 ? Math.max(-12 * dp, dx * 0.4f) : 130 * dp * (1 - (float) Math.exp(-dx / (130 * dp))); }
    /** the next quarter of an hour (pure) */
    static long quarter(long t) { return (t + 899999L) / 900000L * 900000L; }

    private void go(long t, String word) { int q = (int) (t / 900000L % 1000000); if (quarter >= 0 && q != quarter) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); quarter = q; dial.follow(t, word); }

    /** the rows step back while the thread is pulled over them */
    private void dim(float a) { for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v != dial && v.getAlpha() != a) { v.animate().cancel(); if (a == 1) v.animate().alpha(1).setDuration(220).start(); else v.setAlpha(a); } } }

    /** the system's back swipe leaves the thread alone, as far as it allows (200 dp of an edge) */
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        super.onLayout(ch, l, t, r, b); if (android.os.Build.VERSION.SDK_INT < 29) return;
        int y = dial.getBottom(); setSystemGestureExclusionRects(bare() ? java.util.Collections.<Rect>emptyList() : java.util.Collections.singletonList(new Rect(Math.round(-16 * dp), y, Math.round(ROOM * dp), Math.min(getHeight(), Math.round(y + 200 * dp)))));
    }
}

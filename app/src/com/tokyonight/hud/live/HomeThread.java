package com.tokyonight.hud.live;

import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * The home's thread under a finger. Along it: the ring goes to the time it stands for there, with what comes next. Pulled aside: a
 * new line comes out of it, and let go past a point something new starts at that time. A tap shows the time for a moment, a hold plans the free
 * time there or opens the event. Let go, it springs back. Two fingers pull it apart: that part of the day in five-minute steps (Apart),
 * slid along with one finger, closed by a tap. What comes runs down it in its app's colour, what is done with runs off its foot, the
 * charge climbs it, and a playing track's beats go down it. It breathes slowly on a free day and shines steadily as the next event nears.
 */
final class HomeThread extends Threaded {
    private static final int NONE = 0, ALONG = 1, ASIDE = 2;
    private static final float ENOUGH = 64;                        // dp pulled aside before letting go does something
    private final MetroStart ms; private final HomeDial dial; HomeTimeline day; private final float dp; private float x0, y0; private int mode, quarter = -1; private boolean spent, ready;

    HomeThread(MetroStart ms, HomeDial dial) { super(ms.l); this.ms = ms; this.dial = dial; under = dial; dp = ms.dp; apps = new HomeApps(ms, this); }

    static HomeThread of(MetroStart ms) { return ms.homeBox instanceof HomeThread ? (HomeThread) ms.homeBox : null; }
    static int colourOf(android.content.Context c, HomeData.Item e) { int i = Options.index(e.note0); return i < 0 ? HomeData.GREEN : MetroIcons.app(c, Link.nPkg[i]); }

    // ---- lights on their way
    private float speed(float px) { return px / dp / 0.55f; }            // ms for a way so long
    /** something came: down to a height (below 0: to the figures at the foot); how long that takes */
    long come(final float to, final int col, final long wait) {
        final float y0 = dial.getBottom(), y = to < 0 ? getHeight() : to; final long dur = Math.max(260, Math.round(speed(y - y0) * 1.5f));
        postDelayed(new Runnable() {
            public void run() {
                thread.pluck(y0 + 14 * dp, 0.4f * dp);
                thread.send(y0, y, col, dur, new Runnable() { public void run() { if (to >= 0) thread.pluck(y, 0.7f * dp); } });
                invalidate();
            }
        }, wait);
        return wait + dur;
    }
    /** something is done with at a height: into the thread there, and off its foot */
    void off(final float y, final int col) {
        postDelayed(new Runnable() {
            public void run() {
                thread.pluck(y, 0.6f * dp);
                thread.send(y, getHeight() + 10 * dp, col, Math.max(240, Math.round(speed(getHeight() - y))), null);
                invalidate();
            }
        }, 170);
    }

    private long climbAt, beatAt;
    /** the charge climbs while it is plugged in, slower the fuller; a track's beats, to the left, away from the words. Only while the thread is lively */
    private void pulse() {
        long now = Motion.now(); if (!Motion.on(getContext()) || thread.alive(now) <= 0) return; HudRenderer.Data d = HudBus.data; float top = dial.getBottom();
        if (d != null && d.charging && d.battery < 100) {
            long per = 2600 + 60L * d.battery;
            if (now - climbAt > per) { climbAt = now; thread.climb(getHeight(), top, HomeData.GREEN, Math.round(per * 0.7f)); }
        }
        if (Link.mState == 3 && now - beatAt > 200) {
            byte[] w = SongWave.now(getContext());
            float q = w == null ? 0 : SongWave.onset(w, Stage.position());
            if (q > 0 && beatFrom >= 0) { beatAt = now; thread.nudge(beatFrom, -170 * q, dp); }
        }
    }
    float beatFrom = -1;                                           // the track's height, below 0 without one

    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        if (Motion.on(getContext())) aV.to(aTo, Motion.now()); else aV.set(aTo); boolean listed = aTo > 0 || aV.v > 0.01f; shows = listed; if (!aV.still(aTo)) postInvalidateOnAnimation();
        if (!bare() && !listed) pulse();
        super.dispatchDraw(c);
        if (listed || faded) {
            float v = Math.max(0, Math.min(1, aV.v));
            faded = listed;
            for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) != dial) getChildAt(i).setAlpha(1 - v);
            if (v > 0.01f) apps.draw(c, dial.getBottom(), getHeight(), getWidth(), Math.max(ms.sd, dp), v);
            return;
        }
        if (z.v <= 0.01f && zTo == 0) return;
        if (Motion.on(getContext())) z.to(zTo, Motion.now());
        else z.set(zTo);
        if (!z.still(zTo)) postInvalidateOnAnimation();
        float v = Math.max(0, Math.min(1, z.v));
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) != dial) getChildAt(i).setAlpha(1 - v);
        if (v > 0.01f) apart.draw(c, moments, mid, System.currentTimeMillis(), ROOM * dp, dial.getBottom(), getWidth(), getHeight(), (AT + 4) * dp, v, dp, Math.max(ms.sd, dp));
    }

    // ---- the thread as the app list (HomeApps)
    final HomeApps apps; private final Spring aV = new Spring(0, 230, 26); private float aTo; private boolean faded;
    boolean listing() { return aTo > 0; }
    void apps(boolean on) { if (on) apps.show(null, -1); list(on); }
    /** one app's name opened in its place; slot: the shortcut under the home it is, or -1 */
    void app(HudLauncher.App a, int slot) { apps.show(a, slot); list(true); told(a.label); }
    private void list(boolean on) {
        if (on && isApart()) apart(false);
        aTo = on ? 1 : 0;
        told(on ? "apps" : null);
        if (bare()) requestLayout();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        thread.grow();
        invalidate();
    }
    void told(String s) { if (s == null ? dial.told == null : s.equals(dial.told)) return; dial.told = s; dial.invalidate(); }
    @Override void marks(DayThread.Marks m) { if (shows) apps.marks(m, Math.max(0, Math.min(1, aV.v))); else super.marks(m); }

    /** the rows go into the thread, the nearest the finger first, then in runs */
    void away(final Runnable in) {
        if (listing()) { apps(false); in.run(); return; }
        int k = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v == dial || v.getVisibility() != VISIBLE) continue;
            v.animate().cancel();
            v.animate().translationX(-30 * dp).alpha(0).setStartDelay(30L * k++).setDuration(150).setInterpolator(new android.view.animation.AccelerateInterpolator()).start();
        }
        removeCallbacks(coming);
        coming = new Runnable() {
            public void run() {
                for (int i = 0; i < getChildCount(); i++) {
                    View v = getChildAt(i);
                    if (v == dial) continue;
                    v.animate().cancel();
                    v.animate().setStartDelay(0);
                    v.setTranslationX(0);
                    v.setAlpha(1);
                }
                in.run();
            }
        };
        postDelayed(coming, 230);
    }
    private Runnable coming;

    // ---- pulled apart
    private final Apart apart = new Apart();
    private final Spring z = new Spring(0, 210, 24);
    private float zTo, z0;
    private long mid, mid0;
    private java.util.List<HomeData.Item> moments = new java.util.ArrayList<HomeData.Item>();
    boolean isApart() { return zTo > 0.5f; }
    /** two fingers, both on the thread's part of the home: it takes them */
    boolean takes(MotionEvent e) {
        if (listing() || bare() || day == null || day.dayOff != 0 || day.zoomLvl > 0 || e.getPointerCount() < 2) return false;
        int[] b = new int[2];
        getLocationOnScreen(b);
        float d = e.getRawY() - e.getY(), y0 = e.getY(0) + d - b[1], y1 = e.getY(1) + d - b[1];
        if (Math.min(y0, y1) < dial.getBottom()) return false;
        if (!isApart()) { mid = Math.max(System.currentTimeMillis(), time((y0 + y1) / 2)); moments = moments(); }
        z0 = zTo;
        busy(true);
        thread.pluck((y0 + y1) / 2, dp);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        return true;
    }
    private java.util.List<HomeData.Item> moments() {
        java.util.ArrayList<HomeData.Item> L = new java.util.ArrayList<HomeData.Item>(HomeViews.items(ms.l, ms, HudBus.data, HomeViews.NOW));
        for (HomeData.Item e : HomeViews.items(ms.l, ms, HudBus.data, HomeViews.WORLD)) if (e.kind == HomeData.TRANSIT) L.add(e);
        java.util.Collections.sort(L, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } }); return L;
    }
    void spread(float by) { zTo = Math.max(0, Math.min(1, z0 + by / (150 * dp))); invalidate(); }
    void spreadEnd() { apart(zTo > (z0 > 0.5f ? 0.75f : 0.3f)); busy(false); }
    void apart(boolean on) { zTo = on ? 1 : 0; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); dial.follow(on ? mid : -1, on ? "pulled apart" : null); invalidate(); }
    @Override boolean moving() { return mode != NONE || !aV.still(aTo) || !z.still(zTo); }
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v != VISIBLE && aTo > 0) { aTo = 0; aV.set(0); told(null); }
        if (v != VISIBLE && zTo > 0) {
            zTo = 0;
            z.set(0);
            dial.follow(-1, null);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).setAlpha(1);
        }
    }
    /** one finger on it while apart: along it the time goes by, a tap opens what is there or closes it */
    private boolean slide(MotionEvent e) {
        float y = e.getY(), dy = y - y0; int act = e.getActionMasked(); if (act == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = y; mid0 = mid; spent = false; busy(true); return true; }
        if (act == MotionEvent.ACTION_MOVE) {
            if (!spent && Math.abs(dy) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) return true;
            spent = true;
            long was = mid / Apart.STEP;
            mid = Math.max(HomeData.dayStart(), Math.min(HomeData.dayStart() + 86100000L, mid0 - Math.round(dy / (Apart.ROW * dp * Math.max(1, ms.sd / dp)) * Apart.STEP)));
            if (mid / Apart.STEP != was) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); dial.follow(mid, "pulled apart"); invalidate(); return true;
        }
        busy(false);
        if (act == MotionEvent.ACTION_UP && !spent) {
            for (Object[] h : apart.hits) if (((android.graphics.RectF) h[0]).contains(e.getX(), y)) { ((Runnable) h[1]).run(); return true; }
            apart(false);
        }
        return true;
    }
    private boolean sliding, onApps, lost;                         // lost: the finger closed the app list, the rest of it is spent

    /** today's time at a height, to five minutes */
    private long time(float y) { return HomeData.dayStart() + Math.round(thread.hourAt(y) * 12) * 300000L; }

    private final Runnable back = new Runnable() { public void run() { dial.follow(-1, null); } };
    private final Runnable hold = new Runnable() { public void run() {
        spent = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); float a = dial.degAt(time(y0)); HomeData.Item e = a < 0 ? null : dial.eventAt(a);
        if (e != null && e.open != null) e.open.run(); else if (a >= 0) dial.planAt(a);
    } };

    private void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            onApps = listing() && e.getY() > dial.getBottom();
            if (listing() && !onApps) { apps(false); onApps = true; lost = true; } else lost = false;
        }
        if (onApps) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) sliding = isApart() && e.getY() > dial.getBottom(); if (sliding) return true;
        return e.getActionMasked() == MotionEvent.ACTION_DOWN && !bare() && e.getX() < (ROOM - 4) * dp && e.getY() > dial.getBottom() && (day == null || day.dayOff == 0) || super.onInterceptTouchEvent(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (onApps) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) busy(true);
            if (!lost) apps.touch(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) busy(false);
            return true;
        }
        if (sliding) return slide(e);
        float x = e.getX(), y = Math.max(dial.getBottom() + 1, Math.min(getHeight() - 1, e.getY())), dx = x - x0, dy = e.getY() - y0;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (bare() || x >= (ROOM - 4) * dp || e.getY() <= dial.getBottom()) return false;
                x0 = x; y0 = y; mode = NONE; spent = ready = false; quarter = -1; busy(true); removeCallbacks(back); postDelayed(hold, ViewConfiguration.getLongPressTimeout()); return true;
            case MotionEvent.ACTION_MOVE: {
                if (spent) return true;
                if (mode == NONE) {
                    if (Math.hypot(dx, dy) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) return true;
                    removeCallbacks(hold);
                    mode = Math.abs(dx) > Math.abs(dy) ? ASIDE : ALONG;
                }
                if (mode == ALONG) { thread.hold(y, 9 * dp); go(time(y), null); }
                else {
                    boolean was = ready; ready = dx > ENOUGH * dp; if (was != ready) performHapticFeedback(ready ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.CLOCK_TICK);
                    thread.arm(y0, reach(dx, dp)); dim(1 - 0.65f * Math.max(0, Math.min(1, dx / (ENOUGH * dp)))); go(quarter(time(y0)), ready ? "let go: something new" : "pull: something new");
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

    private void go(long t, String word) {
        int q = (int) (t / 900000L % 1000000);
        if (quarter >= 0 && q != quarter) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        quarter = q;
        dial.follow(t, word);
    }

    /** the rows step back while the thread is pulled over them */
    private void dim(float a) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v != dial && v.getAlpha() != a) {
                v.animate().cancel();
                if (a == 1) v.animate().alpha(1).setDuration(220).start();
                else v.setAlpha(a);
            }
        }
    }

    /** the system's back swipe leaves the thread alone, as far as it allows (200 dp of an edge) */
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        super.onLayout(ch, l, t, r, b); if (android.os.Build.VERSION.SDK_INT < 29) return;
        int y = dial.getBottom();
        setSystemGestureExclusionRects(bare() && !listing() ? java.util.Collections.<Rect>emptyList() : java.util.Collections.singletonList(new Rect(Math.round(-16 * dp), y, Math.round(ROOM * dp), Math.min(getHeight(), Math.round(y + 200 * dp)))));
    }
}

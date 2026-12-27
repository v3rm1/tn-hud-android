package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** What is happening, on the home (NowBlocks), over the day's rows. A tap opens it, its words act; a finger along a track's line seeks. */
final class HomeNow extends HomeView {
    final MetroStart ms; final NowBlocks now = new NowBlocks(); private final float dp, sd; private float x0, y0; private boolean seeking;

    HomeNow(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.dp;
        sd = Math.max(ms.sd, ms.dp);
        setClickable(true);
        now.grew = new Runnable() { public void run() { requestLayout(); invalidate(); } };
    }

    private final Runnable tick = new Runnable() { public void run() { refresh(false); } };

    @Override void refresh(boolean force) {
        int was = Math.round(now.height(sd));
        boolean fx = isShown() && Motion.on(ms.l);
        NowPick.Subject g0 = now.gone;
        boolean stays = now.set(NowPick.all(ms.l, ms, HudBus.data, System.currentTimeMillis(), ms.homeView instanceof HomeTimeline ? ((HomeTimeline) ms.homeView).plain.untilNext() : -1, false), Motion.now(), fx);
        HomeThread th = HomeThread.of(ms);
        if (stays && now.gone != g0) { if (th != null) th.off(getTop() + now.lineOf(now.gone, sd), now.gone.col); postDelayed(tick, NowBlocks.OUT + 20); invalidate(); return; }
        news(fx ? th : null); setContentDescription(now.said());
        removeCallbacks(tick); if (isShown()) postDelayed(tick, now.all.isEmpty() || !now.all.get(0).key.startsWith("stage") ? 10000 : 1000);
        if (Math.round(now.height(sd)) != was) requestLayout(); invalidate();
    }

    // ---- what just came runs down the thread in its app's colour, a message to its place on top, the rest to the figures at the foot
    private java.util.HashSet<String> known;
    private void news(HomeThread th) {
        java.util.HashSet<String> k = new java.util.HashSet<String>(java.util.Arrays.asList(Link.nKey)); long t = System.currentTimeMillis(); int n = 0;
        if (known != null && th != null && !th.bare()) for (int i = 0; i < Link.nKey.length && n < 3; i++) {
            if (known.contains(Link.nKey[i]) || i >= Link.nClear.length || !Link.nClear[i] || Link.isPlayerCard(i) || i >= Link.nWhen.length || t - Link.nWhen[i] > 30000L) continue;
            float y = now.lineOf(Link.nKey[i], sd);
            long dur = th.come(y < 0 ? -1 : getTop() + y, MetroIcons.app(ms.l, Link.nPkg[i]), n++ * 260L);
            if (y >= 0) now.hold(Link.nKey[i], Motion.now() + dur);
        }
        known = k;
    }

    float getSd() { return sd; }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(now.height(sd))); }

    @Override protected void onDraw(Canvas c) { if (now.draw(c, getWidth(), dp, sd, Motion.on(ms.l), Motion.now())) { Motion.pace(this, Motion.WAVE); postInvalidateDelayed(16); } }

    @Override boolean emptyAt(float x, float y) { return now.at(x, y) == null; }

    private void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    /** a held message is taken out, to be dropped into another app */
    private boolean out;
    private final Runnable hold = new Runnable() { public void run() {
        NowPick.Subject s = now.subject(y0, sd); int i = s == null || s.note == null ? -1 : Options.index(s.note);
        if (i >= 0) out = Takeout.start(HomeNow.this, Moments.str(Link.nText, i), s.col);
    } };
    @Override public boolean onDragEvent(android.view.DragEvent e) {
        if (e.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED) out = false;
        return e.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED && out;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getX();
            y0 = e.getY();
            seeking = now.track != null && Link.mDur > 0 && now.track.contains(x0, y0);
            if (seeking) busy(true);
            else postDelayed(hold, ViewConfiguration.getLongPressTimeout());
            return true;
            case MotionEvent.ACTION_MOVE: if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(hold); return true;
            case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); busy(false); return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(hold);
                if (out) { out = false; return true; }
                busy(false);
                float dx = e.getX() - x0;
                boolean still = Math.hypot(dx, e.getY() - y0) <= ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (seeking) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    Stage.seek(ms.l, Math.max(0, Math.min(1, (e.getX() - now.track.left) / Math.max(1, now.track.width()))));
                    postDelayed(tick, 500);
                    return true;
                }
                Object[] o = still ? now.at(x0, y0) : null;
                if (o != null) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    MetroFx.sound(ms.l, MetroFx.TICK);
                    ((Runnable) o[1]).run();
                    postDelayed(tick, 500);
                }
                return true;
            }
            default: return true;
        }
    }
}

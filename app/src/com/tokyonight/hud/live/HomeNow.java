package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** What is happening, on the home (NowBlocks), over the day's rows. A tap opens it, its words act; a finger along a track's line seeks. */
final class HomeNow extends HomeView {
    final MetroStart ms; final NowBlocks now = new NowBlocks(); private final float dp, sd; private float x0, y0; private boolean seeking;

    HomeNow(MetroStart ms) { super(ms.l); this.ms = ms; dp = ms.dp; sd = Math.max(ms.sd, ms.dp); setClickable(true); }

    private final Runnable tick = new Runnable() { public void run() { refresh(false); } };

    @Override void refresh(boolean force) {
        int was = Math.round(now.height(sd)); now.set(NowPick.all(ms.l, ms, HudBus.data, System.currentTimeMillis(), ms.homeView instanceof HomeTimeline ? ((HomeTimeline) ms.homeView).plain.untilNext() : -1, false), Motion.now()); setContentDescription(now.said());
        removeCallbacks(tick); if (isShown()) postDelayed(tick, now.all.isEmpty() || !now.all.get(0).key.startsWith("stage") ? 10000 : 1000);
        if (Math.round(now.height(sd)) != was) requestLayout(); invalidate();
    }

    float getSd() { return sd; }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(now.height(sd))); }

    @Override protected void onDraw(Canvas c) { if (now.draw(c, getWidth(), (Threaded.ROOM - Threaded.AT) * dp, dp, sd, Motion.on(ms.l), Motion.now())) postInvalidateDelayed(16); }

    @Override boolean emptyAt(float x, float y) { return now.at(x, y) == null; }

    private void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); seeking = now.track != null && Link.mDur > 0 && now.track.contains(x0, y0); if (seeking) busy(true); return true;
            case MotionEvent.ACTION_MOVE: return true;
            case MotionEvent.ACTION_CANCEL: busy(false); return true;
            case MotionEvent.ACTION_UP: {
                busy(false); float dx = e.getX() - x0; boolean still = Math.hypot(dx, e.getY() - y0) <= ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (seeking) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); Stage.seek(ms.l, e.getX() / Math.max(1, getWidth())); postDelayed(tick, 500); return true; }
                Object[] o = still ? now.at(x0, y0) : null; if (o != null) { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); MetroFx.sound(ms.l, MetroFx.TICK); ((Runnable) o[1]).run(); postDelayed(tick, 500); }
                return true;
            }
            default: return true;
        }
    }
}

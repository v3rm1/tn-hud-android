package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.LinearLayout;

/** A column that hangs on the day's thread (DayThread): the thread runs down its left, in the room the padding leaves. */
class Threaded extends LinearLayout {
    static final int ROOM = 32, AT = 10, TIME = 52, LANE = 20;                          // dp: what the thread takes, where it runs, how far right of the times the names begin, where what belongs to a name runs down (Tree)
    interface Beside { void read(DayThread.Marks m); }             // what stands beside it now, in this view's pixels

    // the hours of its ends; below 0: now, and bedtime. under: it begins below this one; shows: it is drawn although it is bare
    final DayThread thread = new DayThread();
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp;
    Beside beside;
    android.view.View under;
    private boolean bare;
    boolean shows;
    float first = -1, last = -1;

    Threaded(Context c) {
        super(c);
        setOrientation(VERTICAL);
        dp = c.getResources().getDisplayMetrics().density;
        setPadding(Math.round(ROOM * dp), 0, 0, 0);
        setClipChildren(false);
        setClipToPadding(false);
    }

    /** what stands beside it now */
    void marks(DayThread.Marks m) { if (beside != null) beside.read(m); }

    /** a tree beside a column of this: k, how much bigger the letters are */
    static DayThread.Tree tree(float from, int col, float dp, float k) { return new DayThread.Tree(from, (ROOM + LANE * k) * dp, (ROOM + (TIME - 8) * k) * dp, col); }

    @Override protected void dispatchDraw(Canvas c) {
        if (bare && !shows) { super.dispatchDraw(c); return; }
        thread.rest = LastUntil.rests(getContext(), LastUntil.MOVE); long t0 = System.nanoTime(); DayThread.Marks m = new DayThread.Marks(); marks(m); long now = System.currentTimeMillis();
        boolean growing = false;
        if (thread.draw(c, p, AT * dp, under == null ? 0 : under.getBottom(), getHeight(), m, first < 0 ? DayThread.hour(now) : first, last < 0 ? Math.max(23, Math.min(24, DayThread.hour(now) + 0.5f)) : last, Motion.on(getContext()), dp, Motion.now())) {
            if (thread.quiet) postInvalidateDelayed(28);
            else postInvalidateOnAnimation();
        }
        for (DayThread.Tree t : m.trees) if (t.grow < 1) { postInvalidateOnAnimation(); growing = true; }
        Motion.pace(this, thread.quiet && !growing && !moving() ? Motion.BREATH : 0);
        Cost.bit(getContext(), LastUntil.MOVE, System.nanoTime() - t0);
        super.dispatchDraw(c);
    }
    /** something of its own moves quickly */
    boolean moving() { return false; }

    /** without the thread and the room it takes */
    void bare(boolean on) { if (bare == on) return; bare = on; setPadding(on ? 0 : Math.round(ROOM * dp), 0, 0, 0); if (!on) thread.grow(); invalidate(); }
    boolean bare() { return bare; }

    void pluck(float y) { if (Motion.on(getContext())) { thread.pluck(y, dp); invalidate(); } }
    void tug(int by) { if (Motion.on(getContext())) thread.tug(by, dp); invalidate(); }

    /** a scrolling window keeps to its own height: the column itself lets its children draw past their edges */
    @Override protected boolean drawChild(Canvas c, android.view.View v, long t) {
        if (!(v instanceof android.widget.ScrollView)) return super.drawChild(c, v, t);
        int s = c.save(); c.clipRect(0, v.getTop(), getWidth(), v.getBottom()); boolean more = super.drawChild(c, v, t); c.restoreToCount(s); return more;
    }
    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) { thread.grow(); invalidate(); } }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) { if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) pluck(e.getY()); return super.dispatchTouchEvent(e); }
}

package com.tokyonight.hud.live;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;

/**
 * The day's thread on every other TN-HUD screen: down the left edge, from the hour it is now to the night, a little brighter beside
 * the page's title. App puts it over each screen as it starts; the home and the lock draw their own (Threaded, LockClean).
 */
final class ThreadLine extends Drawable {
    private final DayThread thread = new DayThread(); private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final float dp; private final int top;

    private final boolean lively;
    private ThreadLine(float dp, int top, boolean lively) { this.dp = dp; this.top = top; this.lively = lively; if (lively) thread.grow(); }
    private final Runnable again = new Runnable() { public void run() { invalidateSelf(); } };
    private int wide() { return Math.round(26 * dp); }

    private static final java.util.Set<Activity> on = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Activity, Boolean>());

    static void over(final Activity a) {
        if (a instanceof HudLauncher || a instanceof UnlockAct || a instanceof SwitcherAct || a instanceof CallAct || a instanceof EscapeAct || App.translucent(a) || !on.add(a)) return;
        final android.view.View v = a.getWindow().getDecorView();
        v.post(new Runnable() { public void run() {
            android.view.WindowInsets in = v.getRootWindowInsets();
            int t = in == null ? 0 : in.getSystemWindowInsetTop();
            ThreadLine l = new ThreadLine(v.getResources().getDisplayMetrics().density, t, Motion.on(a));
            l.setBounds(0, 0, l.wide(), v.getHeight());
            v.getOverlay().add(l);
            v.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
                public void onLayoutChange(android.view.View w, int x0, int y0, int x1, int y1, int a0, int b0, int a1, int b1) {
                    if (x1 - x0 != a1 - a0 || y1 - y0 != b1 - b0) l.setBounds(0, 0, l.wide(), y1 - y0);
                }
            });
        } });
    }

    @Override public void draw(Canvas c) {
        DayThread.Marks m = new DayThread.Marks(); float now = DayThread.hour(System.currentTimeMillis()); m.add(top + 4 * dp, top + 84 * dp, 0.45f, now);
        if (thread.draw(c, p, 6 * dp, top, getBounds().bottom, m, now, 23, lively, dp, Motion.now())) {
            if (thread.quiet) scheduleSelf(again, android.os.SystemClock.uptimeMillis() + 28);
            else invalidateSelf();
        }
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(android.graphics.ColorFilter f) { }
    @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
}

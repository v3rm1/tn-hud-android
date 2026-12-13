package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

/**
 * OLED Neon Edge Pulse (pref "tkEdgePulse"): replaces Samsung Edge Lighting with a 2.5 dp chamfered
 * Tokyo Night perimeter pulse in the notifying app's colour for 1.2 s, then detaches cleanly.
 * Strictly non-touchable (FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE) so it never intercepts any gesture.
 */
final class EdgePulse extends View {
    static final long DUR = 1200L;
    final WindowManager wm;
    final float dp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    int col = Metro.ACCENT;
    long startAt;
    boolean attached;

    EdgePulse(Context c, WindowManager wm) {
        super(c);
        this.wm = wm;
        dp = c.getResources().getDisplayMetrics().density;
    }

    void fire(int color) {
        if (Metro.calm) return;
        col = color == 0 ? Metro.ACCENT : color;
        startAt = SystemClock.uptimeMillis();
        if (!attached) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            try { wm.addView(this, lp); attached = true; } catch (Throwable ignored) { }
        }
        invalidate();
    }

    void detach() {
        if (attached) {
            attached = false;
            try { wm.removeView(this); } catch (Throwable ignored) { }
        }
    }

    @Override protected void onDraw(Canvas c) {
        long dt = SystemClock.uptimeMillis() - startAt;
        if (dt >= DUR) { post(new Runnable() { public void run() { detach(); } }); return; }
        float t = dt / (float) DUR;
        // fast rise (0..0.18), smooth cubic fade (0.18..1.0)
        float a = t < 0.18f ? t / 0.18f : (float) Math.pow(1f - (t - 0.18f) / 0.82f, 2.0);
        int alpha = Math.max(0, Math.min(255, Math.round(a * 235)));
        float pad = 2 * dp, k = 22 * dp;
        r.set(pad, pad, getWidth() - pad, getHeight() - pad);
        path.reset();
        path.moveTo(r.left + k, r.top); path.lineTo(r.right - k, r.top);
        path.lineTo(r.right, r.top + k); path.lineTo(r.right, r.bottom - k);
        path.lineTo(r.right - k, r.bottom); path.lineTo(r.left + k, r.bottom);
        path.lineTo(r.left, r.bottom - k); path.lineTo(r.left, r.top + k); path.close();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f * dp);
        p.setColor(HomeTimeline.withA(col, alpha));
        c.drawPath(path, p);
        postInvalidateOnAnimation();
    }
}

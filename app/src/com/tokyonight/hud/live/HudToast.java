package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Tokyo Night Toast Mirror (pref "tkToast"): mirrors system toasts (from AccessibilityEvent TYPE_NOTIFICATION_STATE_CHANGED)
 * in a non-touchable pure-black chamfered mono pill at the bottom of the screen for 2.4 s.
 */
final class HudToast extends View {
    final WindowManager wm;
    final Handler h = new Handler(Looper.getMainLooper());
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    String text = "";
    int col = Metro.ACCENT;
    boolean attached;
    final Runnable autoHide = new Runnable() { public void run() { hide(); } };

    HudToast(Context c, WindowManager wm) {
        super(c);
        this.wm = wm;
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        tp.setTypeface(MetroShade.mono(c));
    }

    void show(String msg, int accent) {
        if (msg == null || msg.trim().isEmpty()) return;
        text = msg.replace('\n', ' ').trim();
        if (text.length() > 80) text = text.substring(0, 79) + "\u2026";
        col = accent == 0 ? Metro.ACCENT : accent;
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, 2400L);
        animate().cancel();
        if (!attached) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, Math.round(36 * dp),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = Math.round(72 * dp);
            setAlpha(0f);
            setTranslationY(6 * dp);
            try { wm.addView(this, lp); attached = true; } catch (Throwable ignored) { }
            if (attached) animate().alpha(1f).translationY(0f).setDuration(120L).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        } else {
            setAlpha(1f);
            setTranslationY(0f);
        }
        requestLayout();
        invalidate();
    }

    void hide() {
        h.removeCallbacks(autoHide);
        if (attached) {
            animate().cancel();
            animate().alpha(0f).translationY(4 * dp).setDuration(140L).withEndAction(new Runnable() {
                public void run() {
                    if (attached) {
                        attached = false;
                        try { wm.removeView(HudToast.this); } catch (Throwable ignored) { }
                    }
                }
            }).start();
        }
    }

    @Override protected void onMeasure(int ws, int hs) {
        tp.setTextSize(11 * sd);
        int maxW = Math.round(getResources().getDisplayMetrics().widthPixels * 0.86f);
        int wantW = Math.min(maxW, Math.round(tp.measureText(text) + 36 * dp));
        setMeasuredDimension(Math.max(Math.round(80 * dp), wantW), Math.round(36 * dp));
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), k = 8 * dp;
        r.set(dp, dp, W - dp, H - dp);
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k);
        path.lineTo(r.right, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFA000000); c.drawPath(path, p);
        p.setColor(col); c.drawRect(r.left, r.top + dp, r.left + 3 * dp, r.bottom - k, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.1f * dp)); p.setColor((col & 0x00FFFFFF) | 0xAA000000); c.drawPath(path, p);
        tp.setTextSize(11 * sd); tp.setColor(Metro.TEXT); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(Metro.shrink(tp, text, W - 26 * dp), W / 2f + 1.5f * dp, Metro.mid(tp, H / 2f), tp);
    }
}

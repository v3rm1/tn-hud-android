package com.tokyonight.hud.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

/**
 * Motion, in the command-centre style: short, eased, with a little glitch. Everything here is off when motion is calmed
 * (Metro.calm: pref msCalm, or Android's animations removed) or while you are in a hurry (Metro.calmUntil), and with
 * pref fxMotion off.
 *   boot      a shared clock the home's views read as they draw: rings sweep in, text decodes, cards and rows slide in
 *             one after another, and a scan line passes over the screen (boot(view)). Started when the home is shown
 *             and when its view changes.
 *   Ease      a value that eases to its new target (the dial's rings).
 *   changed   a value that changed decodes and flashes for a moment (since(), q()).
 *   frameIn   a panel's contents arrive one after another with a jitter; collapse folds it to a line and away.
 *   target    an app's launch: brackets close on what was tapped, a chromatic split, then the app.
 *   Frame     the panel shape: a rectangle with two cut corners (top right, bottom left), filled and / or outlined,
 *             with corner ticks if asked; draws in along its outline (progress).
 */
final class Motion {
    private Motion() { }

    static boolean on(Context c) {
        return c != null && SystemClock.uptimeMillis() >= Metro.calmUntil && !Metro.calm(c) && Prefs.of(c).getBoolean("fxMotion", true);
    }

    static long now() { return SystemClock.uptimeMillis(); }

    static float clamp(float q) { return q < 0 ? 0 : q > 1 ? 1 : q; }

    /** ease out (cubic): fast in, settling */
    static float out(float q) { q = clamp(q); float r = 1 - q; return 1 - r * r * r; }

    // ================================================================ the boot clock

    static volatile long bootAt = -1;
    static final long BOOT = 1100;                                 // the longest any element waits plus takes

    /** start the boot: the views read boot() while they draw; the scan line passes over v (null: none) */
    static void boot(Context c, View scanOver) {
        if (!on(c)) { bootAt = -1; return; }
        bootAt = now();
        if (scanOver != null) scan(scanOver);
    }

    /** 0..1, eased: how far an element that starts `delay` ms into the boot and takes `dur` ms has come; 1 when no boot */
    static float boot(long delay, long dur) {
        long b = bootAt;
        if (b < 0) return 1;
        return out((now() - b - delay) / (float) dur);
    }

    static boolean booting() { long b = bootAt; return b >= 0 && now() - b < BOOT; }

    /** a glitch offset in px while q < 0.7: a few hard jumps, then still */
    static float jitter(float q, float px, int salt) {
        if (q >= 0.7f || q <= 0) return 0;
        long f = (now() / 40) * 31 + salt * 17;
        return ((f * 1103515245L + 12345L) >>> 16) % 3 - 1 == 0 ? 0 : (((f >>> 3) & 1) == 0 ? -px : px) * (1 - q);
    }

    /** s scrambled up to q (0..1), resolving left to right */
    static String decode(String s, float q) { return q >= 1 || s == null ? s : Metro.scramble(s, q, now() / 45); }

    // ================================================================ changes

    /** when each key's value last changed (for a decode and a flash); first sight isn't a change */
    static final class Changes {
        final java.util.HashMap<String, String> was = new java.util.HashMap<String, String>();
        final java.util.HashMap<String, Long> at = new java.util.HashMap<String, Long>();
        boolean seeded;
        void see(String key, String value) {
            String w = was.put(key, value);
            if (seeded && w != null && !w.equals(value)) at.put(key, now());
        }
        void done() { seeded = true; }
        /** 0..1 since the change over dur ms; 1 when none (or long ago) */
        float q(String key, long dur) {
            Long t = at.get(key);
            if (t == null) return 1;
            float q = (now() - t) / (float) dur;
            if (q >= 1) { at.remove(key); return 1; }
            return Math.max(0, q);
        }
        boolean live() { return !at.isEmpty(); }
    }

    // ================================================================ easing a value

    static final class Ease {
        float from, to = Float.NaN; long at; final long dur;
        Ease(long dur) { this.dur = dur; }
        float get(float target) {
            if (Float.isNaN(to)) { to = from = target; return target; }
            if (target != to) { from = value(); to = target; at = now(); }
            return value();
        }
        float value() { return from + (to - from) * out((now() - at) / (float) dur); }
        boolean moving() { return !Float.isNaN(to) && now() - at < dur; }
    }

    // ================================================================ panels

    /** a panel's children arrive one after another: from a little below, fading in, with a sideways jitter */
    static void frameIn(View panel, long after) {
        if (!(panel instanceof ViewGroup) || !on(panel.getContext())) return;
        ViewGroup g = (ViewGroup) panel;
        float dp = panel.getResources().getDisplayMetrics().density;
        int k = 0;
        for (int i = 0; i < g.getChildCount(); i++) {
            final View v = g.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            v.animate().cancel();
            v.setAlpha(0f); v.setTranslationY(10 * dp);
            final long delay = after + Math.min(8, k++) * 32L;
            v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(220).setInterpolator(new DecelerateInterpolator(2f)).start();
            glitchX(v, delay, 3 * dp);
        }
    }

    /** a few sideways jumps of v, settling */
    static void glitchX(final View v, long delay, final float px) {
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setStartDelay(delay); a.setDuration(180);
        final int salt = System.identityHashCode(v);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator x) {
            v.setTranslationX(jitter((Float) x.getAnimatedValue(), px, salt));
        } });
        a.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator x) { v.setTranslationX(0); } });
        a.start();
    }

    /** a panel folds to a line across its middle, the line shrinks to nothing, then end runs (and the panel is put back) */
    static void collapse(final View v, final Runnable end) {
        v.animate().cancel();
        v.setPivotX(v.getWidth() / 2f); v.setPivotY(v.getHeight() / 2f);
        v.animate().scaleY(0.012f).setDuration(120).setInterpolator(new AccelerateInterpolator(1.6f)).withEndAction(new Runnable() { public void run() {
            v.animate().scaleX(0f).alpha(0.4f).setDuration(90).setInterpolator(new AccelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                if (end != null) end.run();
                v.setScaleX(1f); v.setScaleY(1f); v.setAlpha(1f);
            } }).start();
        } }).start();
    }

    // ================================================================ the scan line

    /** one bright line with a glow passing down over v */
    static void scan(final View v) {
        if (v.getWidth() == 0 || v.getHeight() == 0) return;
        final float dp = v.getResources().getDisplayMetrics().density;
        final Drawable d = new Drawable() {
            final Paint p = new Paint();
            float y;
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                p.setStyle(Paint.Style.FILL);
                p.setShader(new android.graphics.LinearGradient(0, y - 46 * dp, 0, y, 0x00000000, Metro.accent(0x2A), android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(b.left, y - 46 * dp, b.right, y, p);
                p.setShader(null); p.setColor(Metro.accent(0xB0));
                c.drawRect(b.left, y - Math.max(1, dp), b.right, y, p);
            }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            @Override protected boolean onLevelChange(int level) { y = level / 10000f * getBounds().height(); return true; }
        };
        d.setBounds(0, 0, v.getWidth(), v.getHeight());
        v.getOverlay().add(d);
        ValueAnimator a = ValueAnimator.ofInt(0, 10000);
        a.setDuration(700); a.setInterpolator(new DecelerateInterpolator(1.3f));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator x) { d.setLevel((Integer) x.getAnimatedValue()); v.invalidate(); } });
        a.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator x) { v.getOverlay().remove(d); v.invalidate(); } });
        a.start();
    }

    // ================================================================ an app's launch

    /** brackets close on v, a chromatic split, then go runs (about 150 ms in); off, go runs at once */
    static void target(Activity act, View v, final Runnable go) {
        if (act == null || v == null || !v.isAttachedToWindow() || !on(act)) { go.run(); return; }
        final ViewGroup root = (ViewGroup) act.getWindow().getDecorView();
        int[] a = new int[2], b = new int[2];
        v.getLocationInWindow(a); root.getLocationInWindow(b);
        final RectF r = new RectF(a[0] - b[0], a[1] - b[1], a[0] - b[0] + v.getWidth(), a[1] - b[1] + v.getHeight());
        final float dp = act.getResources().getDisplayMetrics().density;
        final Drawable d = new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                float q = getLevel() / 10000f, e = out(q / 0.6f), grow = (1 - e) * 22 * dp, arm = Math.min(12 * dp, Math.min(r.width(), r.height()) / 3);
                RectF o = new RectF(r.left - grow - 4 * dp, r.top - grow - 4 * dp, r.right + grow + 4 * dp, r.bottom + grow + 4 * dp);
                if (q > 0.55f) {                                     // the chromatic split, then the lock-on fill
                    float s = (q - 0.55f) / 0.45f, off = (1 - s) * 4 * dp;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x33F7768E); c.drawRect(r.left - off, r.top, r.right - off, r.bottom, p);
                    p.setColor(0x337DCFFF); c.drawRect(r.left + off, r.top, r.right + off, r.bottom, p);
                    p.setColor(Metro.accent(Math.round(0x30 * s))); c.drawRect(r, p);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setStrokeCap(Paint.Cap.SQUARE);
                p.setColor(Metro.accent(Math.round(255 * Math.min(1, q * 3))));
                Path path = new Path();
                path.moveTo(o.left, o.top + arm); path.lineTo(o.left, o.top); path.lineTo(o.left + arm, o.top);
                path.moveTo(o.right - arm, o.top); path.lineTo(o.right, o.top); path.lineTo(o.right, o.top + arm);
                path.moveTo(o.right, o.bottom - arm); path.lineTo(o.right, o.bottom); path.lineTo(o.right - arm, o.bottom);
                path.moveTo(o.left + arm, o.bottom); path.lineTo(o.left, o.bottom); path.lineTo(o.left, o.bottom - arm);
                c.drawPath(path, p);
            }
            @Override protected boolean onLevelChange(int level) { return true; }
            @Override public void setAlpha(int al) { p.setAlpha(al); }
            @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
        d.setBounds(0, 0, root.getWidth(), root.getHeight());
        root.getOverlay().add(d);
        ValueAnimator an = ValueAnimator.ofInt(0, 10000);
        an.setDuration(200);
        an.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator x) { d.setLevel((Integer) x.getAnimatedValue()); root.invalidate(); } });
        an.start();
        final boolean[] went = {false};
        final Runnable fire = new Runnable() { public void run() { if (went[0]) return; went[0] = true; go.run(); } };
        root.postDelayed(fire, 150);
        root.postDelayed(new Runnable() { public void run() { root.getOverlay().remove(d); root.invalidate(); } }, 420);
    }

    // ================================================================ the panel shape

    static final class Frame extends Drawable {
        final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final float cut, sw, tick;
        float progress = 1;                                         // how much of the outline is drawn (0..1)

        /** fill (0: none), stroke colour and width (0: none), the corner cut, corner ticks' length (0: none) */
        Frame(int fill, int stroke, float strokePx, float cutPx, float tickPx) {
            f.setStyle(Paint.Style.FILL); f.setColor(fill);
            s.setStyle(Paint.Style.STROKE); s.setColor(stroke); s.setStrokeWidth(strokePx);
            cut = cutPx; sw = strokePx; tick = tickPx;
        }

        @Override protected void onBoundsChange(Rect b) {
            float h = sw / 2, l = b.left + h, t = b.top + h, r = b.right - h, bt = b.bottom - h, k = Math.min(cut, Math.min(r - l, bt - t) / 3);
            path.reset();
            path.moveTo(l, t); path.lineTo(r - k, t); path.lineTo(r, t + k); path.lineTo(r, bt); path.lineTo(l + k, bt); path.lineTo(l, bt - k); path.close();
        }

        @Override public void draw(Canvas c) {
            if (f.getColor() != 0) c.drawPath(path, f);
            if (sw > 0 && s.getColor() != 0) {
                if (progress >= 1) c.drawPath(path, s);
                else {
                    android.graphics.PathMeasure pm = new android.graphics.PathMeasure(path, true);
                    Path part = new Path();
                    pm.getSegment(0, pm.getLength() * clamp(progress), part, true);
                    c.drawPath(part, s);
                }
            }
            if (tick > 0) {                                          // the HUD's corner ticks, outside the cut corners
                Rect b = getBounds();
                int col = s.getColor(); float w = s.getStrokeWidth();
                s.setStrokeWidth(Math.max(w, 1.5f * sw)); s.setColor((col & 0xFFFFFF) | 0xFF000000);
                c.drawLine(b.left, b.top, b.left + tick, b.top, s); c.drawLine(b.left, b.top, b.left, b.top + tick, s);
                c.drawLine(b.right, b.bottom, b.right - tick, b.bottom, s); c.drawLine(b.right, b.bottom, b.right, b.bottom - tick, s);
                s.setStrokeWidth(w); s.setColor(col);
            }
        }

        @Override public void setAlpha(int a) { f.setAlpha(a); s.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { f.setColorFilter(cf); s.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** a section's head: a hairline under it (as in the one home's interaction map) */
    static final class Rule extends Drawable {
        final Paint p = new Paint(); final float w;
        Rule(int col, float px) { p.setColor(col); w = Math.max(1, px); }
        @Override public void draw(Canvas c) { Rect b = getBounds(); c.drawRect(b.left, b.bottom - w, b.right, b.bottom, p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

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
 *             one after another (boot()). Started when the home is shown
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

    static volatile boolean onC; static volatile long onAt;

    /** motion allowed: read from the settings at most once a second (it is asked on every frame) */
    static boolean on(Context c) {
        if (c == null) return false;
        long t = SystemClock.uptimeMillis();
        if (t < Metro.calmUntil) return false;
        if (t - onAt > 1000) { onAt = t; onC = !Metro.calm(c) && Prefs.of(c).getBoolean("fxMotion", true); }
        return onC;
    }

    static long now() { return SystemClock.uptimeMillis(); }

    /** an animation's duration, or 0 (it jumps to its end) while motion is off */
    static long dur(Context c, long ms) { return on(c) ? ms : 0L; }

    static float clamp(float q) { return q < 0 ? 0 : q > 1 ? 1 : q; }

    /** ease out (cubic): fast in, settling */
    static float out(float q) { q = clamp(q); float r = 1 - q; return 1 - r * r * r; }

    // ================================================================ the boot clock

    static volatile long bootAt = -1;
    static final long BOOT = 1100;                                 // the longest any element waits plus takes

    /** start the boot: the views read boot() while they draw (never a scan line: the user ruled them out) */
    static void boot(Context c) {
        bootAt = on(c) ? now() : -1;
    }

    /** 0..1, eased: how far an element that starts `delay` ms into the boot and takes `dur` ms has come; 1 when no boot */
    static float boot(long delay, long dur) {
        long b = bootAt;
        if (b < 0) return 1;
        return out((now() - b - delay) / (float) dur);
    }

    static boolean booting() { long b = bootAt; return b >= 0 && now() - b < BOOT; }

    /** 0..1, linear: like boot() but not eased (for a spring) */
    static float bootRaw(long delay, long dur) {
        long b = bootAt;
        if (b < 0) return 1;
        return clamp((now() - b - delay) / (float) dur);
    }

    /** a damped spring: past 1 by a few percent, then settling on it */
    static float spring(float q) { q = clamp(q); return q >= 1 ? 1 : (float) (1 - Math.exp(-6 * q) * Math.cos(9 * q)); }

    /** gentle 0.45..1.0 breathing opacity for live active indicators */
    static float breath(long periodMs) {
        double phase = (SystemClock.uptimeMillis() % Math.max(400L, periodMs)) / (double) Math.max(400L, periodMs);
        return (float) (0.725 + 0.275 * Math.sin(phase * 2.0 * Math.PI));
    }

    /** staggered 25 ms fade + 8 dp slide-up card reveal on sub-app open (gated on Motion.on) */
    static void stagger(ViewGroup box) {
        if (box == null || !on(box.getContext())) return;
        float dp = box.getResources().getDisplayMetrics().density;
        int n = Math.min(12, box.getChildCount());
        DecelerateInterpolator dec = new DecelerateInterpolator(2f);
        for (int i = 0; i < n; i++) {
            View child = box.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            child.setAlpha(0f);
            child.setTranslationY(8 * dp);
            child.animate().alpha(1f).translationY(0f).setStartDelay(i * 25L).setDuration(130L).setInterpolator(dec).start();
        }
    }

    /**
     * An odometer: the text centred on x at baseline y, each digit that differs from the one in `was` (aligned from the
     * right, as counters change) rolling up into place as q goes 0 to 1. Other characters just change.
     */
    static void odometer(android.graphics.Canvas c, android.graphics.Paint tp, String now, String was, float q, float x, float y) {
        android.graphics.Paint.Align al = tp.getTextAlign();
        tp.setTextAlign(android.graphics.Paint.Align.LEFT);
        float w = tp.measureText(now), lx = x - (al == android.graphics.Paint.Align.CENTER ? w / 2 : al == android.graphics.Paint.Align.RIGHT ? w : 0);
        float lh = tp.getTextSize() * 1.05f;
        android.graphics.Paint.FontMetrics fm = tp.getFontMetrics();
        int off = was == null ? 0 : now.length() - was.length();
        q = out(q);
        for (int i = 0; i < now.length(); i++) {
            String ch = now.substring(i, i + 1);
            float cw = tp.measureText(ch);
            int pi = i - off;
            String pc = was != null && pi >= 0 && pi < was.length() ? was.substring(pi, pi + 1) : null;
            if (q >= 1 || pc == null || pc.equals(ch) || !Character.isDigit(ch.charAt(0))) c.drawText(ch, lx, y, tp);
            else {
                int sc = c.save();
                c.clipRect(lx - 1, y + fm.ascent, lx + cw + 1, y + fm.descent);
                c.drawText(pc, lx, y - q * lh, tp);                  // the old digit rolls up and out
                c.drawText(ch, lx, y + (1 - q) * lh, tp);            // the new one rolls up into place
                c.restoreToCount(sc);
            }
            lx += cw;
        }
        tp.setTextAlign(al);
    }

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
        /** true when it changed (a decode and a flash follow) */
        boolean see(String key, String value) {
            String w = was.put(key, value);
            if (seeded && w != null && !w.equals(value)) { at.put(key, now()); return true; }
            return false;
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

    // ================================================================ sound (MetroFx, by its own settings: off unless Sound is on)

    static long chirpAt;

    /** a quiet tick for values that changed, at most every three seconds */
    static void chirp(Context c) {
        if (!on(c) || now() - chirpAt < 3000) return;
        chirpAt = now();
        MetroFx.sound(c, MetroFx.TICK);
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

    // ================================================================ an app's launch

    /** brackets close on v, a chromatic split, then go runs (about 150 ms in); off, go runs at once */
    static void target(Activity act, View v, final Runnable go) {
        if (act == null || v == null || !v.isAttachedToWindow() || !on(act)) { go.run(); return; }
        MetroFx.sound(act, MetroFx.TICK);                              // the lock-on click
        final ViewGroup root = (ViewGroup) act.getWindow().getDecorView();
        int[] a = new int[2], b = new int[2];
        v.getLocationInWindow(a); root.getLocationInWindow(b);
        final RectF r = new RectF(a[0] - b[0], a[1] - b[1], a[0] - b[0] + v.getWidth(), a[1] - b[1] + v.getHeight());
        final float dp = act.getResources().getDisplayMetrics().density;
        final Drawable d = new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF o = new RectF(); final Path path = new Path();
            @Override public void draw(Canvas c) {
                float q = getLevel() / 10000f, e = out(q / 0.6f), grow = (1 - e) * 22 * dp, arm = Math.min(12 * dp, Math.min(r.width(), r.height()) / 3);
                o.set(r.left - grow - 4 * dp, r.top - grow - 4 * dp, r.right + grow + 4 * dp, r.bottom + grow + 4 * dp);
                if (q > 0.55f) {                                     // the chromatic split, then the lock-on fill
                    float s = (q - 0.55f) / 0.45f, off = (1 - s) * 4 * dp;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x33F7768E); c.drawRect(r.left - off, r.top, r.right - off, r.bottom, p);
                    p.setColor(0x337DCFFF); c.drawRect(r.left + off, r.top, r.right + off, r.bottom, p);
                    p.setColor(Metro.accent(Math.round(0x30 * s))); c.drawRect(r, p);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setStrokeCap(Paint.Cap.SQUARE);
                p.setColor(Metro.accent(Math.round(255 * Math.min(1, q * 3))));
                path.reset();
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
        private Paint litP;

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
                if (progress >= 1) {
                    c.drawPath(path, s);
                    if ((s.getColor() >>> 24) >= 0x70) { if (litP == null) litP = new Paint(Paint.ANTI_ALIAS_FLAG); Metro.lit(c, path, s.getColor() | 0xFF000000, Math.max(0.6f, sw), litP); }   // the lit edge
                }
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

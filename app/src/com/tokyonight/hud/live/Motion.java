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
 * Motion: everything comes out of the day's thread and goes back to it. The thread runs down first, then what hangs on it slides out
 * from the left one after another and settles on a spring; closing, it draws back. A tap plucks the thread beside it (DayThread).
 * Off when motion is calmed (Metro.calm: pref msCalm, or Android's animations removed), while you are in a hurry (Metro.calmUntil),
 * and with pref fxMotion off.
 *   boot      a shared clock the home's views read as they draw. Started when the home is shown and when its view changes.
 *   Ease      a value that eases to its new target (the dial's rings).
 *   changed   a value that changed is bright for a moment (since(), q()).
 *   frameIn   a page's or a sheet's contents arrive; collapse takes them away.
 *   target    an app's launch: a line runs along under what was tapped, then the app.
 */
final class Motion {
    private Motion() { }

    /** how many frames a second a view's slow light needs, so the display can rest between them (Android 15+); 0: as many as Android likes,
     *  for anything that follows a finger or moves quickly. It counts from the view's next frame on */
    static void pace(View v, float fps) {
        if (android.os.Build.VERSION.SDK_INT < 35) return;
        float want = fps > 0 ? fps : View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT;
        if (Float.compare(v.getRequestedFrameRate(), want) != 0) v.setRequestedFrameRate(want);
    }
    static final float BREATH = 30, RUN = 40, WAVE = 60;          // the thread's slow light; the light round the ring; the playing song's line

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

    /** a page's parts arrive as it opens */
    static void stagger(ViewGroup box) { frameIn(box, 0); }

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

    /** the way everything settles: past its place by a few percent, then on it */
    static final android.animation.TimeInterpolator SETTLE = new android.animation.TimeInterpolator() { public float getInterpolation(float q) { return spring(q); } };

    /** what hangs on the thread slides out of it, one after another */
    static void frameIn(View panel, long after) {
        if (!(panel instanceof ViewGroup) || !on(panel.getContext())) return;
        ViewGroup g = (ViewGroup) panel; float dp = panel.getResources().getDisplayMetrics().density; int k = 0;
        for (int i = 0; i < g.getChildCount(); i++) {
            final View v = g.getChildAt(i); if (v.getVisibility() != View.VISIBLE) continue;
            v.animate().cancel(); v.setAlpha(0f); v.setTranslationX(-20 * dp);
            v.animate().alpha(1f).translationX(0).setStartDelay(after + Math.min(10, k++) * 28L).setDuration(420).setInterpolator(SETTLE).start();
        }
    }

    /** v draws back into the thread, then end runs (and v is put back) */
    static void collapse(final View v, final Runnable end) {
        v.animate().cancel(); float dp = v.getResources().getDisplayMetrics().density;
        v.animate().translationX(-26 * dp).alpha(0f).setDuration(150).setInterpolator(new AccelerateInterpolator(1.4f)).withEndAction(new Runnable() { public void run() { if (end != null) end.run(); v.setTranslationX(0); v.setAlpha(1f); } }).start();
    }

    // ================================================================ an app's launch

    /** a line runs along under what was tapped, then go (about 150 ms in); off, go runs at once */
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
           
            @Override public void draw(Canvas c) {                       // a line runs along under it, from the thread
                float q = out(getLevel() / 10000f); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(2.2f * dp); p.setColor(Metro.ACCENT); c.drawLine(r.left, r.bottom, r.left + r.width() * q, r.bottom, p);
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

        @Override protected void onBoundsChange(Rect b) { Metro.under(path, b.left, b.right, b.bottom - sw / 2); }

        @Override public void draw(Canvas c) {
            if (f.getColor() != 0) c.drawRect(getBounds(), f);
            if (sw > 0 && s.getColor() != 0) {
                if (progress >= 1) {
                    c.drawPath(path, s);
                    if ((s.getColor() >>> 24) >= 0x70) { if (litP == null) litP = new Paint(Paint.ANTI_ALIAS_FLAG); }   // the lit edge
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

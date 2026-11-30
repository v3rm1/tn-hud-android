package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;

/**
 * Gesture glyphs on the lock screen (the GLYPH quick plate): a black pad over the lock screen where one letter is drawn
 * in a single stroke. The stroke is matched against built-in letter templates ($1-style: resampled to 48 points, scaled
 * and centred, no rotation so M and W stay apart) and the letter opens its app: C camera (works while locked), M music,
 * P phone, S messages, B browser, L maps, Z settings, O home. Everything but the camera unlocks first (UnlockAct).
 * Tap without drawing, or wait 8 s, to close.
 */
final class GlyphPad extends View {
    static GlyphPad shown;

    static final String[] LETTER = {"C", "M", "P", "S", "B", "L", "Z", "O"};
    static final String[] WHAT = {"camera", "music", "phone", "messages", "browser", "maps", "settings", "home"};
    static float[][] templates;

    final ShadeService s;
    final float dp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path stroke = new Path();
    final ArrayList<float[]> pts = new ArrayList<float[]>();
    String result; long resultAt, openedAt;

    GlyphPad(ShadeService s) {
        super(s);
        this.s = s;
        dp = s.getResources().getDisplayMetrics().density;
        openedAt = SystemClock.uptimeMillis();
        s.hh.postDelayed(timeout, 8000);
    }

    final Runnable timeout = new Runnable() { public void run() { hide(); } };

    static void show(ShadeService s) {
        if (shown != null) return;
        GlyphPad v = new GlyphPad(s);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        ShadeService.coverBars(lp);
        try { s.wm.addView(v, lp); shown = v; } catch (Throwable ignored) { }
    }

    static void hide() {
        GlyphPad v = shown; shown = null;
        if (v == null) return;
        v.s.hh.removeCallbacks(v.timeout);
        try { v.s.wm.removeView(v); } catch (Throwable ignored) { }
    }

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        c.drawColor(0xF2000000);
        p.setStyle(Paint.Style.FILL); p.setColor(0x14FFFFFF);
        for (float y = 0; y < H; y += 3 * dp) c.drawRect(0, y, W, y + Math.max(1, dp * 0.6f), p);   // scanlines
        p.setTypeface(MetroShade.mono(getContext())); p.setTextSize(11 * dp); p.setColor(Metro.ACCENT); p.setTextAlign(Paint.Align.LEFT);
        c.drawText("GLYPH // DRAW ONE LETTER", 16 * dp, 96 * dp, p);
        p.setColor(Metro.DIM); p.setTextSize(10 * dp);
        StringBuilder legend = new StringBuilder();
        for (int i = 0; i < LETTER.length; i++) { if (i > 0) legend.append("  "); legend.append(LETTER[i]).append(' ').append(WHAT[i].toUpperCase(java.util.Locale.ROOT)); }
        drawWrapped(c, legend.toString(), 16 * dp, 116 * dp, W - 32 * dp);
        // the pad: a chamfered frame in the middle
        float m = 24 * dp, top = H * 0.28f, bot = H * 0.78f;
        Path f = Metro.ncShape(new Path(), m, top, W - m, bot, 22 * dp, 8 * dp, 40 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(Metro.LINE); c.drawPath(f, p);
        p.setStrokeWidth(4 * dp); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(Metro.ACCENT);
        c.drawPath(stroke, p);
        if (result != null) {
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.light); p.setTextSize(96 * dp); p.setTextAlign(Paint.Align.CENTER);
            long age = SystemClock.uptimeMillis() - resultAt;
            String r = age < 420 ? Metro.scramble(result, age / 420f, age / 45) : result;
            c.drawText(r, W / 2f, bot + 96 * dp, p);
            if (age < 420) postInvalidateOnAnimation();
        }
    }

    void drawWrapped(Canvas c, String s0, float x, float y, float maxW) {
        String[] words = s0.split("  ");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            String t = line.length() == 0 ? w : line + "  " + w;
            if (p.measureText(t) > maxW && line.length() > 0) { c.drawText(line.toString(), x, y, p); y += 15 * dp; line = new StringBuilder(w); }
            else line = new StringBuilder(t);
        }
        if (line.length() > 0) c.drawText(line.toString(), x, y, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: pts.clear(); stroke.reset(); stroke.moveTo(x, y); pts.add(new float[]{x, y}); result = null; s.hh.removeCallbacks(timeout); break;
            case MotionEvent.ACTION_MOVE: stroke.lineTo(x, y); pts.add(new float[]{x, y}); break;
            case MotionEvent.ACTION_UP: {
                if (length(pts) < 60 * dp) { hide(); return true; }  // a tap: close
                int g = match(pts);
                if (g < 0) { result = "?"; resultAt = SystemClock.uptimeMillis(); s.hh.postDelayed(timeout, 8000); performHapticFeedback(1); break; }
                result = LETTER[g]; resultAt = SystemClock.uptimeMillis();
                performHapticFeedback(0);
                MetroFx.pattern(s, MetroFx.HACK);
                final int gg = g;
                s.hh.postDelayed(new Runnable() { public void run() { hide(); open(s, gg); } }, 520);
                break;
            }
            default: break;
        }
        invalidate();
        return true;
    }

    /** the glyph's app; the camera opens over the lock screen, the rest after unlocking */
    static void open(final Context c, int g) {
        if (g == 0) {
            try { c.startActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
            catch (Throwable ignored) { }
        }
        final Intent i;
        switch (g) {
            case 0: i = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA); break;
            case 1: i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC); break;
            case 2: i = new Intent(c, DialerAct.class); break;
            case 3: i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING); break;
            case 4: i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER); break;
            case 5: i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS); break;
            case 6: i = new Intent(android.provider.Settings.ACTION_SETTINGS); break;
            default: i = null; break;                                 // O: just unlock
        }
        UnlockAct.run(c, new Runnable() { public void run() {
            if (i == null) return;
            try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { Metro.toast(c, "Nothing to open for that glyph"); }
        } });
    }

    // ---- recogniser
    static final int N = 48;

    static float length(ArrayList<float[]> L) {
        float d = 0;
        for (int i = 1; i < L.size(); i++) d += (float) Math.hypot(L.get(i)[0] - L.get(i - 1)[0], L.get(i)[1] - L.get(i - 1)[1]);
        return d;
    }

    /** N points evenly along the stroke, scaled to a unit box (keeping the aspect ratio) and centred; x0 y0 x1 y1 ... */
    static float[] normalise(ArrayList<float[]> in) {
        ArrayList<float[]> L = new ArrayList<float[]>();
        for (float[] q : in) L.add(new float[]{q[0], q[1]});
        float step = length(L) / (N - 1), acc = 0;
        float[] out = new float[N * 2];
        int n = 0;
        out[n++] = L.get(0)[0]; out[n++] = L.get(0)[1];
        for (int i = 1; i < L.size() && n < N * 2; i++) {
            float[] a = L.get(i - 1), b = L.get(i);
            float d = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (acc + d >= step && d > 0) {
                float t = (step - acc) / d;
                float[] q = {a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
                out[n++] = q[0]; out[n++] = q[1];
                L.add(i, q); acc = 0;
            } else acc += d;
        }
        while (n < N * 2) { out[n] = out[n - 2]; out[n + 1] = out[n - 1]; n += 2; }
        float minX = 1e9f, minY = 1e9f, maxX = -1e9f, maxY = -1e9f;
        for (int i = 0; i < N; i++) { minX = Math.min(minX, out[2 * i]); maxX = Math.max(maxX, out[2 * i]); minY = Math.min(minY, out[2 * i + 1]); maxY = Math.max(maxY, out[2 * i + 1]); }
        float sc = Math.max(maxX - minX, maxY - minY);
        if (sc <= 0) sc = 1;
        float cx = 0, cy = 0;
        for (int i = 0; i < N; i++) { out[2 * i] = (out[2 * i] - minX) / sc; out[2 * i + 1] = (out[2 * i + 1] - minY) / sc; cx += out[2 * i]; cy += out[2 * i + 1]; }
        cx /= N; cy /= N;
        for (int i = 0; i < N; i++) { out[2 * i] -= cx; out[2 * i + 1] -= cy; }
        return out;
    }

    static ArrayList<float[]> poly(float... xy) {
        ArrayList<float[]> L = new ArrayList<float[]>();
        for (int i = 0; i < xy.length; i += 2) L.add(new float[]{xy[i], xy[i + 1]});
        return L;
    }

    /** an arc of the circle centred at (cx, cy), radius r, from angle a0 to a1 in degrees (screen coordinates, y down) */
    static void arc(ArrayList<float[]> L, float cx, float cy, float r, float a0, float a1) {
        int steps = 24;
        for (int i = 0; i <= steps; i++) { double a = Math.toRadians(a0 + (a1 - a0) * i / steps); L.add(new float[]{cx + r * (float) Math.cos(a), cy + r * (float) Math.sin(a)}); }
    }

    static synchronized float[][] templates() {
        if (templates != null) return templates;
        ArrayList<float[]> c = new ArrayList<float[]>(); arc(c, 50, 50, 50, -45, -315);           // C: from top right, round the left
        ArrayList<float[]> m = poly(0, 100, 0, 0, 50, 60, 100, 0, 100, 100);
        ArrayList<float[]> pp = poly(0, 100, 0, 0); arc(pp, 25, 25, 25, -90, 90); pp.add(new float[]{0, 50});   // P: up, round bowl
        ArrayList<float[]> s = new ArrayList<float[]>(); arc(s, 50, 25, 25, -30, -270); arc(s, 50, 75, 25, -90, 150);
        ArrayList<float[]> b = poly(0, 100, 0, 0); arc(b, 22, 22, 22, -90, 90); arc(b, 25, 72, 28, -90, 90); b.add(new float[]{0, 100});
        ArrayList<float[]> l = poly(0, 0, 0, 100, 70, 100);
        ArrayList<float[]> z = poly(0, 0, 100, 0, 0, 100, 100, 100);
        ArrayList<float[]> o = new ArrayList<float[]>(); arc(o, 50, 50, 50, -90, -450);           // O: from the top, anticlockwise
        ArrayList<float[]>[] all = new ArrayList[]{c, m, pp, s, b, l, z, o};
        templates = new float[all.length][];
        for (int i = 0; i < all.length; i++) templates[i] = normalise(all[i]);
        return templates;
    }

    /** the closest template, or -1 when nothing is close enough; an O drawn clockwise counts too */
    static int match(ArrayList<float[]> stroke) {
        float[] q = normalise(stroke);
        float[][] T = templates();
        int best = -1; float bd = Float.MAX_VALUE;
        for (int t = 0; t < T.length; t++) {
            float d = dist(q, T[t]);
            if (t == 7) d = Math.min(d, distReversedX(q, T[t]));
            if (d < bd) { bd = d; best = t; }
        }
        return bd < 0.20f ? best : -1;                               // mean point distance in the unit box
    }

    static float dist(float[] a, float[] b) {
        float d = 0;
        for (int i = 0; i < N; i++) d += (float) Math.hypot(a[2 * i] - b[2 * i], a[2 * i + 1] - b[2 * i + 1]);
        return d / N;
    }

    static float distReversedX(float[] a, float[] b) {
        float d = 0;
        for (int i = 0; i < N; i++) d += (float) Math.hypot(a[2 * i] + b[2 * i], a[2 * i + 1] - b[2 * i + 1]);
        return d / N;
    }
}

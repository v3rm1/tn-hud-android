package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.util.ArrayList;

/**
 * The day as a thread: one vertical line down the left, coloured by the hour each stretch of it stands for, from the morning's
 * yellow to the night's blue. Beside what matters now it is brighter. It sways a little, a light runs down it now and then, a touch or a scroll sets it swinging, and
 * left alone for a while it rests. Drawn on the home, the lock and beside the panel's
 * notifications. hue(), part(), hourAt(), glow() and sway() are pure (ThreadTest).
 */
final class DayThread {
    static final int N = 72;
    /** what stands beside it: from, to (px), how bright the thread is there (0..1), and the hour it stands for (-1: none) */
    static final class Marks { final ArrayList<float[]> at = new ArrayList<float[]>(); void add(float from, float to, float part, float hour) { if (to > from) at.add(new float[]{from, to, part, hour}); } }

    private static final float[] HOUR = {0, 5, 8, 12, 16, 19, 22, 24}; private static final int[] COL = {0xFF3D59A1, 0xFF7AA2F7, 0xFFE0AF68, 0xFFFF9E64, 0xFFF7768E, 0xFFBB9AF7, 0xFF7AA2F7, 0xFF3D59A1};
    private final float[] off = new float[N], v = new float[N], lit = new float[N]; private long at = -1; private boolean made; private LinearGradient shade; private String shadeOf = "";

    /** an hour's colour (0..24) */
    static int hue(float h) {
        h = ((h % 24) + 24) % 24; int i = 0; while (i < HOUR.length - 2 && h >= HOUR[i + 1]) i++; float q = (h - HOUR[i]) / (HOUR[i + 1] - HOUR[i]); int a = COL[i], b = COL[i + 1], c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * q) << s; return c;
    }

    /** how bright it is at a height, 0..1 */
    static float part(ArrayList<float[]> marks, float y) { float g = 0; for (float[] m : marks) { float u = (y - m[0]) / (m[1] - m[0]); if (u > 0 && u < 1) { float s = (float) Math.sin(Math.PI * u); g = Math.max(g, m[2] * Math.min(1, 1.5f * s * s)); } } return g; }

    static float hour(long t) { java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(t); return k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE) / 60f; }

    /** it runs down from the top, as when a page opens or the home comes back */
    void grow() { from = -1; growing = true; woke = -1; }

    /** a finger beside it: plucked there, the swing runs along it to both ends and comes back */
    void pluck(float y, float dp) { if (!made) return; woke = -1; for (int i = 1; i < N - 1; i++) { float d = (yOf(i) - y) / (40 * dp); v[i] += 260 * dp * (float) Math.exp(-d * d); } }

    /** the rows beside it scrolled by so many pixels: it bows with them */
    void tug(float by, float dp) { if (!made) return; woke = -1; by = Math.max(-30 * dp, Math.min(30 * dp, by)); for (int i = 1; i < N - 1; i++) v[i] += 2.2f * by * (float) Math.sin(Math.PI * i / (N - 1)); }

    private boolean growing; private long from, woke = -1; private float top, foot;
    static final long LIVES = 45000;                              // ms it stays lively after the last touch
    boolean near, quiet;                                          // near: something is due now; quiet: only swaying, a slower beat will do
    private float yOf(int i) { return top + (foot - top) * i / (N - 1); }

    /** held by a finger at a height, pulled so many pixels aside; let go (y below 0) it springs back */
    void hold(float y, float aside) { holdY = y; holdX = aside; woke = -1; }
    private float holdY = -1, holdX;

    /** the hour it stands for at a height (as last drawn), between the marks beside it (pure: hourAt) */
    float hourAt(float y) { return hourAt(stops, foot <= top ? 0 : (y - top) / (foot - top)); }
    private ArrayList<float[]> stops = new ArrayList<float[]>();
    static float hourAt(ArrayList<float[]> s, float q) {
        if (s.isEmpty()) return -1; float[] a = s.get(0); float h = a[1]; if (q <= a[0]) return h;
        for (int i = 1; i < s.size(); i++) { float[] b = s.get(i); float to = Math.max(h, b[1]); if (q <= b[0]) return h + (to - h) * (q - a[0]) / Math.max(0.0001f, b[0] - a[0]); a = b; h = to; }
        return h;
    }

    /** how lively it is, 0..1: fully for a while after it was touched, then it comes to rest */
    float alive(long now) { return woke < 0 ? 1 : Math.max(0, Math.min(1, 1 - (now - woke - LIVES) / 3000f)); }

    /** where the light is on its way, 0..1, or -1 between two rounds: every nine seconds round the ring and on down the thread, every four and a half when something is due (pure) */
    static float glow(long t, boolean near, boolean ring) { float s = t % (near ? 4500 : 9000) / 1000f, u = ring ? s / 1.6f : (s - 1.5f) / 2.2f; return u >= 0 && u <= 1 ? u : -1; }

    /** how far it sways at a height u (0..1) at a time, -1..1, still at both ends (pure) */
    static float sway(float u, long t) { return (float) (Math.sin(Math.PI * u) * (0.7 * Math.sin(2 * Math.PI * (1.15 * u - t % 8500 / 8500.0)) + 0.3 * Math.sin(2 * Math.PI * (0.6 * u + t % 13000 / 13000.0)))); }

    /** how much an event so many minutes off lights the thread: hours away hardly, a quarter of an hour fully (pure) */
    static float pull(long min) { return min < 0 ? 0.2f : min <= 15 ? 1 : min <= 60 ? 1 - 0.45f * (min - 15) / 45f : min <= 240 ? 0.55f - 0.35f * (min - 60) / 180f : 0.2f; }

    /** at x from y0 to y1; first, last: the hours its ends stand for. True while it moves. */
    boolean draw(Canvas c, Paint p, float x, float y0, float y1, Marks m, float first, float last, boolean fx, float dp, long now) {
        if (y1 - y0 < 4 * dp) return false;
        top = y0; foot = y1; float dt = at < 0 ? 0.016f : Math.min(0.034f, Math.max(0, now - at) / 1000f), move = 0, px = 0, py = 0; at = now;
        if (growing) { if (from < 0) from = now; } float down = !fx || !growing ? 1 : Motion.out((now - from) / 640f); if (down >= 1) growing = false; c.save(); c.clipRect(x - 40 * dp, y0 - 4 * dp, x + 160 * dp, y0 + (y1 - y0) * down + 2 * dp);
        colour(m, y0, y1, first, last); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(2 * dp); p.setColor(0xFFFFFFFF); p.setShader(shade);
        near = false; for (float[] k : m.at) near |= k[2] > 0.97f; if (woke < 0) woke = now; float live = fx ? alive(now) : 0, light = live > 0 ? glow(now, near, false) : -1, ly = y0 + (y1 - y0) * light, la = 190 * live * (float) Math.sin(Math.PI * Math.max(0, light));
        if (fx) for (int s = 0; s < 4; s++) {                                      // a string held at both ends: what moves in one place runs along it
            for (int i = 1; i < N - 1; i++) v[i] += (6400 * (off[i - 1] - 2 * off[i] + off[i + 1]) - 26 * off[i] - (holdY >= 0 ? 22 : 3.6f) * v[i]) * dt / 4;
            for (int i = 1; i < N - 1; i++) off[i] += v[i] * dt / 4;
            if (holdY >= 0) { int i = Math.max(1, Math.min(N - 2, Math.round((holdY - top) / (foot - top) * (N - 1)))); off[i] = holdX; v[i] = 0; }
        } else { java.util.Arrays.fill(off, 0); java.util.Arrays.fill(v, 0); }
        for (int i = 0; i < N; i++) {
            float y = yOf(i), g = part(m.at, y); if (holdY >= 0) { float q = (y - holdY) / (40 * dp); g = Math.max(g, (float) Math.exp(-q * q)); } if (fx && made) { lit[i] += (g - lit[i]) * (1 - (float) Math.exp(-dt * 9)); move = Math.max(move, 6 * dp * Math.abs(g - lit[i])); } else lit[i] = g;
            move = Math.max(move, Math.abs(v[i])); float nx = x + off[i] + (live > 0 ? 2.8f * dp * live * sway(i / (float) (N - 1), now) : 0);
            if (i > 0) {
                p.setAlpha(140 + Math.round(115 * lit[i])); c.drawLine(px, py, nx, y, p);
                if (light >= 0) { float q = ((py + y) / 2 - ly) / (34 * dp); int wa = Math.round(la * (float) Math.exp(-q * q)); if (wa > 6) { p.setShader(null); p.setColor(HomeTimeline.withA(0xFFFFFFFF, wa)); c.drawLine(px, py, nx, y, p); p.setColor(0xFFFFFFFF); p.setShader(shade); } }
            }
            px = nx; py = y;
        }
        made = true; c.restore(); p.setShader(null); p.setAlpha(255); quiet = !growing && holdY < 0 && move < 6 * dp;
        return fx && (growing || holdY >= 0 || move > 0.6f * dp || live > 0);
    }

    /** each mark's hour at its middle, the ends' at the ends */
    private void colour(Marks m, float y0, float y1, float first, float last) {
        ArrayList<float[]> s = new ArrayList<float[]>(); s.add(new float[]{0, first}); float was = 0;
        for (float[] k : m.at) { float q = ((k[0] + k[1]) / 2 - y0) / (y1 - y0); if (k[3] >= 0 && q > was + 0.004f && q < 0.99f) { s.add(new float[]{q, k[3]}); was = q; } } s.add(new float[]{1, last}); stops = s;
        StringBuilder b = new StringBuilder().append((int) y0).append('|').append((int) y1); for (float[] e : s) b.append('|').append(Math.round(e[0] * 200)).append(':').append(Math.round(e[1] * 4)); if (b.toString().equals(shadeOf)) return;
        shadeOf = b.toString(); int[] col = new int[s.size()]; float[] pos = new float[s.size()]; for (int i = 0; i < col.length; i++) { col[i] = hue(s.get(i)[1]); pos[i] = s.get(i)[0]; }
        shade = new LinearGradient(0, y0, 0, y1, col, pos, Shader.TileMode.CLAMP);
    }
}

package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.util.ArrayList;

/**
 * The day as a thread: one vertical line down the left, coloured by the hour each stretch of it stands for, from the morning's
 * yellow to the night's blue. Beside what matters now it is brighter. Drawn on the home, the lock and beside the panel's
 * notifications. hue() and part() are pure (ThreadTest).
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
    void grow() { from = -1; growing = true; }

    /** a finger beside it: plucked there, it swings out and back */
    void pluck(float y, float dp) { if (!made) return; for (int i = 0; i < N; i++) { float d = (yOf(i) - y) / (46 * dp); v[i] += 110 * dp * (float) Math.exp(-d * d); } }

    private boolean growing; private long from; private float top, foot;
    private float yOf(int i) { return top + (foot - top) * i / (N - 1); }

    /** how much an event so many minutes off lights the thread: hours away hardly, a quarter of an hour fully (pure) */
    static float pull(long min) { return min < 0 ? 0.2f : min <= 15 ? 1 : min <= 60 ? 1 - 0.45f * (min - 15) / 45f : min <= 240 ? 0.55f - 0.35f * (min - 60) / 180f : 0.2f; }

    /** at x from y0 to y1; first, last: the hours its ends stand for. True while it moves. */
    boolean draw(Canvas c, Paint p, float x, float y0, float y1, Marks m, float first, float last, boolean fx, float dp, long now) {
        if (y1 - y0 < 4 * dp) return false;
        top = y0; foot = y1; float dt = at < 0 ? 0.016f : Math.min(0.034f, Math.max(0, now - at) / 1000f), move = 0, px = 0, py = 0; at = now;
        if (growing) { if (from < 0) from = now; } float down = !fx || !growing ? 1 : Motion.out((now - from) / 640f); if (down >= 1) growing = false; c.save(); c.clipRect(x - 30 * dp, y0 - 4 * dp, x + 30 * dp, y0 + (y1 - y0) * down + 2 * dp);
        colour(m, y0, y1, first, last); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(2 * dp); p.setColor(0xFFFFFFFF); p.setShader(shade);
        for (int i = 0; i < N; i++) {
            float y = yOf(i), g = part(m.at, y); if (fx && made) { lit[i] += (g - lit[i]) * (1 - (float) Math.exp(-dt * 9)); move = Math.max(move, 6 * dp * Math.abs(g - lit[i])); } else lit[i] = g;
            if (fx) for (int s = 0; s < 2; s++) { v[i] += (-150 * off[i] - 13 * v[i]) * dt / 2; off[i] += v[i] * dt / 2; } else off[i] = v[i] = 0;
            move = Math.max(move, Math.abs(v[i])); float nx = x + off[i]; if (i > 0) { p.setAlpha(140 + Math.round(115 * lit[i])); c.drawLine(px, py, nx, y, p); } px = nx; py = y;
        }
        made = true; c.restore(); p.setShader(null); p.setAlpha(255);
        return fx && (growing || move > 0.6f * dp);
    }

    /** each mark's hour at its middle, the ends' at the ends */
    private void colour(Marks m, float y0, float y1, float first, float last) {
        ArrayList<float[]> s = new ArrayList<float[]>(); s.add(new float[]{0, first}); float was = 0;
        for (float[] k : m.at) { float q = ((k[0] + k[1]) / 2 - y0) / (y1 - y0); if (k[3] >= 0 && q > was + 0.004f && q < 0.99f) { s.add(new float[]{q, k[3]}); was = q; } } s.add(new float[]{1, last});
        StringBuilder b = new StringBuilder().append((int) y0).append('|').append((int) y1); for (float[] e : s) b.append('|').append(Math.round(e[0] * 200)).append(':').append(Math.round(e[1] * 4)); if (b.toString().equals(shadeOf)) return;
        shadeOf = b.toString(); int[] col = new int[s.size()]; float[] pos = new float[s.size()]; for (int i = 0; i < col.length; i++) { col[i] = hue(s.get(i)[1]); pos[i] = s.get(i)[0]; }
        shade = new LinearGradient(0, y0, 0, y1, col, pos, Shader.TileMode.CLAMP);
    }
}

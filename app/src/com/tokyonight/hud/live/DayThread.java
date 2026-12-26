package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import java.util.ArrayList;

/**
 * The day as a thread: one vertical line down the left, coloured by the hour each stretch of it stands for, from the morning's
 * yellow to the night's blue. Beside what matters now its strands part; elsewhere they run together. Drawn on the home, the lock and
 * beside the panel's notifications. hue() and part() are pure (StrandsTest).
 */
final class DayThread {
    static final int N = 72, MANY = 4;
    /** what stands beside it: from, to (px), how much it parts the thread there (0..1), and the hour it stands for (-1: none) */
    static final class Marks { final ArrayList<float[]> at = new ArrayList<float[]>(); void add(float from, float to, float part, float hour) { if (to > from) at.add(new float[]{from, to, part, hour}); } }

    private static final float[] HOUR = {0, 5, 8, 12, 16, 19, 22, 24}; private static final int[] COL = {0xFF3D59A1, 0xFF7AA2F7, 0xFFE0AF68, 0xFFFF9E64, 0xFFF7768E, 0xFFBB9AF7, 0xFF7AA2F7, 0xFF3D59A1};
    private final float[][] off = new float[MANY][N], v = new float[MANY][N]; private final Path path = new Path(); private long at = -1; private boolean made; private float wake; private LinearGradient shade; private String shadeOf = "";

    /** an hour's colour (0..24) */
    static int hue(float h) {
        h = ((h % 24) + 24) % 24; int i = 0; while (i < HOUR.length - 2 && h >= HOUR[i + 1]) i++; float q = (h - HOUR[i]) / (HOUR[i + 1] - HOUR[i]); int a = COL[i], b = COL[i + 1], c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * q) << s; return c;
    }

    /** how far apart the strands are at a height, 0..1 */
    static float part(ArrayList<float[]> marks, float y) { float g = 0; for (float[] m : marks) { float u = (y - m[0]) / (m[1] - m[0]); if (u > 0 && u < 1) { float s = (float) Math.sin(Math.PI * u); g = Math.max(g, m[2] * Math.min(1, 1.5f * s * s)); } } return g; }

    static float hour(long t) { java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(t); return k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE) / 60f; }

    /** it runs down from the top, as when a page opens or the home comes back */
    void grow() { from = -1; growing = true; wake = 1; }

    /** a finger beside it: plucked there, the strands swing out and back */
    void pluck(float y, float dp) { if (!made) return; for (int j = 0; j < MANY; j++) for (int i = 0; i < N; i++) { float d = (yOf(i) - y) / (46 * dp); v[j][i] += (j - 1.5f) * 150 * dp * (float) Math.exp(-d * d); } }

    private boolean growing; private long from; private float top, foot; boolean quietly;       // quietly: only swaying, a slower beat will do
    private float yOf(int i) { return top + (foot - top) * i / (N - 1); }

    /** how much an event so many minutes off parts the thread: hours away hardly, a quarter of an hour fully (pure) */
    static float pull(long min) { return min < 0 ? 0.2f : min <= 15 ? 1 : min <= 60 ? 1 - 0.45f * (min - 15) / 45f : min <= 240 ? 0.55f - 0.35f * (min - 60) / 180f : 0.2f; }

    /** at x from y0 to y1; first, last: the hours its ends stand for. True while it moves. */
    boolean draw(Canvas c, Paint p, float x, float y0, float y1, Marks m, float first, float last, boolean fx, float dp, long now) {
        if (y1 - y0 < 4 * dp) return false;
        top = y0; foot = y1; boolean near = false; for (float[] k : m.at) near |= k[2] > 0.97f; if (near) wake = Math.max(wake, 0.3f);      // it stays restless beside what is due now
        float dt = at < 0 ? 0.016f : Math.min(0.034f, Math.max(0, now - at) / 1000f), move = 0; at = now; wake *= (float) Math.exp(-dt * 0.9);
        if (growing) { if (from < 0) from = now; } float down = !fx || !growing ? 1 : Motion.out((now - from) / 640f); if (down >= 1) growing = false; c.save(); c.clipRect(x - 30 * dp, y0 - 4 * dp, x + 30 * dp, y0 + (y1 - y0) * down + 2 * dp);
        colour(m, y0, y1, first, last); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setShader(shade);
        for (int j = MANY - 1; j >= 0; j--) {
            float k = 120 - 20 * j, d = 12 - 1.4f * j; path.rewind(); float px = 0, py = 0;
            for (int i = 0; i < N; i++) {
                float y = y0 + (y1 - y0) * i / (N - 1), g = part(m.at, y), to = g * (j - 1.5f) * 4.6f * dp * (1 + 0.5f * wake * (float) Math.sin(now / 700.0 + j * 1.3 + y / (40 * dp)));
                if (!fx || !made) { off[j][i] = fx ? 0 : to; v[j][i] = 0; }
                if (fx) for (int s = 0; s < 2; s++) { v[j][i] += (k * (to - off[j][i]) - d * v[j][i]) * dt / 2; off[j][i] += v[j][i] * dt / 2; }
                move = Math.max(move, Math.abs(v[j][i])); float nx = x + off[j][i];
                if (i == 0) path.moveTo(nx, y); else path.quadTo(px, py, (px + nx) / 2, (py + y) / 2); px = nx; py = y;
            }
            path.lineTo(px, py); p.setStrokeWidth((j == 0 ? 2f : 1.2f) * dp); p.setColor(0xFFFFFFFF); p.setAlpha(new int[]{255, 178, 128, 90}[j]); c.drawPath(path, p);
        }
        made = true; c.restore(); p.setShader(null); p.setAlpha(255); p.setStrokeCap(Paint.Cap.BUTT); quietly = !growing && move < 14 * dp;
        return fx && (growing || move > 0.6f * dp || wake > 0.03f && !m.at.isEmpty());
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

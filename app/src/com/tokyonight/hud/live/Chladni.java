package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The lock from sound: while music plays the faint field behind the lock is the figure sand would draw on a plate that sounds with it
 * (Chladni): the lines where a standing wave of two whole numbers stands still. The numbers come from the track (its name, and its tempo and
 * key where the library knows them) and move on with every twenty seconds of it, higher where the track is loud. Pref lkSand. modes and
 * lines are pure (PicturesTest).
 */
final class Chladni {
    private Chladni() { }
    static final int GRID = 56; static final long PIECE = 20000;

    /** two different whole numbers for a stretch of a track; loud: 0..1 */
    static int[] modes(String track, long piece, double bpm, float loud) {
        java.util.Random r = new java.util.Random(track.hashCode() * 31L + piece * 7919L + Math.round(bpm)); int top = 4 + Math.round(5 * loud), a = 2 + r.nextInt(top - 1), b = 1 + r.nextInt(top);
        if (a == b) b = b == 1 ? 2 : b - 1;
        return new int[]{a, b};
    }
    static double wave(int n, int m, double x, double y) { return Math.cos(n * Math.PI * x) * Math.cos(m * Math.PI * y) - Math.cos(m * Math.PI * x) * Math.cos(n * Math.PI * y); }

    /** the still lines on the unit square as segments x0 y0 x1 y1 (marching squares) */
    static float[] lines(int n, int m, int grid) {
        float[] o = new float[grid * grid * 8]; int k = 0;
        double[][] v = new double[grid + 1][grid + 1];
        for (int i = 0; i <= grid; i++) for (int j = 0; j <= grid; j++) v[i][j] = wave(n, m, i / (double) grid, j / (double) grid) + 1e-9;
        for (int i = 0; i < grid; i++) for (int j = 0; j < grid; j++) {
            double[] c = {v[i][j], v[i + 1][j], v[i + 1][j + 1], v[i][j + 1]}; float[][] at = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}}; float[] p = new float[8]; int q = 0;
            for (int e = 0; e < 4; e++) { double a = c[e], b = c[(e + 1) % 4]; if (a > 0 != b > 0 && q < 8) { float t = (float) (a / (a - b)); p[q++] = (at[e][0] + (at[(e + 1) % 4][0] - at[e][0]) * t) / grid; p[q++] = (at[e][1] + (at[(e + 1) % 4][1] - at[e][1]) * t) / grid; } }
            for (int s = 0; s + 3 < q; s += 4) for (int z = 0; z < 4; z++) o[k++] = p[s + z];
        }
        return java.util.Arrays.copyOf(o, k);
    }

    private static float[] now, was; private static String of = ""; private static long at;
    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkSand", true) && Link.mState == 3 && Link.mTitle != null && !Link.mTitle.isEmpty(); }
    /** behind the lock, faint; ms until it wants to be drawn again */
    static long draw(Context c, Canvas cv, int w, int h, int col) {
        long pos = Stage.position(), t = android.os.SystemClock.uptimeMillis(); byte[] e = SongWave.now(c); MusicLib.Track lib = KeyLib.playing(c); KeyLib.E key = lib == null ? null : KeyLib.of(lib); long piece = Math.max(0, pos) / PIECE; float loud = 0.4f;
        if (e != null) { float s = 0; int n = 0; for (int i = (int) (piece * PIECE / SongWave.MS); i < Math.min(e.length, (piece + 1) * PIECE / SongWave.MS); i++, n++) s += e[i]; if (n > 0) loud = s / n / 100; }
        String k = Link.mTitle + "|" + Link.mArtist + "|" + piece;
        if (!k.equals(of)) { of = k; int[] m = modes(Link.mTitle + Link.mArtist, piece, key == null ? 0 : key.bpm, loud); was = now; now = lines(m[0], m[1], GRID); at = t; }
        float q = was == null ? 1 : Math.min(1, (t - at) / 2500f), size = w * 0.94f, x = (w - size) / 2, y = (h - size) / 2; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, w / 620f)); p.setStrokeCap(Paint.Cap.ROUND);
        figure(cv, p, was, x, y, size, HomeTimeline.withA(col, Math.round(0x2C * (1 - q)))); figure(cv, p, now, x, y, size, HomeTimeline.withA(col, Math.round(0x2C * q)));
        return q < 1 ? 80 : PIECE - Math.max(0, pos) % PIECE + 50;
    }
    static void figure(Canvas c, Paint p, float[] l, float x, float y, float size, int col) {
        if (l == null || col >>> 24 == 0) return;
        float[] o = new float[l.length]; for (int i = 0; i < l.length; i++) o[i] = (i % 2 == 0 ? x : y) + l[i] * size;
        p.setColor(col); c.drawLines(o, p);
    }
}

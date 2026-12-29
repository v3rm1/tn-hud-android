package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;

/**
 * The tiling of a free day: kites and darts (Penrose) that never repeat, growing from the middle of the empty room under the last row, as far
 * as the day has come. Only on a day with nothing planned and little to do, and never where words stand. Pref hmTiles. tiles is pure (InventTest).
 */
final class Penrose {
    private Penrose() { }
    private static final double PHI = (1 + Math.sqrt(5)) / 2;

    /** the edges of a wheel of radius one, cut so often: x0 y0 x1 y1, the nearest to the middle first */
    static float[] tiles(int cuts) {
        ArrayList<double[]> T = new ArrayList<double[]>();                                     // {kind, ax, ay, bx, by, cx, cy}: half tiles
        for (int i = 0; i < 10; i++) { double p = (2 * i - 1) * Math.PI / 10, q = (2 * i + 1) * Math.PI / 10; double[] b = {Math.cos(p), Math.sin(p)}, c = {Math.cos(q), Math.sin(q)}; if (i % 2 == 0) { double[] z = b; b = c; c = z; } T.add(new double[]{0, 0, 0, b[0], b[1], c[0], c[1]}); }
        for (int k = 0; k < cuts; k++) {
            ArrayList<double[]> N = new ArrayList<double[]>();
            for (double[] t : T) {
                double ax = t[1], ay = t[2], bx = t[3], by = t[4], cx = t[5], cy = t[6];
                if (t[0] == 0) { double px = ax + (bx - ax) / PHI, py = ay + (by - ay) / PHI; N.add(new double[]{0, cx, cy, px, py, bx, by}); N.add(new double[]{1, px, py, cx, cy, ax, ay}); }
                else { double qx = bx + (ax - bx) / PHI, qy = by + (ay - by) / PHI, rx = bx + (cx - bx) / PHI, ry = by + (cy - by) / PHI; N.add(new double[]{1, rx, ry, cx, cy, ax, ay}); N.add(new double[]{1, qx, qy, rx, ry, bx, by}); N.add(new double[]{0, rx, ry, qx, qy, ax, ay}); }
            }
            T = N;
        }
        java.util.HashSet<String> had = new java.util.HashSet<String>(); final ArrayList<float[]> E = new ArrayList<float[]>();
        for (double[] t : T) for (int s = 0; s < 2; s++) {                                     // the half tiles' seam (b to c) is no edge
            double x0 = t[1], y0 = t[2], x1 = t[3 + 2 * s], y1 = t[4 + 2 * s]; long a = Math.round((x0 + x1) * 1e5), b = Math.round((y0 + y1) * 1e5);
            if (had.add(a + "," + b)) E.add(new float[]{(float) x0, (float) y0, (float) x1, (float) y1, (float) Math.hypot((x0 + x1) / 2, (y0 + y1) / 2)});
        }
        java.util.Collections.sort(E, new java.util.Comparator<float[]>() { public int compare(float[] a, float[] b) { return Float.compare(a[4], b[4]); } });
        float[] o = new float[E.size() * 4]; for (int i = 0; i < E.size(); i++) System.arraycopy(E.get(i), 0, o, 4 * i, 4);
        return o;
    }

    private static float[] all;
    /** in a room; part: how far the day has come */
    static void draw(Canvas c, Paint p, float l, float t, float r, float b, float part, int col, float dp) {
        if (b - t < 90 * dp) return;
        if (all == null) all = tiles(5);
        float cx = (l + r) / 2, cy = (t + b) / 2, R = 1.15f * Math.max(r - l, b - t) / 2, far = (0.12f + 0.88f * part); p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 0.7f * dp));
        for (int i = 0; i + 3 < all.length; i += 4) {
            float x0 = cx + all[i] * R, y0 = cy + all[i + 1] * R, x1 = cx + all[i + 2] * R, y1 = cy + all[i + 3] * R, d = (float) Math.hypot((all[i] + all[i + 2]) / 2, (all[i + 1] + all[i + 3]) / 2);
            if (d > far) break;
            if (Math.min(x0, x1) < l || Math.max(x0, x1) > r || Math.min(y0, y1) < t || Math.max(y0, y1) > b) continue;
            float edge = Math.min(1, Math.min(Math.min(Math.min(y0, y1) - t, b - Math.max(y0, y1)) / (40 * dp), Math.min(Math.min(x0, x1) - l, r - Math.max(x0, x1)) / (24 * dp) + 0.2f));
            p.setColor(HomeTimeline.withA(col, Math.round(0x48 * Math.max(0, edge) * Math.min(1, (far - d) * 6 + 0.25f)))); c.drawLine(x0, y0, x1, y1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }
}

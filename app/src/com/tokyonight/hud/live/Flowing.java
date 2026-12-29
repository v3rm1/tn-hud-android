package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;

/**
 * Digits that flow: when the minute changes the outline of the old digit moves into that of the new one, every point to the place that makes
 * the whole way shortest (optimal transport, solved with Chance.assign), then the new digit stands as it is written. Only the digits that
 * changed move. match is pure (InventTest).
 */
final class Flowing {
    static final int POINTS = 110; static final long LASTS = 620;

    /** for each point of a the point of b it goes to */
    static int[] match(float[][] a, float[][] b) {
        double[][] w = new double[a.length][b.length];
        for (int i = 0; i < a.length; i++) for (int j = 0; j < b.length; j++) { double x = a[i][0] - b[j][0], y = a[i][1] - b[j][1]; w[i][j] = -(x * x + y * y); }
        return Chance.assign(w);
    }

    private String old = "", now = ""; private float size; private long from = -1; private volatile float[][][] way; private final Path path = new Path();

    /** draws the time; true while it flows (draw again). quiet: something else is said, or no motion: written as it is */
    boolean draw(Canvas c, Paint p, String s, float cx, float base, boolean quiet) {
        long t = android.os.SystemClock.uptimeMillis();
        if (!s.equals(now)) {
            boolean go = !quiet && now.length() == s.length() && Math.abs(size - p.getTextSize()) < 1;
            old = now; now = s; size = p.getTextSize(); from = -1; way = null;
            if (go) { from = t; prepare(new Paint(p), old, s); }
        }
        float q = from < 0 ? 1 : (t - from) / (float) LASTS; float[][][] W = way;
        if (quiet || q >= 1 || W == null && t - from > 200) { from = -1; c.drawText(s, cx, base, p); return false; }
        if (W == null) { c.drawText(old, cx, base, p); return true; }
        float left = cx - p.measureText(s) / 2, was = cx - p.measureText(old) / 2, e = q * q * (3 - 2 * q); int col = p.getColor(), a = col >>> 24; Paint.Align al = p.getTextAlign(); p.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < s.length(); i++) {
            float x1 = left + p.measureText(s, 0, i), x0 = was + p.measureText(old, 0, i);
            if (s.charAt(i) == old.charAt(i)) { c.drawText(s, i, i + 1, x0 + (x1 - x0) * e, base, p); continue; }
            float out = Math.max(0, 1 - q * 4), in = Math.max(0, q * 4 - 3);                    // written, dissolved, written
            if (out > 0) { p.setColor(HomeTimeline.withA(col, Math.round(a * out))); c.drawText(old, i, i + 1, x0, base, p); }
            if (in > 0) { p.setColor(HomeTimeline.withA(col, Math.round(a * in))); c.drawText(s, i, i + 1, x1, base, p); }
            p.setColor(HomeTimeline.withA(col, Math.round(a * Math.min(1, Math.min(q * 5, (1 - q) * 5)))));
            for (float[] k : W[i]) c.drawCircle(x0 + (x1 - x0) * e + k[0] + (k[2] - k[0]) * e, base + k[1] + (k[3] - k[1]) * e, size * 0.014f, p);
        }
        p.setColor(col); p.setTextAlign(al);
        return true;
    }
    private void prepare(final Paint p, final String a, final String b) {
        p.setTextAlign(Paint.Align.LEFT);
        Bg.run(new Runnable() { public void run() {
            float[][][] W = new float[b.length()][][];
            for (int i = 0; i < W.length; i++) {
                if (a.charAt(i) == b.charAt(i)) continue;
                float[][] x = points(p, a.charAt(i)), y = points(p, b.charAt(i)); int[] m = match(x, y); W[i] = new float[x.length][];
                for (int k = 0; k < x.length; k++) W[i][k] = new float[]{x[k][0], x[k][1], y[m[k]][0], y[m[k]][1]};
            }
            if (b.equals(now)) way = W;
        } });
    }
    private float[][] points(Paint p, char ch) {
        Path g = new Path(); p.getTextPath(String.valueOf(ch), 0, 1, 0, 0, g); float all = 0; PathMeasure m = new PathMeasure(g, false); java.util.ArrayList<Float> len = new java.util.ArrayList<Float>();
        do { len.add(m.getLength()); all += m.getLength(); } while (m.nextContour());
        float[][] r = new float[POINTS][2]; m = new PathMeasure(g, false); int k = 0; float done = 0; float[] at = new float[2];
        for (float l : len) { while (k < POINTS && (k + 0.5f) * all / POINTS <= done + l) { if (m.getPosTan((k + 0.5f) * all / POINTS - done, at, null)) { r[k][0] = at[0]; r[k][1] = at[1]; } k++; } done += l; m.nextContour(); }
        return r;
    }
}

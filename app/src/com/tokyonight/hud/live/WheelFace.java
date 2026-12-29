package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.List;

/**
 * The Circles face of the screen saver: one of your walks drawn by circles that turn on circles (Fourier). First a handful, then more each
 * round, until the pen follows every corner; then another walk. turn is pure (InventTest).
 */
final class WheelFace {
    static final int N = 256; private static final int[] HOW = {2, 4, 8, 16, 40, 90}; private static final long ROUND = 24000;

    /** a closed path as circles, the largest first: {turns, radius, angle}; the path at N even steps, there and back */
    static double[][] circles(double[][] at) {
        int n = at.length; double[][] r = new double[n][];
        for (int k = 0; k < n; k++) { int f = k <= n / 2 ? k : k - n; double a = 0, b = 0; for (int i = 0; i < n; i++) { double w = -2 * Math.PI * f * i / n; a += at[i][0] * Math.cos(w) - at[i][1] * Math.sin(w); b += at[i][0] * Math.sin(w) + at[i][1] * Math.cos(w); } r[k] = new double[]{f, Math.hypot(a, b) / n, Math.atan2(b, a)}; }
        java.util.Arrays.sort(r, new java.util.Comparator<double[]>() { public int compare(double[] x, double[] y) { return x[0] == 0 != (y[0] == 0) ? (x[0] == 0 ? -1 : 1) : Double.compare(y[1], x[1]); } });       // the middle, then by size
        return r;
    }
    static double[] turn(double[][] c, int many, double q) { double x = 0, y = 0; for (int i = 0; i < Math.min(many + 1, c.length); i++) { double a = 2 * Math.PI * c[i][0] * q + c[i][2]; x += c[i][1] * Math.cos(a); y += c[i][1] * Math.sin(a); } return new double[]{x, y}; }
    /** a walk at N even steps, there and back, in a square of one round the middle */
    static double[][] even(List<double[]> pts) {
        int m = pts.size(); double la = pts.get(0)[1], k = Math.cos(Math.toRadians(la)), len = 0; double[] x = new double[m], y = new double[m], d = new double[m]; double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
        for (int i = 0; i < m; i++) { x[i] = pts.get(i)[2] * k; y[i] = -pts.get(i)[1]; if (i > 0) len += Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]); d[i] = len; x0 = Math.min(x0, x[i]); x1 = Math.max(x1, x[i]); y0 = Math.min(y0, y[i]); y1 = Math.max(y1, y[i]); }
        double s = Math.max(1e-9, Math.max(x1 - x0, y1 - y0)); double[][] r = new double[N][]; int j = 0;
        boolean back = Math.hypot(x[m - 1] - x[0], y[m - 1] - y[0]) > 0.12 * s;                 // a round walk closes itself
        for (int i = 0; i < N; i++) { double q = i / (double) N; if (back) q = q < 0.5 ? 2 * q : 2 - 2 * q; double at = q * len; j = 0; while (j + 2 < m && d[j + 1] < at) j++; double t = d[j + 1] > d[j] ? (at - d[j]) / (d[j + 1] - d[j]) : 0; t = Math.max(0, Math.min(1, t)); r[i] = new double[]{(x[j] + (x[j + 1] - x[j]) * t - (x0 + x1) / 2) / s, (y[j] + (y[j + 1] - y[j]) * t - (y0 + y1) / 2) / s}; }
        return r;
    }

    private final Context c; private final float dp; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private volatile double[][] now; private volatile String of = ""; private volatile boolean read; private long from; private int which;
    WheelFace(Context c) { this.c = c; dp = c.getResources().getDisplayMetrics().density; next(); }
    void next() {
        final int w = which++; from = android.os.SystemClock.uptimeMillis();
        Bg.run(new Runnable() { public void run() {
            java.util.ArrayList<Tracker.Track> L = new java.util.ArrayList<Tracker.Track>(); for (Tracker.Track t : Tracker.tracks(c)) if (t.km >= 0.8f && t.pts.size() > 20) L.add(t);
            read = true; if (L.isEmpty()) return;
            Tracker.Track t = L.get(w % L.size()); now = circles(even(t.pts)); of = new java.text.SimpleDateFormat("d MMMM", java.util.Locale.UK).format(new java.util.Date(t.start)) + String.format(java.util.Locale.UK, ", %.1f km", t.km); from = android.os.SystemClock.uptimeMillis();
        } });
    }
    long draw(Canvas cv, int W, int H, boolean dark) {
        long t = android.os.SystemClock.uptimeMillis() - from; int round = (int) (t / ROUND); double[][] k = now; float s = W * 0.8f, cx = W / 2f, cy = H * 0.42f, jx = System.currentTimeMillis() / 60000 % 5 * dp;
        if (k != null) {
            if (round >= HOW.length) { next(); return 100; }
            double q = (t % ROUND) / (double) ROUND; int many = HOW[round]; p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.8f * dp); double x = 0, y = 0;
            for (int i = 0; i <= Math.min(many, 40); i++) { double a = 2 * Math.PI * k[i][0] * q + k[i][2], nx = x + k[i][1] * Math.cos(a), ny = y + k[i][1] * Math.sin(a); if (i > 0 && k[i][1] * s > 1.5 * dp) { p.setColor(HomeTimeline.withA(Metro.SUB, dark ? 0x18 : 0x38)); cv.drawCircle(cx + (float) x * s, cy + (float) y * s, (float) k[i][1] * s, p); cv.drawLine(cx + (float) x * s, cy + (float) y * s, cx + (float) nx * s, cy + (float) ny * s, p); } x = nx; y = ny; }
            p.setStrokeWidth(2 * dp); p.setStrokeCap(Paint.Cap.ROUND); float[] l = null; int n = (int) (q * 360);
            for (int i = 0; i <= n; i++) { double[] v = turn(k, many, i == n ? q : i / 360.0); float a = cx + (float) v[0] * s, b = cy + (float) v[1] * s; if (l != null) { p.setColor(HomeTimeline.withA(DayThread.hue(24f * i / 360), dark ? 0x60 : 0xE0)); cv.drawLine(l[0], l[1], a, b, p); } l = new float[]{a, b}; }
        }
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(MetroShade.light); p.setTextSize(40 * dp); p.setColor(dark ? 0x88A9B1D6 : 0xFFC0CAF5); cv.drawText(Day.hm(System.currentTimeMillis()), cx + jx, H * 0.88f, p);
        p.setTextSize(13 * dp); p.setColor(dark ? 0x66737AA2 : Metro.DIM); cv.drawText(k == null ? read ? "no walk kept yet" : "" : of, cx + jx, H * 0.88f + 24 * dp, p);
        return dark ? 250 : 40;
    }
}

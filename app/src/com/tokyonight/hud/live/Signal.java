package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * The signal map (SignalAct): the mobile signal's strength where you've been, and between, by ordinary kriging.
 *
 *   logging    each minute while the location is good (50 m or better) and fresh, the serving cell's strength (dBm)
 *              and kind (5G, 4G, 3G, 2G) after you've moved 40 m or 10 minutes passed: files/signal.tsv, kept a year,
 *              never sent. Pref sgOn.
 *   variogram  half the squared difference of every pair of samples (up to 20,000 pairs) against their distance, in
 *              50 m bins to 1 km; an exponential model g(h) = nugget + sill (1 - e^(-h / range)) fitted by weighted least
 *              squares (the range searched 50 to 1,500 m; for each, nugget and sill are linear).
 *   kriging    each cell of a 64 x 64 grid from its 12 nearest samples: the weights solve the covariance system with
 *              the unbiasedness row (C(h) = sill e^(-h / range), the nugget on the diagonal); the estimate and its
 *              variance, so the map knows where it is guessing.
 */
final class Signal {
    private Signal() { }

    static final class S { long at; double lat, lon; int dbm; String kind; }

    static File file(Context c) { return new File(c.getFilesDir(), "signal.tsv"); }

    static double lastLat, lastLon; static long lastAt;

    /** {dBm, kind} of the serving cell, or null */
    static Object[] now(Context c) {
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            Object ss = android.telephony.TelephonyManager.class.getMethod("getSignalStrength").invoke(tm);
            if (ss == null) return null;
            java.util.List<?> L = (java.util.List<?>) ss.getClass().getMethod("getCellSignalStrengths").invoke(ss);
            for (Object o : L) {
                int dbm = (Integer) o.getClass().getMethod("getDbm").invoke(o);
                if (dbm >= 0 || dbm < -150) continue;
                String n = o.getClass().getSimpleName();
                String kind = n.contains("Nr") ? "5G" : n.contains("Lte") ? "4G" : n.contains("Wcdma") || n.contains("Tdscdma") ? "3G" : "2G";
                return new Object[]{dbm, kind};
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** ShadeService, each minute */
    static void tick(Context c) {
        if (!Prefs.of(c).getBoolean("sgOn", true)) return;
        android.location.Location f = Places.fix;
        long now = System.currentTimeMillis();
        if (f == null || now - f.getTime() > 120000 || !f.hasAccuracy() || f.getAccuracy() > 50) return;
        if (Transit.metres(f.getLatitude(), f.getLongitude(), lastLat, lastLon) < 40 && now - lastAt < 10 * 60000L) return;
        Object[] s = now(c);
        if (s == null) return;
        lastLat = f.getLatitude(); lastLon = f.getLongitude(); lastAt = now;
        String ln = String.format(Locale.ROOT, "%d\t%.5f\t%.5f\t%d\t%s\n", now, f.getLatitude(), f.getLongitude(), (Integer) s[0], s[1]);
        try {
            File fl = file(c);
            if (fl.length() > 3_000_000) trim(fl, now - 365 * 86400000L);
            java.io.FileOutputStream o = new java.io.FileOutputStream(fl, true); o.write(ln.getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    static void trim(File f, long since) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String ln : new String(Quadrate.read(f), "UTF-8").split("\n")) { String[] x = ln.split("\t"); if (x.length >= 5 && Long.parseLong(x[0]) >= since) b.append(ln).append('\n'); }
        java.io.FileOutputStream o = new java.io.FileOutputStream(f); o.write(b.toString().getBytes("UTF-8")); o.close();
    }

    static ArrayList<S> load(Context c) {
        ArrayList<S> out = new ArrayList<S>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            for (String ln : new String(Quadrate.read(f), "UTF-8").split("\n")) {
                String[] x = ln.split("\t");
                if (x.length < 5) continue;
                S s = new S(); s.at = Long.parseLong(x[0]); s.lat = Double.parseDouble(x[1]); s.lon = Double.parseDouble(x[2]); s.dbm = Integer.parseInt(x[3]); s.kind = x[4];
                out.add(s);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    // ---------------------------------------------------------------- the variogram
    /** {nugget, sill, range} fitted to points {x m, y m, z} */
    static double[] variogram(double[][] p) {
        int nb = 20; double bw = 50;
        double[] sum = new double[nb]; int[] cnt = new int[nb];
        int n = p.length;
        long pairs = (long) n * (n - 1) / 2;
        int step = (int) Math.max(1, pairs / 20000);
        long k = 0;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            if (k++ % step != 0) continue;
            double h = Math.hypot(p[i][0] - p[j][0], p[i][1] - p[j][1]);
            int b = (int) (h / bw);
            if (b >= nb) continue;
            double d = p[i][2] - p[j][2];
            sum[b] += 0.5 * d * d; cnt[b]++;
        }
        double[] best = {0, 1, 300}; double bestErr = Double.MAX_VALUE;
        double var = 0, mean = 0;
        for (double[] q : p) mean += q[2];
        mean /= Math.max(1, n);
        for (double[] q : p) var += (q[2] - mean) * (q[2] - mean);
        var /= Math.max(1, n - 1);
        for (double range = 50; range <= 1500; range += 25) {
            double sww = 0, swf = 0, swff = 0, swg = 0, swfg = 0;            // weighted LS for g = nug + sill * f
            for (int b = 0; b < nb; b++) {
                if (cnt[b] < 3) continue;
                double h = (b + 0.5) * bw, f = 1 - Math.exp(-h / range), g = sum[b] / cnt[b], w = cnt[b];
                sww += w; swf += w * f; swff += w * f * f; swg += w * g; swfg += w * f * g;
            }
            double det = sww * swff - swf * swf;
            if (sww == 0 || Math.abs(det) < 1e-9) continue;
            double nug = (swg * swff - swf * swfg) / det, sill = (sww * swfg - swf * swg) / det;
            if (nug < 0) { nug = 0; sill = swfg / Math.max(1e-9, swff); }
            if (sill <= 0) continue;
            double err = 0;
            for (int b = 0; b < nb; b++) { if (cnt[b] < 3) continue; double h = (b + 0.5) * bw, e = sum[b] / cnt[b] - (nug + sill * (1 - Math.exp(-h / range))); err += cnt[b] * e * e; }
            if (err < bestErr) { bestErr = err; best = new double[]{nug, sill, range}; }
        }
        if (bestErr == Double.MAX_VALUE) best = new double[]{var * 0.2, Math.max(1, var * 0.8), 300};
        return best;
    }

    // ---------------------------------------------------------------- kriging
    /** {estimate, variance} at (x, y) from the k nearest points, ordinary kriging with model v */
    static double[] krige(double[][] p, double x, double y, double[] v, int k) {
        int n = p.length;
        if (n == 0) return new double[]{Double.NaN, Double.NaN};
        final double[] d = new double[n];
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) { idx[i] = i; d[i] = Math.hypot(p[i][0] - x, p[i][1] - y); }
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Double.compare(d[a], d[b]); } });
        int m = Math.min(k, n);
        double nug = v[0], sill = v[1], range = v[2];
        double[][] A = new double[m + 1][m + 2];
        for (int i = 0; i < m; i++) {
            double[] pi = p[idx[i]];
            for (int j = 0; j < m; j++) {
                double[] pj = p[idx[j]];
                double h = Math.hypot(pi[0] - pj[0], pi[1] - pj[1]);
                A[i][j] = sill * Math.exp(-h / range) + (i == j ? nug : 0);
            }
            A[i][m] = 1;
            A[i][m + 1] = sill * Math.exp(-d[idx[i]] / range);                 // the right-hand side
        }
        for (int j = 0; j < m; j++) A[m][j] = 1;
        A[m][m] = 0; A[m][m + 1] = 1;
        double[] w = solve(A, m + 1);
        if (w == null) return new double[]{p[idx[0]][2], sill + nug};
        double z = 0, s = 0;
        for (int i = 0; i < m; i++) { z += w[i] * p[idx[i]][2]; s += w[i] * A[i][m + 1]; }
        double var = sill + nug - s - w[m];
        return new double[]{z, Math.max(0, var)};
    }

    /** Gaussian elimination with partial pivoting on an augmented n x (n + 1) matrix */
    static double[] solve(double[][] A, int n) {
        for (int c = 0; c < n; c++) {
            int piv = c;
            for (int r = c + 1; r < n; r++) if (Math.abs(A[r][c]) > Math.abs(A[piv][c])) piv = r;
            if (Math.abs(A[piv][c]) < 1e-12) return null;
            double[] t = A[c]; A[c] = A[piv]; A[piv] = t;
            for (int r = 0; r < n; r++) {
                if (r == c) continue;
                double f = A[r][c] / A[c][c];
                if (f == 0) continue;
                for (int k = c; k <= n; k++) A[r][k] -= f * A[c][k];
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = A[i][n] / A[i][i];
        return x;
    }

    static final class Map {
        double lat0, lon0, span;                                       // centre and the box's side (m)
        int n; float[] z, var; double[] v;
        double[][] pts;
    }

    /** the kriged map of a box (side metres) around a centre, from the samples in it (the latest 600) */
    static Map map(ArrayList<S> all, double lat0, double lon0, double side, int n) {
        ArrayList<double[]> P = new ArrayList<double[]>();
        double kx = 111320.0 * Math.cos(Math.toRadians(lat0));
        for (int i = all.size() - 1; i >= 0 && P.size() < 600; i--) {
            S s = all.get(i);
            double x = (s.lon - lon0) * kx, y = (s.lat - lat0) * 110540.0;
            if (Math.abs(x) <= side / 2 && Math.abs(y) <= side / 2) P.add(new double[]{x, y, s.dbm});
        }
        Map m = new Map();
        m.lat0 = lat0; m.lon0 = lon0; m.span = side; m.n = n;
        m.pts = P.toArray(new double[0][]);
        if (m.pts.length < 5) return m;
        m.v = variogram(m.pts);
        m.z = new float[n * n]; m.var = new float[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            double x = -side / 2 + (i + 0.5) * side / n, y = side / 2 - (j + 0.5) * side / n;
            double[] e = krige(m.pts, x, y, m.v, 12);
            m.z[j * n + i] = (float) e[0]; m.var[j * n + i] = (float) e[1];
        }
        return m;
    }

    /** the best predicted spot within r metres of the centre, with its variance under the median: {x, y, dBm} */
    static double[] best(Map m, double r) {
        if (m.z == null) return null;
        float[] vs = m.var.clone(); java.util.Arrays.sort(vs);
        float med = vs[vs.length / 2];
        double[] out = null;
        for (int j = 0; j < m.n; j++) for (int i = 0; i < m.n; i++) {
            double x = -m.span / 2 + (i + 0.5) * m.span / m.n, y = m.span / 2 - (j + 0.5) * m.span / m.n;
            if (Math.hypot(x, y) > r || m.var[j * m.n + i] > med) continue;
            if (out == null || m.z[j * m.n + i] > out[2]) out = new double[]{x, y, m.z[j * m.n + i]};
        }
        return out;
    }

    static String compass(double x, double y) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        double a = (Math.toDegrees(Math.atan2(x, y)) + 360) % 360;
        return d[(int) Math.round(a / 45) % 8];
    }
}

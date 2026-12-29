package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * What the later pictures (PicturesAct) are worked out from: all your walks as one river system, shared ways bundled; the orbit of your
 * sleep; the figure a harmonograph leaves for each focus session. Also the main colours of a day's photos. Pure (InventTest).
 */
final class Works {
    private Works() { }

    // ---------------------------------------------------------------- the delta

    /** a way between two places of the grid and how often it was walked: {x0, y0, x1, y1, times}, metres from the middle */
    static ArrayList<float[]> delta(List<? extends List<double[]>> walks, double grid) {
        double la = 0, lo = 0; int n = 0; ArrayList<float[]> R = new ArrayList<float[]>(); HashMap<Long, double[]> at = new HashMap<Long, double[]>(); HashMap<String, int[]> way = new HashMap<String, int[]>(); HashMap<String, long[]> ends = new HashMap<String, long[]>();
        ArrayList<Double> A = new ArrayList<Double>(), O = new ArrayList<Double>(); for (List<double[]> w : walks) for (double[] p : w) { A.add(p[1]); O.add(p[2]); n++; }
        if (n == 0) return R;
        java.util.Collections.sort(A); java.util.Collections.sort(O); la = A.get(n / 2); lo = O.get(n / 2); double ky = 110540, kx = 111320 * Math.cos(Math.toRadians(la));       // the middle one: where you walk most
        for (List<double[]> w : walks) {
            long was = Long.MIN_VALUE; double px = 0, py = 0; boolean on = false; java.util.HashSet<String> had = new java.util.HashSet<String>();
            for (double[] p : w) {
                double x = (p[2] - lo) * kx, y = -(p[1] - la) * ky, d = on ? Math.hypot(x - px, y - py) : 0; int steps = !on ? 1 : d > 400 ? 1 : Math.max(1, (int) (d / (grid / 2))); if (d > 400) was = Long.MIN_VALUE;        // a gap in the record is no way
                for (int s = 1; s <= steps; s++) {
                    double X = on && d <= 400 ? px + (x - px) * s / steps : x, Y = on && d <= 400 ? py + (y - py) * s / steps : y; long c = (Math.round(X / grid) + 100000L) * 1000000L + Math.round(Y / grid) + 100000L; double[] m = at.get(c); if (m == null) at.put(c, m = new double[3]); m[0] += X; m[1] += Y; m[2]++;
                    if (was != Long.MIN_VALUE && was != c) { String k = Math.min(was, c) + "-" + Math.max(was, c); if (had.add(k)) { int[] v = way.get(k); if (v == null) { way.put(k, v = new int[1]); ends.put(k, new long[]{was, c}); } v[0]++; } }
                    was = c;
                }
                px = x; py = y; on = true;
            }
        }
        for (String k : way.keySet()) { double[] a = at.get(ends.get(k)[0]), b = at.get(ends.get(k)[1]); R.add(new float[]{(float) (a[0] / a[2]), (float) (a[1] / a[2]), (float) (b[0] / b[2]), (float) (b[1] / b[2]), way.get(k)[0]}); }       // each place where its walkers were on average: ways side by side become one
        return R;
    }
    /** half the side of the square that holds nine tenths of it */
    static float reach(List<float[]> d) { ArrayList<Float> r = new ArrayList<Float>(); for (float[] e : d) r.add(Math.max(Math.abs(e[0]), Math.abs(e[1]))); java.util.Collections.sort(r); return r.isEmpty() ? 1 : Math.max(200, r.get((int) (r.size() * 0.9f)) * 1.08f); }

    // ---------------------------------------------------------------- the orbit of sleep

    /** how far the nights lie from their middle, in minutes: small for a steady rhythm. nights: {bed, wake}, minutes, bed running on past midnight */
    static float[] middle(List<float[]> nights) {
        float b = 0, w = 0, d = 0; for (float[] n : nights) { b += n[0]; w += n[1]; } b /= nights.size(); w /= nights.size();
        for (float[] n : nights) d += Math.hypot(n[0] - b, n[1] - w); return new float[]{b, w, d / nights.size()};
    }

    // ---------------------------------------------------------------- the harmonograph

    /** two swinging pendulums and a pen, x y x y ... in a square of one round the middle: the longer the session the longer they swing and the closer the lines; an interruption lifts the pen (NaN) */
    static float[] figure(long seed, int minutes, int unlocks) {
        java.util.Random r = new java.util.Random(seed / 60000L * 7919L); int[][] F = {{2, 3}, {3, 4}, {1, 2}, {3, 5}, {4, 5}, {1, 1}, {2, 5}}; int[] f = F[r.nextInt(F.length)]; double off = 0.004 + 0.012 * r.nextDouble(), p1 = r.nextDouble() * 2 * Math.PI, p2 = r.nextDouble() * 2 * Math.PI, p3 = r.nextDouble() * 2 * Math.PI; int turns = Math.max(4, Math.min(46, minutes * 2 / 3)), n = turns * 90; float[] o = new float[2 * n]; double fade = 1.9 / turns;
        java.util.HashSet<Integer> gap = new java.util.HashSet<Integer>(); for (int i = 0; i < Math.min(6, unlocks); i++) { int g = (int) (n * (i + 0.6 + 0.5 * r.nextDouble()) / (Math.min(6, unlocks) + 1)); for (int k = 0; k < 26; k++) gap.add(g + k); }
        for (int i = 0; i < n; i++) {
            double t = i / 90.0, e = Math.exp(-fade * t), a = 2 * Math.PI * t;
            o[2 * i] = gap.contains(i) ? Float.NaN : (float) (e * (0.36 * Math.sin(f[0] * a / 2 + p1) + 0.13 * Math.sin((f[1] + off) * a / 2 + p3))); o[2 * i + 1] = (float) (e * (0.36 * Math.sin((f[1] + off) * a / 2 + p2) + 0.13 * Math.sin(f[0] * a / 2 + p1 + 1)));
        }
        return o;
    }

    // ---------------------------------------------------------------- the colours of the photos

    /** the main colours of some pixels that have one, the most frequent first (k-means as the eye sees it, OKLab) */
    static int[] main(int[] px, int k) {
        ArrayList<double[]> L = new ArrayList<double[]>(); for (int c : px) { double[] v = Hues.lab(c); if (v[0] > 0.25 && Math.hypot(v[1], v[2]) > 0.045) L.add(v); }
        if (L.size() < 40) return new int[0];
        double[][] m = new double[k][]; final int[] n = new int[k]; java.util.Random r = new java.util.Random(5); m[0] = L.get(r.nextInt(L.size()));
        for (int i = 1; i < k; i++) { double far = -1; for (int t = 0; t < 60; t++) { double[] v = L.get(r.nextInt(L.size())); double d = 9; for (int j = 0; j < i; j++) d = Math.min(d, gap(v, m[j])); if (d > far) { far = d; m[i] = v; } } }
        for (int it = 0; it < 12; it++) {
            double[][] s = new double[k][3]; java.util.Arrays.fill(n, 0);
            for (double[] v : L) { int b = 0; for (int j = 1; j < k; j++) if (gap(v, m[j]) < gap(v, m[b])) b = j; n[b]++; for (int z = 0; z < 3; z++) s[b][z] += v[z]; }
            for (int j = 0; j < k; j++) if (n[j] > 0) m[j] = new double[]{s[j][0] / n[j], s[j][1] / n[j], s[j][2] / n[j]};
        }
        ArrayList<Integer> O = new ArrayList<Integer>(); for (int j = 0; j < k; j++) if (n[j] > 0) O.add(j); java.util.Collections.sort(O, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return n[b] - n[a]; } });
        java.util.LinkedHashSet<Integer> R = new java.util.LinkedHashSet<Integer>();
        for (int j : O) { int best = Palette.TILE[0]; double least = 9; for (int c : Palette.TILE) { double[] v = Hues.lab(c); double d = Math.abs(ang(v) - ang(m[j])); d = Math.min(d, 2 * Math.PI - d); if (d < least) { least = d; best = c; } } R.add(best); }       // the palette's by hue: a photo's own shades are darker
        int[] o = new int[R.size()]; int i = 0; for (int c : R) o[i++] = c; return o;
    }
    private static double gap(double[] a, double[] b) { double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2]; return 0.3 * x * x + y * y + z * z; }
    private static double ang(double[] v) { return Math.atan2(v[2], v[1]); }

    // ---------------------------------------------------------------- focus, as a lens has it

    /** how blurred a thing is, in dp, that lies so many rows before or behind the sharp one (the circle of confusion of a fast lens: quick at first, then hardly more) */
    static float blur(float away) { float d = Math.abs(away); return d < 0.5f ? 0 : 2.1f * d / (d + 1.8f); }
}

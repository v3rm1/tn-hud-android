package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * The small mathematics behind Forecast, each part on its own and pure (ChanceTest):
 *
 *   Table      counts in contexts from the broad to the narrow, each narrower one leaning on the broader until it has seen enough
 *              (Witten and Bell). With the last openings as contexts it is a Markov chain of variable order; with the place and the
 *              hour it is plain counting
 *   referee    several forecasts mixed by how well each did (fixed share, after Herbster and Warmuth), and a bootstrap over whole days
 *              that says how sure it is that one forecast beats another
 *   periods    where life changed: the split of the days into stretches that explains them best (Dirichlet and multinomial, every split
 *              weighed by dynamic programming), and how alike two stretches are (Jensen and Shannon)
 *   assign     who stands where: the best assignment of things to places (Hungarian method), with a price for moving
 *   spread     which of several rows say something the ones above don't (greedy, submodular)
 *   beta       a draw from a Beta distribution, for trying things (Thompson)
 */
final class Chance {
    private Chance() { }

    // ---------------------------------------------------------------- counts that lean on broader ones

    static final class Table {
        private final HashMap<String, HashMap<Integer, Double>> n = new HashMap<String, HashMap<Integer, Double>>();

        /** ctx: the contexts it happened in, the broadest first */
        void learn(String[] ctx, int what, double weight) {
            for (String c : ctx) {
                HashMap<Integer, Double> m = n.get(c);
                if (m == null) n.put(c, m = new HashMap<Integer, Double>());
                Double v = m.get(what);
                m.put(what, (v == null ? 0 : v) + weight);
            }
        }

        /** how likely each of size things is here; they add up to one */
        double[] p(String[] ctx, int size) {
            double[] p = new double[size]; Arrays.fill(p, 1.0 / size);
            for (String c : ctx) {
                HashMap<Integer, Double> m = n.get(c);
                if (m == null) continue;
                double all = 0, kinds = 0;
                for (double v : m.values()) { all += v; kinds += Math.min(1, v); }
                if (all <= 0) continue;
                for (int i = 0; i < size; i++) { Double v = m.get(i); p[i] = ((v == null ? 0 : v) + kinds * p[i]) / (all + kinds); }
            }
            return p;
        }
    }

    // ---------------------------------------------------------------- the referee

    /** weights of the forecasts after one more outcome: by what each gave it, and a little back to all, so that none is lost for good */
    static double[] reweigh(double[] w, double[] gave) {
        double s = 0; double[] r = new double[w.length];
        for (int i = 0; i < w.length; i++) { r[i] = w[i] * gave[i]; s += r[i]; }
        for (int i = 0; i < w.length; i++) r[i] = 0.98 * (s <= 0 ? 1.0 / w.length : r[i] / s) + 0.02 / w.length;
        return r;
    }

    /** how sure it is (0..1) that the second forecast is better than the first: whole days drawn again and again. loss: {first, second} of each guess, day: which day it was */
    static double better(List<double[]> loss, List<Integer> day, int draws, Random rnd) {
        HashMap<Integer, double[]> by = new HashMap<Integer, double[]>();
        for (int i = 0; i < loss.size(); i++) { double[] d = by.get(day.get(i)); if (d == null) by.put(day.get(i), d = new double[1]); d[0] += loss.get(i)[0] - loss.get(i)[1]; }
        ArrayList<double[]> D = new ArrayList<double[]>(by.values());
        if (D.size() < 3) return 0;
        int won = 0;
        for (int k = 0; k < draws; k++) { double s = 0; for (int i = 0; i < D.size(); i++) s += D.get(rnd.nextInt(D.size()))[0]; if (s > 0) won++; }
        return won / (double) draws;
    }

    // ---------------------------------------------------------------- periods

    private static double lgamma(double x) {
        double s = 0;
        while (x < 7) { s -= Math.log(x); x++; }
        double z = 1 / (x * x);
        return s + (x - 0.5) * Math.log(x) - x + 0.9189385332046727 + (1.0 / 12 - z * (1.0 / 360 - z / 1260)) / x;
    }

    /** the first day of each stretch, for days given as counts; one is at least three days long. rare: how unlikely a change is on any day */
    static int[] periods(double[][] days, double rare) {
        int n = days.length, k = n == 0 ? 0 : days[0].length;
        double[][] sum = new double[n + 1][k];
        for (int i = 0; i < n; i++) for (int j = 0; j < k; j++) sum[i + 1][j] = sum[i][j] + days[i][j];
        double[] best = new double[n + 1]; int[] from = new int[n + 1];
        for (int e = 1; e <= n; e++) {
            best[e] = Double.NEGATIVE_INFINITY;
            for (int s = 0; s < e; s++) {
                if (s > 0 && e - s < 3 && e < n || s > 0 && s < 3) continue;
                double all = 0, l = 0;
                for (int j = 0; j < k; j++) { double c = sum[e][j] - sum[s][j]; all += c; l += lgamma(c + 0.5) - lgamma(0.5); }
                l += lgamma(0.5 * k) - lgamma(all + 0.5 * k) + best[s] + (s > 0 ? Math.log(rare) : 0);
                if (l > best[e]) { best[e] = l; from[e] = s; }
            }
        }
        ArrayList<Integer> cut = new ArrayList<Integer>();
        for (int e = n; e > 0; e = from[e]) cut.add(0, from[e]);
        int[] r = new int[cut.size()]; for (int i = 0; i < r.length; i++) r[i] = cut.get(i);
        return r;
    }

    /** 0..1, how alike two stretches are */
    static double alike(double[] a, double[] b) {
        double sa = 1e-9, sb = 1e-9, js = 0;
        for (double v : a) sa += v;
        for (double v : b) sb += v;
        for (int i = 0; i < a.length; i++) {
            double p = a[i] / sa, q = b[i] / sb, m = (p + q) / 2;
            if (p > 0) js += p * Math.log(p / m) / 2;
            if (q > 0) js += q * Math.log(q / m) / 2;
        }
        return Math.max(0, 1 - js / Math.log(2));
    }

    // ---------------------------------------------------------------- who stands where

    /** the place of each thing so that the sum of worth[thing][place] is the largest; as many places as things, or more */
    static int[] assign(double[][] worth) {
        int n = worth.length, m = n == 0 ? 0 : worth[0].length;
        double[] u = new double[n + 1], v = new double[m + 1]; int[] p = new int[m + 1], way = new int[m + 1];
        for (int i = 1; i <= n; i++) {
            p[0] = i;
            int j0 = 0; double[] min = new double[m + 1]; boolean[] used = new boolean[m + 1]; Arrays.fill(min, Double.POSITIVE_INFINITY);
            do {
                used[j0] = true;
                int i0 = p[j0], j1 = 0; double delta = Double.POSITIVE_INFINITY;
                for (int j = 1; j <= m; j++) if (!used[j]) {
                    double cur = -worth[i0 - 1][j - 1] - u[i0] - v[j];
                    if (cur < min[j]) { min[j] = cur; way[j] = j0; }
                    if (min[j] < delta) { delta = min[j]; j1 = j; }
                }
                for (int j = 0; j <= m; j++) if (used[j]) { u[p[j]] += delta; v[j] -= delta; } else min[j] -= delta;
                j0 = j1;
            } while (p[j0] != 0);
            do { int j1 = way[j0]; p[j0] = p[j1]; j0 = j1; } while (j0 != 0);
        }
        int[] r = new int[n];
        for (int j = 1; j <= m; j++) if (p[j] > 0) r[p[j] - 1] = j - 1;
        return r;
    }

    /** the order of rows by score, where one only passes others when that is worth the move. was: the place each had, -1: none; price: for each place it moves */
    static int[] order(double[] score, int[] was, double price) {
        int n = score.length; double[][] w = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) w[i][j] = score[i] / (1 + 0.35 * j) - (was[i] < 0 ? 0 : price * Math.abs(Math.min(was[i], n - 1) - j)) - 1e-6 * Math.abs(i - j);
        int[] at = assign(w), r = new int[n];
        for (int i = 0; i < n; i++) r[at[i]] = i;
        return r;
    }

    // ---------------------------------------------------------------- not the same thing twice

    /** the times and the longer words of a text */
    static ArrayList<String> facts(String s) {
        ArrayList<String> L = new ArrayList<String>();
        for (String w : s.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}:]+")) if ((w.matches("\\d{1,2}:\\d\\d") || w.length() > 3 && !w.matches("\\d+")) && !L.contains(w)) L.add(w);
        return L;
    }

    /** the scores, less what the rows above already say: the best row first, then whichever adds most. share: how much of a repeated row's worth goes; under half repeated is no repetition */
    static double[] spread(double[] score, List<ArrayList<String>> facts, double share) {
        int n = score.length; double[] r = new double[n]; boolean[] done = new boolean[n]; java.util.HashSet<String> told = new java.util.HashSet<String>();
        for (int k = 0; k < n; k++) {
            int b = -1; double best = 0;
            for (int i = 0; i < n; i++) {
                if (done[i]) continue;
                int same = 0, of = facts.get(i).size();
                for (String f : facts.get(i)) if (told.contains(f)) same++;
                double g = score[i] * (1 - share * (same * 2 < of || of == 0 ? 0 : same / (double) of));
                if (b < 0 || g > best) { b = i; best = g; }
            }
            done[b] = true;
            r[b] = best;
            told.addAll(facts.get(b));
        }
        return r;
    }

    // ---------------------------------------------------------------- trying

    private static double gamma(double k, Random r) {
        if (k < 1) return gamma(k + 1, r) * Math.pow(r.nextDouble(), 1 / k);
        double d = k - 1.0 / 3, c = 1 / Math.sqrt(9 * d);
        while (true) {
            double x = r.nextGaussian(), v = Math.pow(1 + c * x, 3);
            if (v > 0 && Math.log(1 - r.nextDouble()) < 0.5 * x * x + d - d * v + d * Math.log(v)) return d * v;
        }
    }
    static double beta(double a, double b, Random r) { double x = gamma(a, r), y = gamma(b, r); return x / (x + y); }
}

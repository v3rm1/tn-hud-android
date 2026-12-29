package com.tokyonight.hud.live;

import java.util.Arrays;
import java.util.Random;

/**
 * The phases of your days, found from the days themselves: a hidden semi-Markov model. Time runs in quarters of an hour; each is seen
 * through a few signs (the hour, the place, what kind of app was used, whether an event was on, whether you walked), a sign that is not
 * known being passed over. A phase is what makes its signs likely, lasts as long as such phases last (semi-Markov: the length has a
 * distribution of its own, up to ten hours), and is followed by some phases more than by others (Markov). Learnt by taking the best split
 * of all days into phases and counting again until it settles, from several random starts. Then, for now: how likely each phase is, how
 * long it has been going and when it ends. Pure (PhasesTest).
 */
final class Phases {
    static final int LONGEST = 40;                                   // quarters of an hour

    final int k; final int[] sizes;
    private final double[][][] emit; private final double[][] next, dur, stay; private final double[] first;      // logs; stay: of lasting at least so long
    double score = Double.NEGATIVE_INFINITY;

    private Phases(int k, int[] sizes) {
        this.k = k;
        this.sizes = sizes;
        emit = new double[k][sizes.length][];
        next = new double[k][k];
        dur = new double[k][LONGEST + 1];
        stay = new double[k][LONGEST + 2];
        first = new double[k];
    }

    // ---------------------------------------------------------------- learning

    /** signs: for each quarter the value of each sign, -1 where it is not known */
    static Phases learn(int[][] signs, int[] sizes, int k, int starts, long seed) {
        Phases best = null;
        for (int s = 0; s < starts; s++) {
            Phases p = new Phases(k, sizes); int[] path = begin(signs, k, new Random(seed + s)); double last = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < 25; i++) {
                p.count(signs, path);
                path = p.split(signs);
                if (p.score - last < 0.5 && i > 2) break;
                last = p.score;
            }
            if (best == null || p.score > best.score) best = p;
        }
        return best;
    }

    /** a first split: quarters near one of k randomly chosen ones, so that the starts differ but none is senseless */
    private static int[] begin(int[][] x, int k, Random r) {
        int[] c = new int[k], path = new int[x.length];
        for (int i = 0; i < k; i++) c[i] = r.nextInt(x.length);
        for (int t = 0; t < x.length; t++) {
            int b = 0; double most = -1;
            for (int i = 0; i < k; i++) {
                double same = r.nextDouble() * 0.3;
                for (int f = 0; f < x[t].length; f++) if (x[t][f] >= 0 && x[t][f] == x[c[i]][f]) same++;
                if (same > most) { most = same; b = i; }
            }
            path[t] = b;
        }
        return path;
    }

    private void count(int[][] x, int[] path) {
        double[][][] e = new double[k][sizes.length][]; double[][] a = new double[k][k], d = new double[k][LONGEST + 1];
        for (int s = 0; s < k; s++) for (int f = 0; f < sizes.length; f++) { e[s][f] = new double[sizes[f]]; Arrays.fill(e[s][f], 0.3); }
        for (double[] v : a) Arrays.fill(v, 0.2);
        for (double[] v : d) Arrays.fill(v, 0.02);
        for (int t = 0; t < x.length; t++) for (int f = 0; f < sizes.length; f++) if (x[t][f] >= 0) e[path[t]][f][x[t][f]]++;
        for (int t = 0; t < path.length; ) {
            int b = t;
            while (t < path.length && path[t] == path[b]) t++;
            int len = Math.min(LONGEST, t - b), wide = Math.max(1, len / 4);
            for (int i = Math.max(1, len - wide); i <= Math.min(LONGEST, len + wide); i++) d[path[b]][i] += (1 - Math.abs(i - len) / (wide + 1.0)) / (wide + 1);
            if (t < path.length) a[path[b]][path[t]]++;
        }
        for (int s = 0; s < k; s++) {
            a[s][s] = 0;
            for (int f = 0; f < sizes.length; f++) emit[s][f] = logs(e[s][f]);
            next[s] = logs(a[s]);
            d[s][0] = 0;
            dur[s] = logs(d[s]);
            double left = 0;
            stay[s][LONGEST + 1] = Double.NEGATIVE_INFINITY;
            for (int i = LONGEST; i >= 1; i--) { left += Math.exp(dur[s][i]); stay[s][i] = Math.log(left); }
            stay[s][0] = 0;
            first[s] = -Math.log(k);
        }
    }
    private static double[] logs(double[] v) { double s = 0; for (double z : v) s += z; double[] r = new double[v.length]; for (int i = 0; i < v.length; i++) r[i] = v[i] <= 0 ? Double.NEGATIVE_INFINITY : Math.log(v[i] / s); return r; }

    /** sums of how likely the signs are in each phase, up to each quarter */
    private double[][] sums(int[][] x) {
        double[][] c = new double[k][x.length + 1];
        for (int s = 0; s < k; s++) for (int t = 0; t < x.length; t++) { double l = 0; for (int f = 0; f < sizes.length; f++) if (x[t][f] >= 0) l += emit[s][f][x[t][f]]; c[s][t + 1] = c[s][t] + l; }
        return c;
    }

    /** the best split of the quarters into phases; the last one may still be going on */
    int[] split(int[][] x) {
        int n = x.length; double[][] c = sums(x), in = new double[n + 1][k], end = new double[n + 1][k]; int[][] len = new int[n + 1][k], from = new int[n + 1][k];
        in[0] = first.clone();
        for (int t = 1; t <= n; t++) for (int s = 0; s < k; s++) {
            end[t][s] = Double.NEGATIVE_INFINITY;
            for (int d = 1; d <= Math.min(t, LONGEST); d++) { double l = in[t - d][s] + (t == n ? stay[s][d] : dur[s][d]) + c[s][t] - c[s][t - d]; if (l > end[t][s]) { end[t][s] = l; len[t][s] = d; } }
            if (s < k - 1) continue;
            for (int b = 0; b < k; b++) { in[t][b] = Double.NEGATIVE_INFINITY; for (int a = 0; a < k; a++) { double l = end[t][a] + next[a][b]; if (l > in[t][b]) { in[t][b] = l; from[t][b] = a; } } }
        }
        int s = 0; int[] path = new int[n];
        for (int i = 1; i < k; i++) if (end[n][i] > end[n][s]) s = i;
        score = end[n][s];
        for (int t = n; t > 0; ) { int d = len[t][s]; Arrays.fill(path, t - d, t, s); t -= d; if (t > 0) s = from[t][s]; }
        return path;
    }

    // ---------------------------------------------------------------- now

    /** for every quarter how likely each phase was, judged only from what had been seen by then; at last: what is known of now */
    double[][] follow(int[][] x, Now now) {
        int n = x.length; double[][] c = sums(x), in = new double[n + 1][], p = new double[n][k];
        in[0] = first.clone();
        for (int t = 1; t <= n; t++) {
            double[] on = new double[k], end = new double[k]; double[][] going = t == n ? new double[k][LONGEST + 1] : null;
            for (int s = 0; s < k; s++) {
                double[] a = new double[Math.min(t, LONGEST)], b = new double[a.length];
                for (int d = 1; d <= a.length; d++) { double l = in[t - d][s] + c[s][t] - c[s][t - d]; a[d - 1] = l + dur[s][d]; b[d - 1] = l + stay[s][d]; if (going != null) going[s][d] = b[d - 1]; }
                end[s] = sum(a);
                on[s] = sum(b);
            }
            double all = sum(on);
            for (int s = 0; s < k; s++) p[t - 1][s] = Math.exp(on[s] - all);
            in[t] = new double[k];
            for (int b = 0; b < k; b++) { double[] v = new double[k]; for (int s = 0; s < k; s++) v[s] = end[s] + next[s][b]; in[t][b] = sum(v); }
            if (going != null && now != null) now.set(this, p[t - 1], going, all);
        }
        return p;
    }
    private static double sum(double[] l) { double m = Double.NEGATIVE_INFINITY, s = 0; for (double v : l) m = Math.max(m, v); if (Double.isInfinite(m)) return m; for (double v : l) s += Math.exp(v - m); return m + Math.log(s); }

    /** the phase that is on: how likely each is, and after how many quarters it is over */
    static final class Now {
        double[] p, over = new double[LONGEST + 1], then;            // over[r]: that it ends within r quarters; then: the phase after it
        void set(Phases h, double[] p, double[][] going, double all) {
            this.p = p;
            then = new double[h.k];
            for (int s = 0; s < h.k; s++) {
                for (int b = 0; b < h.k; b++) if (b != s) then[b] += p[s] * Math.exp(h.next[s][b]);
                for (int d = 1; d <= LONGEST; d++) {
                    double w = Math.exp(going[s][d] - all), left = 0;
                    if (w < 1e-9) continue;
                    for (int r = 0; r <= LONGEST; r++) { if (d + r <= LONGEST) left += Math.exp(h.dur[s][d + r] - h.stay[s][d]); else left = 1; over[r] += w * Math.min(1, left); }
                }
            }
        }
        int best() { int b = 0; for (int i = 1; i < p.length; i++) if (p[i] > p[b]) b = i; return b; }
        /** quarters until it is over in half of all cases */
        int half() { for (int r = 0; r < over.length; r++) if (over[r] >= 0.5) return r; return LONGEST; }
        /** what to go by: the phase that is on, and the next one as far as this one is likely over within the quarter */
        double[] soon() { double[] r = new double[p.length]; double o = over[1] > 0.6 ? over[1] : 0; for (int i = 0; i < r.length; i++) r[i] = (1 - o) * p[i] + o * then[i]; return r; }
    }

    /** the likeliest value of a sign in a phase, and how likely it is */
    int typical(int s, int sign) { int b = 0; for (int i = 1; i < sizes[sign]; i++) if (emit[s][sign][i] > emit[s][sign][b]) b = i; return b; }
    double share(int s, int sign, int value) { return Math.exp(emit[s][sign][value]); }
}

package com.tokyonight.hud.live;

import java.util.HashSet;

/**
 * Rows that travel: from one view to the next each row goes to the place of the one it is most like (Chance.assign over all of them at once),
 * the same thing first, then the same kind with the same words; only what is like nothing comes in new. Also how the ring's mark steps in its
 * last hour, as a hand driven by an escapement: on, a little too far, back. Pure (InventTest).
 */
final class Travel {
    private Travel() { }
    static final double LEAST = 0.3;

    static double like(String ka, String kb, int a, int b, String ta, String tb) {
        if (ka.equals(kb)) return 1;
        HashSet<String> x = new HashSet<String>(Chance.facts(ta)), y = new HashSet<String>(Chance.facts(tb)); int all = x.size() + y.size(); x.retainAll(y);
        return (a == b ? 0.35 : 0) + (all == 0 ? 0 : 0.6 * 2 * x.size() / all);
    }
    /** for each new row the old one it comes from, -1: none */
    static int[] match(double[][] like) {
        int n = like.length, m = n == 0 ? 0 : like[0].length; int[] r = new int[n]; java.util.Arrays.fill(r, -1);
        if (n == 0 || m == 0) return r;
        int s = Math.max(n, m); double[][] w = new double[s][s];
        for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) w[i][j] = like[i][j] >= LEAST ? like[i][j] : 0;
        int[] a = Chance.assign(w);
        for (int i = 0; i < n; i++) if (a[i] < m && like[i][a[i]] >= LEAST) r[i] = a[i];
        return r;
    }

    /** where the mark stands: at the last full minute, having sprung there from the one before */
    static long beat(long now) {
        long m = now - now % 60000, t = now - m; if (t > 700) return m;
        return m - Math.round(60000 * Math.exp(-t / 90.0) * Math.cos(t / 45.0));
    }
}

package com.tokyonight.hud.live;

/**
 * Room goes to what matters: each row of the day bids for it by how much it matters at this minute, and gets its name alone, a line, or a line
 * with what it says; what bids too little waits behind "2 more wait". A knapsack, solved exactly in steps of two dp. What a row is worth
 * comes from how near it is, how long someone waits, when it is due, and how often you do something with such rows (Wont). Events, what is
 * due and what runs never wait. TimelinePlain asks when the home comes up or another row comes in, not while you look. Pure (BidTest).
 */
final class Bid {
    private Bid() { }
    static final int WAITS = -1, NAME = 0, LINE = 1, SAYS = 2; static final int[] HIGH = {26, 36, 54}; static final double[] GOOD = {0.55, 0.85, 1};

    /** what each row gets. least: the least it may get (WAITS: it can wait), most: the most it can use; gap: dp after each, room: dp in all. Too little even for the least: those that must stand get it and the day scrolls, the others wait */
    static int[] solve(double[] worth, int[] least, int[] most, int gap, int room) {
        int n = worth.length, R = Math.max(0, room / 2); double[] best = new double[R + 1]; int[][] pick = new int[n][R + 1]; boolean[] can = new boolean[R + 1]; java.util.Arrays.fill(can, true);
        for (int i = 0; i < n; i++) {
            double[] b = new double[R + 1]; boolean[] ok = new boolean[R + 1];
            for (int c = 0; c <= R; c++) {
                b[c] = -1;
                for (int l = least[i]; l <= Math.max(least[i], most[i]); l++) { int h = l == WAITS ? 0 : (HIGH[l] + gap + 1) / 2; if (h > c || !can[c - h]) continue; double v = best[c - h] + (l == WAITS ? 0 : worth[i] * GOOD[l]); if (!ok[c] || v > b[c] + 1e-9) { b[c] = v; ok[c] = true; pick[i][c] = l; } }
            }
            best = b; can = ok;
        }
        int[] r = new int[n]; if (n > 0 && !can[R]) { for (int i = 0; i < n; i++) r[i] = least[i]; return r; }
        int c = R; for (int i = n - 1; i >= 0; i--) { r[i] = pick[i][c]; if (r[i] != WAITS) c -= (HIGH[r[i]] + gap + 1) / 2; }
        return r;
    }
    static double total(double[] worth, int[] got) { double s = 0; for (int i = 0; i < got.length; i++) if (got[i] != WAITS) s += worth[i] * GOOD[got[i]]; return s; }

    private static double bell(double min, double wide) { return min < 0 ? 0 : Math.exp(-min * min / (2 * wide * wide)); }
    /** what a row is worth now. until: minutes to its time or deadline (negative: past), waited: minutes someone waits, usual: times such rows were used here, stale: seen again and again and left */
    static double worth(int kind, boolean due, double until, double waited, float sure, double usual, boolean stale) {
        double w;
        switch (kind) {
            case HomeData.EVENT: w = until < 0 ? 6 : 1.5 + 8 * bell(until, 90); break;
            case HomeData.TASK: case HomeData.PLAN: case HomeData.BILL: w = 1.4 + (until == NEVER ? 0 : 6 * bell(until, 160)); break;
            case HomeData.CHAT: case HomeData.CALL: w = 2.4 + Math.min(4, Math.max(0, waited) / 60 * 0.6); break;
            case HomeData.LIVE: case HomeData.LEAVE: case HomeData.COOK: w = 6; break;
            case HomeData.PARCEL: case HomeData.SCRIPT: w = 2.6; break;
            case HomeData.GUESS: w = 0.4 + sure; break;
            default: w = 1;
        }
        if (due) w += 5;
        w *= 1 + Math.min(1.2, 0.35 * Math.log(1 + Math.max(0, usual)));
        return stale ? w * 0.4 : w;
    }
    static final double NEVER = 1e9;
}

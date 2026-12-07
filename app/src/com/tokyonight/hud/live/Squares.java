package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Max square (SquareAct): the explorer map's cells (Explore, about 150 m) you've been in, and the largest square of
 * them with none missing.
 *
 *   max square  dynamic programming over the explored cells in row order: a cell's square is one more than the
 *               smallest of its west, south and south-west neighbours' (0 when not explored); the largest anywhere,
 *               in a hash map so a trip abroad costs nothing.
 *   next size   every (s+1)-square that overlaps the best one's neighbourhood, counted with 2D prefix sums; the ones
 *               with the fewest unexplored cells are the next walk.
 *   cluster     cells whose four neighbours are explored too, and the largest 4-connected group of them (BFS).
 */
final class Squares {
    private Squares() { }

    static long key(long x, long y) { return y * Explore.M + (x + 200000L); }

    /** {size, x0, y0} of the largest full square: x0, y0 its south-west cell; size 0 when nothing is explored */
    static long[] max(HashSet<Long> cells) {
        ArrayList<long[]> xy = new ArrayList<long[]>();
        for (long k : cells) xy.add(new long[]{Explore.cx(k), Explore.cy(k)});
        Collections.sort(xy, new Comparator<long[]>() { public int compare(long[] a, long[] b) { return a[1] != b[1] ? Long.compare(a[1], b[1]) : Long.compare(a[0], b[0]); } });
        HashMap<Long, Integer> dp = new HashMap<Long, Integer>();
        long[] best = {0, 0, 0};
        for (long[] p : xy) {
            Integer w = dp.get(key(p[0] - 1, p[1])), s = dp.get(key(p[0], p[1] - 1)), sw = dp.get(key(p[0] - 1, p[1] - 1));
            int v = 1 + Math.min(w == null ? 0 : w, Math.min(s == null ? 0 : s, sw == null ? 0 : sw));
            dp.put(key(p[0], p[1]), v);
            if (v > best[0]) best = new long[]{v, p[0] - v + 1, p[1] - v + 1};
        }
        return best;
    }

    /** the (s+1)-squares near the best one with the fewest unexplored cells: {missing, x0, y0}, fewest first (up to 5) */
    static ArrayList<long[]> next(HashSet<Long> cells, long[] best) {
        ArrayList<long[]> out = new ArrayList<long[]>();
        int s = (int) best[0] + 1;
        long gx0 = best[1] - s, gy0 = best[2] - s;
        int g = 3 * s;                                                     // the window: the best square and s cells around
        int[][] P = new int[g + 1][g + 1];                                // prefix sums of explored cells
        for (int j = 0; j < g; j++) for (int i = 0; i < g; i++)
            P[j + 1][i + 1] = P[j][i + 1] + P[j + 1][i] - P[j][i] + (cells.contains(key(gx0 + i, gy0 + j)) ? 1 : 0);
        for (int j = 0; j + s <= g; j++) for (int i = 0; i + s <= g; i++) {
            int have = P[j + s][i + s] - P[j][i + s] - P[j + s][i] + P[j][i];
            out.add(new long[]{(long) s * s - have, gx0 + i, gy0 + j});
        }
        final long cx = best[1] + best[0] / 2, cy = best[2] + best[0] / 2;
        Collections.sort(out, new Comparator<long[]>() { public int compare(long[] a, long[] b) {
            if (a[0] != b[0]) return Long.compare(a[0], b[0]);
            return Long.compare(Math.abs(a[1] - cx) + Math.abs(a[2] - cy), Math.abs(b[1] - cx) + Math.abs(b[2] - cy));
        } });
        return new ArrayList<long[]>(out.subList(0, Math.min(5, out.size())));
    }

    /** the unexplored cells of a square */
    static ArrayList<long[]> missing(HashSet<Long> cells, long x0, long y0, int s) {
        ArrayList<long[]> out = new ArrayList<long[]>();
        for (long y = y0; y < y0 + s; y++) for (long x = x0; x < x0 + s; x++) if (!cells.contains(key(x, y))) out.add(new long[]{x, y});
        return out;
    }

    /** the largest cluster (cells with all four neighbours explored), as its cells */
    static HashSet<Long> cluster(HashSet<Long> cells) {
        HashSet<Long> inner = new HashSet<Long>();
        for (long k : cells) {
            long x = Explore.cx(k), y = Explore.cy(k);
            if (cells.contains(key(x + 1, y)) && cells.contains(key(x - 1, y)) && cells.contains(key(x, y + 1)) && cells.contains(key(x, y - 1))) inner.add(k);
        }
        HashSet<Long> seen = new HashSet<Long>(), best = new HashSet<Long>();
        for (long k : inner) {
            if (seen.contains(k)) continue;
            HashSet<Long> comp = new HashSet<Long>();
            java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<Long>();
            q.add(k); seen.add(k);
            while (!q.isEmpty()) {
                long c = q.poll(); comp.add(c);
                long x = Explore.cx(c), y = Explore.cy(c);
                for (long n : new long[]{key(x + 1, y), key(x - 1, y), key(x, y + 1), key(x, y - 1)})
                    if (inner.contains(n) && seen.add(n)) q.add(n);
            }
            if (comp.size() > best.size()) best = comp;
        }
        return best;
    }

    /** a cell's centre {lat, lon} */
    static double[] centre(long x, long y) { return new double[]{(y + 0.5) * Explore.DY, (x + 0.5) * Explore.DX}; }
}

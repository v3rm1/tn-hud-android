package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.PriorityQueue;

/**
 * Clean paths: a recorded walk, run or ride, smoothed and put on the streets it went along.
 *
 *   smoothing    a Kalman filter over the GPS fixes in metres (constant velocity, white acceleration: walking ~1 m/s²,
 *                riding ~2), fixes trusted to 8 m, one more than 3.7 sigma away (chi-squared, 2 degrees of freedom,
 *                99.9 %) ignored as a jump; then a Rauch-Tung-Striebel pass backwards, so each point is the best
 *                estimate from the whole path, not only the fixes before it
 *   matching     a hidden Markov model over the streets near the path (Newson and Krumm, 2009): every 15 m a point's
 *                candidates are the street segments within 30 m, how likely each is falls off with distance (Gaussian,
 *                sigma 6 m), and going from one candidate to the next is likely when the way along the streets is as
 *                long as the straight line (exponential in the difference, beta 12 m; Dijkstra over the street graph).
 *                Viterbi picks the likeliest sequence of streets; the path then follows them through every corner.
 *                Where no street is near (a field, a forest without paths), or the streets can't explain a step, the
 *                smoothed points stand for that stretch and matching starts again after it.
 *   streets      OpenStreetMap ways for walking and riding (no motorways), in 0.02-degree squares around the path
 *                (Osm; only the square's corner is sent), kept 180 days in files/streets
 *   kept         files/tracks_clean/<start>.trk in the raw path's format; Tracker reads it in place of the raw one, so
 *                the paths screen, distances, GPX and the explorer's cells use the clean path; the raw file stays.
 *                Cleaned when a path ends, and older paths three at a time by AlertJob.
 */
final class PathClean {
    private PathClean() { }

    static final double R_GPS = 8, SIGMA = 6, BETA = 12, RADIUS = 30, STEP = 15, GATE = 13.8;

    // ================================================================ small matrices (row-major)
    static double[] mul(double[] a, double[] b, int n, int m, int p) {
        double[] c = new double[n * p];
        for (int i = 0; i < n; i++) for (int k = 0; k < m; k++) { double v = a[i * m + k]; if (v == 0) continue; for (int j = 0; j < p; j++) c[i * p + j] += v * b[k * p + j]; }
        return c;
    }

    static double[] tr(double[] a, int n, int m) { double[] t = new double[n * m]; for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) t[j * n + i] = a[i * m + j]; return t; }

    static double[] add(double[] a, double[] b, double s) { double[] c = new double[a.length]; for (int i = 0; i < a.length; i++) c[i] = a[i] + s * b[i]; return c; }

    /** the inverse of an n x n matrix (Gauss-Jordan with partial pivoting); null when singular */
    static double[] inv(double[] a, int n) {
        double[] m = a.clone(), r = new double[n * n];
        for (int i = 0; i < n; i++) r[i * n + i] = 1;
        for (int c = 0; c < n; c++) {
            int p = c;
            for (int i = c + 1; i < n; i++) if (Math.abs(m[i * n + c]) > Math.abs(m[p * n + c])) p = i;
            if (Math.abs(m[p * n + c]) < 1e-12) return null;
            if (p != c) for (int j = 0; j < n; j++) { double t = m[c * n + j]; m[c * n + j] = m[p * n + j]; m[p * n + j] = t; t = r[c * n + j]; r[c * n + j] = r[p * n + j]; r[p * n + j] = t; }
            double d = m[c * n + c];
            for (int j = 0; j < n; j++) { m[c * n + j] /= d; r[c * n + j] /= d; }
            for (int i = 0; i < n; i++) if (i != c) {
                double f = m[i * n + c];
                if (f != 0) for (int j = 0; j < n; j++) { m[i * n + j] -= f * m[c * n + j]; r[i * n + j] -= f * r[c * n + j]; }
            }
        }
        return r;
    }

    // ================================================================ smoothing
    /** pts {t ms, x m, y m}; accel: the acceleration's standard deviation (m/s²). Returns {x, y} per point, smoothed */
    static double[][] smooth(double[][] pts, double accel) {
        int n = pts.length;
        double[][] out = new double[n][];
        if (n == 0) return out;
        double q = accel * accel, r = R_GPS * R_GPS;
        double[] H = {1, 0, 0, 0, 0, 1, 0, 0}, Ht = tr(H, 2, 4), Rm = {r, 0, 0, r};
        double[][] xf = new double[n][], Pf = new double[n][], xp = new double[n][], Pp = new double[n][], F = new double[n][];
        double[] x = {pts[0][1], pts[0][2], 0, 0}, P = {r, 0, 0, 0, 0, r, 0, 0, 0, 0, 25, 0, 0, 0, 0, 25};
        xf[0] = x; Pf[0] = P;
        for (int k = 1; k < n; k++) {
            double dt = Math.max(0.1, (pts[k][0] - pts[k - 1][0]) / 1000.0);
            double[] f = {1, 0, dt, 0, 0, 1, 0, dt, 0, 0, 1, 0, 0, 0, 0, 1};
            double a3 = q * dt * dt * dt / 3, a2 = q * dt * dt / 2, a1 = q * dt;
            double[] Q = {a3, 0, a2, 0, 0, a3, 0, a2, a2, 0, a1, 0, 0, a2, 0, a1};
            double[] x1 = mul(f, x, 4, 4, 1), P1 = add(mul(mul(f, P, 4, 4, 4), tr(f, 4, 4), 4, 4, 4), Q, 1);
            F[k] = f; xp[k] = x1; Pp[k] = P1;
            double[] y = {pts[k][1] - x1[0], pts[k][2] - x1[1]};
            double[] S = add(mul(mul(H, P1, 2, 4, 4), Ht, 2, 4, 2), Rm, 1), Si = inv(S, 2);
            if (Si != null && mul(mul(new double[]{y[0], y[1]}, Si, 1, 2, 2), y, 1, 2, 1)[0] <= GATE) {   // a jump: predicted only
                double[] K = mul(mul(P1, Ht, 4, 4, 2), Si, 4, 2, 2);
                x1 = add(x1, mul(K, y, 4, 2, 1), 1);
                double[] I = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
                P1 = mul(add(I, mul(K, H, 4, 2, 4), -1), P1, 4, 4, 4);
            }
            x = x1; P = P1; xf[k] = x; Pf[k] = P;
        }
        double[] xs = xf[n - 1];                                   // Rauch-Tung-Striebel, backwards
        out[n - 1] = new double[]{xs[0], xs[1]};
        for (int k = n - 2; k >= 0; k--) {
            double[] Pi = inv(Pp[k + 1], 4);
            if (Pi == null) { xs = xf[k]; out[k] = new double[]{xs[0], xs[1]}; continue; }
            double[] C = mul(mul(Pf[k], tr(F[k + 1], 4, 4), 4, 4, 4), Pi, 4, 4, 4);
            xs = add(xf[k], mul(C, add(xs, xp[k + 1], -1), 4, 4, 1), 1);
            out[k] = new double[]{xs[0], xs[1]};
        }
        return out;
    }

    // ================================================================ the street graph
    static final class Graph {
        final ArrayList<double[]> nodes = new ArrayList<double[]>();      // {x, y}
        final ArrayList<int[]> segs = new ArrayList<int[]>();             // {a, b}
        final ArrayList<ArrayList<int[]>> adj = new ArrayList<ArrayList<int[]>>();   // node -> {other, seg}
        final HashMap<Long, Integer> at = new HashMap<Long, Integer>();
        final HashMap<Long, ArrayList<Integer>> grid = new HashMap<Long, ArrayList<Integer>>();   // 50 m cells -> segments
        static final double CELL = 50;

        int node(double x, double y) {
            long k = Math.round(x * 10) * 4000003L + Math.round(y * 10);   // junctions share coordinates in OpenStreetMap
            Integer i = at.get(k);
            if (i != null) return i;
            nodes.add(new double[]{x, y}); adj.add(new ArrayList<int[]>()); at.put(k, nodes.size() - 1);
            return nodes.size() - 1;
        }

        void way(double[][] xy) {
            for (int i = 1; i < xy.length; i++) {
                int a = node(xy[i - 1][0], xy[i - 1][1]), b = node(xy[i][0], xy[i][1]);
                if (a == b) continue;
                int s = segs.size();
                segs.add(new int[]{a, b}); adj.get(a).add(new int[]{b, s}); adj.get(b).add(new int[]{a, s});
                double[] p = nodes.get(a), q = nodes.get(b);
                int x0 = (int) Math.floor(Math.min(p[0], q[0]) / CELL), x1 = (int) Math.floor(Math.max(p[0], q[0]) / CELL);
                int y0 = (int) Math.floor(Math.min(p[1], q[1]) / CELL), y1 = (int) Math.floor(Math.max(p[1], q[1]) / CELL);
                for (int gx = x0; gx <= x1; gx++) for (int gy = y0; gy <= y1; gy++) {
                    long k = gx * 1000003L + gy;
                    ArrayList<Integer> L = grid.get(k);
                    if (L == null) grid.put(k, L = new ArrayList<Integer>());
                    L.add(s);
                }
            }
        }

        double len(int s) { double[] p = nodes.get(segs.get(s)[0]), q = nodes.get(segs.get(s)[1]); return Math.hypot(q[0] - p[0], q[1] - p[1]); }
    }

    /** a candidate: on segment s at fraction f, the point x, y, d metres from the observation */
    static final class Cand { int s; double f, x, y, d; }

    static ArrayList<Cand> cands(Graph g, double x, double y) {
        ArrayList<Cand> L = new ArrayList<Cand>();
        java.util.HashSet<Integer> seen = new java.util.HashSet<Integer>();
        int cx = (int) Math.floor(x / Graph.CELL), cy = (int) Math.floor(y / Graph.CELL);
        for (int gx = cx - 1; gx <= cx + 1; gx++) for (int gy = cy - 1; gy <= cy + 1; gy++) {
            ArrayList<Integer> ss = g.grid.get(gx * 1000003L + gy);
            if (ss != null) for (int s : ss) {
                if (!seen.add(s)) continue;
                double[] p = g.nodes.get(g.segs.get(s)[0]), q = g.nodes.get(g.segs.get(s)[1]);
                double dx = q[0] - p[0], dy = q[1] - p[1], l2 = dx * dx + dy * dy;
                double f = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - p[0]) * dx + (y - p[1]) * dy) / l2));
                Cand c = new Cand(); c.s = s; c.f = f; c.x = p[0] + f * dx; c.y = p[1] + f * dy; c.d = Math.hypot(x - c.x, y - c.y);
                if (c.d <= RADIUS) L.add(c);
            }
        }
        java.util.Collections.sort(L, new java.util.Comparator<Cand>() { public int compare(Cand a, Cand b) { return Double.compare(a.d, b.d); } });
        return L.size() > 8 ? new ArrayList<Cand>(L.subList(0, 8)) : L;
    }

    /** Dijkstra from a candidate's two ends (each at its distance along the segment), up to cutoff metres:
     *  {dist per node, the previous node per node} */
    static Object[] reach(Graph g, Cand a, double cutoff) {
        HashMap<Integer, Double> dist = new HashMap<Integer, Double>();
        HashMap<Integer, Integer> prev = new HashMap<Integer, Integer>();
        PriorityQueue<double[]> pq = new PriorityQueue<double[]>(16, new java.util.Comparator<double[]>() { public int compare(double[] p, double[] q) { return Double.compare(p[0], q[0]); } });
        int u = g.segs.get(a.s)[0], v = g.segs.get(a.s)[1];
        double l = g.len(a.s);
        dist.put(u, a.f * l); prev.put(u, -1); pq.add(new double[]{a.f * l, u});
        if (!dist.containsKey(v) || (1 - a.f) * l < dist.get(v)) { dist.put(v, (1 - a.f) * l); prev.put(v, -1); pq.add(new double[]{(1 - a.f) * l, v}); }
        while (!pq.isEmpty()) {
            double[] e = pq.poll();
            int n = (int) e[1];
            if (e[0] > dist.get(n) || e[0] > cutoff) continue;
            for (int[] w : g.adj.get(n)) {
                double nd = e[0] + g.len(w[1]);
                Double od = dist.get(w[0]);
                if (od == null || nd < od) { dist.put(w[0], nd); prev.put(w[0], n); pq.add(new double[]{nd, w[0]}); }
            }
        }
        return new Object[]{dist, prev};
    }

    /** the distance along the streets from a to b, given reach(a); infinite when not reached */
    @SuppressWarnings("unchecked")
    static double route(Graph g, Cand a, Cand b, Object[] ra) {
        if (a.s == b.s) return Math.abs(a.f - b.f) * g.len(a.s);
        HashMap<Integer, Double> dist = (HashMap<Integer, Double>) ra[0];
        int u = g.segs.get(b.s)[0], v = g.segs.get(b.s)[1];
        double l = g.len(b.s), best = Double.POSITIVE_INFINITY;
        Double du = dist.get(u), dv = dist.get(v);
        if (du != null) best = Math.min(best, du + b.f * l);
        if (dv != null) best = Math.min(best, dv + (1 - b.f) * l);
        return best;
    }

    /** the points from a to b along the streets: a, the corners, b */
    @SuppressWarnings("unchecked")
    static ArrayList<double[]> way(Graph g, Cand a, Cand b) {
        ArrayList<double[]> out = new ArrayList<double[]>();
        out.add(new double[]{a.x, a.y});
        if (a.s != b.s) {
            Object[] ra = reach(g, a, Double.POSITIVE_INFINITY);
            HashMap<Integer, Double> dist = (HashMap<Integer, Double>) ra[0];
            HashMap<Integer, Integer> prev = (HashMap<Integer, Integer>) ra[1];
            int u = g.segs.get(b.s)[0], v = g.segs.get(b.s)[1];
            double l = g.len(b.s);
            Double du = dist.get(u), dv = dist.get(v);
            int end = du == null ? v : dv == null ? u : du + b.f * l <= dv + (1 - b.f) * l ? u : v;
            ArrayList<double[]> mid = new ArrayList<double[]>();
            for (Integer n = end; n != null && n >= 0; n = prev.get(n)) mid.add(g.nodes.get(n));
            java.util.Collections.reverse(mid);
            out.addAll(mid);
        }
        out.add(new double[]{b.x, b.y});
        return out;
    }

    /** sm: the smoothed points {x, y}; t: their times. Returns the path as {t, x, y} (times by distance between the
     *  matched points) */
    static ArrayList<double[]> match(Graph g, double[][] sm, double[] t) {
        ArrayList<double[]> out = new ArrayList<double[]>();
        int n = sm.length;
        if (n == 0) return out;
        ArrayList<Integer> obs = new ArrayList<Integer>();       // every STEP metres (and the last)
        obs.add(0);
        for (int i = 1; i < n; i++) { double[] p = sm[obs.get(obs.size() - 1)]; if (Math.hypot(sm[i][0] - p[0], sm[i][1] - p[1]) >= STEP || i == n - 1) obs.add(i); }
        int k = 0;
        while (k < obs.size()) {
            // one run of the model: from k while the streets explain the steps
            ArrayList<ArrayList<Cand>> C = new ArrayList<ArrayList<Cand>>();
            ArrayList<double[]> score = new ArrayList<double[]>(); ArrayList<int[]> back = new ArrayList<int[]>();
            int start = k;
            ArrayList<Cand> c0 = cands(g, sm[obs.get(k)][0], sm[obs.get(k)][1]);
            if (c0.isEmpty()) { out.add(new double[]{t[obs.get(k)], sm[obs.get(k)][0], sm[obs.get(k)][1]}); k++; continue; }   // off the streets
            double[] s0 = new double[c0.size()];
            for (int j = 0; j < c0.size(); j++) s0[j] = -0.5 * Math.pow(c0.get(j).d / SIGMA, 2);
            C.add(c0); score.add(s0); back.add(new int[c0.size()]);
            k++;
            while (k < obs.size()) {
                ArrayList<Cand> cs = cands(g, sm[obs.get(k)][0], sm[obs.get(k)][1]);
                if (cs.isEmpty()) break;
                ArrayList<Cand> pc = C.get(C.size() - 1); double[] ps = score.get(score.size() - 1);
                double gc = Math.hypot(sm[obs.get(k)][0] - sm[obs.get(k - 1)][0], sm[obs.get(k)][1] - sm[obs.get(k - 1)][1]);
                double[] s = new double[cs.size()]; int[] bk = new int[cs.size()];
                Arrays.fill(s, Double.NEGATIVE_INFINITY);
                for (int i = 0; i < pc.size(); i++) {
                    if (ps[i] == Double.NEGATIVE_INFINITY) continue;
                    Object[] ra = reach(g, pc.get(i), gc * 3 + 100);
                    for (int j = 0; j < cs.size(); j++) {
                        double rd = route(g, pc.get(i), cs.get(j), ra);
                        if (Double.isInfinite(rd)) continue;
                        double v = ps[i] - Math.abs(rd - gc) / BETA - 0.5 * Math.pow(cs.get(j).d / SIGMA, 2);
                        if (v > s[j]) { s[j] = v; bk[j] = i; }
                    }
                }
                boolean any = false; for (double v : s) if (v > Double.NEGATIVE_INFINITY) any = true;
                if (!any) break;                                  // the streets can't explain this step
                C.add(cs); score.add(s); back.add(bk);
                k++;
            }
            // Viterbi back, then the way along the streets
            int last = C.size() - 1, j = 0;
            double[] ls = score.get(last);
            for (int i = 1; i < ls.length; i++) if (ls[i] > ls[j]) j = i;
            Cand[] path = new Cand[C.size()];
            for (int i = last; i >= 0; i--) { path[i] = C.get(i).get(j); j = back.get(i)[j]; }
            out.add(new double[]{t[obs.get(start)], path[0].x, path[0].y});
            for (int i = 1; i < path.length; i++) {
                ArrayList<double[]> w = way(g, path[i - 1], path[i]);
                double total = 0; for (int q = 1; q < w.size(); q++) total += Math.hypot(w.get(q)[0] - w.get(q - 1)[0], w.get(q)[1] - w.get(q - 1)[1]);
                double t0 = t[obs.get(start + i - 1)], t1 = t[obs.get(start + i)], acc = 0;
                for (int q = 1; q < w.size(); q++) {
                    acc += Math.hypot(w.get(q)[0] - w.get(q - 1)[0], w.get(q)[1] - w.get(q - 1)[1]);
                    double[] pr = out.get(out.size() - 1);
                    if (Math.hypot(w.get(q)[0] - pr[1], w.get(q)[1] - pr[2]) < 0.5) continue;   // the same point twice
                    out.add(new double[]{total > 0 ? t0 + (t1 - t0) * acc / total : t1, w.get(q)[0], w.get(q)[1]});
                }
            }
        }
        return out;
    }

    static double length(ArrayList<double[]> p) { double m = 0; for (int i = 1; i < p.size(); i++) m += Math.hypot(p.get(i)[1] - p.get(i - 1)[1], p.get(i)[2] - p.get(i - 1)[2]); return m; }

    // ================================================================ on the phone
    static final String HW = "^(trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|pedestrian|footway|path|track|cycleway|bridleway|steps)$";

    /** the street ways ({lat, lon} lists) of the 0.02-degree square at (ix, iy), from the cache or Overpass */
    static ArrayList<double[][]> square(Context c, int ix, int iy) throws Exception {
        File d = new File(c.getFilesDir(), "streets"); d.mkdirs();
        File f = new File(d, ix + "_" + iy + ".txt");
        String body;
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 180 * 86400000L) body = Disk.text(f);
        else {
            if (!DataUse.unmetered(c)) throw new java.io.IOException("waiting for Wi-Fi");   // clean() takes it up again later
            double la = iy * 0.02, lo = ix * 0.02;
            org.json.JSONArray el = Osm.elements(String.format(Locale.US, "[out:json][timeout:60];way[\"highway\"~\"%s\"](%.2f,%.2f,%.2f,%.2f);out ids geom;", HW, la, lo, la + 0.02, lo + 0.02));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONArray gm = el.getJSONObject(i).optJSONArray("geometry");
                if (gm == null || gm.length() < 2) continue;
                for (int j = 0; j < gm.length(); j++) {
                    org.json.JSONObject p = gm.getJSONObject(j);
                    if (j > 0) b.append(' ');
                    b.append(String.format(Locale.US, "%.7f,%.7f", p.getDouble("lat"), p.getDouble("lon")));
                }
                b.append('\n');
            }
            body = b.toString();
            Disk.write(f, body);
        }
        ArrayList<double[][]> ways = new ArrayList<double[][]>();
        for (String ln : body.split("\n")) {
            if (ln.isEmpty()) continue;
            String[] ps = ln.split(" ");
            double[][] w = new double[ps.length][];
            for (int i = 0; i < ps.length; i++) { int k = ps[i].indexOf(','); w[i] = new double[]{Double.parseDouble(ps[i].substring(0, k)), Double.parseDouble(ps[i].substring(k + 1))}; }
            ways.add(w);
        }
        return ways;
    }

    static File cleanFile(Context c, long start) { return new File(new File(c.getFilesDir(), "tracks_clean"), start + ".trk"); }

    static final int DONE = 1, NEVER = 0, LATER = -1;

    /** clean one raw track file (worker thread): smoothed, matched where there are streets. DONE; NEVER (too short, or
     *  across more than 40 squares); LATER (no network for the streets) */
    static int clean(Context c, File raw) {
        try {
            ArrayList<double[]> pts = new ArrayList<double[]>();    // {t, lat, lon, alt}
            StringBuilder head = new StringBuilder();
            for (String l : Disk.text(raw).split("\n")) {
                if (l.startsWith("#")) { head.append(l).append('\n'); continue; }
                String[] x = l.split(" ");
                if (x.length >= 4) pts.add(new double[]{Long.parseLong(x[0]), Double.parseDouble(x[1]), Double.parseDouble(x[2]), Double.parseDouble(x[3])});
            }
            if (pts.size() < 10) return NEVER;
            double lat0 = pts.get(0)[1], lon0 = pts.get(0)[2], kx = Math.cos(Math.toRadians(lat0)) * 111320, ky = 110540;
            int n = pts.size();
            double[][] xy = new double[n][]; double[] t = new double[n];
            for (int i = 0; i < n; i++) { double[] q = pts.get(i); xy[i] = new double[]{q[0], (q[2] - lon0) * kx, (q[1] - lat0) * ky}; t[i] = q[0]; }
            double hours = (t[n - 1] - t[0]) / 3600000.0, km = Tracker.length(pts);
            double[][] sm = smooth(xy, km / Math.max(0.01, hours) >= 13 ? 2.0 : 1.0);   // riding swerves harder than walking
            // the streets of every square the path crosses
            java.util.TreeSet<Long> sq = new java.util.TreeSet<Long>();
            for (double[] q : pts) sq.add((long) Math.floor(q[2] / 0.02) * 100000L + (long) Math.floor(q[1] / 0.02) + 50000L);
            if (sq.size() > 40) return NEVER;                       // a long trip: not worth 40 downloads
            Graph g = new Graph();
            for (long k : sq) try {
                int ix = (int) Math.floor(k / 100000.0), iy = (int) (k - ix * 100000L - 50000L);
                for (double[][] w : square(c, ix, iy)) {
                    double[][] wx = new double[w.length][];
                    for (int i = 0; i < w.length; i++) wx[i] = new double[]{(w[i][1] - lon0) * kx, (w[i][0] - lat0) * ky};
                    g.way(wx);
                }
            } catch (Throwable e) { return LATER; }                   // offline: the streets another time
            ArrayList<double[]> m = match(g, sm, t);
            StringBuilder b = new StringBuilder(head);
            int ai = 0;
            for (double[] p : m) {
                while (ai < n - 1 && pts.get(ai + 1)[0] <= p[0]) ai++;   // the barometric height at that time
                b.append(Math.round(p[0])).append(' ').append(String.format(Locale.US, "%.6f %.6f %.1f", lat0 + p[2] / ky, lon0 + p[1] / kx, pts.get(ai)[3])).append('\n');
            }
            File out = cleanFile(c, (long) pts.get(0)[0]);
            out.getParentFile().mkdirs();
            Disk.write(out, b.toString());
            return DONE;
        } catch (Throwable e) { return NEVER; }
    }

    /** AlertJob: up to three paths not cleaned yet, newest first */
    static void backlog(Context c) {
        if (!Prefs.of(c).getBoolean("pcOn", true)) return;
        File[] fs = new File(c.getFilesDir(), "tracks").listFiles();
        if (fs == null) return;
        Arrays.sort(fs, new java.util.Comparator<File>() { public int compare(File a, File b) { return b.getName().compareTo(a.getName()); } });
        int done = 0;
        for (File f : fs) {
            if (done >= 3) break;
            String nm = f.getName();
            if (!nm.endsWith(".trk")) continue;
            File cf = new File(new File(c.getFilesDir(), "tracks_clean"), nm), miss = new File(new File(c.getFilesDir(), "tracks_clean"), nm + ".no");
            if (cf.exists() || miss.exists()) continue;
            done++;
            int r = clean(c, f);
            if (r == DONE) Tracker.cache = null;
            else if (r == NEVER) try { miss.getParentFile().mkdirs(); miss.createNewFile(); } catch (Throwable ignored) { }   // don't try again
            else break;                                               // offline: the rest another run
        }
    }
}

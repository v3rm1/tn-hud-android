package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.PriorityQueue;

/**
 * The Paths face of the screen saver (pref dsFaceMode 3 by day, 4 always): your own streets (OpenStreetMap's ways
 * within 900 m of home, asked once with home rounded to 0.01 degrees, kept 90 days in files/graph_<key>.txt), and
 * three searches racing from home to a street corner: Dijkstra (blue, everything in rings), A* (green, pulled by the
 * straight-line distance, which never overestimates, so its path is as short) and greedy best-first (amber, only the
 * distance left: quick, not always shortest). Each lights the corners it settles, its frontier pulses, its path locks
 * in; the counts show what each paid. A new corner 500 to 900 m away every round, or where you tap.
 */
final class PathFace {
    final Context c;
    final float dp;
    final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);

    // the graph
    double[] x, y;                       // metres east and north of home
    int[][] adj; float[][] wt;
    volatile boolean ready, failed;
    int home = -1, target = -1;
    long doneAt;
    final java.util.Random rnd = new java.util.Random();
    Search[] runs;

    static final int[] COL = {0xFF7AA2F7, 0xFF9ECE6A, 0xFFE0AF68};
    static final String[] NAME = {"DIJKSTRA", "A*", "GREEDY"};

    PathFace(Context c) {
        this.c = c; dp = c.getResources().getDisplayMetrics().density;
        Bg.thread(new Runnable() { public void run() { try { load(); } catch (Throwable e) { failed = true; } } }).start();
    }

    // ---------------------------------------------------------------- the search
    static final class Search {
        final int kind;                   // 0 Dijkstra, 1 A*, 2 greedy
        final double[] g; final int[] parent; final boolean[] closed; final long[] settledAt;
        final PriorityQueue<double[]> open = new PriorityQueue<double[]>(64, new java.util.Comparator<double[]>() {
            public int compare(double[] a, double[] b) { return Double.compare(a[0], b[0]); } });
        int settled; boolean done; double length = -1;
        Search(int kind, int n, int start, double h0) {
            this.kind = kind;
            g = new double[n]; parent = new int[n]; closed = new boolean[n]; settledAt = new long[n];
            java.util.Arrays.fill(g, Double.MAX_VALUE); java.util.Arrays.fill(parent, -1);
            g[start] = 0; open.add(new double[]{kind == 0 ? 0 : h0, start});
        }
    }

    double h(int a, int b) { return Math.hypot(x[a] - x[b], y[a] - y[b]); }

    /** one settled node; false when the search is over */
    boolean step(Search s, int target, long now) {
        while (!s.open.isEmpty()) {
            double[] top = s.open.poll();
            int u = (int) top[1];
            if (s.closed[u]) continue;
            s.closed[u] = true; s.settled++; s.settledAt[u] = now;
            if (u == target) { s.done = true; s.length = s.g[u]; return false; }
            for (int k = 0; k < adj[u].length; k++) {
                int v = adj[u][k];
                if (s.closed[v] && s.kind != 2) continue;
                double ng = s.g[u] + wt[u][k];
                if (ng < s.g[v]) {
                    s.g[v] = ng; s.parent[v] = u;
                    double f = s.kind == 0 ? ng : s.kind == 1 ? ng + h(v, target) : h(v, target);
                    s.open.add(new double[]{f, v});
                }
            }
            return true;
        }
        s.done = true;
        return false;
    }

    void newRound(int t) {
        if (home < 0) return;
        target = t;
        runs = new Search[3];
        for (int k = 0; k < 3; k++) runs[k] = new Search(k, x.length, home, h(home, target));
        doneAt = 0;
    }

    int farCorner() {
        for (int i = 0; i < 200; i++) {
            int t = rnd.nextInt(x.length);
            double d = h(home, t);
            if (d >= 500 && d <= 900 && adj[t].length >= 3) return t;
        }
        return rnd.nextInt(x.length);
    }

    // ---------------------------------------------------------------- the streets
    void load() throws Exception {
        double[] hm = Places.place(c, "home");
        android.location.Location f = Places.fix;
        double la = hm != null ? hm[0] : f != null ? f.getLatitude() : Double.NaN, lo = hm != null ? hm[1] : f != null ? f.getLongitude() : Double.NaN;
        if (Double.isNaN(la)) { failed = true; return; }
        double rla = Math.round(la * 100) / 100.0, rlo = Math.round(lo * 100) / 100.0;
        File file = new File(c.getFilesDir(), String.format(Locale.US, "graph_%.2f_%.2f.txt", rla, rlo));
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > 90 * 86400000L) {
            String q0 = String.format(Locale.US, "[out:json][timeout:60];(way[\"highway\"~\"^(primary|secondary|tertiary|unclassified|residential|living_street|pedestrian|footway|path|cycleway|service|steps)$\"](around:1100,%.2f,%.2f);>;);out skel qt;", rla, rlo);
            org.json.JSONArray el = new org.json.JSONObject(Osm.query(q0)).getJSONArray("elements");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i);
                if ("node".equals(e.optString("type"))) b.append("n ").append(e.getLong("id")).append(' ').append(e.getDouble("lat")).append(' ').append(e.getDouble("lon")).append('\n');
                else if ("way".equals(e.optString("type"))) {
                    org.json.JSONArray nd = e.getJSONArray("nodes");
                    b.append('w');
                    for (int k = 0; k < nd.length(); k++) b.append(' ').append(nd.getLong(k));
                    b.append('\n');
                }
            }
            java.io.FileOutputStream o = new java.io.FileOutputStream(file); o.write(b.toString().getBytes("UTF-8")); o.close();
        }
        build(Disk.text(file), la, lo);
    }

    void build(String s, double la, double lo) {
        HashMap<Long, Integer> idx = new HashMap<Long, Integer>();
        ArrayList<double[]> pts = new ArrayList<double[]>();
        ArrayList<long[]> ways = new ArrayList<long[]>();
        double kx = 111320.0 * Math.cos(Math.toRadians(la));
        for (String ln : s.split("\n")) {
            String[] f = ln.split(" ");
            if (f[0].equals("n") && f.length >= 4) {
                idx.put(Long.parseLong(f[1]), pts.size());
                pts.add(new double[]{(Double.parseDouble(f[3]) - lo) * kx, (Double.parseDouble(f[2]) - la) * 110540.0});
            }
            else if (f[0].equals("w")) { long[] w = new long[f.length - 1]; for (int i = 1; i < f.length; i++) w[i - 1] = Long.parseLong(f[i]); ways.add(w); }
        }
        int n = pts.size();
        ArrayList<ArrayList<Integer>> A = new ArrayList<ArrayList<Integer>>();
        for (int i = 0; i < n; i++) A.add(new ArrayList<Integer>());
        for (long[] w : ways) for (int i = 0; i + 1 < w.length; i++) {
            Integer a = idx.get(w[i]), b = idx.get(w[i + 1]);
            if (a == null || b == null || a.equals(b)) continue;
            A.get(a).add(b); A.get(b).add(a);
        }
        x = new double[n]; y = new double[n]; adj = new int[n][]; wt = new float[n][];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[0]; y[i] = pts.get(i)[1]; }
        int best = -1; double bd = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            ArrayList<Integer> L = A.get(i);
            adj[i] = new int[L.size()]; wt[i] = new float[L.size()];
            for (int k = 0; k < L.size(); k++) { adj[i][k] = L.get(k); wt[i][k] = (float) Math.hypot(x[i] - x[L.get(k)], y[i] - y[L.get(k)]); }
            double d = Math.hypot(x[i], y[i]);
            if (L.size() > 0 && d < bd) { bd = d; best = i; }
        }
        home = best;
        if (n > 0 && home >= 0) { newRound(farCorner()); ready = true; } else failed = true;
    }

    // ---------------------------------------------------------------- drawing
    /** the delay to the next frame */
    long draw(Canvas cv, int w, int hgt, boolean dim) {
        cv.drawColor(0xFF000000);
        q.setTypeface(MetroShade.mono(c)); q.setTextAlign(Paint.Align.LEFT);
        if (!ready) {
            q.setColor(0x66FFFFFF); q.setTextSize(11 * dp);
            cv.drawText(failed ? "NO STREETS: HOME UNKNOWN OR OFFLINE" : "LOADING YOUR STREETS…", 20 * dp, hgt / 2f, q);
            return failed ? 60000 : 1000;
        }
        long now = System.currentTimeMillis();
        boolean all = true;
        for (Search s : runs) {
            if (s.done) continue;
            all = false;
            for (int k = 0; k < 4; k++) if (!step(s, target, now)) break;
        }
        if (all && doneAt == 0) doneAt = now;
        if (all && now - doneAt > 7000) newRound(farCorner());
        float sc = Math.min(w, hgt) / 2300f, cx = w / 2f, cy = hgt / 2f;
        float a = dim ? 0.45f : 1f;
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.8f * dp)); q.setColor(alpha(0x1FFFFFFF, a));
        for (int i = 0; i < x.length; i++) for (int k = 0; k < adj[i].length; k++) {
            int j = adj[i][k];
            if (j < i) continue;
            cv.drawLine(cx + (float) x[i] * sc, cy - (float) y[i] * sc, cx + (float) x[j] * sc, cy - (float) y[j] * sc, q);
        }
        q.setStyle(Paint.Style.FILL);
        for (int r = 0; r < 3; r++) {
            Search s = runs[r];
            float off = (r - 1) * 1.2f * dp;                              // a hair apart, so overlaps show all three
            for (int i = 0; i < x.length; i++) {
                if (!s.closed[i]) continue;
                long age = now - s.settledAt[i];
                float glow = Math.max(0.18f, 1f - age / 2500f);
                q.setColor(alpha(COL[r], 0.55f * glow * a));
                cv.drawCircle(cx + (float) x[i] * sc + off, cy - (float) y[i] * sc + off, (glow > 0.5f ? 2.2f : 1.3f) * dp, q);
            }
            if (!s.done) {
                float pulse = (float) (0.5 + 0.5 * Math.sin(now / 120.0 + r));
                q.setColor(alpha(COL[r], (0.3f + 0.5f * pulse) * a));
                int shown = 0;
                for (double[] o : s.open) {
                    int v = (int) o[1];
                    if (s.closed[v]) continue;
                    cv.drawCircle(cx + (float) x[v] * sc + off, cy - (float) y[v] * sc + off, 1.6f * dp, q);
                    if (++shown > 400) break;
                }
            } else if (s.length >= 0) {
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2.4f * dp); q.setColor(alpha(COL[r], a));
                for (int v = target; s.parent[v] >= 0; v = s.parent[v]) {
                    int u = s.parent[v];
                    cv.drawLine(cx + (float) x[u] * sc + off, cy - (float) y[u] * sc + off, cx + (float) x[v] * sc + off, cy - (float) y[v] * sc + off, q);
                }
                q.setStyle(Paint.Style.FILL);
            }
        }
        q.setColor(alpha(0xFFFFFFFF, a)); cv.drawCircle(cx + (float) x[home] * sc, cy - (float) y[home] * sc, 4 * dp, q);
        q.setColor(alpha(0xFFFF7A93, a)); cv.drawCircle(cx + (float) x[target] * sc, cy - (float) y[target] * sc, 4 * dp, q);
        q.setTextSize(10 * dp);
        double opt = runs[0].length;
        for (int r = 0; r < 3; r++) {
            Search s = runs[r];
            String extra = s.done && s.length >= 0 && opt > 0 && s.length > opt + 0.5 ? String.format(Locale.ROOT, " · +%.0f%%", 100 * (s.length / opt - 1)) : s.done && s.length >= 0 ? String.format(Locale.ROOT, " · %.0f M", s.length) : "";
            q.setColor(alpha(COL[r], a));
            cv.drawText(String.format(Locale.ROOT, "%-8s %,6d%s", NAME[r], s.settled, extra), 20 * dp, hgt - (78 - r * 18) * dp, q);
        }
        q.setColor(alpha(0x55FFFFFF, a));
        cv.drawText("CORNERS SETTLED · HOME TO THE RED DOT", 20 * dp, hgt - 18 * dp, q);
        return 50;
    }

    static int alpha(int col, float a) { return (Math.round(((col >>> 24) & 0xFF) * a) << 24) | (col & 0xFFFFFF); }

    void tap(float tx, float ty, int w, int hgt) {
        if (!ready) return;
        float sc = Math.min(w, hgt) / 2300f, cx = w / 2f, cy = hgt / 2f;
        int best = -1; double bd = Double.MAX_VALUE;
        for (int i = 0; i < x.length; i++) {
            if (adj[i].length == 0) continue;
            double d = Math.hypot(cx + x[i] * sc - tx, cy - y[i] * sc - ty);
            if (d < bd) { bd = d; best = i; }
        }
        if (best >= 0 && best != home) newRound(best);
    }
}

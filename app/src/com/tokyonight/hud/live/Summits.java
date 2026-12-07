package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * Summit log (pref smOn): the named peaks your paths (Tracker) reach.
 *
 *   reached    a path point within 50 m of a peak of OpenStreetMap's (the peak finder's list, Terrain.load: asked for
 *              once per 0.1-degree square, rounded, kept 60 days). A peak passed within 400 m but not reached is a
 *              near miss, until it is reached.
 *   when       AlertJob, every 15 minutes, for paths saved since the last look (smSince); at most 4 new squares a time,
 *              so the first look through 90 days of paths spreads over a few runs. A path that ended in the last 6 hours
 *              gets a note ("Summit: Königstuhl 568 m · 3rd time"); older ones are logged quietly.
 *   kept       files/summits.txt, a line a visit: time, peak, height, lat, lon, metres climbed on that path, reached
 *              (1) or near (0), closest metres. Search "summits".
 */
final class Summits {
    private Summits() { }
    static final int NOTE_ID = 4809;
    static final float REACH = 50, NEAR = 400;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("smOn", true); }

    static final class Visit { long t; String name; int ele; double lat, lon; int gain; boolean reached; int dist; }

    /** for one path: the closest approach (metres) to each peak, {index of peak -> metres}, only those within NEAR */
    static LinkedHashMap<Integer, Float> closest(ArrayList<double[]> pts, double[][] peaks) {
        LinkedHashMap<Integer, Float> out = new LinkedHashMap<Integer, Float>();
        for (int k = 0; k < peaks.length; k++) {
            float best = Float.MAX_VALUE;
            for (double[] q : pts) {
                if (Math.abs(q[1] - peaks[k][0]) > 0.005 || Math.abs(q[2] - peaks[k][1]) > 0.008) continue;   // about 550 m
                best = Math.min(best, (float) Transit.metres(q[1], q[2], peaks[k][0], peaks[k][1]));
            }
            if (best <= NEAR) out.put(k, best);
        }
        return out;
    }

    static File file(Context c) { return new File(c.getFilesDir(), "summits.txt"); }

    static ArrayList<Visit> all(Context c) {
        ArrayList<Visit> L = new ArrayList<Visit>();
        File f = file(c);
        if (!f.exists()) return L;
        try {
            byte[] b = new byte[(int) f.length()];
            java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
            for (String ln : new String(b, "UTF-8").split("\n")) {
                String[] x = ln.split("\t");
                if (x.length < 8) continue;
                Visit v = new Visit(); v.t = Long.parseLong(x[0]); v.name = x[1]; v.ele = Integer.parseInt(x[2]);
                v.lat = Double.parseDouble(x[3]); v.lon = Double.parseDouble(x[4]); v.gain = Integer.parseInt(x[5]); v.reached = "1".equals(x[6]); v.dist = Integer.parseInt(x[7]);
                L.add(v);
            }
        } catch (Throwable ignored) { }
        return L;
    }

    static String id(String name, double lat, double lon) { return name + String.format(Locale.ROOT, "@%.3f,%.3f", lat, lon); }

    /** times reached, by peak */
    static int times(ArrayList<Visit> L, String name, double lat, double lon) {
        int n = 0; String id = id(name, lat, lon);
        for (Visit v : L) if (v.reached && id(v.name, v.lat, v.lon).equals(id)) n++;
        return n;
    }

    /** AlertJob */
    static void scan(Context c) {
        if (!on(c)) return;
        SharedPreferences p = Prefs.of(c);
        long since = p.getLong("smSince", 0), now = System.currentTimeMillis();
        ArrayList<Tracker.Track> T0 = Tracker.tracks(c);
        if (T0 == null || T0.isEmpty()) return;
        ArrayList<Tracker.Track> T = new ArrayList<Tracker.Track>(T0);   // a copy: the cache stays newest first
        java.util.Collections.sort(T, new java.util.Comparator<Tracker.Track>() { public int compare(Tracker.Track a, Tracker.Track b) { return Long.compare(a.start, b.start); } });
        java.util.HashSet<String> fetched = new java.util.HashSet<String>();
        StringBuilder add = new StringBuilder();
        ArrayList<Visit> known = all(c);
        for (Tracker.Track t : T) {
            if (t.start <= since || t.pts.size() < 10) continue;
            if ("RIDE".equals(t.kind) && t.km > 0 && t.gain < 50) { since = t.start; continue; }   // a ride along the flat
            // the peaks around the path: the squares of its start, highest and furthest points
            double[] a = t.pts.get(0), hi = a, far = a;
            double fd = 0;
            for (double[] q : t.pts) {
                if (q[3] > hi[3]) hi = q;
                double d = Transit.metres(a[1], a[2], q[1], q[2]); if (d > fd) { fd = d; far = q; }
            }
            ArrayList<Terrain.Peak> P = new ArrayList<Terrain.Peak>();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            boolean stop = false;
            for (double[] q : new double[][]{a, hi, far}) {
                String k = String.format(Locale.ROOT, "%.1f_%.1f", q[1], q[2]);
                if (!seen.add(k)) continue;
                boolean cached = new File(new File(c.getFilesDir(), "peaks"), k + ".json").exists();
                if (!cached && fetched.size() >= 4) { stop = true; break; }
                try { P.addAll(Terrain.load(c, q[1], q[2])); } catch (Throwable e) { stop = true; break; }
                if (!cached) fetched.add(k);
            }
            if (stop) break;                                          // the rest on the next run
            double[][] pk = new double[P.size()][];
            for (int i = 0; i < P.size(); i++) pk[i] = new double[]{P.get(i).lat, P.get(i).lon};
            LinkedHashMap<Integer, Float> hit = closest(t.pts, pk);
            java.util.HashSet<String> done = new java.util.HashSet<String>();
            StringBuilder said = new StringBuilder();
            for (java.util.Map.Entry<Integer, Float> e : hit.entrySet()) {
                Terrain.Peak q = P.get(e.getKey());
                if (!done.add(id(q.name, q.lat, q.lon))) continue;         // the same peak from two squares
                boolean reached = e.getValue() <= REACH;
                int ele = Float.isNaN(q.ele) ? 0 : Math.round(q.ele);
                add.append(t.start).append('\t').append(q.name.replace('\t', ' ')).append('\t').append(ele).append('\t')
                        .append(String.format(Locale.ROOT, "%.5f\t%.5f", q.lat, q.lon)).append('\t').append(Math.round(t.gain)).append('\t')
                        .append(reached ? 1 : 0).append('\t').append(Math.round(e.getValue())).append('\n');
                if (reached) {
                    Visit v = new Visit(); v.name = q.name; v.lat = q.lat; v.lon = q.lon; v.reached = true; known.add(v);
                    int n = times(known, q.name, q.lat, q.lon);
                    if (said.length() > 0) said.append(", ");
                    said.append(q.name).append(ele > 0 ? " " + String.format(Locale.ROOT, "%,d m", ele) : "").append(n == 1 ? " (new)" : " · " + ord(n) + " time");
                }
            }
            since = t.start;
            if (said.length() > 0 && now - t.end < 6 * 3600000L)
                Alerts.notify(c, NOTE_ID, "Summit: " + said, Math.round(t.gain) + " m climbed on this " + t.kind.toLowerCase(Locale.ROOT) + " · "
                        + count(known) + " peaks in your log", new android.content.Intent(c, SummitAct.class));
        }
        if (add.length() > 0) {
            try { java.io.FileOutputStream o = new java.io.FileOutputStream(file(c), true); o.write(add.toString().getBytes("UTF-8")); o.close(); } catch (Throwable ignored) { }
        }
        p.edit().putLong("smSince", since).apply();
    }

    static int count(ArrayList<Visit> L) {
        java.util.HashSet<String> s = new java.util.HashSet<String>();
        for (Visit v : L) if (v.reached) s.add(id(v.name, v.lat, v.lon));
        return s.size();
    }

    static String ord(int n) { return n + (n % 100 >= 11 && n % 100 <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th"); }

    /** peaks for the page: {name, ele, times reached (0: near misses only), last time, closest m, lat, lon}, reached first, then near misses */
    static ArrayList<Object[]> table(Context c) {
        LinkedHashMap<String, Object[]> m = new LinkedHashMap<String, Object[]>();
        for (Visit v : all(c)) {
            String id = id(v.name, v.lat, v.lon);
            Object[] r = m.get(id);
            if (r == null) { r = new Object[]{v.name, v.ele, 0, 0L, Integer.MAX_VALUE, v.lat, v.lon}; m.put(id, r); }
            if (v.reached) r[2] = (Integer) r[2] + 1;
            if (v.t > (Long) r[3]) r[3] = v.t;
            r[4] = Math.min((Integer) r[4], v.dist);
        }
        ArrayList<Object[]> L = new ArrayList<Object[]>(m.values());
        java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            boolean ra = (Integer) a[2] > 0, rb = (Integer) b[2] > 0;
            if (ra != rb) return ra ? -1 : 1;
            return ra ? Integer.compare((Integer) b[1], (Integer) a[1]) : Integer.compare((Integer) a[4], (Integer) b[4]);
        } });
        return L;
    }
}

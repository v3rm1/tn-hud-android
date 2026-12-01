package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Trails and the routes you repeat:
 *
 *   trails      named paths, tracks and footways and hiking routes from OpenStreetMap (the Overpass API) for the map's
 *               area, fetched once per area and kept 30 days in files/trails; the map draws them faint and dashed with
 *               their names
 *   routes      every kept path is compared with the earlier ones: sampled every 50 m, it is the same route when 80 %
 *               of its points lie within 40 m of the other and the other's lengths agree within a quarter. A route is
 *               named after the trail most of it follows (else "route N"); its runs give the count, the best time and
 *               how this one compares
 */
final class Trails {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    // ================================================================ OpenStreetMap trails
    static final class Trail { String name; float[] lat, lon; }
    static final java.util.Map<String, ArrayList<Trail>> mem = new java.util.concurrent.ConcurrentHashMap<String, ArrayList<Trail>>();
    static final java.util.Set<String> loading = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    static String key(double lat0, double lat1, double lon0, double lon1) { return String.format(Locale.US, "%.2f_%.2f_%.2f_%.2f", lat0, lat1, lon0, lon1); }

    /** the trails in an area (blocking: worker thread), from memory, the file cache or Overpass; empty when offline */
    static ArrayList<Trail> trails(Context c, double lat0, double lat1, double lon0, double lon1) {
        String k = key(lat0, lat1, lon0, lon1);
        ArrayList<Trail> L = mem.get(k);
        if (L != null) return L;
        File d = new File(c.getFilesDir(), "trails"); d.mkdirs();
        File f = new File(d, k + ".json");
        String js = null;
        try {
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < 30 * 86400000L) {
                byte[] b = new byte[(int) f.length()]; java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
                js = new String(b, "UTF-8");
            } else if (loading.add(k)) {
                String bb = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", lat0, lon0, lat1, lon1);
                String q = "[out:json][timeout:25];(relation[\"route\"~\"^(hiking|foot)$\"]" + bb + ";)->.r;.r out geom 60;"
                        + "way[\"highway\"~\"^(path|track|footway|bridleway|steps)$\"][\"name\"]" + bb + ";out geom 500;";
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
                h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(10000); h.setReadTimeout(40000);
                h.setDoOutput(true);
                h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
                java.io.InputStream in = h.getInputStream();
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                in.close();
                js = o.toString("UTF-8");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f); fo.write(o.toByteArray()); fo.close();
            }
        } catch (Throwable ignored) { } finally { loading.remove(k); }
        L = new ArrayList<Trail>();
        if (js != null) try {
            org.json.JSONArray el = new org.json.JSONObject(js).getJSONArray("elements");
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                String name = tg == null ? "" : tg.optString("name", "");
                if ("way".equals(e.optString("type"))) add(L, name, e.optJSONArray("geometry"));
                else {
                    org.json.JSONArray mb = e.optJSONArray("members");
                    for (int j = 0; mb != null && j < mb.length(); j++) add(L, name, mb.getJSONObject(j).optJSONArray("geometry"));
                }
            }
        } catch (Throwable ignored) { }
        if (js != null) mem.put(k, L);
        return L;
    }

    static void add(ArrayList<Trail> L, String name, org.json.JSONArray g) throws Exception {
        if (g == null || g.length() < 2) return;
        Trail t = new Trail(); t.name = name; t.lat = new float[g.length()]; t.lon = new float[g.length()];
        for (int i = 0; i < g.length(); i++) { t.lat[i] = (float) g.getJSONObject(i).getDouble("lat"); t.lon[i] = (float) g.getJSONObject(i).getDouble("lon"); }
        L.add(t);
    }

    /** the trail most of a path follows (60 % of its samples within 30 m), or null */
    static String follows(Context c, ArrayList<double[]> pts) {
        if (pts.size() < 2) return null;
        double a0 = 90, a1 = -90, o0 = 180, o1 = -180;
        for (double[] q : pts) { a0 = Math.min(a0, q[1]); a1 = Math.max(a1, q[1]); o0 = Math.min(o0, q[2]); o1 = Math.max(o1, q[2]); }
        ArrayList<Trail> L = trails(c, Math.floor(a0 * 50) / 50, Math.ceil(a1 * 50) / 50, Math.floor(o0 * 50) / 50, Math.ceil(o1 * 50) / 50);
        HashMap<String, Integer> votes = new HashMap<String, Integer>();
        ArrayList<double[]> s = sample(pts, 50);
        for (double[] q : s) {
            String best = null; double bd = 30;
            for (Trail t : L) {
                if (t.name == null || t.name.isEmpty()) continue;
                for (int i = 0; i < t.lat.length; i++) { double dd = Transit.metres(q[1], q[2], t.lat[i], t.lon[i]); if (dd < bd) { bd = dd; best = t.name; } }
            }
            if (best != null) votes.put(best, (votes.containsKey(best) ? votes.get(best) : 0) + 1);
        }
        String top = null; int tn = 0;
        for (java.util.Map.Entry<String, Integer> e : votes.entrySet()) if (e.getValue() > tn) { tn = e.getValue(); top = e.getKey(); }
        return top != null && tn >= s.size() * 0.6 ? top : null;
    }

    // ================================================================ repeated routes
    /** points every `step` metres along a path */
    static ArrayList<double[]> sample(ArrayList<double[]> pts, double step) {
        ArrayList<double[]> out = new ArrayList<double[]>();
        double acc = step;
        for (int i = 0; i < pts.size(); i++) {
            if (i > 0) acc += Transit.metres(pts.get(i - 1)[1], pts.get(i - 1)[2], pts.get(i)[1], pts.get(i)[2]);
            if (acc >= step) { out.add(pts.get(i)); acc = 0; }
        }
        return out;
    }

    /** the share of a's samples within 40 m of some point of b */
    static float overlap(ArrayList<double[]> a, ArrayList<double[]> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        int hit = 0;
        for (double[] p : a) for (double[] q : b) if (Math.abs(p[1] - q[1]) < 0.0005 && Transit.metres(p[1], p[2], q[1], q[2]) < 40) { hit++; break; }
        return hit / (float) a.size();
    }

    static final class Route { String name; int runs; long best, last, prev; boolean newBest; }

    /** this path's route among the earlier paths (blocking), or null when it is the first of its kind */
    static Route route(Context c, Tracker.Track t, ArrayList<Tracker.Track> all) {
        ArrayList<double[]> a = sample(t.pts, 50);
        ArrayList<Tracker.Track> same = new ArrayList<Tracker.Track>();
        for (Tracker.Track o : all) {
            if (o == t || o.start == t.start) continue;
            if (Math.abs(o.km - t.km) > Math.max(t.km, o.km) * 0.25f) continue;
            ArrayList<double[]> b = sample(o.pts, 50);
            if (overlap(a, b) >= 0.8f && overlap(b, a) >= 0.8f) same.add(o);
        }
        if (same.isEmpty()) return null;
        Route r = new Route();
        r.runs = same.size() + 1;
        long dur = t.end - t.start;
        r.best = Long.MAX_VALUE;
        long prevAt = 0;
        for (Tracker.Track o : same) { long d = o.end - o.start; r.best = Math.min(r.best, d); if (o.start > prevAt && o.start < t.start) { prevAt = o.start; r.prev = d; } }
        r.newBest = dur < r.best;
        r.last = dur;
        SharedPreferences p = sp(c);
        String key = "trName_" + Math.round(t.pts.get(0)[1] * 500) + "_" + Math.round(t.pts.get(0)[2] * 500) + "_" + Math.round(t.km);
        r.name = p.getString(key, null);
        if (r.name == null) {
            r.name = follows(c, t.pts);
            if (r.name == null) r.name = "your " + Math.round(t.km) + " km " + t.kind.toLowerCase(Locale.ROOT);
            p.edit().putString(key, r.name).apply();
        }
        return r;
    }

    /** "PHILOSOPHENWEG · 3RD TIME · 2 MIN FASTER THAN YOUR BEST" for the newest path, worked out once per path */
    static volatile String latest; static volatile long latestFor;

    static String latestLine(final Context c) {
        final ArrayList<Tracker.Track> L = Tracker.tracks(c);
        if (L.isEmpty()) return null;
        final Tracker.Track t = L.get(0);
        if (latestFor != t.start) {
            latestFor = t.start; latest = null;
            new Thread(new Runnable() { public void run() {
                try {
                    Route r = route(c, t, L);
                    if (r == null) { latest = null; return; }
                    long d = r.last - (r.newBest ? r.best : r.prev);
                    String cmp = r.newBest ? Math.abs(d) / 60000 + " MIN FASTER THAN YOUR BEST" : r.prev > 0 ? (d <= 0 ? Math.abs(d) / 60000 + " MIN FASTER" : d / 60000 + " MIN SLOWER") + " THAN LAST TIME" : "";
                    latest = (r.name + " · " + ord(r.runs) + " TIME" + (cmp.isEmpty() ? "" : " · " + cmp)).toUpperCase(Locale.getDefault());
                } catch (Throwable ignored) { }
            } }).start();
        }
        return latest;
    }

    // ================================================================ ghost race
    /** recording a route you've done before: how you stand against your best time at this point, else null.
     *  Earlier paths that start within 80 m are followed point by point (every sample within 45 m, moving forward
     *  along them); the fastest that matches is the ghost. Worked out every 15 s */
    static volatile String ghost; static volatile long ghostAt;

    static String ghost(Context c) {
        ArrayList<double[]> r = Tracker.rec;
        if (r == null || r.size() < 6) { ghost = null; return null; }
        long now = System.currentTimeMillis();
        if (now - ghostAt < 15000L) return ghost;
        ghostAt = now;
        ArrayList<double[]> cur = new ArrayList<double[]>(r);
        double[] s0 = cur.get(0), here = cur.get(cur.size() - 1);
        long elapsed = (long) (here[0] - s0[0]), bestDur = Long.MAX_VALUE, diff = 0;
        for (Tracker.Track o : Tracker.tracks(c)) {
            if (o.pts.size() < 6 || Transit.metres(s0[1], s0[2], o.pts.get(0)[1], o.pts.get(0)[2]) > 80) continue;
            int j = 0; boolean ok = true;
            for (int i = 0; i < cur.size() && ok; i += Math.max(1, cur.size() / 60)) {
                double[] q = cur.get(i); double bd = 1e9; int bk = j;
                for (int k = j; k < Math.min(o.pts.size(), j + 300); k++) { double d = Transit.metres(q[1], q[2], o.pts.get(k)[1], o.pts.get(k)[2]); if (d < bd) { bd = d; bk = k; } }
                if (bd > 45) ok = false; else j = bk;
            }
            if (!ok) continue;
            long dur = o.end - o.start;
            if (dur < bestDur) { bestDur = dur; diff = elapsed - (long) (o.pts.get(j)[0] - o.pts.get(0)[0]); }
        }
        if (bestDur == Long.MAX_VALUE) { ghost = null; return null; }
        long a = Math.abs(diff) / 1000;
        ghost = String.format(Locale.US, "%d:%02d %s YOUR BEST", a / 60, a % 60, diff <= 0 ? "AHEAD OF" : "BEHIND");
        return ghost;
    }

    static String ord(int n) { return n + (n % 100 >= 11 && n % 100 <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th"); }
}

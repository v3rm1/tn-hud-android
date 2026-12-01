package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;

/**
 * Where you've been, as a fog of war: the land in cells of about 150 m (0.00135 degrees of latitude by 0.002 of
 * longitude). A cell is explored once a good fix (50 m or better) or a recorded path passes through it; kept in
 * files/explored.txt. The cells with streets and paths in them come from OpenStreetMap (Overpass: the nodes of
 * roads, footways, paths and tracks in an area about 11 by 13 km, once per area, kept 90 days as cells), so
 * "explored" is the share of those you've been in.
 */
final class Explore {
    static final double DY = 0.00135, DX = 0.002;

    static final long M = 1000000L;
    static long cell(double lat, double lon) { return (long) Math.floor(lat / DY) * M + ((long) Math.floor(lon / DX) + 200000L); }
    static long cy(long k) { long r = ((k % M) + M) % M; return (k - r) / M; }
    static long cx(long k) { return ((k % M) + M) % M - 200000L; }

    static volatile HashSet<Long> seen;
    static volatile int today, week; static volatile int dayKey;

    static synchronized HashSet<Long> seen(Context c) {
        if (seen != null) return seen;
        HashSet<Long> S = new HashSet<Long>();
        File f = new File(c.getFilesDir(), "explored.txt");
        if (f.exists()) try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f)); String ln;
            while ((ln = r.readLine()) != null) try { S.add(Long.parseLong(ln.trim())); } catch (NumberFormatException ignored) { }
            r.close();
        } catch (Throwable ignored) { }
        boolean fresh = S.isEmpty();
        StringBuilder b = new StringBuilder();                          // the first time: every recorded path counts
        if (fresh) for (Tracker.Track t : Tracker.tracks(c)) for (double[] q : t.pts) { long k = cell(q[1], q[2]); if (S.add(k)) b.append(k).append('\n'); }
        if (b.length() > 0) append(c, b.toString());
        seen = S;
        return S;
    }

    static void append(Context c, String s) {
        try { java.io.FileOutputStream o = new java.io.FileOutputStream(new File(c.getFilesDir(), "explored.txt"), true); o.write(s.getBytes("UTF-8")); o.close(); } catch (Throwable ignored) { }
    }

    /** each minute: the fix, and the path being recorded */
    static void tick(Context c) {
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!p.getBoolean("exOn", true)) return;
        HashSet<Long> S = seen(c);
        int d = Moments.dayKey(java.util.Calendar.getInstance());
        if (d != p.getInt("exDay", 0)) p.edit().putInt("exDay", d).putInt("exYesterday", p.getInt("exToday", 0)).putInt("exToday", 0).apply();
        if (Moments.weekStart() != p.getLong("exWeek", 0)) p.edit().putLong("exWeek", Moments.weekStart()).putInt("exWeekN", 0).apply();
        StringBuilder b = new StringBuilder(); int n = 0;
        android.location.Location f = Places.fix;
        if (f != null && f.getAccuracy() <= 50 && System.currentTimeMillis() - f.getTime() < 3 * 60000L) { long k = cell(f.getLatitude(), f.getLongitude()); if (S.add(k)) { b.append(k).append('\n'); n++; } }
        java.util.ArrayList<double[]> rec = Tracker.rec;
        if (rec != null) for (double[] q : new java.util.ArrayList<double[]>(rec)) { long k = cell(q[1], q[2]); if (S.add(k)) { b.append(k).append('\n'); n++; } }
        if (n > 0) {
            append(c, b.toString());
            p.edit().putInt("exToday", p.getInt("exToday", 0) + n).putInt("exWeekN", p.getInt("exWeekN", 0) + n).apply();
        }
    }

    static int newToday(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getInt("exToday", 0); }
    static int newThisWeek(Context c) { SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE); return p.getLong("exWeek", 0) == Moments.weekStart() ? p.getInt("exWeekN", 0) : 0; }

    // ================================================================ the streets around
    static volatile HashSet<Long> streets; static volatile String streetsKey; static volatile boolean busy;

    /** the cells with streets or paths around a point (from the cache, or fetched on a worker thread); null meanwhile */
    static HashSet<Long> streets(final Context c, double lat, double lon) {
        final double la = Math.round(lat * 10) / 10.0, lo = Math.round(lon * 10) / 10.0;
        final String k = String.format(Locale.US, "%.1f_%.1f", la, lo);
        if (k.equals(streetsKey) && streets != null) return streets;
        if (busy) return null;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                File d = new File(c.getFilesDir(), "streets"); d.mkdirs();
                File f = new File(d, k + ".txt");
                HashSet<Long> S = new HashSet<Long>();
                if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 90 * 86400000L) {
                    String q = String.format(Locale.US, "[out:json][timeout:90];way[\"highway\"~\"^(primary|secondary|tertiary|unclassified|residential|living_street|pedestrian|footway|path|track|cycleway|steps)$\"](%.3f,%.3f,%.3f,%.3f);node(w);out skel qt;",
                            la - 0.05, lo - 0.09, la + 0.05, lo + 0.09);
                    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
                    h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setRequestProperty("Accept-Encoding", "gzip");
                    h.setConnectTimeout(10000); h.setReadTimeout(120000); h.setDoOutput(true);
                    h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
                    org.json.JSONArray el = new org.json.JSONObject(Sky.read(h)).getJSONArray("elements");
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < el.length(); i++) { org.json.JSONObject o = el.getJSONObject(i); long ck = cell(o.getDouble("lat"), o.getDouble("lon")); if (S.add(ck)) b.append(ck).append('\n'); }
                    java.io.FileOutputStream o = new java.io.FileOutputStream(f); o.write(b.toString().getBytes("UTF-8")); o.close();
                } else {
                    java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f)); String ln;
                    while ((ln = r.readLine()) != null) try { S.add(Long.parseLong(ln.trim())); } catch (NumberFormatException ignored) { }
                    r.close();
                }
                if (!S.isEmpty()) { streets = S; streetsKey = k; }
            } catch (Throwable ignored) { } finally { busy = false; }
        } }).start();
        return null;
    }

    /** {explored street cells, street cells} around you, or null while loading */
    static int[] share(Context c) {
        android.location.Location f = Places.fix;
        if (f == null) return null;
        HashSet<Long> St = streets(c, f.getLatitude(), f.getLongitude()), S = seen(c);
        if (St == null) return null;
        int n = 0; for (Long k : St) if (S.contains(k)) n++;
        return new int[]{n, St.size()};
    }
}

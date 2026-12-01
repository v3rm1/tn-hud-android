package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * A photo walk: a loop through the photographic places around you that you haven't been to.
 *
 *   spots   places people photograph: Wikimedia Commons' geotagged photos within 10 km (the 500 nearest), counted
 *           in ~150 m blocks, plus OpenStreetMap's viewpoints, castles, ruins, monuments, towers and waterfalls
 *           (Overpass); fetched once per area, kept 30 days in files/photo
 *   score   log(1 + photos) + 3 for a viewpoint + 1.5 for a sight, + 1.5 when the block is unexplored, - 2 when you
 *           were there this month
 *   loop    from where you are: greedily the best score per distance among spots 300 m apart, until about 2.5 km out
 *           (5 km round, as the crow flies); opened as walking directions in Google Maps with the spots as stops
 */
final class Photo {
    static final class Spot { String name; double lat, lon; float score; int photos; boolean view; }
    static volatile ArrayList<Spot> spots; static volatile String key; static volatile boolean busy;
    static volatile ArrayList<Spot> walk; static volatile float walkKm; static volatile long walkFor;

    static ArrayList<Spot> spots(final Context c) {
        android.location.Location f = Places.fix;
        if (f == null) return spots;
        final double la = Math.round(f.getLatitude() * 20) / 20.0, lo = Math.round(f.getLongitude() * 20) / 20.0;
        final String k = String.format(Locale.US, "%.2f_%.2f", la, lo);
        if (k.equals(key) && spots != null) return spots;
        if (busy) return spots;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                File d = new File(c.getFilesDir(), "photo"); d.mkdirs();
                File fc = new File(d, k + "_commons.json"), fo = new File(d, k + "_osm.json");
                String cm = cached(fc), os = cached(fo);
                if (cm == null) { cm = Sky.get(String.format(Locale.US, "https://commons.wikimedia.org/w/api.php?action=query&list=geosearch&gsnamespace=6&gsradius=10000&gslimit=500&format=json&gscoord=%.4f|%.4f", la, lo)); save(fc, cm); }
                if (os == null) {
                    String bb = String.format(Locale.US, "(%.3f,%.3f,%.3f,%.3f)", la - 0.06, lo - 0.09, la + 0.06, lo + 0.09);
                    String q = "[out:json][timeout:40];(node[\"tourism\"=\"viewpoint\"]" + bb + ";node[\"historic\"~\"^(castle|ruins|monument|memorial|city_gate|tower)$\"][\"name\"]" + bb
                            + ";node[\"waterway\"=\"waterfall\"]" + bb + ";node[\"man_made\"=\"tower\"][\"tourism\"]" + bb + ";);out 300;";
                    java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
                    h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(10000); h.setReadTimeout(60000); h.setDoOutput(true);
                    h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
                    os = Sky.read(h); save(fo, os);
                }
                HashMap<Long, Spot> by = new HashMap<Long, Spot>();
                org.json.JSONArray g = new org.json.JSONObject(cm).getJSONObject("query").getJSONArray("geosearch");
                for (int i = 0; i < g.length(); i++) {
                    org.json.JSONObject o = g.getJSONObject(i);
                    long ck = Explore.cell(o.getDouble("lat"), o.getDouble("lon"));
                    Spot s = by.get(ck);
                    if (s == null) { s = new Spot(); s.lat = o.getDouble("lat"); s.lon = o.getDouble("lon"); s.name = title(o.getString("title")); by.put(ck, s); }
                    s.photos++;
                }
                org.json.JSONArray el = new org.json.JSONObject(os).getJSONArray("elements");
                for (int i = 0; i < el.length(); i++) {
                    org.json.JSONObject o = el.getJSONObject(i), tg = o.optJSONObject("tags");
                    if (tg == null) continue;
                    long ck = Explore.cell(o.getDouble("lat"), o.getDouble("lon"));
                    Spot s = by.get(ck);
                    if (s == null) { s = new Spot(); s.lat = o.getDouble("lat"); s.lon = o.getDouble("lon"); by.put(ck, s); }
                    boolean view = "viewpoint".equals(tg.optString("tourism"));
                    s.view |= view;
                    String nm = tg.optString("name", "");
                    if (!nm.isEmpty()) s.name = nm; else if (view && (s.name == null || s.name.isEmpty())) s.name = "Viewpoint";
                    s.score += view ? 3 : 1.5f;
                }
                ArrayList<Spot> L = new ArrayList<Spot>();
                for (Spot s : by.values()) { s.score += (float) Math.log(1 + s.photos); if (s.name != null && !s.name.isEmpty() && s.score >= 1.5f) L.add(s); }
                spots = L; key = k; walkFor = 0;
            } catch (Throwable ignored) { } finally { busy = false; }
        } }).start();
        return spots;
    }

    static String cached(File f) throws Exception {
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 30 * 86400000L) return null;
        byte[] b = new byte[(int) f.length()]; java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
        return new String(b, "UTF-8");
    }

    static void save(File f, String s) throws Exception { java.io.FileOutputStream o = new java.io.FileOutputStream(f); o.write(s.getBytes("UTF-8")); o.close(); }

    /** "File:Heidelberg - Alte Brücke 2019 (3).jpg" -> "Heidelberg - Alte Brücke" */
    static String title(String t) {
        t = t.replaceFirst("^File:", "").replaceAll("\\.[A-Za-z]{3,4}$", "").replaceAll("[_]", " ")
                .replaceAll("\\(\\d+\\)", "").replaceAll("\\b(IMG|DSC|DSCF|P)\\s?\\d+", "").replaceAll("\\b\\d{4}([-.]\\d{2}){0,2}\\b", "").replaceAll("\\s+", " ").trim();
        return t.length() > 34 ? t.substring(0, 34).trim() : t;
    }

    /** the loop from here (recomputed after moving 300 m or every half hour) */
    static ArrayList<Spot> walk(Context c) {
        android.location.Location f = Places.fix;
        ArrayList<Spot> S = spots(c);
        if (f == null || S == null) return null;
        long now = System.currentTimeMillis();
        if (walk != null && now - walkFor < 30 * 60000L) return walk;
        java.util.HashSet<Long> seen = Explore.seen(c);
        double la = f.getLatitude(), lo = f.getLongitude(), budget = 2500;
        ArrayList<Spot> out = new ArrayList<Spot>(); float km = 0;
        double cx = la, cyy = lo;
        for (int step = 0; step < 6; step++) {
            Spot best = null; double bv = 0;
            for (Spot s : S) {
                if (out.contains(s)) continue;
                double d = Transit.metres(cx, cyy, s.lat, s.lon), home = Transit.metres(la, lo, s.lat, s.lon);
                if (d < 150 || home > budget) continue;
                boolean near = false; for (Spot o : out) if (Transit.metres(o.lat, o.lon, s.lat, s.lon) < 300) near = true;
                if (near) continue;
                float sc = s.score + (seen.contains(Explore.cell(s.lat, s.lon)) ? 0 : 1.5f);
                double v = sc / (d + 200);
                if (v > bv) { bv = v; best = s; }
            }
            if (best == null) break;
            double leg = Transit.metres(cx, cyy, best.lat, best.lon), back = Transit.metres(la, lo, best.lat, best.lon);
            if (km * 1000 + leg + back > 5000 && out.size() >= 3) break;
            out.add(best); km += leg / 1000f; cx = best.lat; cyy = best.lon;
        }
        if (!out.isEmpty()) km += Transit.metres(cx, cyy, la, lo) / 1000f;
        walk = out; walkKm = km * 1.3f; walkFor = now;                    // streets wind: about a third longer
        return out;
    }

    /** Google Maps walking directions: from here, through the spots, back here */
    static void open(Context c, ArrayList<Spot> W) {
        android.location.Location f = Places.fix;
        if (f == null || W == null || W.isEmpty()) return;
        StringBuilder wp = new StringBuilder();
        for (Spot s : W) { if (wp.length() > 0) wp.append('|'); wp.append(String.format(Locale.US, "%.6f,%.6f", s.lat, s.lon)); }
        String o = String.format(Locale.US, "%.6f,%.6f", f.getLatitude(), f.getLongitude());
        android.net.Uri u = android.net.Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=walking&origin=" + o + "&destination=" + o + "&waypoints=" + android.net.Uri.encode(wp.toString()));
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, u).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(new android.content.Intent(i).setPackage("com.google.android.apps.maps")); } catch (Throwable e) { try { c.startActivity(i); } catch (Throwable ignored) { } }
    }
}

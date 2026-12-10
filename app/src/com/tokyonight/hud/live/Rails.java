package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Rail, tram and subway lines and their stops for the terrain map's Transit style: one Overpass query per area (sidings
 * and yards left out), kept 30 days in files/rails as one compact line per way ("class;lat,lon,...") and one per stop
 * ("S;lat,lon;name"). Class 0 is main-line rail, class 1 tram, light rail, subway and narrow gauge.
 */
final class Rails {
    private Rails() { }

    static final class Way { int cls; float[] lat, lon; }
    static final class Stop { float lat, lon; String name; }
    static final class Net { final ArrayList<Way> ways = new ArrayList<Way>(); final ArrayList<Stop> stops = new ArrayList<Stop>(); }

    static final java.util.Map<String, Net> mem = new java.util.concurrent.ConcurrentHashMap<String, Net>();

    /** the network of an area (blocking: worker thread), from memory, the file cache or Overpass; empty when offline */
    static Net net(Context c, double lat0, double lat1, double lon0, double lon1) {
        String k = String.format(Locale.US, "%.2f_%.2f_%.2f_%.2f", lat0, lat1, lon0, lon1);
        Net n = mem.get(k);
        if (n != null) return n;
        String bb = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", lat0, lon0, lat1, lon1);
        String txt = Osm.cached(c, "rails", k + ".txt", "[out:json][timeout:40];(way[\"railway\"~\"^(rail|tram|light_rail|subway|narrow_gauge)$\"][\"service\"!~\".\"]" + bb
                + ";node[\"railway\"~\"^(tram_stop|station|halt|subway_entrance)$\"]" + bb + ";);out geom qt;", new Osm.Pack() { public String pack(org.json.JSONArray el) throws Exception {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                if ("node".equals(e.optString("type"))) {
                    String nm = tg == null ? "" : tg.optString("name", "").replace(';', ' ').replace('\n', ' ');
                    sb.append("S;").append(String.format(Locale.US, "%.5f,%.5f", e.getDouble("lat"), e.getDouble("lon"))).append(';').append(nm).append('\n');
                    continue;
                }
                org.json.JSONArray g = e.optJSONArray("geometry");
                if (g == null || g.length() < 2) continue;
                sb.append("rail".equals(tg == null ? "" : tg.optString("railway", "")) ? '0' : '1').append(';');
                for (int j = 0; j < g.length(); j++) {
                    org.json.JSONObject p = g.getJSONObject(j);
                    sb.append(j == 0 ? "" : ",").append(String.format(Locale.US, "%.5f,%.5f", p.getDouble("lat"), p.getDouble("lon")));
                }
                sb.append('\n');
            }
            return sb.toString();
        } });
        n = new Net();
        if (txt != null) for (String line : txt.split("\n")) {
            int semi = line.indexOf(';');
            if (semi < 1) continue;
            try {
                if (line.charAt(0) == 'S') {
                    String[] p = line.split(";", 3)[1].split(",");
                    Stop s = new Stop(); s.lat = Float.parseFloat(p[0]); s.lon = Float.parseFloat(p[1]);
                    String[] parts = line.split(";", 3); s.name = parts.length > 2 ? parts[2] : "";
                    n.stops.add(s);
                    continue;
                }
                String[] v = line.substring(semi + 1).split(",");
                Way w = new Way(); w.cls = line.charAt(0) == '0' ? 0 : 1; w.lat = new float[v.length / 2]; w.lon = new float[v.length / 2];
                for (int i = 0; i + 1 < v.length; i += 2) { w.lat[i / 2] = Float.parseFloat(v[i]); w.lon[i / 2] = Float.parseFloat(v[i + 1]); }
                n.ways.add(w);
            } catch (RuntimeException e) { /* a bad line is left out */ }
        }
        if (txt != null) { if (mem.size() > 2) mem.clear(); mem.put(k, n); }
        return n;
    }
}

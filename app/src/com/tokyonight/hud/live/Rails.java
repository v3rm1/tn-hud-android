package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Rail, tram and subway lines and their stops for the terrain map's Transit style: from Overpass (sidings and
 * yards left out), kept in squares (OsmGrid) in files/rails as one compact line per way ("class;lat,lon,...") and one per stop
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
        OsmGrid.Lines got = OsmGrid.lines(c, "rails", "", lat0, lat1, lon0, lon1, new OsmGrid.Query() { public String of(java.util.List<String> boxes) {
            return "[out:json][timeout:40];(" + OsmGrid.each("way[\"railway\"~\"^(rail|tram|light_rail|subway|narrow_gauge)$\"][\"service\"!~\".\"]", boxes)
                    + OsmGrid.each("node[\"railway\"~\"^(tram_stop|station|halt|subway_entrance)$\"]", boxes) + ");out tags geom qt;";
        } }, new Osm.Pack() { public String pack(org.json.JSONArray el) throws Exception {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                if ("node".equals(e.optString("type"))) {
                    String nm = tg == null ? "" : tg.optString("name", "").replace(';', ' ').replace('\n', ' ');
                    sb.append("S;").append(String.format(Locale.US, "%.5f,%.5f", e.getDouble("lat"), e.getDouble("lon"))).append(';').append(nm).append('\n');
                    continue;
                }
                String l = OsmGrid.line("rail".equals(tg == null ? "" : tg.optString("railway", "")) ? "0" : "1", e.optJSONArray("geometry"));
                if (l != null) sb.append(l).append('\n');
            }
            return sb.toString();
        } });
        n = new Net();
        for (String line : got.list) try {
            float[][] p = OsmGrid.points(line);
            if (line.charAt(0) == 'S') {
                String[] f = line.split(";", 3);
                Stop s = new Stop(); s.lat = p[0][0]; s.lon = p[1][0]; s.name = f.length > 2 ? f[2] : "";
                n.stops.add(s);
            } else {
                Way w = new Way(); w.cls = line.charAt(0) == '0' ? 0 : 1; w.lat = p[0]; w.lon = p[1];
                n.ways.add(w);
            }
        } catch (RuntimeException e) { /* a bad line is left out */ }
        if (got.complete) { if (mem.size() > 2) mem.clear(); mem.put(k, n); }
        return n;
    }
}

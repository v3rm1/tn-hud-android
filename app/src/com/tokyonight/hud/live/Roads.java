package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Roads for the terrain map: the streets of an area from OpenStreetMap (the Overpass API), kept in squares (OsmGrid) in
 * files/roads as one line per way ("class;lat,lon,lat,lon,..."), far smaller than Overpass's JSON.
 *
 *   tier 0   motorway to tertiary (6 dp of the map under 60 m: a whole region)
 *   tier 1   plus unclassified, residential and living streets (25 m or more: a city)
 *   tier 2   plus service roads and pedestrian streets (finer: a neighbourhood)
 *
 * class 0 is a main road (motorway to secondary), class 1 the rest.
 */
final class Roads {
    private Roads() { }

    static final class Way { int cls; float[] lat, lon; }
    static final java.util.Map<String, ArrayList<Way>> mem = new java.util.concurrent.ConcurrentHashMap<String, ArrayList<Way>>();

    static final String[] TIERS = {
            "motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link|secondary_link",
            "motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link|secondary_link|unclassified|residential|living_street",
            "motorway|trunk|primary|secondary|tertiary|motorway_link|trunk_link|primary_link|secondary_link|unclassified|residential|living_street|service|pedestrian"};

    /** the tier for a cell this many metres wide */
    static int tier(double cellM) { return cellM >= 60 ? 0 : cellM >= 25 ? 1 : 2; }

    /** the roads of an area at a tier (blocking: worker thread), from memory, the file cache or Overpass; empty when offline */
    static ArrayList<Way> ways(Context c, double lat0, double lat1, double lon0, double lon1, final int tier) {
        String k = String.format(Locale.US, "%.2f_%.2f_%.2f_%.2f_%d", lat0, lat1, lon0, lon1, tier);
        ArrayList<Way> L = mem.get(k);
        if (L != null) return L;
        OsmGrid.Lines got = OsmGrid.lines(c, "roads", String.valueOf(tier), lat0, lat1, lon0, lon1, new OsmGrid.Query() { public String of(java.util.List<String> boxes) {
            return "[out:json][timeout:40];(" + OsmGrid.each("way[\"highway\"~\"^(" + TIERS[tier] + ")$\"]", boxes) + ");out tags geom qt;";
        } }, new Osm.Pack() { public String pack(org.json.JSONArray el) throws Exception {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                boolean main = (tg == null ? "" : tg.optString("highway", "")).matches("motorway|trunk|primary|secondary|motorway_link|trunk_link|primary_link|secondary_link");
                String l = OsmGrid.line(main ? "0" : "1", e.optJSONArray("geometry"));
                if (l != null) sb.append(l).append('\n');
            }
            return sb.toString();
        } });
        L = new ArrayList<Way>();
        for (String line : got.list) try {
            float[][] p = OsmGrid.points(line);
            Way w = new Way(); w.cls = line.charAt(0) == '0' ? 0 : 1; w.lat = p[0]; w.lon = p[1];
            L.add(w);
        } catch (RuntimeException e) { /* a bad line is left out */ }
        if (got.complete) { if (mem.size() > 2) mem.clear(); mem.put(k, L); }
        return L;
    }
}

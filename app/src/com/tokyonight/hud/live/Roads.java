package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Roads for the terrain map: the streets of an area from OpenStreetMap (the Overpass API), fetched once per area and
 * kept 30 days in files/roads as one line per way ("class;lat,lon,lat,lon,..."), far smaller than Overpass's JSON.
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
    static ArrayList<Way> ways(Context c, double lat0, double lat1, double lon0, double lon1, int tier) {
        String k = String.format(Locale.US, "%.2f_%.2f_%.2f_%.2f_%d", lat0, lat1, lon0, lon1, tier);
        ArrayList<Way> L = mem.get(k);
        if (L != null) return L;
        String bb = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", lat0, lon0, lat1, lon1);
        String txt = Osm.cached(c, "roads", k + ".txt", "[out:json][timeout:40];way[\"highway\"~\"^(" + TIERS[tier] + ")$\"]" + bb + ";out geom qt;", new Osm.Pack() { public String pack(org.json.JSONArray el) throws Exception {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                org.json.JSONArray g = e.optJSONArray("geometry");
                if (g == null || g.length() < 2) continue;
                String hw = tg == null ? "" : tg.optString("highway", "");
                sb.append(hw.matches("motorway|trunk|primary|secondary|motorway_link|trunk_link|primary_link|secondary_link") ? '0' : '1').append(';');
                for (int j = 0; j < g.length(); j++) {
                    org.json.JSONObject p = g.getJSONObject(j);
                    sb.append(j == 0 ? "" : ",").append(String.format(Locale.US, "%.5f,%.5f", p.getDouble("lat"), p.getDouble("lon")));
                }
                sb.append('\n');
            }
            return sb.toString();
        } });
        L = new ArrayList<Way>();
        if (txt != null) for (String line : txt.split("\n")) {
            int semi = line.indexOf(';');
            if (semi < 1) continue;
            String[] v = line.substring(semi + 1).split(",");
            Way w = new Way(); w.cls = line.charAt(0) == '0' ? 0 : 1; w.lat = new float[v.length / 2]; w.lon = new float[v.length / 2];
            try { for (int i = 0; i + 1 < v.length; i += 2) { w.lat[i / 2] = Float.parseFloat(v[i]); w.lon[i / 2] = Float.parseFloat(v[i + 1]); } } catch (NumberFormatException e) { continue; }
            L.add(w);
        }
        if (txt != null) { if (mem.size() > 2) mem.clear(); mem.put(k, L); }
        return L;
    }
}

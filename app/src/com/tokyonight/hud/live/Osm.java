package com.tokyonight.hud.live;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OpenStreetMap's Overpass API, in one place: the query POSTed (no URL length limit), gzip accepted (the public server sends plain text all the same), and the read
 * timeout taken from the query's own [timeout:N] plus 15 s, so a 60-second query isn't cut off at 20. Worker threads
 * only. Callers keep their own caches; the queries carry coordinates rounded as each feature documents.
 */
final class Osm {
    private Osm() { }
    static final String URL = "https://overpass-api.de/api/interpreter";
    static final Pattern TIMEOUT = Pattern.compile("\\[timeout:(\\d+)\\]");

    /** seconds the server may take, from the query (25, Overpass's default, when it doesn't say) */
    static int timeout(String q) {
        Matcher m = TIMEOUT.matcher(q);
        return m.find() ? Integer.parseInt(m.group(1)) : 25;
    }

    /** an Overpass answer's elements as the lines kept on disk */
    interface Pack { String pack(org.json.JSONArray elements) throws Exception; }

    /** the response body (JSON when the query asks [out:json]) */
    static String query(String q) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(URL).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setRequestProperty("Accept-Encoding", "gzip");
        h.setConnectTimeout(15000); h.setReadTimeout((timeout(q) + 15) * 1000); h.setDoOutput(true);
        try {
            h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
            if (h.getResponseCode() != 200) throw new java.io.IOException("Overpass HTTP " + h.getResponseCode());
            return Sky.read(h);
        } finally { h.disconnect(); }
    }

    /** the query's elements (empty when there are none) */
    static org.json.JSONArray elements(String q) throws Exception {
        org.json.JSONObject o = new org.json.JSONObject(query(q));
        if (o.optString("remark").contains("error")) throw new java.io.IOException("Overpass: " + o.optString("remark"));   // out of time or memory: what came is a part
        org.json.JSONArray el = o.optJSONArray("elements");
        return el != null ? el : new org.json.JSONArray();
    }

    /** a node's position, or a way's or relation's centre (out center); NaN when it has neither */
    static double lat(org.json.JSONObject e) { org.json.JSONObject c = e.optJSONObject("center"); return c != null ? c.optDouble("lat") : e.optDouble("lat"); }
    static double lon(org.json.JSONObject e) { org.json.JSONObject c = e.optJSONObject("center"); return c != null ? c.optDouble("lon") : e.optDouble("lon"); }
}

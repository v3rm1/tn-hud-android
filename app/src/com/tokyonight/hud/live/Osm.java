package com.tokyonight.hud.live;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OpenStreetMap's Overpass API, in one place: the query POSTed (no URL length limit), gzip accepted, and the read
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

    /** how an Overpass answer's elements are kept on disk (null: the answer as it came) */
    interface Pack { String pack(org.json.JSONArray elements) throws Exception; }

    private static final java.util.Set<String> loading = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /** an area's answer, kept 30 days in files/dir/name: read from the file, else fetched (one fetch at a time per file) and
     *  written; null when it can't be had (offline, or another thread is fetching it). Worker threads only. */
    static String cached(android.content.Context c, String dir, String name, String query, Pack pack) {
        java.io.File d = new java.io.File(c.getFilesDir(), dir); d.mkdirs();
        java.io.File f = new java.io.File(d, name);
        try {
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < 30 * 86400000L) return Disk.text(f);
            String key = dir + "/" + name;
            if (!loading.add(key)) return null;
            try {
                String txt = pack != null ? pack.pack(elements(query)) : query(query);
                Disk.write(f, txt);
                return txt;
            } finally { loading.remove(key); }
        } catch (Throwable ignored) { return null; }
    }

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
        org.json.JSONArray el = new org.json.JSONObject(query(q)).optJSONArray("elements");
        return el != null ? el : new org.json.JSONArray();
    }

    /** a node's position, or a way's or relation's centre (out center); NaN when it has neither */
    static double lat(org.json.JSONObject e) { org.json.JSONObject c = e.optJSONObject("center"); return c != null ? c.optDouble("lat") : e.optDouble("lat"); }
    static double lon(org.json.JSONObject e) { org.json.JSONObject c = e.optJSONObject("center"); return c != null ? c.optDouble("lon") : e.optDouble("lon"); }
}

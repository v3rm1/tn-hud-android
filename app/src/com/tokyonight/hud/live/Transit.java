package com.tokyonight.hud.live;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Departures from the stop you are standing at, for the situational lock screen (TRANSIT). Entur's open journey
 * planner (all public transport in Norway, no key; the API asks for a client name): the nearest stop place within
 * 120 m of the phone's last fix, and its next departures in real time. Asked at most once a minute while the lock
 * screen shows it, one small query (a few KB).
 */
final class Transit {
    static final String URL = "https://api.entur.io/journey-planner/v3/graphql";

    static final class Dep { String line, dest, mode; long at; boolean live; }

    static volatile String stop;                                  // the stop's name, or null when none is near
    static volatile double stopM;                                 // how far it is, metres
    static volatile ArrayList<Dep> deps = new ArrayList<Dep>();
    static volatile long fetchedAt, triedAt;
    static volatile double atLat = Double.NaN, atLon = Double.NaN;
    static volatile boolean busy;

    /** a stop near this fix, from the last query (asks again when the phone moved 60 m or a minute passed) */
    static boolean near(double lat, double lon) {
        if (Double.isNaN(lat)) return false;
        long now = System.currentTimeMillis();
        boolean moved = Double.isNaN(atLat) || metres(lat, lon, atLat, atLon) > 60;
        if (!busy && now - triedAt > (moved ? 20000 : 60000)) fetch(lat, lon);
        return stop != null && !moved && now - fetchedAt < 5 * 60000L;
    }

    static double metres(double a1, double o1, double a2, double o2) {
        double dl = Math.toRadians(a2 - a1), dn = Math.toRadians(o2 - o1);
        double a = Math.sin(dl / 2) * Math.sin(dl / 2) + Math.cos(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2)) * Math.sin(dn / 2) * Math.sin(dn / 2);
        return 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    static void fetch(final double lat, final double lon) {
        busy = true; triedAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try {
                String q = "{ nearest(latitude: " + lat + ", longitude: " + lon + ", maximumDistance: 120, maximumResults: 1, filterByPlaceTypes: [stopPlace]) "
                        + "{ edges { node { distance place { ... on StopPlace { name estimatedCalls(numberOfDepartures: 6, timeRange: 7200) "
                        + "{ expectedDepartureTime realtime destinationDisplay { frontText } serviceJourney { line { publicCode transportMode } } } } } } } } }";
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(URL).openConnection();
                h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(10000); h.setReadTimeout(15000);
                h.setRequestProperty("Content-Type", "application/json");
                h.setRequestProperty("ET-Client-Name", "tnhud-lockscreen");
                java.io.OutputStream out = h.getOutputStream();
                out.write(new JSONObject().put("query", q).toString().getBytes("UTF-8")); out.close();
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
                StringBuilder b = new StringBuilder(); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close();
                JSONArray edges = new JSONObject(b.toString()).getJSONObject("data").getJSONObject("nearest").getJSONArray("edges");
                atLat = lat; atLon = lon; fetchedAt = System.currentTimeMillis();
                if (edges.length() == 0) { stop = null; deps = new ArrayList<Dep>(); return; }
                JSONObject node = edges.getJSONObject(0).getJSONObject("node"), place = node.getJSONObject("place");
                ArrayList<Dep> L = new ArrayList<Dep>();
                JSONArray calls = place.optJSONArray("estimatedCalls");
                for (int i = 0; calls != null && i < calls.length(); i++) {
                    JSONObject c = calls.getJSONObject(i);
                    Dep d = new Dep();
                    d.at = iso(c.optString("expectedDepartureTime"));
                    d.live = c.optBoolean("realtime");
                    d.dest = c.optJSONObject("destinationDisplay") == null ? "" : c.getJSONObject("destinationDisplay").optString("frontText");
                    JSONObject line = c.optJSONObject("serviceJourney") == null ? null : c.getJSONObject("serviceJourney").optJSONObject("line");
                    d.line = line == null ? "" : line.optString("publicCode");
                    d.mode = line == null ? "" : line.optString("transportMode").toUpperCase(Locale.ROOT);
                    if (d.at > 0) L.add(d);
                }
                stop = place.optString("name"); stopM = node.optDouble("distance"); deps = L;
                MetroLock.kickNow();
            } catch (Throwable ignored) {
            } finally { busy = false; }
        } }).start();
    }

    /** "2026-11-30T16:42:00+01:00" to ms */
    static long iso(String s) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            return f.parse(s).getTime();
        } catch (Throwable e) { return 0; }
    }

    /** "now", "4 min", "16:42" */
    static String until(long at, boolean h24) {
        long m = (at - System.currentTimeMillis()) / 60000;
        if (m <= 0) return "now";
        if (m < 15) return m + " min";
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(at);
        return String.format(Locale.US, "%02d:%02d", k.get(java.util.Calendar.HOUR_OF_DAY), k.get(java.util.Calendar.MINUTE));
    }
}

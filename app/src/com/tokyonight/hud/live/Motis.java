package com.tokyonight.hud.live;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Departures and connections wherever there is open timetable data: Transitous (transitous.org), the community's journey planner, with no
 * key. Poland and most of Europe are in it, much of it with live times. Used where neither Entur nor EFA answers for the place (Transit).
 * A question carries the position rounded to about 100 m and TN-HUD's name, nothing else. board() and trips() ask; the two reading an
 * answer take it as text (checked against kept answers).
 */
final class Motis {
    private Motis() { }
    static final String API = "https://api.transitous.org/api/v1/", AGENT = "tn-hud-android/1.0";
    private static final int MOST = 8;

    private static String get(String path) throws IOException {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(API + path).openConnection();
        h.setRequestProperty("User-Agent", AGENT);
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        try { return Sky.read(h); } catch (IOException e) { throw e; } catch (Exception e) { throw new IOException(e); }
    }

    private static String stopId; private static double stopLat = Double.NaN, stopLon, stopM; private static String stopName;

    /** the nearest stop within maxM and its next departures: {name, metres, departures, id}, or null when there is none. Blocking */
    static synchronized Object[] board(double lat, double lon, int maxM) throws IOException, JSONException {
        if (stopId == null || Double.isNaN(stopLat) || Transit.metres(lat, lon, stopLat, stopLon) > 60 || stopM > maxM) {
            double la = Math.round(lat * 1000) / 1000.0, lo = Math.round(lon * 1000) / 1000.0, a = (maxM + 100) / 111320.0, b = a / Math.max(0.2, Math.cos(Math.toRadians(la)));
            Object[] n = nearest(get(String.format(Locale.US, "map/stops?min=%.4f,%.4f&max=%.4f,%.4f", la - a, lo - b, la + a, lo + b)), lat, lon);
            stopLat = lat;
            stopLon = lon;
            stopId = n == null || (Double) n[2] > maxM ? null : (String) n[0];
            if (stopId == null) return null;
            stopName = (String) n[1];
            stopM = (Double) n[2];
        }
        return new Object[]{stopName, stopM, departures(get("stoptimes?stopId=" + enc(stopId) + "&radius=120&n=" + MOST)), stopId};
    }
    private static String enc(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8"); } catch (java.io.UnsupportedEncodingException never) { return s; } }

    /** {id, name, metres} of the closest stop in an answer, or null */
    static Object[] nearest(String json, double lat, double lon) throws JSONException {
        JSONArray L = new JSONArray(json); Object[] best = null;
        for (int i = 0; i < L.length(); i++) {
            JSONObject s = L.getJSONObject(i); double m = Transit.metres(lat, lon, s.optDouble("lat"), s.optDouble("lon"));
            if (best == null || m < (Double) best[2]) best = new Object[]{s.optString("stopId"), s.optString("name"), m};
        }
        return best;
    }

    /** the departures in an answer, in order, without the cancelled and those that only end here */
    static ArrayList<Transit.Dep> departures(String json) throws JSONException {
        ArrayList<Transit.Dep> R = new ArrayList<Transit.Dep>(); JSONArray L = new JSONObject(json).optJSONArray("stopTimes");
        for (int i = 0; L != null && i < L.length() && R.size() < MOST; i++) {
            JSONObject s = L.getJSONObject(i), p = s.optJSONObject("place");
            if (p == null || s.optBoolean("cancelled") || p.optString("departure").isEmpty()) continue;
            R.add(dep(s, p.optString("departure"), p.optString("scheduledDeparture")));
        }
        return R;
    }

    private static Transit.Dep dep(JSONObject s, String at, String planned) {
        Transit.Dep d = new Transit.Dep();
        d.at = Transit.iso(at);
        d.live = s.optBoolean("realTime");
        if (d.live && !planned.isEmpty()) d.delay = (int) Math.max(0, (d.at - Transit.iso(planned)) / 60000);
        d.line = line(s.optString("routeShortName", s.optString("displayName")));
        d.dest = s.optString("headsign");
        d.mode = s.optString("mode");
        return d;
    }
    /** "RNV 6" is line 6: the company in front isn't said at the stop; "ICE 9552" and "M1" stay */
    static String line(String s) { return s.matches("(?:RNV|VRN|KVV|BVG|MVG) .+") ? s.substring(s.indexOf(' ') + 1) : s; }

    /** a stop or place by its name, the closer to here the better: {lat, lon, name}, or null */
    static Object[] named(String name, double lat, double lon) throws IOException, JSONException {
        String near = Double.isNaN(lat) ? "" : String.format(Locale.US, "&place=%.2f,%.2f&placeBias=2", lat, lon);
        JSONArray L = new JSONArray(get("geocode?type=STOP&text=" + enc(name) + near));
        return L.length() == 0 ? null : new Object[]{L.getJSONObject(0).optDouble("lat"), L.getJSONObject(0).optDouble("lon"), L.getJSONObject(0).optString("name")};
    }

    /** the next connections from a stop to a position ("lat,lon"). Blocking */
    static ArrayList<Transit.Dep> trips(String fromId, String to) throws IOException, JSONException { return connections(get("plan?fromPlace=" + enc(fromId) + "&toPlace=" + enc(to) + "&numItineraries=5")); }

    static ArrayList<Transit.Dep> connections(String json) throws JSONException {
        ArrayList<Transit.Dep> R = new ArrayList<Transit.Dep>(); JSONArray L = new JSONObject(json).optJSONArray("itineraries");
        for (int i = 0; L != null && i < L.length(); i++) {
            JSONObject t = L.getJSONObject(i); JSONArray legs = t.optJSONArray("legs"); Transit.Dep d = null; int rides = 0;
            for (int j = 0; legs != null && j < legs.length(); j++) {
                JSONObject g = legs.getJSONObject(j);
                if (g.optString("mode").equals("WALK")) continue;
                if (rides++ == 0) d = dep(g, g.optString("startTime"), g.optString("scheduledStartTime"));
            }
            if (d == null || d.at <= 0) continue;
            d.arr = Transit.iso(t.optString("endTime"));
            d.changes = rides - 1;
            R.add(d);
        }
        return R;
    }
}

package com.tokyonight.hud.live;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Where you are going, for the departures: the stops' next connections to there, with arrival times, instead of every line
 * from the stop. The destination is what you set (Settings: "Transit destination": home, work or a stop's name), else guessed
 * from your plans and the time: an event with a place in the next three hours, else a weekday morning, away from work: work; the
 * afternoon or evening: home, the nearest one of them, and only within 100 km. It is turned into the planner's own stop (Entur, EFA
 * or Transitous, as Transit chooses) and asked as a trip. autoDest() and arrive()
 * are pure.
 */
final class TransitDest {
    private TransitDest() { }

    /** "work", "home" or null: from the hour, the weekday and where the phone is ("home", "work" or null) */
    static String autoDest(int hour, boolean weekday, String at) {
        if ("home".equals(at)) return weekday && hour >= 5 && hour < 13 ? "work" : null;
        if ("work".equals(at)) return hour >= 12 ? "home" : null;
        if (weekday && hour >= 4 && hour < 12) return "work";
        return hour >= 12 || !weekday ? "home" : null;
    }

    /** "to WORK 08:41", the arrival of a connection, or "" when none is known */
    static String arrive(String label, long arr, int changes) {
        if (arr <= 0) return "";
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(arr);
        return (label == null || label.isEmpty() ? "arr " : label.toUpperCase(Locale.ROOT) + " ") + String.format(Locale.US, "%02d:%02d", k.get(java.util.Calendar.HOUR_OF_DAY), k.get(java.util.Calendar.MINUTE)) + (changes > 0 ? " \u00b7 " + changes + "\u00d7" : "");
    }

    /** a resolved destination: the planner's stop id and name, and a label for display */
    static final class Dest { String id, name, label; double lat = Double.NaN, lon = Double.NaN; }

    private static final HashMap<String, Dest> cache = new HashMap<String, Dest>();

    /** what the user chose, or the guess; "" when none */
    static String wanted(Context c) {
        String set = Prefs.of(c).getString("trDest", "").trim();
        if (set.equalsIgnoreCase("off")) return "";
        if (!set.isEmpty()) return set;
        java.util.Calendar k = java.util.Calendar.getInstance();
        int w = k.get(java.util.Calendar.DAY_OF_WEEK);
        long now = System.currentTimeMillis(); HomeData.Item e = Adapt.next(c, now); double[] at = e == null || e.at - now > 3 * 3600000L ? null : Moments.geocode(c, e.loc);
        if (at != null && within(at)) { plan = at; planned = e.title; return PLAN; }
        String to = Forecast.chosen();
        if (to != null && !to.equals(Places.nowAt) && (to.equals("home") || to.equals("work")) && within(Places.near(c, to, Places.fix))) return to;      // the evening you count on (Ghosts)
        String d = autoDest(k.get(java.util.Calendar.HOUR_OF_DAY), w != java.util.Calendar.SATURDAY && w != java.util.Calendar.SUNDAY, Places.nowAt);
        return d == null || !within(Places.near(c, d, Places.fix)) ? "" : d;                       // from another country nobody rides home
    }

    private static final String PLAN = "@plan"; private static volatile double[] plan; private static volatile String planned = "";
    private static boolean within(double[] p) { android.location.Location f = Places.fix; return p != null && f != null && Places.metres(p[0], p[1], f.getLatitude(), f.getLongitude()) < 100000; }

    /** the planner's stop for what was wanted; null when it can't be told (blocking: network) */
    static Dest resolve(Context c, String want, int provider) {
        if (want == null || want.isEmpty() || provider == Transit.NONE) return null;
        String key = provider + "|" + want.toLowerCase(Locale.ROOT);
        double[] pl = want.equalsIgnoreCase("home") || want.equalsIgnoreCase("work") ? Places.near(c, want.toLowerCase(Locale.ROOT), Places.fix) : want.equals(PLAN) ? plan : null;
        if (pl != null) key += "|" + String.format(Locale.US, "%.3f,%.3f", pl[0], pl[1]);
        synchronized (cache) { Dest d = cache.get(key); if (d != null) return d.id == null ? null : d; }
        Dest d = null;
        try {
            if (pl != null) d = provider == Transit.ENTUR ? enturNear(pl[0], pl[1]) : provider == Transit.ANY ? any(pl[0], pl[1], want) : efaNear(pl[0], pl[1]);
            else if (provider == Transit.ANY) { Object[] n = Motis.named(want, Transit.atLat, Transit.atLon); d = n == null ? null : any((Double) n[0], (Double) n[1], (String) n[2]); }
            else d = provider == Transit.ENTUR ? enturName(want) : efaName(want);
        } catch (java.io.IOException offline) { return null; } catch (Exception e) { Incidents.fail(c, "a destination's stop", e); }
        if (d == null) { if (pl == null) synchronized (cache) { cache.put(key, new Dest()); } return null; }          // a name nothing answers to is not asked again (a place without a fix is)
        d.label = want.toLowerCase(Locale.ROOT).equals("home") || want.toLowerCase(Locale.ROOT).equals("work") ? want : want.equals(PLAN) ? planned : d.name;
        synchronized (cache) { cache.put(key, d); }
        return d;
    }

    /** Transitous takes a position for a destination and finds the stops round it */
    private static Dest any(double lat, double lon, String name) { Dest d = new Dest(); d.id = String.format(Locale.US, "%.4f,%.4f", lat, lon); d.name = name; d.lat = lat; d.lon = lon; return d; }

    static Dest enturNear(double lat, double lon) throws Exception {
        Object[] r = Transit.entur(lat, lon, 800);
        if (r == null) return null;
        Dest d = new Dest(); d.id = (String) r[3]; d.name = (String) r[0]; d.lat = lat; d.lon = lon;
        return d.id == null || d.id.isEmpty() ? null : d;
    }

    static Dest enturName(String name) throws Exception {
        String u = "https://api.entur.io/geocoder/v1/autocomplete?size=1&layers=venue&text=" + java.net.URLEncoder.encode(name, "UTF-8");
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(15000); h.setRequestProperty("ET-Client-Name", "tnhud-lockscreen");
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder b = new StringBuilder(); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close();
        JSONArray f = new JSONObject(b.toString()).optJSONArray("features");
        if (f == null || f.length() == 0) return null;
        JSONObject p = f.getJSONObject(0).getJSONObject("properties");
        String id = p.optString("id");
        if (!id.startsWith("NSR:StopPlace:")) return null;
        Dest d = new Dest(); d.id = id; d.name = p.optString("name");
        return d;
    }

    static Dest efaNear(double lat, double lon) throws Exception {
        String coord = String.format(Locale.US, "%.3f:%.3f:WGS84%%5Bdd.ddddd%%5D", lon, lat);
        JSONObject a = Transit.getJson(Transit.EFA + "&type_dm=coord&limit=1&coordOutputFormat=WGS84%5Bdd.ddddd%5D&name_dm=" + coord);
        JSONArray locs = a.optJSONArray("locations");
        JSONArray st = locs == null || locs.length() == 0 ? null : locs.getJSONObject(0).optJSONArray("assignedStops");
        if (st == null || st.length() == 0 || st.getJSONObject(0).optDouble("distance", 9999) > 800) return null;
        Dest d = new Dest(); d.id = st.getJSONObject(0).optString("id"); d.name = st.getJSONObject(0).optString("name"); d.lat = lat; d.lon = lon;
        return d;
    }

    static Dest efaName(String name) throws Exception {
        JSONObject a = Transit.getJson("https://www.efa-bw.de/nvbw/XML_STOPFINDER_REQUEST?outputFormat=rapidJSON&type_sf=any&anyObjFilter_sf=2&name_sf=" + java.net.URLEncoder.encode(name, "UTF-8"));
        JSONArray L = a.optJSONArray("locations");
        if (L == null || L.length() == 0) return null;
        JSONObject l = L.getJSONObject(0);
        if (!"stop".equals(l.optString("type"))) return null;
        Dest d = new Dest(); d.id = l.optString("id"); d.name = l.optString("name");
        return d;
    }

    /** the next connections from the stop to the destination, with arrivals; empty when there are none or the planner didn't answer */
    static ArrayList<Transit.Dep> trips(int provider, String fromId, Dest to) {
        ArrayList<Transit.Dep> out = new ArrayList<Transit.Dep>();
        if (fromId == null || to == null || to.id == null || fromId.equals(to.id)) return out;
        try { return provider == Transit.ENTUR ? enturTrips(fromId, to.id) : provider == Transit.ANY ? Motis.trips(fromId, to.id) : efaTrips(fromId, to.id); } catch (Throwable ignored) { return out; }
    }

    static ArrayList<Transit.Dep> enturTrips(String from, String to) throws Exception {
        String q = "{ trip(from:{place:\"" + from + "\"}, to:{place:\"" + to + "\"}, numTripPatterns: 5) { tripPatterns { expectedEndTime legs { mode line { publicCode } "
                + "fromEstimatedCall { realtime aimedDepartureTime expectedDepartureTime destinationDisplay { frontText } } } } } }";
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(Transit.URL).openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(10000); h.setReadTimeout(15000);
        h.setRequestProperty("Content-Type", "application/json"); h.setRequestProperty("ET-Client-Name", "tnhud-lockscreen");
        java.io.OutputStream o = h.getOutputStream(); o.write(new JSONObject().put("query", q).toString().getBytes("UTF-8")); o.close();
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder b = new StringBuilder(); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close();
        JSONArray tp = new JSONObject(b.toString()).getJSONObject("data").getJSONObject("trip").getJSONArray("tripPatterns");
        ArrayList<Transit.Dep> L = new ArrayList<Transit.Dep>();
        for (int i = 0; i < tp.length(); i++) {
            JSONObject t = tp.getJSONObject(i); JSONArray legs = t.getJSONArray("legs");
            Transit.Dep d = null; int rides = 0;
            for (int j = 0; j < legs.length(); j++) {
                JSONObject lg = legs.getJSONObject(j);
                if ("foot".equals(lg.optString("mode"))) continue;
                rides++;
                if (d != null) continue;
                JSONObject ec = lg.optJSONObject("fromEstimatedCall");
                if (ec == null) continue;
                d = new Transit.Dep();
                d.at = Transit.iso(ec.optString("expectedDepartureTime"));
                if (ec.has("aimedDepartureTime")) d.delay = (int) Math.max(0, (d.at - Transit.iso(ec.optString("aimedDepartureTime"))) / 60000);
                d.live = ec.optBoolean("realtime");
                d.dest = ec.optJSONObject("destinationDisplay") == null ? "" : ec.getJSONObject("destinationDisplay").optString("frontText");
                JSONObject line = lg.optJSONObject("line");
                d.line = line == null ? "" : line.optString("publicCode");
                d.mode = lg.optString("mode").toUpperCase(Locale.ROOT);
            }
            if (d == null || d.at <= 0) continue;
            d.arr = Transit.iso(t.optString("expectedEndTime")); d.changes = Math.max(0, rides - 1);
            L.add(d);
        }
        return L;
    }

    static ArrayList<Transit.Dep> efaTrips(String from, String to) throws Exception {
        JSONObject a = Transit.getJson("https://www.efa-bw.de/nvbw/XML_TRIP_REQUEST2?outputFormat=rapidJSON&useRealtime=1&calcNumberOfTrips=5&type_origin=stopID&name_origin="
                + java.net.URLEncoder.encode(from, "UTF-8") + "&type_destination=stopID&name_destination=" + java.net.URLEncoder.encode(to, "UTF-8"));
        JSONArray J = a.optJSONArray("journeys");
        ArrayList<Transit.Dep> L = new ArrayList<Transit.Dep>();
        for (int i = 0; J != null && i < J.length(); i++) {
            JSONArray legs = J.getJSONObject(i).optJSONArray("legs");
            if (legs == null || legs.length() == 0) continue;
            Transit.Dep d = null; int rides = 0;
            for (int j = 0; j < legs.length(); j++) {
                JSONObject lg = legs.getJSONObject(j), t = lg.optJSONObject("transportation");
                if (t == null || t.optJSONObject("product") == null || t.getJSONObject("product").optInt("class", 99) >= 99) continue;      // walking has class 99/100
                rides++;
                if (d != null) continue;
                JSONObject o = lg.optJSONObject("origin");
                if (o == null) continue;
                String est = o.optString("departureTimeEstimated", ""), pl = o.optString("departureTimePlanned", "");
                d = new Transit.Dep();
                d.at = Transit.iso(est.isEmpty() ? pl : est);
                if (!est.isEmpty()) d.delay = (int) Math.max(0, (d.at - Transit.iso(pl)) / 60000);
                d.live = !est.isEmpty();
                d.line = t.optString("number", t.optString("disassembledName", ""));
                d.dest = t.optJSONObject("destination") == null ? "" : t.getJSONObject("destination").optString("name");
                d.mode = t.getJSONObject("product").optString("name").toUpperCase(Locale.GERMANY);
            }
            if (d == null || d.at <= 0) continue;
            JSONObject last = legs.getJSONObject(legs.length() - 1).optJSONObject("destination");
            if (last != null) { String ae = last.optString("arrivalTimeEstimated", ""); d.arr = Transit.iso(ae.isEmpty() ? last.optString("arrivalTimePlanned") : ae); }
            d.changes = Math.max(0, rides - 1);
            L.add(d);
        }
        java.util.Collections.sort(L, new java.util.Comparator<Transit.Dep>() { public int compare(Transit.Dep x, Transit.Dep y) { return Long.compare(x.at, y.at); } });
        return L;
    }
}

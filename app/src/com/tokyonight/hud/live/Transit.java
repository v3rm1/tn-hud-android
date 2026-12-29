package com.tokyonight.hud.live;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Departures from the nearest stop: the stop within 500 m of the phone's last fix and its next departures in real time,
 * for the start screen's departures tile and, within 120 m, the situational lock screen (TRANSIT). Three open journey planners, no keys, chosen by
 * where the phone is:
 *   Norway   Entur (all public transport in Norway; the API asks for a client name), one GraphQL query
 *   Germany  EFA of NVBW / bwegt (Baden-Württemberg and its neighbours), a stop query by coordinate, then its departures
 *   elsewhere Transitous (Motis), which knows Poland and most of Europe; also where the other two have no stop near
 * Asked at most once a minute while the lock screen shows it, a few KB each time.
 */
final class Transit {
    static final String URL = "https://api.entur.io/journey-planner/v3/graphql";

    static final class Dep { String line, dest, mode; long at; boolean live; int delay; long arr; int changes; }   // delay: minutes late (realtime); arr, changes: arrival at the destination and the changes on the way (a connection found for a destination, else 0)

    static volatile String stop;                                  // the stop's name, or null when none is near
    static volatile double stopM;                                 // how far it is, metres
    static volatile ArrayList<Dep> deps = new ArrayList<Dep>();
    static volatile long fetchedAt, triedAt;
    static volatile double atLat = Double.NaN, atLon = Double.NaN;
    static volatile boolean busy;
    static volatile String destLabel;                             // "home", "work" or a stop: the departures are connections to there (TransitDest), else null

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

    /** which planner covers this fix: Entur in Norway, NVBW's EFA in Germany (best in Baden-Württemberg), Transitous elsewhere */
    static final int NONE = 0, ENTUR = 1, EFA_BW = 2, ANY = 3;

    static int provider(double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon)) return NONE;
        if (lat > 57.8 && lat < 71.4 && lon > 4.4 && lon < 31.3 && !(lat < 59.0 && lon > 11.9) && !(lat < 61.5 && lon > 12.6)) return ENTUR;   // mainland Norway, not Sweden
        if (lat > 47.2 && lat < 55.1 && lon > 5.8 && lon < 15.1) return EFA_BW;   // Germany (EFA answers everywhere, but its stops are BW's and around)
        return ANY;
    }

    static void fetch(final double lat, final double lon) {
        int pv = provider(lat, lon);
        triedAt = System.currentTimeMillis();
        if (pv == NONE) { atLat = lat; atLon = lon; fetchedAt = triedAt; stop = null; deps = new ArrayList<Dep>(); return; }
        busy = true;
        if (pv == EFA_BW) { fetchEfa(lat, lon); return; }
        if (pv == ANY) { Bg.thread(new Runnable() { public void run() { fetchAny(lat, lon); } }).start(); return; }
        Bg.thread(new Runnable() { public void run() {
            try {
                Object[] r = entur(lat, lon);
                atLat = lat; atLon = lon; fetchedAt = System.currentTimeMillis();
                if (r == null) { fetchAny(lat, lon); return; }
                @SuppressWarnings("unchecked") ArrayList<Dep> L = (ArrayList<Dep>) r[2];
                L = catchable(toward(ENTUR, (String) r[3], L), (Double) r[1]);
                stop = (String) r[0]; stopM = (Double) r[1]; deps = L;
                Commute.atStop(Devices.app, stop, stopM, lat, lon);     // soon after leaving home: the usual stop
                MetroLock.kickNow();
            } catch (java.io.IOException offline) { return;      // the stop shown before stays
            } catch (Throwable t) { Incidents.fail(Devices.app, "departures", t);
            } finally { busy = false; }
        } }).start();
    }

    /** the same from Transitous, anywhere (Motis); on a worker thread */
    static void fetchAny(double lat, double lon) {
        try {
            Object[] r = Motis.board(lat, lon, 500);
            atLat = lat; atLon = lon; fetchedAt = System.currentTimeMillis();
            if (r == null) { stop = null; deps = new ArrayList<Dep>(); return; }
            @SuppressWarnings("unchecked") ArrayList<Dep> L = (ArrayList<Dep>) r[2];
            L = catchable(toward(ANY, (String) r[3], L), (Double) r[1]);
            stop = (String) r[0]; stopM = (Double) r[1]; deps = L;
            Commute.atStop(Devices.app, stop, stopM, lat, lon);
            MetroLock.kickNow();
        } catch (java.io.IOException offline) { return;          // the stop shown before stays
        } catch (Throwable t) { Incidents.fail(Devices.app, "departures", t);
        } finally { busy = false; }
    }

    /** a stop's board by whoever knows the place: {name, metres, departures, id}, or null. Blocking */
    static Object[] board(double lat, double lon) throws Exception { Object[] r = provider(lat, lon) == ENTUR ? entur(lat, lon) : null; return r != null ? r : Motis.board(lat, lon, 500); }

    /** Entur's nearest stop (500 m) to a point, rounded to ~100 m: {name, metres, departures}, or null when none */
    static Object[] entur(double lat, double lon) throws Exception { return entur(lat, lon, 500); }

    /** as above within maxM metres; the fourth entry is the stop's id */
    static Object[] entur(double lat, double lon, int maxM) throws Exception {
        String q = "{ nearest(latitude: " + String.format(Locale.US, "%.3f", lat) + ", longitude: " + String.format(Locale.US, "%.3f", lon) + ", maximumDistance: " + maxM + ", maximumResults: 1, filterByPlaceTypes: [stopPlace]) "
                + "{ edges { node { distance place { ... on StopPlace { name id estimatedCalls(numberOfDepartures: 6, timeRange: 10800) "
                + "{ expectedDepartureTime aimedDepartureTime realtime destinationDisplay { frontText } serviceJourney { line { publicCode transportMode } } } } } } } } }";
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(URL).openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(10000); h.setReadTimeout(15000);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("ET-Client-Name", "tnhud-lockscreen");
        java.io.OutputStream out = h.getOutputStream();
        out.write(new JSONObject().put("query", q).toString().getBytes("UTF-8")); out.close();
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
        StringBuilder b = new StringBuilder(); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close();
        JSONArray edges = new JSONObject(b.toString()).getJSONObject("data").getJSONObject("nearest").getJSONArray("edges");
        if (edges.length() == 0) return null;
        JSONObject node = edges.getJSONObject(0).getJSONObject("node"), place = node.getJSONObject("place");
        ArrayList<Dep> L = new ArrayList<Dep>();
        JSONArray calls = place.optJSONArray("estimatedCalls");
        for (int i = 0; calls != null && i < calls.length(); i++) {
            JSONObject c = calls.getJSONObject(i);
            Dep d = new Dep();
            d.at = iso(c.optString("expectedDepartureTime"));
            if (c.has("aimedDepartureTime")) d.delay = (int) Math.max(0, (d.at - iso(c.optString("aimedDepartureTime"))) / 60000);
            d.live = c.optBoolean("realtime");
            d.dest = c.optJSONObject("destinationDisplay") == null ? "" : c.getJSONObject("destinationDisplay").optString("frontText");
            JSONObject line = c.optJSONObject("serviceJourney") == null ? null : c.getJSONObject("serviceJourney").optJSONObject("line");
            d.line = line == null ? "" : line.optString("publicCode");
            d.mode = line == null ? "" : line.optString("transportMode").toUpperCase(Locale.ROOT);
            if (d.at > 0) L.add(d);
        }
        return new Object[]{place.optString("name"), node.optDouble("distance"), L, place.optString("id")};
    }

    static volatile JSONObject efaStop; static volatile double efaLat = Double.NaN, efaLon = Double.NaN;
    static final String EFA = "https://www.efa-bw.de/nvbw/XML_DM_REQUEST?outputFormat=rapidJSON&mode=direct&useRealtime=1";

    static JSONObject getJson(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(15000);
        h.setRequestProperty("User-Agent", "TN-HUD (lock screen departures)");
        h.setRequestProperty("Accept-Encoding", "gzip");                   // EFA's answers are ten times smaller zipped
        java.io.InputStream raw = h.getInputStream();
        if ("gzip".equalsIgnoreCase(h.getContentEncoding())) raw = new java.util.zip.GZIPInputStream(raw);
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(raw, "UTF-8"));
        StringBuilder b = new StringBuilder(); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close();
        return new JSONObject(b.toString());
    }

    /** EFA (NVBW): the nearest stop assigned to this coordinate, then its departures (estimated time when there is one) */
    static void fetchEfa(final double lat, final double lon) {
        Bg.thread(new Runnable() { public void run() {
            try {
                // the stop only changes when the phone moved: within 60 m of the last lookup, just its departures again
                if (efaStop == null || Double.isNaN(efaLat) || metres(lat, lon, efaLat, efaLon) > 60) {
                    String coord = String.format(Locale.US, "%.3f:%.3f:WGS84%%5Bdd.ddddd%%5D", lon, lat);
                    JSONObject a = getJson(EFA + "&type_dm=coord&limit=1&coordOutputFormat=WGS84%5Bdd.ddddd%5D&name_dm=" + coord);
                    JSONArray locs = a.optJSONArray("locations");
                    JSONArray st = locs == null || locs.length() == 0 ? null : locs.getJSONObject(0).optJSONArray("assignedStops");
                    efaStop = st == null || st.length() == 0 ? null : st.getJSONObject(0);
                    efaLat = lat; efaLon = lon;
                }
                atLat = lat; atLon = lon; fetchedAt = System.currentTimeMillis();
                JSONObject near = efaStop;
                if (near == null || near.optDouble("distance", 9999) > 500) { fetchAny(lat, lon); return; }
                JSONObject b = getJson(EFA + "&type_dm=stop&limit=6&name_dm=" + java.net.URLEncoder.encode(near.optString("id"), "UTF-8"));
                JSONArray ev = b.optJSONArray("stopEvents");
                ArrayList<Dep> L = new ArrayList<Dep>();
                long now = System.currentTimeMillis();
                for (int i = 0; ev != null && i < ev.length(); i++) {
                    JSONObject e = ev.getJSONObject(i), t = e.optJSONObject("transportation");
                    if (t == null) continue;
                    Dep d = new Dep();
                    String est = e.optString("departureTimeEstimated", "");
                    d.at = iso(est.isEmpty() ? e.optString("departureTimePlanned") : est);
                    if (!est.isEmpty()) d.delay = (int) Math.max(0, (d.at - iso(e.optString("departureTimePlanned"))) / 60000);
                    d.live = !est.isEmpty();
                    d.line = t.optString("number", t.optString("disassembledName", ""));
                    d.dest = t.optJSONObject("destination") == null ? "" : t.getJSONObject("destination").optString("name");
                    d.mode = t.optJSONObject("product") == null ? "" : t.getJSONObject("product").optString("name").toUpperCase(Locale.GERMANY);
                    if (d.at > now - 60000) L.add(d);
                }
                java.util.Collections.sort(L, new java.util.Comparator<Dep>() { public int compare(Dep x, Dep y) { return Long.compare(x.at, y.at); } });
                L = catchable(toward(EFA_BW, near.optString("id"), L), near.optDouble("distance"));
                stop = near.optString("name"); stopM = near.optDouble("distance"); deps = L;
                Commute.atStop(Devices.app, stop, stopM, lat, lon);
                MetroLock.kickNow();
            } catch (java.io.IOException offline) { return;      // the stop shown before stays
            } catch (Throwable t) { Incidents.fail(Devices.app, "departures", t);
            } finally { busy = false; }
        } }).start();
    }

    /** with a destination (set, or guessed from the time and place): the stop's next connections to there, with arrivals; else the plain departures */
    static ArrayList<Dep> toward(int pv, String fromId, ArrayList<Dep> plain) {
        destLabel = null;
        try {
            android.content.Context c = Devices.app;
            if (c == null) return plain;
            TransitDest.Dest d = TransitDest.resolve(c, TransitDest.wanted(c), pv);
            if (d == null) return plain;
            ArrayList<Dep> T = TransitDest.trips(pv, fromId, d);
            long now = System.currentTimeMillis();
            for (int i = T.size() - 1; i >= 0; i--) if (T.get(i).at < now - 60000L) T.remove(i);
            if (T.isEmpty()) return plain;
            destLabel = d.label;
            return T;
        } catch (Throwable e) { return plain; }
    }

    /** minutes to walk metres to the stop (75 m a minute, along the street a third as far again as the crow flies) */
    static int walkMin(double metres) { return (int) Math.round(metres * 1.3 / 75.0); }

    /** the ones you can still reach on foot: not those leaving before you arrive at the stop; all of them if none can be caught */
    static ArrayList<Dep> catchable(ArrayList<Dep> L, double metres) {
        long reach = System.currentTimeMillis() + walkMin(metres) * 60000L - 45000L;
        if (metres < 60) return L;
        ArrayList<Dep> out = new ArrayList<Dep>();
        for (Dep d : L) if (d.at >= reach) out.add(d);
        return out.isEmpty() ? L : out;
    }

    /** "WORK 08:41" for a connection that has an arrival, else "" */
    static String arrival(Dep d) { return d == null || d.arr <= 0 ? "" : TransitDest.arrive(destLabel, d.arr, d.changes); }

    /** "2026-11-30T16:42:00+01:00" (or ...Z) to ms */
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

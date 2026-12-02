package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * What is coming from the sky, checked from the minute tick (each on its own thread, each on its own interval):
 *
 *   (outside Germany: MET Norway's radar nowcast and alerts instead of the DWD's and NINA's)
 *   rain        the German weather service's radar nowcast through Bright Sky (5-minute frames for the next two
 *               hours, the cell over you): when rain starts or stops and how long it lasts. Every 10 minutes while
 *               the screen is on; Germany only
 *   warnings    DWD weather warnings for your district (Bright Sky) and the federal warning system's civil-protection
 *               messages (MoWaS, KATWARN, BIWAPP, flood and police, as the NINA app shows them): the national lists
 *               are fetched and each new warning's area tested against where you are (point in polygon). Every 15 min
 *   planes      the aircraft nearest overhead from the OpenSky Network (a ~17 km box around you, only while the
 *               screen is on, every 3 minutes) and its route from adsbdb (by callsign, kept)
 */
final class Sky {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static String read(java.net.HttpURLConnection h) throws Exception {
        java.io.InputStream in = h.getInputStream();
        if ("gzip".equalsIgnoreCase(h.getContentEncoding())) in = new java.util.zip.GZIPInputStream(in);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return o.toString("UTF-8");
    }

    static String get(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setRequestProperty("Accept-Encoding", "gzip");
        h.setConnectTimeout(10000); h.setReadTimeout(20000);
        return read(h);
    }

    /** an ISO time ("2026-12-01T21:05:00+00:00") in ms */
    static long iso(String s) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
            return f.parse(s.replaceAll("([+-]\\d\\d):(\\d\\d)$", "$1$2").replace("Z", "+0000")).getTime();
        } catch (Exception e) { return 0; }
    }

    static volatile long rainAt, warnAt, planeAt;

    static void tick(final Context c) {
        final android.location.Location f = Places.fix;
        if (f == null) return;
        long now = System.currentTimeMillis();
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        boolean on = pm != null && pm.isInteractive();
        SharedPreferences p = sp(c);
        if (on && p.getBoolean("skRain", true) && now - rainAt > 10 * 60000L) { rainAt = now; run(new Runnable() { public void run() { rain(f.getLatitude(), f.getLongitude()); } }); }
        if (p.getBoolean("skWarn", true) && now - warnAt > 15 * 60000L) { warnAt = now; run(new Runnable() { public void run() { warnings(f.getLatitude(), f.getLongitude()); } }); }
        if (on && p.getBoolean("skPlanes", true) && now - planeAt > 3 * 60000L) { planeAt = now; run(new Runnable() { public void run() { planes(f.getLatitude(), f.getLongitude()); } }); }
        else if (!on) plane = null;
    }

    static void run(Runnable r) { new Thread(r).start(); }

    // ================================================================ rain
    /** {start, end} of the next rain (start <= now: raining; end 0: past the two hours), peak mm/h; null: none in sight */
    static volatile long[] rain; static volatile float rainPeak; static volatile long rainChecked;
    static volatile float[] series; static volatile long seriesAt;                // the next two hours, mm an hour every 5 min

    /** the next two hours of rain as a heartbeat: flat while dry, a beat per 5 minutes of rain, as tall as it is heavy */
    static void heartbeat(android.graphics.Canvas c, android.graphics.RectF r, int col, float dp) {
        float[] s = series;
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        float base = r.bottom - r.height() * 0.3f;
        android.graphics.Path path = new android.graphics.Path(); path.moveTo(r.left, base);
        boolean any = false;
        if (s != null && s.length > 1 && System.currentTimeMillis() - rainChecked < 40 * 60000L) {
            float sw = r.width() / s.length;
            for (int i = 0; i < s.length; i++) {
                float x = r.left + i * sw, v = s[i];
                if (v < 0.25f) { path.lineTo(x + sw, base); continue; }
                any = true;
                float a = (float) Math.min(1, Math.sqrt(v / 8f)) * (base - r.top);   // 8 mm an hour reaches the top
                path.lineTo(x + sw * 0.30f, base);
                path.lineTo(x + sw * 0.38f, base + a * 0.15f);
                path.lineTo(x + sw * 0.50f, base - a);
                path.lineTo(x + sw * 0.60f, base + a * 0.28f);
                path.lineTo(x + sw * 0.70f, base);
                path.lineTo(x + sw, base);
            }
        } else path.lineTo(r.right, base);
        p.setColor(any ? col : (col & 0x00FFFFFF) | 0x50000000);
        c.drawPath(path, p);
    }

    /** inside Germany (the DWD's radar and warnings, and NINA); elsewhere MET Norway's nowcast and alerts */
    static boolean germany(double lat, double lon) { return lat > 47.2 && lat < 55.1 && lon > 5.8 && lon < 15.1; }

    static void rain(double lat, double lon) {
        if (!germany(lat, lon)) { metRain(lat, lon); return; }
        try {
            org.json.JSONObject d = new org.json.JSONObject(get(String.format(Locale.US, "https://api.brightsky.dev/radar?lat=%.2f&lon=%.2f&distance=1000&format=plain", lat, lon)));
            org.json.JSONArray r = d.getJSONArray("radar");
            org.json.JSONObject pos = d.optJSONObject("latlon_position");
            int gx = pos == null ? 1 : (int) Math.round(pos.optDouble("x", 1)), gy = pos == null ? 1 : (int) Math.round(pos.optDouble("y", 1));
            long now = System.currentTimeMillis(), start = 0, end = 0, s0 = 0; float peak = 0;
            float[] ser = new float[r.length()]; int sn = 0;
            for (int i = 0; i < r.length(); i++) {
                org.json.JSONObject o = r.getJSONObject(i);
                long t = iso(o.getString("timestamp"));
                if (t + 5 * 60000L < now) continue;
                org.json.JSONArray g = o.getJSONArray("precipitation_5");
                org.json.JSONArray row = g.getJSONArray(Math.min(g.length() - 1, Math.max(0, gy)));
                float mm = (float) row.optDouble(Math.min(row.length() - 1, Math.max(0, gx)), 0) / 100f;
                if (sn == 0) s0 = t;
                ser[sn++] = mm * 12;                                        // mm an hour, every 5 minutes
                boolean wet = mm >= 0.02f;                                  // about 0.25 mm an hour
                if (wet) peak = Math.max(peak, mm * 12);
                if (wet && start == 0) start = t;
                else if (!wet && start != 0 && end == 0) end = t;
            }
            series = java.util.Arrays.copyOf(ser, sn); seriesAt = s0;
            rain = start == 0 ? null : new long[]{start, end};
            rainPeak = peak; rainChecked = now;
        } catch (Throwable ignored) { }
    }

    /** MET Norway's radar nowcast (the Nordic countries): precipitation rate every 5 minutes, about 2 hours ahead */
    static void metRain(double lat, double lon) {
        try {
            org.json.JSONObject p = new org.json.JSONObject(get(String.format(Locale.US, "https://api.met.no/weatherapi/nowcast/2.0/complete?lat=%.2f&lon=%.2f", lat, lon))).getJSONObject("properties");
            if (!"ok".equals(p.optJSONObject("meta") == null ? "" : p.getJSONObject("meta").optString("radar_coverage"))) { rain = null; series = null; return; }
            org.json.JSONArray ts = p.getJSONArray("timeseries");
            long now = System.currentTimeMillis(), start = 0, end = 0, s0 = 0; float peak = 0;
            float[] ser = new float[ts.length()]; int sn = 0;
            for (int i = 0; i < ts.length(); i++) {
                org.json.JSONObject o = ts.getJSONObject(i);
                long t = iso(o.getString("time"));
                if (t + 5 * 60000L < now) continue;
                float mmh = (float) o.getJSONObject("data").getJSONObject("instant").getJSONObject("details").optDouble("precipitation_rate", 0);
                if (sn == 0) s0 = t;
                ser[sn++] = mmh;
                boolean wet = mmh >= 0.25f;
                if (wet) peak = Math.max(peak, mmh);
                if (wet && start == 0) start = t;
                else if (!wet && start != 0 && end == 0) end = t;
            }
            series = java.util.Arrays.copyOf(ser, sn); seriesAt = s0;
            rain = start == 0 ? null : new long[]{start, end};
            rainPeak = peak; rainChecked = now;
        } catch (Throwable ignored) { }
    }

    /** "RAIN IN 12 MIN · ABOUT 20 MIN", "RAIN STOPS IN 15 MIN", or null */
    static String rainLine() {
        long[] r = rain;
        long now = System.currentTimeMillis();
        if (r == null || now - rainChecked > 40 * 60000L) return null;
        if (r[0] <= now + 60000L) return r[1] == 0 ? "RAINING · FOR OVER AN HOUR" : "RAIN STOPS IN " + Math.max(1, (r[1] - now) / 60000) + " MIN";
        return "RAIN IN " + (r[0] - now) / 60000 + " MIN" + (r[1] == 0 ? " · FOR A WHILE" : " · ABOUT " + (r[1] - r[0]) / 60000 + " MIN");
    }

    /** the rain's strength in words, by the usual bands (light under 2.5 mm an hour, heavy from 7.6): now, and the
     *  heaviest spell ahead when it is a band stronger, e.g. "light now, moderate around 00:50" */
    static String rainSub() {
        float[] s = series; long t0 = seriesAt;
        if (s == null || s.length == 0) return "";
        long now = System.currentTimeMillis();
        int i0 = (int) Math.max(0, Math.min(s.length - 1, (now - t0) / 300000L));
        int pk = i0; for (int i = i0; i < s.length; i++) if (s[i] > s[pk]) pk = i;
        String a = band(s[i0]), b = band(s[pk]);
        String hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(t0 + pk * 300000L));
        if (s[i0] < 0.25f) return b + " rain from " + hm;
        return a + " now" + (rank(s[pk]) > rank(s[i0]) ? ", " + b + " around " + hm : "");
    }

    static int rank(float mmh) { return mmh < 2.5f ? 0 : mmh < 7.6f ? 1 : 2; }
    static String band(float mmh) { return new String[]{"light", "moderate", "heavy"}[rank(mmh)]; }

    // ================================================================ warnings
    /** {title, source, severity 1..4} for where you are, most severe first */
    static volatile ArrayList<Object[]> warns = new ArrayList<Object[]>();
    static final HashMap<String, Boolean> inside = new HashMap<String, Boolean>();   // NINA id + version: covers you

    static int sev(String s) {
        s = s == null ? "" : s.toLowerCase(Locale.ROOT);
        return s.startsWith("extreme") ? 4 : s.startsWith("severe") ? 3 : s.startsWith("moderate") ? 2 : 1;
    }

    static void warnings(double lat, double lon) {
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        if (!germany(lat, lon)) {                                           // MET Norway's alerts for the point
            try {
                org.json.JSONArray fs = new org.json.JSONObject(get(String.format(Locale.US, "https://api.met.no/weatherapi/metalerts/2.0/current.json?lat=%.2f&lon=%.2f", lat, lon))).getJSONArray("features");
                for (int i = 0; i < fs.length(); i++) {
                    org.json.JSONObject pr = fs.getJSONObject(i).getJSONObject("properties");
                    String t = pr.optString("eventAwarenessName", pr.optString("title", "Weather warning"));
                    L.add(new Object[]{t, "MET", sev(pr.optString("severity"))});
                }
            } catch (Throwable ignored) { }
            java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return (Integer) b[2] - (Integer) a[2]; } });
            warns = L;
            return;
        }
        try {                                                               // the weather service, for your district
            org.json.JSONArray a = new org.json.JSONObject(get(String.format(Locale.US, "https://api.brightsky.dev/alerts?lat=%.2f&lon=%.2f", lat, lon))).getJSONArray("alerts");
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (iso(o.optString("expires", "")) != 0 && iso(o.optString("expires")) < System.currentTimeMillis()) continue;
                String t = o.optString("event_en", o.optString("event_de", "Weather warning"));
                L.add(new Object[]{t, "DWD", sev(o.optString("severity"))});
            }
        } catch (Throwable ignored) { }
        for (String src : new String[]{"mowas", "katwarn", "biwapp", "lhp", "police"}) {   // civil protection, nationwide lists
            try {
                org.json.JSONArray a = new org.json.JSONArray(get("https://warnung.bund.de/api31/" + src + "/mapData.json"));
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject o = a.getJSONObject(i);
                    String id = o.getString("id"), k = id + "#" + o.optInt("version");
                    Boolean in;
                    synchronized (inside) { in = inside.get(k); }
                    if (in == null) {
                        in = covers(get("https://warnung.bund.de/api31/warnings/" + id + ".geojson"), lat, lon);
                        synchronized (inside) { if (inside.size() > 400) inside.clear(); inside.put(k, in); }
                    }
                    if (!in) continue;
                    org.json.JSONObject ti = o.optJSONObject("i18nTitle");
                    String t = ti == null ? id : ti.optString("en", ti.optString("de", id));
                    L.add(new Object[]{t, src.equals("lhp") ? "FLOOD" : src.toUpperCase(Locale.ROOT), sev(o.optString("severity"))});
                }
            } catch (Throwable ignored) { }
        }
        java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return (Integer) b[2] - (Integer) a[2]; } });
        warns = L;
    }

    /** whether a GeoJSON area (Polygon or MultiPolygon features) contains the point */
    static boolean covers(String js, double lat, double lon) {
        try {
            org.json.JSONArray fs = new org.json.JSONObject(js).getJSONArray("features");
            for (int i = 0; i < fs.length(); i++) {
                org.json.JSONObject g = fs.getJSONObject(i).getJSONObject("geometry");
                org.json.JSONArray cs = g.getJSONArray("coordinates");
                if ("Polygon".equals(g.optString("type"))) { if (poly(cs, lat, lon)) return true; }
                else if ("MultiPolygon".equals(g.optString("type"))) for (int j = 0; j < cs.length(); j++) if (poly(cs.getJSONArray(j), lat, lon)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** a polygon (outer ring, then holes) by ray casting */
    static boolean poly(org.json.JSONArray rings, double lat, double lon) throws Exception {
        boolean in = false;
        for (int r = 0; r < rings.length(); r++) {
            org.json.JSONArray ring = rings.getJSONArray(r);
            boolean c = false;
            for (int i = 0, j = ring.length() - 1; i < ring.length(); j = i++) {
                double xi = ring.getJSONArray(i).getDouble(0), yi = ring.getJSONArray(i).getDouble(1), xj = ring.getJSONArray(j).getDouble(0), yj = ring.getJSONArray(j).getDouble(1);
                if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c;
            }
            if (r == 0) in = c; else if (c) return false;
        }
        return in;
    }

    // ================================================================ planes
    static final class Plane { String call, route, hex; float km, altKm; }
    static volatile Plane plane;
    static final HashMap<String, String> routes = new HashMap<String, String>();

    static void planes(double lat, double lon) {
        try {
            double dl = 0.15, dn = 0.15 / Math.cos(Math.toRadians(lat));
            org.json.JSONObject d = new org.json.JSONObject(get(String.format(Locale.US, "https://opensky-network.org/api/states/all?lamin=%.3f&lomin=%.3f&lamax=%.3f&lomax=%.3f", lat - dl, lon - dn, lat + dl, lon + dn)));
            org.json.JSONArray s = d.optJSONArray("states");
            Plane best = null;
            for (int i = 0; s != null && i < s.length(); i++) {
                org.json.JSONArray a = s.getJSONArray(i);
                if (a.optBoolean(8) || a.isNull(5) || a.isNull(6)) continue;
                double alt = a.isNull(13) ? a.optDouble(7, Double.NaN) : a.optDouble(13);
                if (Double.isNaN(alt) || alt < 300) continue;
                float km = (float) Transit.metres(lat, lon, a.getDouble(6), a.getDouble(5)) / 1000f;
                if (best == null || km < best.km) { best = new Plane(); best.km = km; best.altKm = (float) alt / 1000f; best.call = a.optString(1, "").trim(); best.hex = a.optString(0); }
            }
            if (best != null && !best.call.isEmpty()) {
                String r;
                synchronized (routes) { r = routes.get(best.call); }
                if (r == null) {
                    r = "";
                    try {
                        org.json.JSONObject fr = new org.json.JSONObject(get("https://api.adsbdb.com/v0/callsign/" + best.call)).getJSONObject("response").getJSONObject("flightroute");
                        org.json.JSONObject al = fr.optJSONObject("airline");
                        String num = best.call.replaceAll("^[A-Z]{3}", "");
                        String flight = al != null && al.optString("iata", "").length() == 2 ? al.optString("iata") + num : best.call;
                        r = flight + " " + fr.getJSONObject("origin").optString("iata_code") + "→" + fr.getJSONObject("destination").optString("iata_code");
                    } catch (Throwable ignored) { }
                    synchronized (routes) { if (routes.size() > 300) routes.clear(); routes.put(best.call, r); }
                }
                best.route = r;
            }
            plane = best;
        } catch (Throwable ignored) { }
    }

    /** "✈ LH400 FRA→JFK · 11.2 KM UP · 4 KM AWAY" for a plane within 8 km, else null */
    static String planeLine() {
        Plane p = plane;
        if (p == null || p.km > 8) return null;
        return String.format(Locale.US, "✈ %s · %.1f KM UP · %.0f KM AWAY", p.route == null || p.route.isEmpty() ? p.call : p.route, p.altKm, p.km);
    }
}

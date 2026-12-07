package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Out of the window (pref wsOn): during a flight, what is below and to either side, offline.
 *
 *   before     from the day before a trip (Trips.next) until it starts, and from the day before it ends, the route
 *              from where you are to the trip's place (or back home) is followed along the great circle; OpenStreetMap
 *              (Overpass) is asked once for the cities (and towns on routes under 1,500 km), peaks of 1,000 m and more,
 *              and lakes with a Wikidata entry within about 40 km of it. Only that corridor, rounded to 0.1 degrees, is
 *              sent. Kept in files/below/<route>.txt for 30 days.
 *   in flight  while AutoFlight has the plane up, the GPS (it works in flight mode) every 20 seconds; a quiet,
 *              ongoing notification names the nearest city or town below (within 25 km) and the largest sights up
 *              to 80 km to the left and right of the course. It goes at landing.
 */
final class Below {
    private Below() { }
    static final int NOTE_ID = 4806;
    static final double STEP_KM = 60, HALF_DEG = 0.35;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("wsOn", true); }

    static final class Sight { String name, kind; double lat, lon; int ele, rank; }

    // ---------------------------------------------------------------- the route (pure, tested)

    /** points every STEP_KM along the great circle from a to b, ends included: {lat, lon} */
    static ArrayList<double[]> route(double la1, double lo1, double la2, double lo2) {
        double p1 = Math.toRadians(la1), l1 = Math.toRadians(lo1), p2 = Math.toRadians(la2), l2 = Math.toRadians(lo2);
        double dd = 2 * Math.asin(Math.sqrt(Math.pow(Math.sin((p2 - p1) / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin((l2 - l1) / 2), 2)));
        int n = Math.max(1, (int) Math.ceil(dd * 6371 / STEP_KM));
        ArrayList<double[]> L = new ArrayList<double[]>();
        for (int i = 0; i <= n; i++) {
            double f = (double) i / n;
            if (dd < 1e-9) { L.add(new double[]{la1, lo1}); break; }
            double A = Math.sin((1 - f) * dd) / Math.sin(dd), B = Math.sin(f * dd) / Math.sin(dd);
            double x = A * Math.cos(p1) * Math.cos(l1) + B * Math.cos(p2) * Math.cos(l2);
            double y = A * Math.cos(p1) * Math.sin(l1) + B * Math.cos(p2) * Math.sin(l2);
            double z = A * Math.sin(p1) + B * Math.sin(p2);
            L.add(new double[]{Math.toDegrees(Math.atan2(z, Math.hypot(x, y))), Math.toDegrees(Math.atan2(y, x))});
        }
        return L;
    }

    static double km(double la1, double lo1, double la2, double lo2) { return Transit.metres(la1, lo1, la2, lo2) / 1000; }

    /** initial bearing a to b, degrees from north */
    static double bearing(double la1, double lo1, double la2, double lo2) {
        double p1 = Math.toRadians(la1), p2 = Math.toRadians(la2), dl = Math.toRadians(lo2 - lo1);
        return (Math.toDegrees(Math.atan2(Math.sin(dl) * Math.cos(p2), Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl))) + 360) % 360;
    }

    /** -180..180: where b lies from a course (negative: to the left) */
    static double rel(double course, double b) { double r = (b - course + 540) % 360 - 180; return r; }

    /** the lines for a position and course: {below or null, left or null, right or null} */
    static String[] view(ArrayList<Sight> S, double lat, double lon, double course) {
        Sight under = null; double ud = 25;
        Sight[] side = new Sight[2]; double[] score = {0, 0};
        for (Sight s : S) {
            double d = km(lat, lon, s.lat, s.lon);
            if (!"peak".equals(s.kind) && !"lake".equals(s.kind) && d < ud) { ud = d; under = s; }
            if (d < 8 || d > 80 || Double.isNaN(course)) continue;
            double r = rel(course, bearing(lat, lon, s.lat, s.lon));
            if (Math.abs(r) < 20 || Math.abs(r) > 160) continue;           // ahead or behind: not out of a side window yet
            double sc = s.rank / (1 + d / 20);
            int i = r < 0 ? 0 : 1;
            if (sc > score[i]) { score[i] = sc; side[i] = s; }
        }
        return new String[]{under == null ? null : under.name + (ud < 3 ? "" : " · " + Math.round(ud) + " km"),
                side[0] == null ? null : label(side[0], lat, lon), side[1] == null ? null : label(side[1], lat, lon)};
    }

    static String label(Sight s, double lat, double lon) {
        return s.name + (s.ele > 0 ? " " + String.format(Locale.ROOT, "%,d m", s.ele) : "") + " · " + Math.round(km(lat, lon, s.lat, s.lon)) + " km";
    }

    // ---------------------------------------------------------------- fetching (AlertJob)
    static File dir(Context c) { File d = new File(c.getFilesDir(), "below"); d.mkdirs(); return d; }

    static String key(double la1, double lo1, double la2, double lo2) {
        return String.format(Locale.ROOT, "%.1f_%.1f_%.1f_%.1f", la1, lo1, la2, lo2);
    }

    static void tick(Context c) {
        if (!on(c)) return;
        Trips.Trip t = Trips.next(c);
        Location f = Places.fix;
        if (t == null || f == null || Double.isNaN(t.lat)) return;
        int today = Days.day(System.currentTimeMillis());
        double[] to;
        if (t.start - today <= 1 && today < t.start) to = new double[]{t.lat, t.lon};
        else if (t.end - today <= 1 && today >= t.start) to = Places.place(c, "home");
        else return;
        if (to == null) return;
        double la = Math.round(f.getLatitude() * 10) / 10.0, lo = Math.round(f.getLongitude() * 10) / 10.0;
        if (km(la, lo, to[0], to[1]) < 150) return;                   // too short for a flight
        SharedPreferences p = Prefs.of(c);
        String k = key(la, lo, Math.round(to[0] * 10) / 10.0, Math.round(to[1] * 10) / 10.0);
        File out = new File(dir(c), k + ".txt");
        if (out.exists() || System.currentTimeMillis() - p.getLong("wsTry", 0) < 3600000L) return;
        p.edit().putLong("wsTry", System.currentTimeMillis()).apply();
        try {
            ArrayList<double[]> R = route(la, lo, to[0], to[1]);
            boolean towns = km(la, lo, to[0], to[1]) < 1500;
            StringBuilder q = new StringBuilder("[out:json][timeout:120];(");
            for (double[] pt : R) {
                double dn = HALF_DEG / Math.max(0.2, Math.cos(Math.toRadians(pt[0])));
                String bb = String.format(Locale.ROOT, "(%.1f,%.1f,%.1f,%.1f)", pt[0] - HALF_DEG, pt[1] - dn, pt[0] + HALF_DEG, pt[1] + dn);
                q.append("node[\"place\"~\"^(city").append(towns ? "|town" : "").append(")$\"][\"name\"]").append(bb).append(';');
                q.append("node[\"natural\"~\"^(peak|volcano)$\"][\"name\"][\"ele\"](if:number(t[\"ele\"])>=1000)").append(bb).append(';');
                q.append("nwr[\"natural\"=\"water\"][\"name\"][\"wikidata\"]").append(bb).append(';');
            }
            q.append(");out center 3000;");
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(15000); h.setReadTimeout(150000); h.setDoOutput(true);
            h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q.toString(), "UTF-8")).getBytes("UTF-8"));
            org.json.JSONArray el = new org.json.JSONObject(Sky.read(h)).getJSONArray("elements");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                if (tg == null) continue;
                org.json.JSONObject ce = e.optJSONObject("center");
                double a = ce != null ? ce.optDouble("lat") : e.optDouble("lat"), o = ce != null ? ce.optDouble("lon") : e.optDouble("lon");
                if (Double.isNaN(a) || Double.isNaN(o)) continue;
                String name = tg.optString("name:en", tg.optString("name", "")).replace('\t', ' ').replace('\n', ' ');
                if (name.isEmpty()) continue;
                String kind; int ele = 0, rank;
                if (tg.has("place")) {
                    kind = tg.optString("place");
                    int pop = 0; try { pop = Integer.parseInt(tg.optString("population", "0").replaceAll("[^0-9]", "")); } catch (NumberFormatException ignored) { }
                    rank = "city".equals(kind) ? 40 + (int) Math.min(60, Math.sqrt(pop / 1000.0) * 4) : 15;
                } else if (tg.has("natural") && !"water".equals(tg.optString("natural"))) {
                    kind = "peak";
                    try { ele = (int) Double.parseDouble(tg.optString("ele", "0").replaceAll("[^0-9.]", "")); } catch (NumberFormatException ignored) { }
                    rank = 20 + ele / 100;
                } else { kind = "lake"; rank = 35; }
                b.append(kind).append('\t').append(name).append('\t').append(String.format(Locale.ROOT, "%.4f\t%.4f", a, o)).append('\t').append(ele).append('\t').append(rank).append('\n');
            }
            java.io.FileOutputStream o = new java.io.FileOutputStream(out); o.write(b.toString().getBytes("UTF-8")); o.close();
            File[] old = dir(c).listFiles();
            if (old != null) for (File x : old) if (System.currentTimeMillis() - x.lastModified() > 30 * 86400000L) x.delete();
        } catch (Throwable ignored) { }
    }

    static ArrayList<Sight> load(Context c) {
        ArrayList<Sight> L = new ArrayList<Sight>();
        File[] F = dir(c).listFiles();
        if (F == null) return L;
        for (File f : F) {
            try {
                byte[] b = new byte[(int) f.length()];
                java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
                for (String ln : new String(b, "UTF-8").split("\n")) {
                    String[] x = ln.split("\t");
                    if (x.length < 6) continue;
                    Sight s = new Sight(); s.kind = x[0]; s.name = x[1]; s.lat = Double.parseDouble(x[2]); s.lon = Double.parseDouble(x[3]);
                    s.ele = Integer.parseInt(x[4]); s.rank = Integer.parseInt(x[5]);
                    L.add(s);
                }
            } catch (Throwable ignored) { }
        }
        return L;
    }

    // ---------------------------------------------------------------- in flight (ShadeService, each minute)
    static android.location.LocationListener gps;
    static volatile Location last, prev;
    static ArrayList<Sight> sights;

    static void flight(final Context c) {
        boolean up = AutoFlight.st.up && on(c);
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (!up) {
            if (gps != null) { try { lm.removeUpdates(gps); } catch (Throwable ignored) { } gps = null; last = prev = null; sights = null; Alerts.cancel(c, NOTE_ID); }
            return;
        }
        if (gps == null && lm != null && c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0) {
            gps = new android.location.LocationListener() {
                public void onLocationChanged(Location l) {
                    Location q = last, pv = prev;                    // prev: a fix some kilometres back, for the course
                    if (q != null && (pv == null || Transit.metres(pv.getLatitude(), pv.getLongitude(), l.getLatitude(), l.getLongitude()) > 5000)) prev = q;
                    last = l;
                }
                public void onStatusChanged(String p, int s, android.os.Bundle b) { }
                public void onProviderEnabled(String p) { }
                public void onProviderDisabled(String p) { }
            };
            try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 20000, 0, gps, android.os.Looper.getMainLooper()); } catch (Throwable t) { gps = null; }
        }
        Location l = last;
        if (l == null) return;
        if (sights == null) sights = load(c);
        if (sights.isEmpty()) return;
        Location p = prev;
        double course = l.hasBearing() && l.getSpeed() > 30 ? l.getBearing() : p == null ? Double.NaN : bearing(p.getLatitude(), p.getLongitude(), l.getLatitude(), l.getLongitude());
        String[] v = view(sights, l.getLatitude(), l.getLongitude(), course);
        String title = v[0] == null ? "Out of the window" : "Below: " + v[0];
        String text = (v[1] == null ? "" : "Left: " + v[1]) + (v[1] != null && v[2] != null ? "\n" : "") + (v[2] == null ? "" : "Right: " + v[2]);
        if (text.isEmpty()) text = Double.isNaN(course) ? "Finding the course…" : "Nothing named nearby";
        Alerts.live(c, NOTE_ID, title, text, null, null);
    }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;

/**
 * The land around you, from the same Terrarium elevation tiles as the map (zoom 11, about 55 m a pixel here):
 *
 *   horizon     the angle of the skyline in every direction (720 rays, 0.5 degrees apart, out to 30 km; the earth's
 *               curve and refraction subtracted), recomputed after you move 400 m
 *   real sun    sunrise and sunset behind that skyline: the last minute the sun's upper limb (refraction by Bennett's
 *               formula) clears it, against the flat-horizon times
 *   peaks       named peaks within 30 km from OpenStreetMap (Overpass, once per area, kept 60 days), each with its
 *               direction, distance and whether the skyline hides it
 */
final class Terrain {
    static final int Z = 11, RAYS = 720;
    static final double R = 6371000;

    // ================================================================ heights
    /** the ground's height at a point (blocking), NaN when the tile can't be had; L caches tiles for one computation */
    static float elev(Context c, double lat, double lon, HashMap<String, float[]> L) {
        double n = 1 << Z, x = (lon + 180) / 360 * n, lr = Math.toRadians(lat);
        double y = (1 - Math.log(Math.tan(lr) + 1 / Math.cos(lr)) / Math.PI) / 2 * n;
        int tx = (int) Math.floor(x), ty = (int) Math.floor(y);
        String k = tx + "_" + ty;
        float[] h = L == null ? null : L.get(k);
        if (h == null) { h = Topo.tile(c, Z, tx, ty); if (h == null) return Float.NaN; if (L != null) L.put(k, h); }
        int px = Math.min(255, Math.max(0, (int) ((x - tx) * 256))), py = Math.min(255, Math.max(0, (int) ((y - ty) * 256)));
        return h[py * 256 + px];
    }

    /** a point d metres away in direction az (degrees from north) */
    static double[] toward(double lat, double lon, double az, double d) {
        double a = Math.toRadians(az);
        return new double[]{lat + d * Math.cos(a) / 111320.0, lon + d * Math.sin(a) / (111320.0 * Math.cos(Math.toRadians(lat)))};
    }

    /** the apparent angle (degrees) of ground of height e at distance d, seen from height h0 */
    static double angle(double e, double d, double h0) { return Math.toDegrees(Math.atan2(e - d * d / (2 * R) * 0.87 - h0, d)); }

    // ================================================================ horizon
    static final class Horizon { double lat, lon; float h0; float[] ang = new float[RAYS], dist = new float[RAYS]; }
    static volatile Horizon hz; static volatile boolean hzBusy;
    /** what the terrain is doing, for the tiles: "NO LOCATION YET", "READING THE TERRAIN 40 %", "NO TERRAIN DATA" ... */
    static volatile String state = "WAITING";

    /** the skyline where you are, or null while it is worked out (on a worker thread) */
    static Horizon horizon(final Context c) {
        final android.location.Location f = Places.fix;
        if (f == null) { if (hz == null) state = "NO LOCATION YET"; return hz; }
        Horizon h = hz;
        if (h != null && Transit.metres(h.lat, h.lon, f.getLatitude(), f.getLongitude()) < 400) return h;
        if (hzBusy) return h;
        hzBusy = true;
        new Thread(new Runnable() { public void run() {
            try { Horizon n = compute(c, f.getLatitude(), f.getLongitude()); if (n != null) { hz = n; sunFor = 0; state = "LOADING THE PEAKS"; } else state = "NO TERRAIN DATA (OFFLINE?)"; }
            catch (Throwable e) { state = "TERRAIN FAILED: " + e.getClass().getSimpleName(); } finally { hzBusy = false; }
        } }).start();
        return h;
    }

    static Horizon compute(Context c, double lat, double lon) {
        HashMap<String, float[]> L = new HashMap<String, float[]>();
        float g = elev(c, lat, lon, L);
        if (Float.isNaN(g)) return null;
        Horizon h = new Horizon(); h.lat = lat; h.lon = lon; h.h0 = g + 1.6f;
        for (int r = 0; r < RAYS; r++) {
            if (r % 36 == 0) state = "READING THE TERRAIN " + r * 100 / RAYS + " %";
            double az = r * 360.0 / RAYS, best = -90, bd = 0;
            for (double d = 60; d <= 30000; d += d < 2000 ? 60 : d < 10000 ? 120 : 250) {
                double[] p = toward(lat, lon, az, d);
                float e = elev(c, p[0], p[1], L);
                if (Float.isNaN(e)) continue;
                double a = angle(e, d, h.h0);
                if (a > best) { best = a; bd = d; }
            }
            h.ang[r] = (float) best; h.dist[r] = (float) bd;
        }
        return h;
    }

    static float at(Horizon h, double az) {
        double f = ((az % 360) + 360) % 360 * RAYS / 360.0;
        int i = (int) f; float t = (float) (f - i);
        return h.ang[i % RAYS] * (1 - t) + h.ang[(i + 1) % RAYS] * t;
    }

    // ================================================================ the real sunrise and sunset
    /** {rise behind the skyline, set behind it, flat rise, flat set} today (ms; 0 where none), and the peak it sets behind */
    static volatile long[] sun; static volatile String setBehind; static volatile long sunFor;

    static long[] sun(Context c) {
        Horizon h = horizon(c);
        if (h == null) return null;
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long d0 = k.getTimeInMillis();
        if (sunFor == d0 && sun != null) return sun;
        long[] out = new long[4];
        long noon = d0 + 12 * 3600000L; double bestAlt = -90;
        for (long t = d0; t < d0 + 86400000L; t += 120000L) { double a = Astro.pos(Astro.SUN, t, h.lat, h.lon)[0]; if (a > bestAlt) { bestAlt = a; noon = t; } }
        for (long t = noon; t < d0 + 86400000L; t += 60000L) {                  // after noon: the last minute it is seen
            double[] p = Astro.pos(Astro.SUN, t, h.lat, h.lon);
            if (out[1] == 0 && !seen(p, at(h, p[1]))) { out[1] = t; setBehind = behind(c, h, p[1]); }
            if (out[3] == 0 && !seen(p, -0.0)) out[3] = t;
            if (out[1] != 0 && out[3] != 0) break;
        }
        for (long t = noon; t > d0; t -= 60000L) {                              // before noon: the first minute it is seen
            double[] p = Astro.pos(Astro.SUN, t, h.lat, h.lon);
            if (out[0] == 0 && !seen(p, at(h, p[1]))) out[0] = t + 60000L;
            if (out[2] == 0 && !seen(p, -0.0)) out[2] = t + 60000L;
            if (out[0] != 0 && out[2] != 0) break;
        }
        sun = out; sunFor = d0;
        return out;
    }

    /** the sun's upper limb above a skyline at angle hor (degrees) */
    static boolean seen(double[] p, double hor) {
        double alt = p[0], ref = alt > -1.5 ? 1.02 / Math.tan(Math.toRadians(alt + 10.3 / (alt + 5.11))) / 60.0 : 0.6;
        return alt + ref + 0.27 > hor;
    }

    /** the named peak nearest to a direction (within 4 degrees and on the skyline), else null */
    static String behind(Context c, Horizon h, double az) {
        ArrayList<Peak> P = peaks;
        if (P == null) return null;
        String best = null; double bd = 4;
        for (Peak p : P) { double d = Math.abs(((p.az - az) % 360 + 540) % 360 - 180); if (p.visible && d < bd) { bd = d; best = p.name; } }
        return best;
    }

    // ================================================================ the moon over the skyline
    /** {next rise over the skyline, next set behind it, flat rise, flat set} within 24 h (ms, 0: none), every 10 min */
    static volatile long[] moon; static volatile long moonAt;

    static long[] moon(Context c) {
        Horizon h = horizon(c);
        if (h == null) return null;
        long now = System.currentTimeMillis();
        if (moon != null && now - moonAt < 10 * 60000L) return moon;
        long[] out = new long[4];
        boolean was = mseen(Astro.pos(Astro.MOON, now, h.lat, h.lon), h, true), wasF = mseen(Astro.pos(Astro.MOON, now, h.lat, h.lon), h, false);
        for (long t = now + 120000L; t < now + 86400000L; t += 120000L) {
            double[] p = Astro.pos(Astro.MOON, t, h.lat, h.lon);
            boolean v = mseen(p, h, true), vf = mseen(p, h, false);
            if (v && !was && out[0] == 0) out[0] = t; if (!v && was && out[1] == 0) out[1] = t;
            if (vf && !wasF && out[2] == 0) out[2] = t; if (!vf && wasF && out[3] == 0) out[3] = t;
            was = v; wasF = vf;
        }
        moon = out; moonAt = now;
        return out;
    }

    static boolean mseen(double[] p, Horizon h, boolean hills) {
        double alt = p[0], ref = alt > -1.5 ? 1.02 / Math.tan(Math.toRadians(alt + 10.3 / (alt + 5.11))) / 60.0 : 0.6;
        return alt + ref + 0.26 > (hills ? at(h, p[1]) : 0);
    }

    // ================================================================ peaks
    static final class Peak { String name; double lat, lon; float ele, az, dist, ang; boolean visible; }
    static volatile ArrayList<Peak> peaks; static volatile double pkLat, pkLon; static volatile boolean pkBusy;

    /** named peaks within 30 km with direction, distance and visibility, or null while loading */
    static ArrayList<Peak> peaks(final Context c) {
        final Horizon h = horizon(c);
        if (h == null) return peaks;
        if (peaks != null && pkLat == h.lat && pkLon == h.lon) return peaks;
        if (pkBusy) return peaks;
        pkBusy = true;
        new Thread(new Runnable() { public void run() {
            try {
                ArrayList<Peak> L = load(c, h.lat, h.lon);
                HashMap<String, float[]> T = new HashMap<String, float[]>();
                for (Peak p : L) {
                    p.dist = (float) Transit.metres(h.lat, h.lon, p.lat, p.lon);
                    double dy = p.lat - h.lat, dx = (p.lon - h.lon) * Math.cos(Math.toRadians(h.lat));
                    p.az = (float) ((Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360);
                    if (Float.isNaN(p.ele)) p.ele = elev(c, p.lat, p.lon, T);
                    p.ang = (float) angle(p.ele, Math.max(1, p.dist), h.h0);
                    p.visible = p.dist < 30000 && p.ang >= at(h, p.az) - 0.35f;
                }
                java.util.Collections.sort(L, new java.util.Comparator<Peak>() { public int compare(Peak a, Peak b) { return Float.compare(b.ang, a.ang); } });
                peaks = L; pkLat = h.lat; pkLon = h.lon; sunFor = 0;
                state = L.isEmpty() ? "NO NAMED PEAKS WITHIN 30 KM" : visibleCount() + " OF " + L.size() + " NAMED PEAKS IN VIEW";
            } catch (Throwable e) { state = "PEAKS: " + (e instanceof java.io.IOException ? "OFFLINE, RETRYING" : e.getClass().getSimpleName()); pkLat = Double.NaN; } finally { pkBusy = false; }
        } }).start();
        return peaks;
    }

    static ArrayList<Peak> load(Context c, double lat, double lon) throws Exception {
        String k = String.format(Locale.US, "%.1f_%.1f", lat, lon);
        File d = new File(c.getFilesDir(), "peaks"); d.mkdirs();
        File f = new File(d, k + ".json");
        String js;
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 60 * 86400000L) {
            byte[] b = new byte[(int) f.length()]; java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
            js = new String(b, "UTF-8");
        } else {
            double la = Math.round(lat * 10) / 10.0, lo = Math.round(lon * 10) / 10.0, dl = 0.32, dn = 0.32 / Math.cos(Math.toRadians(la));
            String q = String.format(Locale.US, "[out:json][timeout:25];node[\"natural\"~\"^(peak|volcano|hill)$\"][\"name\"](%.3f,%.3f,%.3f,%.3f);out 400;", la - dl, lo - dn, la + dl, lo + dn);
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(10000); h.setReadTimeout(40000); h.setDoOutput(true);
            h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
            js = Sky.read(h);
            java.io.FileOutputStream o = new java.io.FileOutputStream(f); o.write(js.getBytes("UTF-8")); o.close();
        }
        ArrayList<Peak> L = new ArrayList<Peak>();
        org.json.JSONArray el = new org.json.JSONObject(js).getJSONArray("elements");
        for (int i = 0; i < el.length(); i++) {
            org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
            if (tg == null) continue;
            Peak p = new Peak(); p.name = tg.optString("name"); p.lat = e.getDouble("lat"); p.lon = e.getDouble("lon");
            try { p.ele = Float.parseFloat(tg.optString("ele", "").replace(",", ".").replaceAll("[^0-9.\\-]", "")); } catch (Exception x) { p.ele = Float.NaN; }
            L.add(p);
        }
        return L;
    }

    /** "KÖNIGSTUHL · 567 M · 3.1 KM" for the most prominent visible peak, else null */
    static String topPeak(Context c) {
        ArrayList<Peak> L = peaks(c);
        if (L == null) return null;
        for (Peak p : L) if (p.visible) return String.format(Locale.US, "%s · %d M · %.1f KM", p.name.toUpperCase(Locale.getDefault()), Math.round(p.ele), p.dist / 1000f);
        return null;
    }

    static int visibleCount() { ArrayList<Peak> L = peaks; int n = 0; if (L != null) for (Peak p : L) if (p.visible) n++; return n; }
}

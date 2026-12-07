package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Isochrones (IsoAct): how far you get from where you stand in 15, 30 and 45 minutes on foot and by public
 * transport.
 *
 *   transit   Transitous (MOTIS 2, the community's open routing over every published timetable) answers one-to-all:
 *             each stop reachable within 45 minutes, the fastest time to it and the transfers. Asked with your position
 *             rounded to 3 decimals (about 100 m), when the page opens.
 *   the field  for every cell of a grid around you, the least of: walking there straight (80 m a minute, 1.25 for
 *             the street detour), or reaching a stop and walking on from it. Min over stops of d + w(stop, cell).
 *   the lines  marching squares on that field at 15, 30 and 45 minutes: each grid square's four corners give a
 *             case (16 of them), each case one or two segments cut where the time crosses the level, interpolated.
 */
final class Iso {
    private Iso() { }
    static final double WALK = 80.0 / 1.25;                        // metres of straight line a minute
    static final int[] LEVELS = {15, 30, 45};

    static final class Stop { String name; double lat, lon; int min, k; }

    static final class Field {
        double lat0, lon0, lat1, lon1;                             // the grid's box
        int n;                                                     // cells a side
        float[] t;                                                 // minutes, row-major from the north-west
        int[] via;                                                 // the stop each cell is reached through, -1 on foot
        double oLat, oLon;
        float at(int i, int j) { return t[j * n + i]; }
    }

    static ArrayList<Stop> parse(String json) throws Exception {
        ArrayList<Stop> out = new ArrayList<Stop>();
        org.json.JSONArray a = new org.json.JSONObject(json).optJSONArray("all");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject e = a.getJSONObject(i), p = e.optJSONObject("place");
            if (p == null) continue;
            Stop s = new Stop();
            s.name = p.optString("name", "stop"); s.lat = p.optDouble("lat"); s.lon = p.optDouble("lon");
            s.min = e.optInt("duration"); s.k = e.optInt("k");
            if (!Double.isNaN(s.lat) && !Double.isNaN(s.lon)) out.add(s);
        }
        return out;
    }

    static ArrayList<Stop> fetch(double lat, double lon, int max) throws Exception {
        String url = String.format(Locale.US, "https://api.transitous.org/api/v1/one-to-all?one=%.3f,%.3f&maxTravelTime=%d", lat, lon, max);
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(15000); h.setReadTimeout(60000);
        return parse(Sky.read(h));
    }

    static double mx(double lon, double lon0, double lat0) { return (lon - lon0) * 111320.0 * Math.cos(Math.toRadians(lat0)); }
    static double my(double lat, double lat0) { return (lat - lat0) * 110540.0; }

    /** the travel-time field on an n x n grid that holds everything reachable within max minutes */
    static Field field(double oLat, double oLon, ArrayList<Stop> stops, int max, int n) {
        Field f = new Field();
        f.n = n; f.oLat = oLat; f.oLon = oLon;
        double r = max * WALK;                                       // the walk alone
        double minY = -r, maxY = r, minX = -r, maxX = r;
        for (Stop s : stops) {
            if (s.min >= max) continue;
            double rr = (max - s.min) * WALK, x = mx(s.lon, oLon, oLat), y = my(s.lat, oLat);
            minX = Math.min(minX, x - rr); maxX = Math.max(maxX, x + rr); minY = Math.min(minY, y - rr); maxY = Math.max(maxY, y + rr);
        }
        double span = Math.max(maxX - minX, maxY - minY), cx = (minX + maxX) / 2, cy = (minY + maxY) / 2;
        minX = cx - span / 2; maxX = cx + span / 2; minY = cy - span / 2; maxY = cy + span / 2;
        double kx = 111320.0 * Math.cos(Math.toRadians(oLat));
        f.lon0 = oLon + minX / kx; f.lon1 = oLon + maxX / kx; f.lat1 = oLat + minY / 110540.0; f.lat0 = oLat + maxY / 110540.0;
        f.t = new float[n * n]; f.via = new int[n * n];
        double[] sx = new double[stops.size()], sy = new double[stops.size()];
        for (int k = 0; k < stops.size(); k++) { sx[k] = mx(stops.get(k).lon, oLon, oLat); sy[k] = my(stops.get(k).lat, oLat); }
        for (int j = 0; j < n; j++) {
            double y = maxY - (j + 0.5) * span / n;
            for (int i = 0; i < n; i++) {
                double x = minX + (i + 0.5) * span / n;
                double best = Math.hypot(x, y) / WALK; int via = -1;
                for (int k = 0; k < sx.length; k++) {
                    double d = stops.get(k).min;
                    if (d >= best) continue;
                    double t = d + Math.hypot(x - sx[k], y - sy[k]) / WALK;
                    if (t < best) { best = t; via = k; }
                }
                f.t[j * n + i] = (float) best; f.via[j * n + i] = via;
            }
        }
        return f;
    }

    /** marching squares: segments {x0, y0, x1, y1} in grid units (cell centres at i + 0.5) where the field crosses level */
    static ArrayList<float[]> contour(Field f, float level) {
        ArrayList<float[]> out = new ArrayList<float[]>();
        int n = f.n;
        for (int j = 0; j + 1 < n; j++) for (int i = 0; i + 1 < n; i++) {
            float a = f.at(i, j), b = f.at(i + 1, j), c = f.at(i + 1, j + 1), d = f.at(i, j + 1);     // NW, NE, SE, SW
            int k = (a < level ? 8 : 0) | (b < level ? 4 : 0) | (c < level ? 2 : 0) | (d < level ? 1 : 0);
            if (k == 0 || k == 15) continue;
            float x = i + 0.5f, y = j + 0.5f;
            float[] top = {x + t(a, b, level), y}, right = {x + 1, y + t(b, c, level)}, bottom = {x + t(d, c, level), y + 1}, left = {x, y + t(a, d, level)};
            switch (k) {
                case 1: case 14: seg(out, left, bottom); break;
                case 2: case 13: seg(out, bottom, right); break;
                case 3: case 12: seg(out, left, right); break;
                case 4: case 11: seg(out, top, right); break;
                case 6: case 9: seg(out, top, bottom); break;
                case 7: case 8: seg(out, left, top); break;
                case 5: case 10: {                                       // a saddle: the centre decides
                    float m = (a + b + c + d) / 4;
                    boolean in = m < level;
                    if ((k == 5) == in) { seg(out, left, top); seg(out, bottom, right); } else { seg(out, left, bottom); seg(out, top, right); }
                    break;
                }
            }
        }
        return out;
    }

    static float t(float p, float q, float level) { return q == p ? 0.5f : Math.max(0, Math.min(1, (level - p) / (q - p))); }

    static void seg(ArrayList<float[]> out, float[] a, float[] b) { out.add(new float[]{a[0], a[1], b[0], b[1]}); }

    /** the grid cell of a place, or null outside */
    static int[] cell(Field f, double lat, double lon) {
        int i = (int) Math.floor((lon - f.lon0) / (f.lon1 - f.lon0) * f.n), j = (int) Math.floor((f.lat0 - lat) / (f.lat0 - f.lat1) * f.n);
        return i < 0 || j < 0 || i >= f.n || j >= f.n ? null : new int[]{i, j};
    }
}

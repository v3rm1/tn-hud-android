package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Map data from OpenStreetMap (roads, rails, trails) kept in fixed squares of 0.04 degrees, a file each, so that moving
 * on only downloads the squares not seen before: Overpass sends its answers uncompressed, and a city's roads are several
 * megabytes. A square's file holds lines "tag;lat,lon,lat,lon,...[;more]", those that touch it; a line across squares is
 * in each of them and comes back once. Files are fetched again after 30 days, and go after 90.
 */
final class OsmGrid {
    private OsmGrid() { }

    static final double SIDE = 0.04;
    static final int MOST = 150;                                   // squares in one map: beyond it (a journey) nothing is drawn or fetched
    static final long FRESH = 30 * 86400000L, KEEP = 90 * 86400000L;

    /** the Overpass query for some boxes, each "(south,west,north,east)" */
    interface Query { String of(List<String> boxes); }

    static final class Lines { final LinkedHashSet<String> list = new LinkedHashSet<String>(); boolean complete; }

    static int cell(double deg) { return (int) Math.floor(deg / SIDE + 1e-9); }

    /** {iy, ix} of every square an area touches, row by row */
    static ArrayList<int[]> cells(double lat0, double lat1, double lon0, double lon1) {
        ArrayList<int[]> L = new ArrayList<int[]>();
        int y0 = cell(lat0), y1 = cell(lat1), x0 = cell(lon0), x1 = cell(lon1);
        if ((y1 - y0 + 1L) * (x1 - x0 + 1L) > MOST) return L;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) L.add(new int[]{y, x});
        return L;
    }

    /** squares (row by row) as boxes, neighbours in a row joined */
    static ArrayList<String> boxes(List<int[]> cells) {
        ArrayList<String> L = new ArrayList<String>();
        for (int i = 0; i < cells.size(); ) {
            int[] a = cells.get(i); int n = 1;
            while (i + n < cells.size() && cells.get(i + n)[0] == a[0] && cells.get(i + n)[1] == a[1] + n) n++;
            L.add(String.format(Locale.US, "(%.2f,%.2f,%.2f,%.2f)", a[0] * SIDE, a[1] * SIDE, (a[0] + 1) * SIDE, (a[1] + n) * SIDE));
            i += n;
        }
        return L;
    }

    static String key(int y, int x) { return y + "_" + x; }

    /** each line into the squares (by key) its points or the stretches between them touch */
    static void share(String lines, Map<String, StringBuilder> into) {
        for (String line : lines.split("\n")) {
            String[] f = line.split(";", 3);
            if (f.length < 2) continue;
            String[] v = f[1].split(",");
            LinkedHashSet<String> at = new LinkedHashSet<String>();
            int py = 0, px = 0;
            for (int i = 0; i + 1 < v.length; i += 2) {
                int y = cell(Double.parseDouble(v[i])), x = cell(Double.parseDouble(v[i + 1]));
                if (i == 0) { py = y; px = x; }
                for (int yy = Math.min(y, py); yy <= Math.max(y, py); yy++) for (int xx = Math.min(x, px); xx <= Math.max(x, px); xx++) at.add(key(yy, xx));
                py = y; px = x;
            }
            for (String k : at) { StringBuilder b = into.get(k); if (b != null) b.append(line).append('\n'); }
        }
    }

    /** "tag;lat,lon,..." for a way's geometry, or null */
    static String line(String tag, org.json.JSONArray g) throws org.json.JSONException {
        if (g == null || g.length() < 2) return null;
        StringBuilder b = new StringBuilder(tag).append(';');
        for (int j = 0; j < g.length(); j++) {
            org.json.JSONObject p = g.getJSONObject(j);
            b.append(j == 0 ? "" : ",").append(String.format(Locale.US, "%.5f,%.5f", p.getDouble("lat"), p.getDouble("lon")));
        }
        return b.toString();
    }

    /** {lats, lons} of a line */
    static float[][] points(String line) {
        String[] v = line.split(";", 3)[1].split(",");
        float[][] p = new float[2][v.length / 2];
        for (int i = 0; i + 1 < v.length; i += 2) { p[0][i / 2] = Float.parseFloat(v[i]); p[1][i / 2] = Float.parseFloat(v[i + 1]); }
        return p;
    }

    /** an area's lines from files/dir, the missing or old squares downloaded first when that is fine (DataUse); complete
     *  when every square was there. Worker threads only: one download at a time, the others wait and find its files */
    static Lines lines(Context c, String dir, String kind, double lat0, double lat1, double lon0, double lon1, Query q, Osm.Pack pack) {
        File d = new File(c.getFilesDir(), dir); d.mkdirs();
        ArrayList<int[]> all = cells(lat0, lat1, lon0, lon1);
        if (DataUse.mayMap(c)) try { fetch(d, kind, all, q, pack); } catch (Exception e) { android.util.Log.i("TN-HUD", dir + ": " + e); }   // offline: what is stored
        Lines out = new Lines(); out.complete = true;
        for (int[] a : all) {
            File f = file(d, kind, a);
            if (!f.exists()) { out.complete = false; continue; }
            try { for (String l : Disk.text(f).split("\n")) if (l.indexOf(';') > 0) out.list.add(l); } catch (Exception e) { out.complete = false; }
        }
        return out;
    }

    static File file(File d, String kind, int[] a) { return new File(d, "g" + kind + "_" + key(a[0], a[1]) + ".txt"); }

    static synchronized void fetch(File d, String kind, List<int[]> all, Query q, Osm.Pack pack) throws Exception {
        long now = System.currentTimeMillis();
        ArrayList<int[]> miss = new ArrayList<int[]>();
        for (int[] a : all) { File f = file(d, kind, a); if (!f.exists() || now - f.lastModified() > FRESH) miss.add(a); }
        if (miss.isEmpty()) return;
        LinkedHashMap<String, StringBuilder> into = new LinkedHashMap<String, StringBuilder>();
        for (int[] a : miss) into.put(key(a[0], a[1]), new StringBuilder());
        share(pack.pack(Osm.elements(q.of(boxes(miss)))), into);
        for (int[] a : miss) Disk.write(file(d, kind, a), into.get(key(a[0], a[1])).toString());
        File[] old = d.listFiles();                                // whole-area files of earlier versions, and squares long left
        if (old != null) for (File f : old) if (!f.getName().startsWith("g") || now - f.lastModified() > KEEP) f.delete();
    }

    /** sel for every box, joined: "way[...](box);way[...](box);" */
    static String each(String sel, List<String> boxes) {
        StringBuilder b = new StringBuilder();
        for (String x : boxes) b.append(sel).append(x).append(';');
        return b.toString();
    }
}

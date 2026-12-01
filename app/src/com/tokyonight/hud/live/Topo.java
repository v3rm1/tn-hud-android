package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.io.File;
import java.util.Locale;

/**
 * A topographic map of where you are, as the lock screen's background (pref lkTopo) and behind the paths:
 *
 *   terrain    elevation tiles in Mapzen's Terrarium encoding from the AWS open data set (elevation-tiles-prod, free,
 *              no key; height = R * 256 + G + B / 256 - 32768 m), fetched once per tile and kept in files/terrain
 *   contours   marching squares over the heights at an interval that suits the relief in view (5 to 100 m, so a
 *              valley and a mountain both get about 25 lines); every fifth one heavier, with its height written on it
 *   light      a hillshade lit from the Sun where it really is (azimuth and altitude now), faint; at night the lines
 *              glow a little in the accent instead
 *   on top     your paths of the week, home and work, and where you are (a slow pulse)
 *
 * Rendered on a worker thread into a bitmap at half the screen's size, again when you move 3 km or the Sun has moved
 * (every 20 minutes); a flat place (under 15 m of relief) or no terrain yet leaves the day's signature showing.
 */
final class Topo {
    static final String URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/%d/%d/%d.png";

    // ================================================================ terrain tiles
    static final java.util.Map<String, float[]> tiles = new java.util.concurrent.ConcurrentHashMap<String, float[]>();
    static final java.util.Set<String> loading = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    /** the 256 x 256 heights of a tile, from memory, the file cache, or the network (blocking: worker thread only) */
    static float[] tile(Context c, int z, int x, int y) {
        String k = z + "_" + x + "_" + y;
        float[] h = tiles.get(k);
        if (h != null) return h;
        File d = new File(c.getFilesDir(), "terrain"); d.mkdirs();
        File f = new File(d, k + ".png");
        try {
            if (!f.exists()) {
                java.net.HttpURLConnection u = (java.net.HttpURLConnection) new java.net.URL(String.format(Locale.US, URL, z, x, y)).openConnection();
                u.setConnectTimeout(8000); u.setReadTimeout(12000);
                java.io.InputStream in = u.getInputStream();
                java.io.FileOutputStream o = new java.io.FileOutputStream(f);
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                o.close(); in.close();
            }
            Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath());
            if (b == null) { f.delete(); return null; }
            int[] px = new int[256 * 256];
            b.getPixels(px, 0, 256, 0, 0, 256, 256);
            b.recycle();
            h = new float[256 * 256];
            for (int i = 0; i < px.length; i++) { int p = px[i]; h[i] = ((p >> 16) & 255) * 256f + ((p >> 8) & 255) + (p & 255) / 256f - 32768f; }
            if (tiles.size() > 40) tiles.clear();
            tiles.put(k, h);
            return h;
        } catch (Throwable t) { return null; }
    }

    static double tx(double lon, int z) { return (lon + 180) / 360 * (1 << z); }
    static double ty(double lat, int z) { double r = Math.toRadians(lat); return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << z); }

    /** the height at lat/lon (bilinear within the tile grid), NaN when the tile isn't there */
    static float height(Context c, double lat, double lon, int z) {
        double x = tx(lon, z), y = ty(lat, z);
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float[] t = tile(c, z, ix, iy);
        if (t == null) return Float.NaN;
        double fx = (x - ix) * 255, fy = (y - iy) * 255;
        int x0 = (int) fx, y0 = (int) fy, x1 = Math.min(255, x0 + 1), y1 = Math.min(255, y0 + 1);
        double ax = fx - x0, ay = fy - y0;
        return (float) ((t[y0 * 256 + x0] * (1 - ax) + t[y0 * 256 + x1] * ax) * (1 - ay) + (t[y1 * 256 + x0] * (1 - ax) + t[y1 * 256 + x1] * ax) * ay);
    }

    // ================================================================ render
    static final class Map0 { Bitmap bmp; double lat0, lat1, lon0, lon1; int w, h; float relief; long at; String key; }
    static volatile Map0 lock; static volatile boolean busy;

    /** an area's map: heights sampled on a grid (every `step` px), hillshade, contours, labels; null when no terrain */
    static Map0 render(Context c, double lat0, double lat1, double lon0, double lon1, int w, int h, int accent, long when) {
        double mPerDegLat = 111320, mPerDegLon = 111320 * Math.cos(Math.toRadians((lat0 + lat1) / 2));
        double mpp = (lon1 - lon0) * mPerDegLon / w;                // metres per output pixel
        int z = Math.max(8, Math.min(13, (int) Math.round(Math.log(156543.0 * Math.cos(Math.toRadians((lat0 + lat1) / 2)) / Math.max(1, mpp * 1.5)) / Math.log(2))));
        int step = 3, gw = w / step + 2, gh = h / step + 2;
        float[] E = new float[gw * gh];
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE; int miss = 0;
        for (int j = 0; j < gh; j++) for (int i = 0; i < gw; i++) {
            double lon = lon0 + (lon1 - lon0) * (i * step) / w, lat = lat1 - (lat1 - lat0) * (j * step) / h;
            float e = height(c, lat, lon, z);
            if (Float.isNaN(e)) { miss++; e = 0; }
            E[j * gw + i] = e;
            mn = Math.min(mn, e); mx = Math.max(mx, e);
        }
        if (miss > gw * gh / 4) return null;                        // the terrain isn't there (offline)
        Map0 m = new Map0(); m.lat0 = lat0; m.lat1 = lat1; m.lon0 = lon0; m.lon1 = lon1; m.w = w; m.h = h; m.relief = mx - mn; m.at = when;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        // ---- hillshade, lit from the Sun now (faint): one rect per grid cell
        HudRenderer.Data d = HudBus.data;
        double sunAz = 135, sunAlt = 35;
        try {
            double la = (lat0 + lat1) / 2, lo = (lon0 + lon1) / 2;
            double[] sp = Astro.pos(Astro.SUN, when, la, lo);
            sunAlt = sp[0]; sunAz = sp.length > 1 ? sp[1] : 135;
        } catch (Throwable ignored) { }
        boolean night = sunAlt < -4;
        double az = Math.toRadians(sunAz), alt = Math.toRadians(Math.max(8, sunAlt));
        double lx = Math.sin(az) * Math.cos(alt), ly = -Math.cos(az) * Math.cos(alt), lz = Math.sin(alt);
        double cell = mpp * step;
        int[] shade = new int[gw * gh];                          // one pixel per grid cell, scaled up with filtering: smooth
        float[] grad = new float[gw * gh];
        int base = (night ? accent : 0xFFC0CAF5) & 0x00FFFFFF;
        for (int j = 1; j < gh - 1; j++) for (int i = 1; i < gw - 1; i++) {
            double dzdx = (E[j * gw + i + 1] - E[j * gw + i - 1]) / (2 * cell), dzdy = (E[(j + 1) * gw + i] - E[(j - 1) * gw + i]) / (2 * cell);
            grad[j * gw + i] = (float) Math.hypot(dzdx, dzdy);
            double nx = -dzdx, ny = dzdy, nl = Math.sqrt(nx * nx + ny * ny + 1);
            double s0 = (nx * lx + ny * ly + lz) / nl;               // 1 facing the Sun
            int a = (int) Math.max(0, Math.min(night ? 26 : 46, (s0 - lz) * (night ? 30 : 90)));   // flat ground stays black
            shade[j * gw + i] = (a << 24) | base;
        }
        Bitmap sh = Bitmap.createBitmap(shade, gw, gh, Bitmap.Config.ARGB_8888);
        cv.drawBitmap(sh, null, new android.graphics.RectF(-step, -step, (gw - 1) * step, (gh - 1) * step), new Paint(Paint.FILTER_BITMAP_FLAG));
        sh.recycle();
        // ---- contours by marching squares
        float relief = mx - mn;
        // the interval: about 25 lines over the relief, but never closer than ~5 px on the steep slopes (90th percentile)
        float[] gs = grad.clone(); java.util.Arrays.sort(gs);
        float steep = gs[(int) (gs.length * 0.9f)];
        double minIv = steep * mpp * 5;
        float[] nice = {5, 10, 20, 25, 50, 100, 200};
        float iv = nice[nice.length - 1];
        for (float n : nice) if (relief / n <= 28 && n >= minIv) { iv = n; break; }
        Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG); ln.setStyle(Paint.Style.STROKE); ln.setStrokeCap(Paint.Cap.ROUND);
        Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG); lab.setTextSize(9 * c.getResources().getDisplayMetrics().density / 2 * 2); lab.setTypeface(MetroShade.mono(c));
        float dpx = c.getResources().getDisplayMetrics().density / 2;   // the bitmap is half the screen
        for (float lvl = (float) Math.ceil(mn / iv) * iv; lvl <= mx; lvl += iv) {
            boolean index = Math.round(lvl / iv) % 5 == 0;
            ln.setStrokeWidth((index ? 1.6f : 0.9f) * dpx * 2);
            ln.setColor((accent & 0x00FFFFFF) | ((index ? (night ? 0x90 : 0x78) : (night ? 0x50 : 0x40)) << 24));
            Path p = new Path();
            int labels = 0; float lastLx = -999, lastLy = -999;
            for (int j = 0; j < gh - 1; j++) for (int i = 0; i < gw - 1; i++) {
                float a = E[j * gw + i], bb = E[j * gw + i + 1], cc = E[(j + 1) * gw + i + 1], dd = E[(j + 1) * gw + i];
                int k = (a > lvl ? 8 : 0) | (bb > lvl ? 4 : 0) | (cc > lvl ? 2 : 0) | (dd > lvl ? 1 : 0);
                if (k == 0 || k == 15) continue;
                float x = i * step, y = j * step, s0 = step;
                float tx = x + s0 * fr(lvl, a, bb), ty0 = y;                       // top edge
                float rx = x + s0, ry = y + s0 * fr(lvl, bb, cc);                 // right
                float bx = x + s0 * fr(lvl, dd, cc), by = y + s0;                 // bottom
                float lx0 = x, ly0 = y + s0 * fr(lvl, a, dd);                     // left
                switch (k) {
                    case 1: case 14: seg(p, lx0, ly0, bx, by); break;
                    case 2: case 13: seg(p, bx, by, rx, ry); break;
                    case 3: case 12: seg(p, lx0, ly0, rx, ry); break;
                    case 4: case 11: seg(p, tx, ty0, rx, ry); break;
                    case 5: seg(p, lx0, ly0, tx, ty0); seg(p, bx, by, rx, ry); break;
                    case 6: case 9: seg(p, tx, ty0, bx, by); break;
                    case 7: case 8: seg(p, lx0, ly0, tx, ty0); break;
                    case 10: seg(p, tx, ty0, rx, ry); seg(p, lx0, ly0, bx, by); break;
                }
                if (index && labels < 4 && (k == 3 || k == 12) && Math.hypot(x - lastLx, y - lastLy) > w / 3f && x > 20 && x < w - 40 && y > 40 && y < h - 20) {
                    lab.setColor((accent & 0x00FFFFFF) | 0xA0000000);
                    cv.drawText(String.valueOf(Math.round(lvl)), x + 2, ly0 - 2, lab);
                    labels++; lastLx = x; lastLy = y;
                }
            }
            cv.drawPath(p, ln);
        }
        m.bmp = b;
        return m;
    }

    static float fr(float lvl, float a, float b) { float d = b - a; return Math.abs(d) < 1e-3 ? 0.5f : Math.max(0, Math.min(1, (lvl - a) / d)); }
    static void seg(Path p, float x0, float y0, float x1, float y1) { p.moveTo(x0, y0); p.lineTo(x1, y1); }

    // ================================================================ the lock screen
    static double cLat = Double.NaN, cLon;

    /** draws the map under the lock screen (true), or false when there is none yet (or the place is flat) */
    static boolean drawLock(final Context c, Canvas cv, final int W, final int H, final int accent) {
        android.location.Location f = Places.fix;
        double[] home = Places.place(c, "home");
        double la = f != null ? f.getLatitude() : home != null ? home[0] : Double.NaN, lo = f != null ? f.getLongitude() : home != null ? home[1] : 0;
        if (Double.isNaN(la)) return false;
        final long now = System.currentTimeMillis();
        Map0 m = lock;
        boolean moved = Double.isNaN(cLat) || Transit.metres(cLat, cLon, la, lo) > 3000;
        if ((m == null || moved || now - m.at > 20 * 60000L || m.w != W / 2) && !busy) {
            busy = true;
            if (moved) { cLat = la; cLon = lo; }
            final double ca = cLat, co = cLon;
            new Thread(new Runnable() { public void run() {
                try {
                    int w = W / 2, h = H / 2;
                    double spanLon = 0.11, spanLat = spanLon * h / w * Math.cos(Math.toRadians(ca));   // about 8 km across
                    Map0 r = render(c, ca - spanLat / 2, ca + spanLat / 2, co - spanLon / 2, co + spanLon / 2, w, h, accent, now);
                    if (r != null) lock = r;
                } catch (Throwable ignored) { } finally { busy = false; MetroLock.kickNow(); }
            } }).start();
        }
        if (m == null || m.relief < 15) return false;
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        cv.drawBitmap(m.bmp, null, new android.graphics.Rect(0, 0, W, H), p);
        overlay(c, cv, m, W, H, la, lo, accent);
        return true;
    }

    /** paths of the week, home and work, and you (a slow pulse), on a map drawn at W x H */
    static void overlay(Context c, Canvas cv, Map0 m, int W, int H, double la, double lo, int accent) {
        float dp = c.getResources().getDisplayMetrics().density;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(2 * dp); p.setColor((accent & 0x00FFFFFF) | 0xB0000000);
        Path path = new Path();
        for (Tracker.Track t : Tracker.week(c, 0)) {
            path.reset();
            for (int i = 0; i < t.pts.size(); i++) { double[] q = t.pts.get(i); float x = px(m, q[2], W), y = py(m, q[1], H); if (i == 0) path.moveTo(x, y); else path.lineTo(x, y); }
            cv.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        for (String w : new String[]{"home", "work"}) {
            double[] pl = Places.place(c, w);
            if (pl == null) continue;
            float x = px(m, pl[1], W), y = py(m, pl[0], H);
            p.setColor(Metro.TEXT); cv.drawRect(x - 3 * dp, y - 3 * dp, x + 3 * dp, y + 3 * dp, p);
        }
        float ph = (android.os.SystemClock.uptimeMillis() % 3000) / 3000f;
        float x = px(m, lo, W), y = py(m, la, H);
        p.setColor(accent); cv.drawCircle(x, y, 3.5f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor((accent & 0x00FFFFFF) | ((int) ((1 - ph) * 200) << 24));
        cv.drawCircle(x, y, (4 + ph * 22) * dp, p);
    }

    static float px(Map0 m, double lon, int W) { return (float) ((lon - m.lon0) / (m.lon1 - m.lon0) * W); }
    static float py(Map0 m, double lat, int H) { return (float) ((m.lat1 - lat) / (m.lat1 - m.lat0) * H); }

    // ================================================================ behind the paths
    static volatile Map0 paths; static volatile boolean pathsBusy;

    /** the map for an area (the paths screen), rendered once per area on a worker thread; null until ready */
    static Map0 area(final Context c, final double lat0, final double lat1, final double lon0, final double lon1, final int w, final int h, final int accent, final Runnable ready) {
        final String key = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f,%d", lat0, lat1, lon0, lon1, w);
        Map0 m = paths;
        if (m != null && key.equals(m.key)) return m;
        if (!pathsBusy) {
            pathsBusy = true;
            new Thread(new Runnable() { public void run() {
                try { Map0 r = render(c, lat0, lat1, lon0, lon1, w / 2, h / 2, accent, System.currentTimeMillis()); if (r != null) { r.key = key; paths = r; } }
                catch (Throwable ignored) { } finally { pathsBusy = false; if (ready != null) ready.run(); }
            } }).start();
        }
        return null;
    }
}

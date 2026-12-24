package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Zero-dependency dark OSM raster tile engine (OpenStreetMap tiles, darkened) for Paths (TracksAct)
 * and Chronicle (ChronicleAct):
 *   - Pure #000000 AMOLED black crush via ColorMatrixColorFilter (zero grey haze)
 *   - 8 MB in-memory LruCache + 25 MB disk LRU cache in files/maptiles/ (works offline once viewed)
 *   - 3-thread async fetcher with in-flight deduplication and exact extent-aligned Canvas projection
 */
final class MapTiles {
    private MapTiles() { }

    // OpenStreetMap's own tiles, darkened on the phone. (Carto's free dark tiles now answer every request with an "API KEY
    // REQUIRED" picture; Stadia needs a key too.) One tile server, a User-Agent that names the app, three threads at most.
    private static final String URL = "https://tile.openstreetmap.org/%d/%d/%d.png";
    private static final String DIR = "maptiles_osm";
    private static final long MAX_DISK_BYTES = 25L * 1024L * 1024L;

    private static final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b == null ? 0 : b.getByteCount(); }
    };
    private static final Set<String> inflight = ConcurrentHashMap.newKeySet();
    private static final ExecutorService pool = Executors.newFixedThreadPool(3);
    private static final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final Paint attr = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static volatile long lastPruneAt;

    static {
        // The light map inverted with the hue turned back by 180 degrees (water stays blue, parks green), brightened, and the
        // land crushed to pure #000000 for AMOLED: out = G * (M * (255 - in)) - c, M the CSS hue-rotate(180deg) matrix
        final float g = 1.6f, c = 22f;
        final float[][] m = {{-0.574f, 1.430f, 0.144f}, {0.426f, 0.430f, 0.144f}, {0.426f, 1.430f, -0.856f}};
        ColorMatrix cm = new ColorMatrix(new float[]{
                -g * m[0][0], -g * m[0][1], -g * m[0][2], 0f, g * 255f - c,
                -g * m[1][0], -g * m[1][1], -g * m[1][2], 0f, g * 255f - c,
                -g * m[2][0], -g * m[2][1], -g * m[2][2], 0f, g * 255f - c,
                0f, 0f, 0f, 1f, 0f
        });
        tilePaint.setColorFilter(new ColorMatrixColorFilter(cm));
    }

    static boolean enabled(Context c) {
        return c == null || Prefs.of(c).getBoolean("mapUseTiles", true);
    }

    static boolean toggle(Context c) {
        boolean next = !enabled(c);
        Prefs.of(c).edit().putBoolean("mapUseTiles", next).apply();
        return next;
    }

    /** Draws aligned Dark OSM tiles inside `area` for geographic extent `ex = {lat0, lat1, lon0, lon1}`. Returns true if at least one tile drew. */
    static boolean draw(final Context c, Canvas cv, RectF area, double[] ex, final Runnable onReady) {
        if (c == null || cv == null || area == null || ex == null || ex.length < 4) return false;
        double lat0 = ex[0], lat1 = ex[1], lon0 = ex[2], lon1 = ex[3];
        if (lat1 <= lat0 || lon1 <= lon0 || area.width() < 16 || area.height() < 16) return false;

        // Pick integer Web Mercator zoom matching viewport pixel density (~256 dp per tile)
        double lonSpan = Math.max(1e-5, lon1 - lon0);
        float dp = c.getResources().getDisplayMetrics().density;
        double desiredTilesX = Math.max(1.0, area.width() / (220.0 * dp));
        int z = (int) Math.round(Math.log(360.0 * desiredTilesX / lonSpan) / Math.log(2.0));
        if (z < 3) z = 3;
        if (z > 17) z = 17;

        int n = 1 << z;
        int tx0 = clamp((int) Math.floor(lonToTileX(lon0, n)), 0, n - 1);
        int tx1 = clamp((int) Math.floor(lonToTileX(lon1, n)), 0, n - 1);
        int ty0 = clamp((int) Math.floor(latToTileY(lat1, n)), 0, n - 1);   // north = smaller tile Y
        int ty1 = clamp((int) Math.floor(latToTileY(lat0, n)), 0, n - 1);   // south = larger tile Y
        if ((tx1 - tx0 + 1) * (ty1 - ty0 + 1) > 36 && z > 3) {              // cap tile count on ultra-wide extents
            z--;
            n = 1 << z;
            tx0 = clamp((int) Math.floor(lonToTileX(lon0, n)), 0, n - 1);
            tx1 = clamp((int) Math.floor(lonToTileX(lon1, n)), 0, n - 1);
            ty0 = clamp((int) Math.floor(latToTileY(lat1, n)), 0, n - 1);
            ty1 = clamp((int) Math.floor(latToTileY(lat0, n)), 0, n - 1);
        }

        boolean drewAny = false;
        RectF dst = new RectF();
        cv.save();
        cv.clipRect(area);
        for (int tx = tx0; tx <= tx1; tx++) {
            double tLon0 = tileXToLon(tx, n);
            double tLon1 = tileXToLon(tx + 1, n);
            float left = (float) (area.left + (tLon0 - lon0) / (lon1 - lon0) * area.width());
            float right = (float) (area.left + (tLon1 - lon0) / (lon1 - lon0) * area.width());
            for (int ty = ty0; ty <= ty1; ty++) {
                double tLatN = tileYToLat(ty, n);
                double tLatS = tileYToLat(ty + 1, n);
                float top = (float) (area.top + (lat1 - tLatN) / (lat1 - lat0) * area.height());
                float bot = (float) (area.top + (lat1 - tLatS) / (lat1 - lat0) * area.height());
                Bitmap bmp = getOrFetch(c, z, tx, ty, onReady);
                if (bmp != null && !bmp.isRecycled()) {
                    dst.set(left - 0.5f, top - 0.5f, right + 0.5f, bot + 0.5f);
                    cv.drawBitmap(bmp, null, dst, tilePaint);
                    drewAny = true;
                }
            }
        }
        if (drewAny) {                                                      // the map's licence asks for its credit on the map
            attr.setTextSize(10 * dp); attr.setColor(0x99FFFFFF);
            cv.drawText("\u00a9 OpenStreetMap contributors", area.left + 6 * dp, area.bottom - 5 * dp, attr);
        }
        cv.restore();
        return drewAny;
    }

    private static Bitmap getOrFetch(final Context c, final int z, final int x, final int y, final Runnable onReady) {
        final String key = z + "_" + x + "_" + y;
        Bitmap b = mem.get(key);
        if (b != null) return b;
        if (!inflight.add(key)) return null;
        final Context app = c.getApplicationContext();
        pool.execute(new Runnable() {
            public void run() {
                try {
                    File old = new File(app.getFilesDir(), "maptiles");              // Carto's placeholders: gone
                    if (old.exists()) { File[] fs = old.listFiles(); if (fs != null) for (File x : fs) x.delete(); old.delete(); }
                    File dir = new File(app.getFilesDir(), DIR);
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, key + ".png");
                    if (!f.exists() || f.length() < 100) {
                        if (!DataUse.unmetered(app)) return;                    // on mobile data: the tiles already here
                        download(String.format(Locale.US, URL, z, x, y), f);
                        maybePrune(dir);
                    } else {
                        f.setLastModified(System.currentTimeMillis());
                    }
                    if (f.exists() && f.length() >= 100) {
                        Bitmap dec = BitmapFactory.decodeFile(f.getPath());
                        if (dec != null) {
                            mem.put(key, dec);
                            if (onReady != null) onReady.run();
                        } else {
                            f.delete();
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    inflight.remove(key);
                }
            }
        });
        return null;
    }

    private static boolean download(String urlStr, File dest) {
        HttpURLConnection u = null;
        try {
            u = (HttpURLConnection) new URL(urlStr).openConnection();
            u.setRequestProperty("User-Agent", "TN-HUD/56 (Android; personal launcher)");
            u.setConnectTimeout(7000);
            u.setReadTimeout(10000);
            if (u.getResponseCode() != 200) return false;
            File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
            InputStream in = u.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.close();
            in.close();
            if (tmp.length() < 100) { tmp.delete(); return false; }
            return tmp.renameTo(dest);
        } catch (Throwable t) {
            return false;
        } finally {
            if (u != null) u.disconnect();
        }
    }

    private static void maybePrune(File dir) {
        long now = System.currentTimeMillis();
        if (now - lastPruneAt < 10 * 60_000L) return;
        lastPruneAt = now;
        try {
            File[] fs = dir.listFiles();
            if (fs == null || fs.length < 40) return;
            long total = 0;
            for (File f : fs) total += f.length();
            if (total <= MAX_DISK_BYTES) return;
            Arrays.sort(fs, new Comparator<File>() {
                public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); }
            });
            for (File f : fs) {
                if (total <= MAX_DISK_BYTES * 8 / 10) break;
                total -= f.length();
                f.delete();
            }
        } catch (Throwable ignored) { }
    }

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }
    private static double lonToTileX(double lon, int n) { return (lon + 180.0) / 360.0 * n; }
    private static double latToTileY(double lat, int n) {
        double r = Math.toRadians(Math.max(-85.0511, Math.min(85.0511, lat)));
        return (1.0 - Math.log(Math.tan(r) + 1.0 / Math.cos(r)) / Math.PI) / 2.0 * n;
    }
    private static double tileXToLon(int x, int n) { return x / (double) n * 360.0 - 180.0; }
    private static double tileYToLat(int y, int n) {
        double m = Math.PI - 2.0 * Math.PI * y / (double) n;
        return Math.toDegrees(Math.atan(Math.sinh(m)));
    }
}

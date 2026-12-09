package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.io.File;
import java.util.Locale;

/**
 * A topographic map of where you are, behind the lock screen (pref lkTopo), behind start's tiles (pref msTopoHome) and
 * behind the paths:
 *
 *   terrain    elevation tiles in Mapzen's Terrarium encoding from the AWS open data set (elevation-tiles-prod, free,
 *              no key; height = R * 256 + G + B / 256 - 32768 m), fetched once per tile and kept in files/terrain
 *   contours   marching squares over the heights; about 25 lines over the relief, never closer than ~5 px on the
 *              steep slopes; every fifth one heavier and labelled
 *   colour     the ground, its lines, dots and ridgelines coloured by height on the palette's ramp (Palette, pref
 *              mapPal): valleys deep, summits pale
 *   ground     pure black (AMOLED) in the lines look; the relief look shades the slopes lit by the Sun
 *   your line  the contour at the ground's height where you are, brighter; "YOU · 230 M" beside your dot
 *   snow line  contours above the forecast's freezing level turn white when it is within the map's heights
 *   climbed    the contours between the lowest and highest points of today's paths glow brighter
 *   on top     the week's paths, home and work, and you (a slow pulse); while a path records, its trail live
 *
 * Moving, every frame (cheap): the map shifts a little as you tilt the phone; cloud shadows (as many as the cloud cover
 * says) drift with the wind's direction and speed. Every line is LINE_DP wide; lines differ by colour, never by width.
 *
 * The map is rendered on a worker thread at half the screen's size, again when you move 3 km, every 20 minutes (the
 * Sun), or when today's paths change; a flat place (under 15 m of relief) or no terrain yet leaves the day's signature.
 */
final class Topo {
    static final String URL = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/%d/%d/%d.png";

    // ================================================================ terrain tiles
    static final java.util.Map<String, float[]> tiles = new java.util.concurrent.ConcurrentHashMap<String, float[]>();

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
                File tmp = new File(d, k + ".tmp");
                java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                o.close(); in.close();
                tmp.renameTo(f);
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

    /** the height at lat/lon (bilinear within the tile), NaN when the tile isn't there */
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
    static final class Map0 {
        Bitmap bmp, fog, ridges; double lat0, lat1, lon0, lon1; int w, h, z; float relief, you = Float.NaN, mn, mx; long at; String key; int paths, look, pal;
        float[] E; int gw, gh, ridgeW;                            // the heights, for the ridgelines
        float[] dots = new float[0];                              // points on the lines, for rain ripples
    }

    /** an area's map; you: the ground's height where you are (NaN for none); climb {low, high} of today's paths or null;
     *  freeze: the freezing level (NaN for none). Null when no terrain */
    static Map0 render(Context c, double lat0, double lat1, double lon0, double lon1, int w, int h, int accent, long when, float you, float[] climb, float freeze) {
        double mpp = (lon1 - lon0) * 111320 * Math.cos(Math.toRadians((lat0 + lat1) / 2)) / w;   // metres per output pixel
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
        Map0 m = new Map0(); m.lat0 = lat0; m.lat1 = lat1; m.lon0 = lon0; m.lon1 = lon1; m.w = w; m.h = h; m.z = z; m.relief = mx - mn; m.at = when; m.you = you; m.look = look(c); m.pal = Palette.mapPal(c);
        m.E = E; m.gw = gw; m.gh = gh; m.mn = mn; m.mx = mx;
        if (m.look == LOOK_GRID) { gridLook(c, m, step, accent); return m; }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float dpx = c.getResources().getDisplayMetrics().density / 2;   // the bitmap is half the screen
        // ---- hillshade, lit from the Sun now: one pixel per grid cell, scaled up with filtering
        double sunAz = 135, sunAlt = 35;
        try { double[] sp = Astro.pos(Astro.SUN, when, (lat0 + lat1) / 2, (lon0 + lon1) / 2); sunAlt = sp[0]; sunAz = sp[1]; } catch (Throwable ignored) { }
        boolean night = sunAlt < -4;
        double az = Math.toRadians(sunAz), alt = Math.toRadians(Math.max(8, sunAlt));
        double lx = Math.sin(az) * Math.cos(alt), ly = -Math.cos(az) * Math.cos(alt), lz = Math.sin(alt);
        double cell = mpp * step;
        int[] shade = new int[gw * gh];
        float[] lit = new float[gw * gh];                           // how lit each cell is, 0..1 (relief and halftone)
        int style = look(c);
        float[] grad = new float[gw * gh];
        int pal = m.pal;
        float rel = Math.max(1, mx - mn);
        for (int j = 1; j < gh - 1; j++) for (int i = 1; i < gw - 1; i++) {
            double dzdx = (E[j * gw + i + 1] - E[j * gw + i - 1]) / (2 * cell), dzdy = (E[(j + 1) * gw + i] - E[(j - 1) * gw + i]) / (2 * cell);
            grad[j * gw + i] = (float) Math.hypot(dzdx, dzdy);
            double nx = -dzdx, ny = dzdy, nl = Math.sqrt(nx * nx + ny * ny + 1);
            double s0 = (nx * lx + ny * ly + lz) / nl;
            float th = (E[j * gw + i] - mn) / rel;                    // the height on the palette's ramp
            int hc = Palette.ramp(pal, th, accent);
            // the ground tinted by its height, faintly, and the slopes facing the Sun lit in the same colour
            int a = (night ? 10 : 16) + (int) Math.max(0, Math.min(night ? 22 : 42, (s0 - lz) * (night ? 30 : 90)));
            shade[j * gw + i] = Palette.alpha(hc, a);
            lit[j * gw + i] = (float) Math.max(0, Math.min(1, s0));
            if (style == LOOK_RELIEF) {                                  // the relief alone: the slopes lit by the Sun, coloured by height
                float v = (float) Math.pow(lit[j * gw + i], 1.6) * (night ? 0.45f : 0.68f);
                shade[j * gw + i] = Palette.mix(0xFF000000, hc, v);
            }
        }
        if (style == LOOK_RELIEF) {                                  // the lines look keeps its ground pure black (AMOLED); the relief look is its shading
            Bitmap sh = Bitmap.createBitmap(shade, gw, gh, Bitmap.Config.ARGB_8888);
            cv.drawBitmap(sh, null, new android.graphics.RectF(-step, -step, (gw - 1) * step, (gh - 1) * step), new Paint(Paint.FILTER_BITMAP_FLAG));
            sh.recycle();
        } else if (style == LOOK_DOTS) {                              // halftone: a dot every 9 dp, as big as the slope is lit
            Paint dp0 = new Paint(Paint.ANTI_ALIAS_FLAG);
            float sp = 9 * dpx, rmax = 3.8f * dpx;
            for (float y = sp / 2; y < h; y += sp) for (float x = sp / 2; x < w; x += sp) {
                int i = Math.min(gw - 1, Math.round(x / step)), j = Math.min(gh - 1, Math.round(y / step));
                float v = lit[j * gw + i];
                if (v <= 0.08f) continue;
                dp0.setColor(Palette.alpha(Palette.ramp(pal, (E[j * gw + i] - mn) / rel, accent), 0xC0));   // each dot the colour of its height
                cv.drawCircle(x, y, rmax * v * v, dp0);
            }
        }
        m.fog = null;                                                 // no fog fill: the ground stays black
        // ---- contours (the lines look only): over the heights smoothed (two 3 x 3 box passes, so flat ground and
        // noise don't break into bubbles), cyan; your height's line violet
        if (style != LOOK_LINES) { trails(c, cv, lat0, lat1, lon0, lon1, w, h, dpx, night, new java.util.ArrayList<android.graphics.RectF>()); m.bmp = b; return m; }
        float[] Es = smooth(smooth(E, gw, gh), gw, gh);
        float relief = mx - mn;
        float[] gs = grad.clone(); java.util.Arrays.sort(gs);
        double minIv = gs[(int) (gs.length * 0.9f)] * mpp * 5;
        float[] nice = {5, 10, 20, 25, 50, 100, 200};
        float iv = nice[nice.length - 1];
        for (float n : nice) if (relief / n <= 28 && n >= minIv) { iv = n; break; }
        Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG); ln.setStyle(Paint.Style.STROKE); ln.setStrokeCap(Paint.Cap.ROUND);
        Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG); lab.setTextSize(9 * dpx * 2); lab.setTypeface(MetroShade.mono(c));
        java.util.ArrayList<Float> dots = new java.util.ArrayList<Float>();
        java.util.ArrayList<Float> levels = new java.util.ArrayList<Float>();
        for (float lvl = (float) Math.ceil(mn / iv) * iv; lvl <= mx; lvl += iv) levels.add(lvl);
        if (!Float.isNaN(you) && you > mn && you < mx) levels.add(-1e9f);   // your line, drawn last
        final java.util.ArrayList<android.graphics.RectF> taken = new java.util.ArrayList<android.graphics.RectF>();   // labels placed so far
        for (float lv0 : levels) {
            boolean mine = lv0 == -1e9f;
            float lvl = mine ? you : lv0;
            boolean index = !mine && Math.round(lvl / iv) % 5 == 0;
            boolean snow = !Float.isNaN(freeze) && lvl >= freeze;
            boolean climbed = climb != null && lvl >= climb[0] && lvl <= climb[1];
            int col = mine ? YOU_COL : snow ? 0xFFE8ECF8 : Palette.mix(Palette.ramp(pal, 0.45f + 0.55f * (lvl - mn) / rel, accent), 0xFFFFFFFF, 0.15f);   // low lines deep, high lines pale
            int al = mine ? 0xB0 : (index ? (night ? 0xB0 : 0xA0) : (night ? 0x78 : 0x68)) + (climbed ? 0x40 : 0) + (snow ? 0x18 : 0);
            ln.setStrokeWidth(LINE_DP * dpx * 2);                     // one width for every line; index, yours and climbed differ by colour
            ln.setColor((col & 0x00FFFFFF) | (Math.min(255, al) << 24));
            Path p = new Path();
            int labels = 0; float lastLx = -999, lastLy = -999;
            for (int j = 0; j < gh - 1; j++) for (int i = 0; i < gw - 1; i++) {
                float a = Es[j * gw + i], bb = Es[j * gw + i + 1], cc = Es[(j + 1) * gw + i + 1], dd = Es[(j + 1) * gw + i];
                int k = (a > lvl ? 8 : 0) | (bb > lvl ? 4 : 0) | (cc > lvl ? 2 : 0) | (dd > lvl ? 1 : 0);
                if (k == 0 || k == 15) continue;
                float x = i * step, y = j * step, s0 = step;
                float tx = x + s0 * fr(lvl, a, bb), ty0 = y, rx = x + s0, ry = y + s0 * fr(lvl, bb, cc);
                float bx = x + s0 * fr(lvl, dd, cc), by = y + s0, lx0 = x, ly0 = y + s0 * fr(lvl, a, dd);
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
                if (!mine && ((i * 7 + j * 13) % 97 == 0) && dots.size() < 800) { dots.add(x); dots.add(y); }
                boolean flat = k == 3 || k == 12;
                if (index && labels < 4 && flat && Math.hypot(x - lastLx, y - lastLy) > w / 3f && y > 40 && y < h - 20) {
                    String t = String.valueOf(Math.round(lvl));
                    float labX = place(taken, lab, t, x + 2, ly0 - 2, w, h);
                    if (!Float.isNaN(labX)) {
                        lab.setColor((col & 0x00FFFFFF) | 0xA0000000);
                        cv.drawText(t, labX, ly0 - 2, lab);
                        labels++; lastLx = x; lastLy = y;
                    }
                }
            }
            cv.drawPath(p, ln);
        }
        trails(c, cv, lat0, lat1, lon0, lon1, w, h, dpx, night, taken);
        m.dots = new float[dots.size()];
        for (int i = 0; i < dots.size(); i++) m.dots[i] = dots.get(i);
        m.bmp = b;
        return m;
    }

    /** the pixel grid look: one pixel per 6 dp cell, in a bitmap of cells (about 0.3 MB where the others are 4.5 MB), with the roads of the area (Roads), scaled up
     *  without smoothing so the cells stay square. Height in four steps by the map's own quartiles (flat ground shows as much as
     *  a ridge), the lowest left black; trails are cells too. */
    static void gridLook(Context c, Map0 m, int step, int accent) {
        float cellHalf = 6 * c.getResources().getDisplayMetrics().density / 2;   // the map's bitmap is half the screen
        int cols = Math.max(1, Math.round(m.w / cellHalf)), rows = Math.max(1, Math.round(m.h / cellHalf));
        float[] hs = new float[cols * rows];
        for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
            int gi = Math.min(m.gw - 1, Math.round((i + 0.5f) * m.w / cols / step)), gj = Math.min(m.gh - 1, Math.round((j + 0.5f) * m.h / rows / step));
            hs[j * cols + i] = m.E[gj * m.gw + gi];
        }
        float[] sorted = hs.clone(); java.util.Arrays.sort(sorted);
        float q1 = sorted[(int) (sorted.length * 0.30f)], q2 = sorted[(int) (sorted.length * 0.60f)], q3 = sorted[(int) (sorted.length * 0.85f)];
        double cellM = (m.lon1 - m.lon0) * 111320 * Math.cos(Math.toRadians((m.lat0 + m.lat1) / 2)) / cols;   // a cell's width in metres
        java.util.ArrayList<Roads.Way> roads = new java.util.ArrayList<Roads.Way>();
        try { roads = Roads.ways(c, Math.floor(m.lat0 * 50) / 50, Math.ceil(m.lat1 * 50) / 50, Math.floor(m.lon0 * 50) / 50, Math.ceil(m.lon1 * 50) / 50, Roads.tier(cellM)); } catch (Throwable ignored) { }
        boolean streets = !roads.isEmpty();                          // with roads the ground steps back, so the streets read
        int[] col = {0, Palette.alpha(Palette.ramp(m.pal, 0.35f, accent), streets ? 0x30 : 0x50), Palette.alpha(Palette.ramp(m.pal, 0.6f, accent), streets ? 0x58 : 0x98), Palette.alpha(Palette.ramp(m.pal, 0.9f, accent), streets ? 0x90 : 0xE0)};
        int[] px = new int[cols * rows];
        java.util.ArrayList<Float> dots = new java.util.ArrayList<Float>();
        for (int k = 0; k < px.length; k++) {
            float e = hs[k];
            int lv = e > q3 ? 3 : e > q2 ? 2 : e > q1 ? 1 : 0;
            px[k] = col[lv];
            if (lv > 0 && k % 37 == 0 && dots.size() < 800) { dots.add((k % cols + 0.5f) * m.w / cols); dots.add((k / cols + 0.5f) * m.h / rows); }
        }
        for (int cls = 1; cls >= 0; cls--)                              // roads: the side streets, then the main roads over them
            for (Roads.Way w : roads) if (w.cls == cls) cells(px, cols, rows, m, w.lat, w.lon, Palette.alpha(cls == 0 ? 0xFFC0CAF5 : 0xFFA9B1D6, cls == 0 ? 0xF0 : 0xA0));
        try {                                                          // trails: a pale cell on each cell they cross
            java.util.ArrayList<Trails.Trail> tr = Trails.trails(c, Math.floor(m.lat0 * 50) / 50, Math.ceil(m.lat1 * 50) / 50, Math.floor(m.lon0 * 50) / 50, Math.ceil(m.lon1 * 50) / 50);
            int tc = Palette.alpha(m.pal == Palette.MONO ? 0xFFA9B1D6 : 0xFFE0AF68, 0xC0);
            for (Trails.Trail t : tr) cells(px, cols, rows, m, t.lat, t.lon, tc);
        } catch (Throwable ignored) { }
        m.bmp = Bitmap.createBitmap(px, cols, rows, Bitmap.Config.ARGB_8888);
        m.dots = new float[dots.size()];
        for (int i = 0; i < dots.size(); i++) m.dots[i] = dots.get(i);
    }

    /** a line of points as cells of one colour in the grid's pixels */
    static void cells(int[] px, int cols, int rows, Map0 m, float[] lat, float[] lon, int colour) {
        for (int i = 1; i < lat.length; i++) {
            float x0 = (float) ((lon[i - 1] - m.lon0) / (m.lon1 - m.lon0) * cols), y0 = (float) ((m.lat1 - lat[i - 1]) / (m.lat1 - m.lat0) * rows);
            float x1 = (float) ((lon[i] - m.lon0) / (m.lon1 - m.lon0) * cols), y1 = (float) ((m.lat1 - lat[i]) / (m.lat1 - m.lat0) * rows);
            int n = (int) Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) * 2 + 1;
            for (int s = 0; s <= n; s++) {
                int cx = (int) (x0 + (x1 - x0) * s / n), cy = (int) (y0 + (y1 - y0) * s / n);
                if (cx >= 0 && cx < cols && cy >= 0 && cy < rows) px[cy * cols + cx] = colour;
            }
        }
    }

    /** the paint that scales a map's bitmap to the screen: smooth, except the pixel grid's cells, which stay square */
    static Paint scalePaint(Map0 m) { return m != null && m.look == LOOK_GRID ? new Paint() : new Paint(Paint.FILTER_BITMAP_FLAG); }

    static final int LOOK_LINES = 0, LOOK_RELIEF = 1, LOOK_DOTS = 2, LOOK_GRID = 3;
    /** every line on the map (contours, your height's line, trails, ridgelines, paths, rings) is this wide, in dp */
    static final float LINE_DP = 1f;

    static final int YOU_COL = 0xFFBB9AF7;                         // your height's line and you, in violet
    /** the map's look (pref mapLook): contour lines, relief shading or halftone dots */
    static int look(Context c) { return Prefs.of(c).getInt("mapLook", LOOK_LINES); }

    /** a 3 x 3 box blur of the height grid */
    static float[] smooth(float[] E, int gw, int gh) {
        float[] o = new float[E.length];
        for (int j = 0; j < gh; j++) for (int i = 0; i < gw; i++) {
            float sum = 0; int n = 0;
            for (int y = Math.max(0, j - 1); y <= Math.min(gh - 1, j + 1); y++) for (int x = Math.max(0, i - 1); x <= Math.min(gw - 1, i + 1); x++) { sum += E[y * gw + x]; n++; }
            o[j * gw + i] = sum / n;
        }
        return o;
    }

    /** trails from OpenStreetMap: faint dashes, a few names */
    static void trails(Context c, Canvas cv, double lat0, double lat1, double lon0, double lon1, int w, int h, float dpx, boolean night, java.util.ArrayList<android.graphics.RectF> taken) {
        try {
            java.util.ArrayList<Trails.Trail> tr = Trails.trails(c, Math.floor(lat0 * 50) / 50, Math.ceil(lat1 * 50) / 50, Math.floor(lon0 * 50) / 50, Math.ceil(lon1 * 50) / 50);
            int trc = Palette.mapPal(c) == Palette.MONO ? 0xFFA9B1D6 : 0xFFE0AF68;   // Mono: the slate's pale end, not amber
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG); tp.setStyle(Paint.Style.STROKE); tp.setStrokeWidth(LINE_DP * dpx * 2);
            tp.setColor((trc & 0x00FFFFFF) | ((night ? 0x48 : 0x3C) << 24));
            tp.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 * dpx * 2, 3 * dpx * 2}, 0));
            Paint tl = new Paint(Paint.ANTI_ALIAS_FLAG); tl.setTextSize(8 * dpx * 2); tl.setTypeface(MetroShade.mono(c)); tl.setColor((trc & 0x00FFFFFF) | 0x80000000);
            java.util.HashSet<String> named = new java.util.HashSet<String>();
            for (Trails.Trail t : tr) {
                Path p = new Path();
                for (int i = 0; i < t.lat.length; i++) {
                    float x = (float) ((t.lon[i] - lon0) / (lon1 - lon0) * w), y = (float) ((lat1 - t.lat[i]) / (lat1 - lat0) * h);
                    if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
                cv.drawPath(p, tp);
                if (t.name != null && !t.name.isEmpty() && named.size() < 6 && named.add(t.name) && t.lat.length > 6) {
                    int mi = t.lat.length / 2;
                    float x = (float) ((t.lon[mi] - lon0) / (lon1 - lon0) * w), y = (float) ((lat1 - t.lat[mi]) / (lat1 - lat0) * h);
                    String nm = t.name.toUpperCase(Locale.getDefault());
                    float labX = y > 20 && y < h - 10 ? place(taken, tl, nm, x + 3, y - 3, w, h) : Float.NaN;
                    if (!Float.isNaN(labX)) cv.drawText(nm, labX, y - 3, tl);
                }
            }
        } catch (Throwable ignored) { }
    }

    static float fr(float lvl, float a, float b) { float d = b - a; return Math.abs(d) < 1e-3 ? 0.5f : Math.max(0, Math.min(1, (lvl - a) / d)); }
    static void seg(Path p, float x0, float y0, float x1, float y1) { p.moveTo(x0, y0); p.lineTo(x1, y1); }

    // ================================================================ the shared map: lock screen and start
    static volatile Map0 lock; static volatile boolean busy;
    static double cLat = Double.NaN, cLon;

    /** {lowest, highest} ground under today's paths (and the one recording), or null */
    static float[] climb(Context c, int z) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0);
        long t0 = k.getTimeInMillis();
        java.util.ArrayList<java.util.List<double[]>> L = new java.util.ArrayList<java.util.List<double[]>>();
        for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= t0) L.add(t.pts);
        java.util.ArrayList<double[]> r = Tracker.rec; if (r != null) L.add(new java.util.ArrayList<double[]>(r));
        for (java.util.List<double[]> pts : L) for (int i = 0; i < pts.size(); i += Math.max(1, pts.size() / 40)) {
            float e = height(c, pts.get(i)[1], pts.get(i)[2], z);
            if (!Float.isNaN(e)) { lo = Math.min(lo, e); hi = Math.max(hi, e); }
        }
        return hi - lo >= 5 ? new float[]{lo, hi} : null;
    }

    /** {km, metres climbed, moving ms} of today's paths when together they make a hike, else null (cached a minute) */
    static volatile float[] hikeT; static volatile long hikeTAt;
    static float[] hikeToday(Context c) {
        long now = System.currentTimeMillis();
        if (now - hikeTAt < 60000L) return hikeT;
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0);
        float km = 0, up = 0, ms = 0;
        for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= k.getTimeInMillis() && onFoot(t)) { km += t.km; up += t.gain; ms += t.end - t.start; }
        hikeT = km >= 3 || up >= 100 ? new float[]{km, up, ms} : null; hikeTAt = now;
        return hikeT;
    }

    /** {lat0, lat1, lon0, lon1} of today's paths when together they make a hike (3 km or more, or 100 m climbed), else null */
    /** the day the lock map features: today after a hike; else, until 11 in the morning, yesterday's paths (1 km or
     *  more) as the day's postcard. {start, end} or null */
    static long[] featured(Context c) {
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0);
        long t0 = k.getTimeInMillis();
        if (hikeToday(c) != null) return new long[]{t0, t0 + 86400000L};
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) >= 11 || !Prefs.of(c).getBoolean("lkPostcard", true)) return null;
        float km = 0; for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= t0 - 86400000L && t.start < t0) km += t.km;
        return km >= 1 ? new long[]{t0 - 86400000L, t0} : null;
    }

    /** "YESTERDAY · 8.4 KM · ↑ 420 M · 3 NEW BLOCKS" in the morning after a day with paths, else null */
    static String postcardLine(Context c) {
        long[] f = featured(c);
        if (f == null || f[1] > System.currentTimeMillis()) return null;
        float km = 0, up = 0; for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= f[0] && t.start < f[1]) { km += t.km; up += t.gain; }
        int nb = Prefs.of(c).getInt("exYesterday", 0);
        return String.format(Locale.US, "YESTERDAY \u00B7 %.1f KM \u00B7 \u2191 %d M", km, Math.round(up)) + (nb > 0 ? " \u00B7 " + nb + " NEW BLOCKS" : "");
    }

    /** a path walked, run or cycled (under 30 km/h on average); a train or a car misread as cycling is not */
    static boolean onFoot(Tracker.Track t) { return t.km / Math.max(0.01f, (t.end - t.start) / 3600000f) < 30; }

    static double[] hike(Context c) {
        long[] fw = featured(c);
        if (fw == null) return null;
        long t0 = fw[0];
        float km = 0, up = 0; double a0 = 90, a1 = -90, o0 = 180, o1 = -180;
        for (Tracker.Track t : Tracker.tracks(c)) {
            if (t.start < t0 || t.start >= fw[1] || !onFoot(t)) continue;
            km += t.km; up += t.gain;
            for (double[] q : t.pts) { a0 = Math.min(a0, q[1]); a1 = Math.max(a1, q[1]); o0 = Math.min(o0, q[2]); o1 = Math.max(o1, q[2]); }
        }
        if (km < 1 || a1 <= a0 || Transit.metres(a0, o0, a1, o1) > 40000) return null;   // a journey, not a hike
        android.location.Location f = Places.fix;                     // gone from the hike's area: the map follows you
        if (f != null) {
            double k = Math.cos(Math.toRadians(f.getLatitude())), mLat = 3000 / 111320.0, mLon = mLat / Math.max(0.2, k);
            if (f.getLatitude() < a0 - mLat || f.getLatitude() > a1 + mLat || f.getLongitude() < o0 - mLon || f.getLongitude() > o1 + mLon) return null;
        }
        return new double[]{a0, a1, o0, o1};
    }

    /** the map around you, re-rendered when needed (worker thread); null until there is one */
    static Map0 ensure(final Context c, final int W, final int H, final int accent) {
        android.location.Location f = Places.fix;
        double[] home = Places.place(c, "home");
        final double la = f != null ? f.getLatitude() : home != null ? home[0] : Double.NaN, lo = f != null ? f.getLongitude() : home != null ? home[1] : 0;
        if (Double.isNaN(la) || W <= 0) return lock;
        final long now = System.currentTimeMillis();
        Map0 m = lock;
        boolean moved = Double.isNaN(cLat) || Transit.metres(cLat, cLon, la, lo) > 3000;
        int paths = Tracker.tracks(c).size() + (Tracker.rec != null ? 1000 : 0);
        if ((m == null || moved || now - m.at > 20 * 60000L || m.w != W / 2 || m.paths != paths || m.look != look(c) || m.pal != Palette.mapPal(c)) && !busy) {
            busy = true;
            if (moved) { cLat = la; cLon = lo; }
            final double ca = cLat, co = cLon; final int pc = paths;
            new Thread(new Runnable() { public void run() {
                try {
                    int w = W / 2, h = H / 2;
                    double spanLon = 0.11, spanLat = spanLon * h / w * Math.cos(Math.toRadians(ca));   // about 8 km across
                    double[] hk = hike(c);                         // after a hike today: its whole route, for the rest of the day
                    double ca2 = ca, co2 = co;
                    if (hk != null) {
                        ca2 = (hk[0] + hk[1]) / 2; co2 = (hk[2] + hk[3]) / 2;
                        double k = Math.cos(Math.toRadians(ca2));
                        spanLon = Math.max(0.04, Math.max((hk[3] - hk[2]) * 1.25, (hk[1] - hk[0]) * 1.25 * w / h / k));
                        spanLat = spanLon * h / w * k;
                    }
                    int z = 12;
                    float you = height(c, la, lo, z);
                    HudRenderer.Data d = HudBus.data;
                    float frz = d == null ? Float.NaN : d.freezeM;
                    Map0 r = render(c, ca2 - spanLat / 2, ca2 + spanLat / 2, co2 - spanLon / 2, co2 + spanLon / 2, w, h, accent, now, you, climb(c, z), frz);
                    if (r != null) { r.paths = pc; lock = r; }
                } catch (Throwable ignored) { } finally { busy = false; MetroLock.kickNow(); }
            } }).start();
        }
        return m;
    }

    /** the lock screen: true when the map was drawn (else the day's signature shows) */
    static boolean drawLock(Context c, Canvas cv, int W, int H, int accent) {
        Map0 m = ensure(c, W, H, accent);
        if (m == null || m.relief < 15) return false;
        if (Prefs.of(c).getInt("lkTopoStyle", 1) == 1) { ridges(c, cv, m, W, H, accent); return true; }
        draw(c, cv, m, W, H, accent, 1f, true);
        // the top half stays clear for the clock, the status line and the tiles: the map fades in below them
        Paint fade = new Paint();
        fade.setShader(new android.graphics.LinearGradient(0, 0, 0, H * 0.62f, new int[]{0xF2000000, 0xE6000000, 0x00000000}, new float[]{0, 0.55f, 1}, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H * 0.62f, fade);
        return true;
    }

    /** where a point lies on the ridgelines (its row, its height), or null outside the rows */
    static float[] ridgeXY(Context c, Map0 m, int W, int H, double lat, double lon) {
        float dp = c.getResources().getDisplayMetrics().density;
        float fy = (float) ((m.lat1 - lat) / (m.lat1 - m.lat0)), fx = (float) ((lon - m.lon0) / (m.lon1 - m.lon0));
        float f = (fy - 0.12f) / 0.76f;
        if (f < 0 || f > 1 || fx < 0 || fx > 1) return null;
        int j = Math.round((0.12f + f * 0.76f) * (m.gh - 1)), i = Math.round(fx * (m.gw - 1));
        float top = H * 0.66f, bot = H * 0.985f, base = top + (bot - top) * f, a = 54 * dp * (0.55f + 0.45f * f);
        return new float[]{fx * W, base - (m.E[j * m.gw + i] - m.mn) / Math.max(1, m.mx - m.mn) * a};
    }

    /** ridgelines: the terrain as stacked elevation profiles (west to east, rows from north at the back to south at the
     *  front), in the lower half of the screen like a horizon; each row hides the ones behind it. Drawn once per map
     *  into a bitmap; your row carries a dot, and the pulse and weather stay out of it (calm under the clock) */
    static void ridges(Context c, Canvas cv, Map0 m, int W, int H, int accent) {
        float dp = c.getResources().getDisplayMetrics().density;
        float top = H * 0.66f, amp = 54 * dp;
        int y0 = Math.max(0, (int) (top - amp - 4 * dp));            // the image holds only the band the ridges fill (about a
                                                                      // third of the screen), not a whole transparent screen
        if (m.ridges == null || m.ridgeW != W) {
            Bitmap b = Bitmap.createBitmap(W, H - y0, Bitmap.Config.ARGB_8888);
            Canvas rc = new Canvas(b);
            rc.translate(0, -y0);
            int rows = 34;
            float bot = H * 0.985f, relief = Math.max(1, m.mx - m.mn);   // below the tiles and the notification card
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            int pal = Palette.mapPal(c);
            Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG); ln.setStyle(Paint.Style.STROKE); ln.setStrokeJoin(Paint.Join.ROUND);
            for (int r = 0; r < rows; r++) {                       // back (north) to front (south)
                float f = r / (float) (rows - 1);
                int j = Math.round((0.12f + f * 0.76f) * (m.gh - 1));
                float base = top + (bot - top) * f;
                float a = amp * (0.55f + 0.45f * f);                  // nearer rows stand taller
                Path p = new Path(), area = new Path();
                for (int i = 0; i < m.gw; i++) {
                    float x = i * (W / (float) (m.gw - 1));
                    float y = base - (m.E[j * m.gw + i] - m.mn) / relief * a;
                    if (i == 0) { p.moveTo(x, y); area.moveTo(x, H); area.lineTo(x, y); } else { p.lineTo(x, y); area.lineTo(x, y); }
                }
                area.lineTo(W, H); area.close();
                fill.setColor(0xFF000000);                            // hide the rows behind, in black
                rc.drawPath(area, fill);
                ln.setStrokeWidth(LINE_DP * dp);
                ln.setColor(Palette.alpha(Palette.ramp(pal, 0.3f + 0.7f * f, accent), (int) (0x38 + 0x88 * f)));   // far rows deep and faint, near rows bright
                rc.drawPath(p, ln);
            }
            m.ridges = b; m.ridgeW = W;
        }
        cv.drawBitmap(m.ridges, 0, y0, null);
        // your routes on the ridgelines: each point on its row at its height; the week's faint, today's and the one recording bright
        java.util.Calendar k0 = java.util.Calendar.getInstance(); k0.set(java.util.Calendar.HOUR_OF_DAY, 0); k0.set(java.util.Calendar.MINUTE, 0);
        long today = k0.getTimeInMillis();
        Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG); rp.setStyle(Paint.Style.STROKE); rp.setStrokeCap(Paint.Cap.ROUND); rp.setStrokeJoin(Paint.Join.ROUND);
        java.util.ArrayList<java.util.List<double[]>> routes = new java.util.ArrayList<java.util.List<double[]>>(); java.util.ArrayList<Integer> bright = new java.util.ArrayList<Integer>();
        long[] fw = featured(c);                                      // the featured day (today's hike, or yesterday's postcard) bright
        long from = Math.min(Moments.weekStart(), fw == null ? Long.MAX_VALUE : fw[0]);
        for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= from) { routes.add(t.pts); bright.add(t.start >= today || fw != null && t.start >= fw[0] && t.start < fw[1] ? 1 : 0); }
        java.util.ArrayList<double[]> rec = Tracker.rec; if (rec != null) { routes.add(new java.util.ArrayList<double[]>(rec)); bright.add(2); }
        for (int ri = 0; ri < routes.size(); ri++) {
            java.util.List<double[]> pts = routes.get(ri); int br = bright.get(ri);
            rp.setStrokeWidth(LINE_DP * dp);
            rp.setColor(br == 2 ? 0xE09ECE6A : br == 1 ? (accent & 0x00FFFFFF) | 0xE0000000 : (accent & 0x00FFFFFF) | 0x60000000);
            Path p = new Path(); boolean pen = false;
            for (double[] q : pts) {
                float[] xy = ridgeXY(c, m, W, H, q[1], q[2]);
                if (xy == null) { pen = false; continue; }
                if (!pen) { p.moveTo(xy[0], xy[1]); pen = true; } else p.lineTo(xy[0], xy[1]);
            }
            cv.drawPath(p, rp);
        }
        android.location.Location fx = Places.fix;                   // you: a dot on your row
        if (fx == null) return;
        float fy = (float) ((m.lat1 - fx.getLatitude()) / (m.lat1 - m.lat0));
        float f = Math.max(0, Math.min(1, (fy - 0.12f) / 0.76f));
        int j = Math.round((0.12f + f * 0.76f) * (m.gh - 1)), i = Math.round((float) ((fx.getLongitude() - m.lon0) / (m.lon1 - m.lon0)) * (m.gw - 1));
        if (i < 0 || i >= m.gw) return;
        float bot = H * 0.985f, base = top + (bot - top) * f, a = 54 * dp * (0.55f + 0.45f * f);
        float x = i * (W / (float) (m.gw - 1)), y = base - (m.E[j * m.gw + i] - m.mn) / Math.max(1, m.mx - m.mn) * a;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(accent);
        cv.drawCircle(x, y, 3 * dp, p);
        float ph = (android.os.SystemClock.uptimeMillis() % 3000) / 3000f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(LINE_DP * dp); p.setColor((accent & 0x00FFFFFF) | ((int) ((1 - ph) * 160) << 24));
        cv.drawCircle(x, y, (4 + ph * 16) * dp, p);
    }

    /** the map with everything that moves on it; alpha 0..1 (start draws it faint) */
    static void draw(Context c, Canvas cv, Map0 m, int W, int H, int accent, float alpha, boolean tilt) {
        float dp = c.getResources().getDisplayMetrics().density;
        HudRenderer.Data d = HudBus.data;
        long t = android.os.SystemClock.uptimeMillis();
        float ox = 0, oy = 0;
        if (tilt && d != null) { ox = d.tiltX * 14 * dp; oy = d.tiltY * 14 * dp; }   // parallax: the ground shifts as you tilt
        int sv = cv.save();
        cv.translate(ox, oy);
        Paint p = scalePaint(m);
        p.setAlpha(Math.round(255 * alpha));
        android.graphics.RectF full = new android.graphics.RectF(-16 * dp, -16 * dp, W + 16 * dp, H + 16 * dp);   // a margin for the parallax
        android.graphics.RectF dst = new android.graphics.RectF(0, 0, W, H);
        cv.drawBitmap(m.bmp, null, dst, p);
        // fog in the valleys
        int code = d == null ? -1 : d.wxCode;
        if ((code == 45 || code == 48) && m.fog != null) { p.setAlpha(Math.round(220 * alpha)); cv.drawBitmap(m.fog, null, dst, p); }
        overlay(c, cv, m, W, H, accent, alpha);
        cv.restoreToCount(sv);
        sky(c, cv, m, W, H, alpha);
    }

    /** what moves above the ground: cloud shadows with the wind (darker, so the black ground stays black). Drawn up to
     *  4 times a second, so nothing is built per frame: each cloud's gradient is made once (centred on 0, moved by a
     *  matrix) */
    static final Paint skyP = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final android.graphics.Matrix skyM = new android.graphics.Matrix();
    static android.graphics.RadialGradient[] cloudSh = new android.graphics.RadialGradient[0]; static int cloudKey = -1;

    static synchronized void sky(Context c, Canvas cv, Map0 m, int W, int H, float alpha) {   // home and the lock screen may draw on different threads
        float dp = c.getResources().getDisplayMetrics().density;
        HudRenderer.Data d = HudBus.data;
        long t = android.os.SystemClock.uptimeMillis();
        // cloud shadows, drifting with the wind (they don't tilt: they are above the ground)
        float cloud = d == null || Double.isNaN(d.cloud) ? 0 : (float) d.cloud / 100f;
        if (cloud > 0.15f) {
            double dir = d == null || Float.isNaN(d.wxWindDir) ? 250 : d.wxWindDir;   // where the wind comes from
            float spd = d == null || Float.isNaN(d.wxWind) ? 3 : d.wxWind;
            double toward = Math.toRadians(dir + 180);
            float vx = (float) Math.sin(toward) * spd * 0.6f * dp, vy = (float) -Math.cos(toward) * spd * 0.6f * dp;   // px per second
            int n = Math.round(cloud * 9), al = Math.round(90 * alpha * cloud);
            int key = n * 1000 + al;
            if (key != cloudKey) {
                android.graphics.RadialGradient[] g = new android.graphics.RadialGradient[n];
                for (int i = 0; i < n; i++) g[i] = new android.graphics.RadialGradient(0, 0, (120 + (i * 37) % 120) * dp, al << 24, 0, android.graphics.Shader.TileMode.CLAMP);
                cloudSh = g; cloudKey = key;
            }
            for (int i = 0; i < n && i < cloudSh.length; i++) {
                float r0 = (120 + (i * 37) % 120) * dp;
                float x = ((i * 271.7f + vx * t / 1000f) % (W + 2 * r0) + W + 2 * r0) % (W + 2 * r0) - r0;
                float y = ((i * 613.3f + vy * t / 1000f) % (H + 2 * r0) + H + 2 * r0) % (H + 2 * r0) - r0;
                skyM.setTranslate(x, y); cloudSh[i].setLocalMatrix(skyM);
                skyP.setShader(cloudSh[i]);
                cv.drawCircle(x, y, r0, skyP);
            }
            skyP.setShader(null);
        }
        // (no band of light at sunrise and sunset: it lit the black ground)
    }

    /** paths of the week, the one recording (live), home and work, and you (a slow pulse) */
    static void overlay(Context c, Canvas cv, Map0 m, int W, int H, int accent, float alpha) { overlay(c, cv, m, W, H, accent, alpha, true, true); }

    static void overlay(Context c, Canvas cv, Map0 m, int W, int H, int accent, float alpha, boolean still, boolean live) {
        float dp = c.getResources().getDisplayMetrics().density;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(LINE_DP * dp); p.setColor((accent & 0x00FFFFFF) | (Math.round(0xB0 * alpha) << 24));
        Path path = new Path();
        if (still) for (Tracker.Track t : Tracker.week(c, 0)) { line(path, t.pts, m, W, H); cv.drawPath(path, p); }
        java.util.ArrayList<double[]> rec = live ? Tracker.rec : null;
        if (rec != null && rec.size() > 1) {                        // the walk going on now, drawing itself
            p.setColor((0xFF9ECE6A & 0x00FFFFFF) | (Math.round(0xE0 * alpha) << 24));
            line(path, new java.util.ArrayList<double[]>(rec), m, W, H); cv.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        if (still) for (String w : new String[]{"home", "work"}) {
            double[] pl = Places.place(c, w);
            if (pl == null) continue;
            float x = px(m, pl[1], W), y = py(m, pl[0], H);
            p.setColor((Metro.TEXT & 0x00FFFFFF) | (Math.round(255 * alpha) << 24)); cv.drawRect(x - 3 * dp, y - 3 * dp, x + 3 * dp, y + 3 * dp, p);
        }
        android.location.Location f = live ? Places.fix : null;
        if (f == null) return;
        float ph = (android.os.SystemClock.uptimeMillis() % 3000) / 3000f;
        float x = px(m, f.getLongitude(), W), y = py(m, f.getLatitude(), H);
        accent = look(c) == LOOK_LINES ? YOU_COL : 0xFFC0CAF5;       // you apart from the map: violet over the cyan lines, pale over the accent's light
        p.setColor((accent & 0x00FFFFFF) | (Math.round(255 * alpha) << 24)); cv.drawCircle(x, y, 3.5f * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(LINE_DP * dp); p.setColor((accent & 0x00FFFFFF) | ((int) ((1 - ph) * 200 * alpha) << 24));
        cv.drawCircle(x, y, (4 + ph * 22) * dp, p);
        float g = groundAt(m, x / W * m.w, y / H * m.h);              // "YOU · 98 M" beside the dot, the ground's height under it
        if (Float.isNaN(g)) return;
        String t = "YOU \u00b7 " + Math.round(g) + " M";
        p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(c)); p.setTextSize(10 * dp);
        p.setColor((accent & 0x00FFFFFF) | (Math.round(255 * alpha) << 24));
        boolean left = x + 12 * dp + p.measureText(t) > W;
        p.setTextAlign(left ? Paint.Align.RIGHT : Paint.Align.LEFT);
        cv.drawText(t, left ? x - 12 * dp : x + 12 * dp, y + 4 * dp, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** the height on the map's grid at a point of the rendered image (NaN outside it) */
    static float groundAt(Map0 m, float bx, float by) {
        if (m.E == null || bx < 0 || by < 0 || bx > m.w || by > m.h) return Float.NaN;
        int i = Math.min(m.gw - 1, Math.round(bx / 3)), j = Math.min(m.gh - 1, Math.round(by / 3));
        return m.E[j * m.gw + i];
    }

    static void line(Path path, java.util.List<double[]> pts, Map0 m, int W, int H) {
        path.reset();
        for (int i = 0; i < pts.size(); i++) { double[] q = pts.get(i); float x = px(m, q[2], W), y = py(m, q[1], H); if (i == 0) path.moveTo(x, y); else path.lineTo(x, y); }
    }

    static float px(Map0 m, double lon, int W) { return (float) ((lon - m.lon0) / (m.lon1 - m.lon0) * W); }
    static float py(Map0 m, double lat, int H) { return (float) ((m.lat1 - lat) / (m.lat1 - m.lat0) * H); }

    // ================================================================ behind start's tiles
    static volatile float homeDim;
    static volatile float reveal;                                 // 0..1: the tiles faded away to show the map (hold empty space on start)                                // 0 at the top of start, 1 a screen down (StartScroll)

    /** start's background: black, the map faint (fainter as you scroll), the moving parts with it */
    static final class Home extends android.graphics.drawable.Drawable {
        final Context c;
        Home(Context c) { this.c = c; }
        // The still layers (the relief, fog, the week's paths, home and work) drawn once into an image and kept until one
        // of them changes; every frame then draws that image and only what moves. Redrawing the paths' thousands of
        // points each frame made every frame of a page slide cost the GPU 40 to 90 ms.
        android.graphics.Bitmap still; Map0 stillFor; String stillKey;

        String keyMemo; long keyAt; int keyW, keyH, keyAcc;

        /** what the still image depends on, worked out at most once a second (it reads the week's paths) */
        String key(Map0 m, int W, int H, int accent) {
            long up = android.os.SystemClock.uptimeMillis();
            if (keyMemo != null && up - keyAt < 1000 && W == keyW && H == keyH && accent == keyAcc) return keyMemo;
            keyMemo = key0(m, W, H, accent); keyAt = up; keyW = W; keyH = H; keyAcc = accent;
            return keyMemo;
        }

        String key0(Map0 m, int W, int H, int accent) {
            java.util.ArrayList<Tracker.Track> wk = Tracker.week(c, 0);
            long last = wk.isEmpty() ? 0 : wk.get(0).end;
            HudRenderer.Data d = HudBus.data;
            boolean fog = d != null && (d.wxCode == 45 || d.wxCode == 48);
            double[] h = Places.place(c, "home"), w = Places.place(c, "work");
            return W + "x" + H + "," + accent + "," + wk.size() + "," + last + "," + fog + "," + (h == null ? "" : h[0] + "," + h[1]) + "," + (w == null ? "" : w[0] + "," + w[1]);
        }

        @Override public void draw(Canvas cv) {
            android.graphics.Rect r = getBounds();
            cv.drawColor(0xFF000000);
            if (!Prefs.of(c).getBoolean("msTopoHome", true)) return;
            int W = r.width(), H = r.height();
            Map0 m = ensure(c, W, H, Metro.ACCENT);
            if (m == null || m.relief < 15 || W <= 0 || H <= 0) return;
            float a = 0.42f;                                          // tiles stay readable; the scroll's fade is the view's alpha (MetroStart.mapFade)
            a += (1f - a) * reveal;                                   // held: the map at full strength
            // the accent drifts at dusk and dawn (the corpo / street blend) and follows the album playing: the still image
            // (a full-screen bitmap, redrawn on the CPU and uploaded whole) follows it in steps of 16 per channel, not on
            // every change (at dusk that was a rebuild on most pivot changes; 99th-percentile frames went from 30 to 90 ms)
            int acc = Metro.ACCENT & 0xFFF0F0F0;
            String k = key(m, W, H, acc);
            if (still == null || stillFor != m || !k.equals(stillKey)) {
                try {
                    if (still == null || still.getWidth() != W || still.getHeight() != H) still = android.graphics.Bitmap.createBitmap(W, H, android.graphics.Bitmap.Config.RGB_565);
                    Canvas sc = new Canvas(still);
                    sc.drawColor(0xFF000000);
                    Paint bp = scalePaint(m);
                    android.graphics.RectF dst = new android.graphics.RectF(0, 0, W, H);
                    sc.drawBitmap(m.bmp, null, dst, bp);
                    HudRenderer.Data d = HudBus.data;
                    if (d != null && (d.wxCode == 45 || d.wxCode == 48) && m.fog != null) { bp.setAlpha(220); sc.drawBitmap(m.fog, null, dst, bp); }
                    overlay(c, sc, m, W, H, acc, 1f, true, false);
                    stillFor = m; stillKey = k;
                } catch (Throwable t) { still = null; Topo.draw(c, cv, m, W, H, Metro.ACCENT, a, true); return; }
            }
            float dp = c.getResources().getDisplayMetrics().density;
            HudRenderer.Data d = HudBus.data;
            float ox = d == null ? 0 : d.tiltX * 14 * dp, oy = d == null ? 0 : d.tiltY * 14 * dp;   // parallax: the ground shifts as you tilt
            int sv = cv.save();
            cv.translate(ox, oy);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setAlpha(Math.round(255 * a));
            cv.drawBitmap(still, 0, 0, p);
            overlay(c, cv, m, W, H, Metro.ACCENT, a, false, true);   // the walk going on now, and you
            cv.restoreToCount(sv);
            sky(c, cv, m, W, H, a);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    /** what on the map moves now: 2 weather or a walk (4 frames a second), 1 only the pulse (1 a second), 0 nothing */
    static int moving() {
        HudRenderer.Data d = HudBus.data;
        if (Tracker.rec != null) return 2;
        if (d != null && !Double.isNaN(d.cloud) && d.cloud > 15) return 2;
        return Places.fix != null ? 1 : 0;                           // the pulse alone: once a second is enough
    }

    // ================================================================ behind the paths
    static volatile Map0 paths; static volatile boolean pathsBusy;

    /** the map for an area (the paths screen), rendered once per area on a worker thread; null until ready */
    static Map0 area(final Context c, final double lat0, final double lat1, final double lon0, final double lon1, final int w, final int h, final int accent, final Runnable ready) {
        final String key = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f,%d,%d,%d", lat0, lat1, lon0, lon1, w, look(c), Palette.mapPal(c));
        Map0 m = paths;
        if (m != null && key.equals(m.key)) return m;
        if (!pathsBusy) {
            pathsBusy = true;
            new Thread(new Runnable() { public void run() {
                try { Map0 r = render(c, lat0, lat1, lon0, lon1, w / 2, h / 2, accent, System.currentTimeMillis(), Float.NaN, null, Float.NaN); if (r != null) { r.key = key; paths = r; } }
                catch (Throwable ignored) { } finally { pathsBusy = false; if (ready != null) ready.run(); }
            } }).start();
        }
        return null;
    }

    /**
     * Where a map label may go: x as asked, else flipped to the left of the point when it would run past the right
     * edge; NaN when it still doesn't fit inside the map (a 6 % margin each side, as the lock screen's edges crop the
     * map a little) or would cover a label already placed. A label placed is added to taken.
     */
    static float place(java.util.ArrayList<android.graphics.RectF> taken, Paint p, String t, float x, float base, int w, int h) {
        float tw = p.measureText(t), th = p.getTextSize(), pad = w * 0.06f;
        float[] tries = {x, x - tw - 10};
        for (float lx : tries) {
            if (lx < pad || lx + tw > w - pad) continue;
            android.graphics.RectF r = new android.graphics.RectF(lx - 3, base - th - 2, lx + tw + 3, base + th * 0.35f);
            boolean free = true;
            for (android.graphics.RectF o : taken) if (android.graphics.RectF.intersects(o, r)) { free = false; break; }
            if (!free) continue;
            taken.add(r);
            return lx;
        }
        return Float.NaN;
    }

}

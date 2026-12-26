package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.HashMap;

/**
 * App colours for the Metro look: each tile takes the dominant colour of the app's own icon (cached per
 * package; grey / white / black icons get the dark tile colour). Tiles show text only, as Metro intended.
 * Colours are computed on first use and shared by the drawer, start screen, panel and lock screen.
 */
final class MetroIcons {
    static final class Art { int colour; }

    private static final HashMap<String, Integer> colours = new HashMap<String, Integer>();
    private static volatile boolean diskLoaded;

    private static void ensureDisk(Context c) {
        if (diskLoaded || c == null) return;
        diskLoaded = true;
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("tnhud_icon_cols", Context.MODE_PRIVATE);
            java.util.Map<String, ?> all = sp.getAll();
            synchronized (colours) {
                for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                    if (e.getValue() instanceof Integer) colours.put(e.getKey(), (Integer) e.getValue());
                }
            }
        } catch (Throwable ignored) { }
    }

    /** the app's colour, or a Tokyo Night colour picked from the package name when its icon can't be read */
    static int colour(Context c, String pkg) {
        if (pkg == null) return Metro.PALETTE[0];
        ensureDisk(c);
        synchronized (colours) { Integer k = colours.get(pkg); if (k != null) return k == 0 ? Metro.TILE_BG : k; }
        int col = 0;
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            if (!drawFullBleed(d, cv, new RectF(0, 0, 48, 48), new Paint(Paint.FILTER_BITMAP_FLAG))) { d.setBounds(0, 0, 48, 48); d.draw(cv); }
            col = dominant(b);
            b.recycle();
        } catch (Throwable e) { col = Metro.colourFor(pkg); }
        synchronized (colours) { colours.put(pkg, col); }
        try { c.getSharedPreferences("tnhud_icon_cols", Context.MODE_PRIVATE).edit().putInt(pkg, col).apply(); } catch (Throwable ignored) { }
        return col == 0 ? Metro.TILE_BG : col;
    }

    /** most weighted hue bin among coloured pixels, returned as the mean of that bin's pixels; 0 if the icon is grey */
    static int dominant(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float[] bins = new float[24], hsv = new float[3];
        float[][] sum = new float[24][3];
        for (int p : px) {
            float a = (p >>> 24) / 255f;
            if (a < 0.5f) continue;
            Color.colorToHSV(p | 0xFF000000, hsv);
            float wgt = hsv[1] * hsv[2] * a;
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue;
            int k = ((int) (hsv[0] / 15)) % 24;
            bins[k] += wgt;
            sum[k][0] += wgt * ((p >> 16) & 255); sum[k][1] += wgt * ((p >> 8) & 255); sum[k][2] += wgt * (p & 255);
        }
        // the peak of the hue histogram smoothed around the circle (a hue split across two bins still wins), and only
        // when it holds a fair share of the coloured weight: a few tinted pixels on a grey icon don't make it coloured
        int best = 0; float bestV = -1, total = 0;
        for (int k = 0; k < 24; k++) {
            total += bins[k];
            float v = bins[k] + 0.5f * (bins[(k + 23) % 24] + bins[(k + 1) % 24]);
            if (v > bestV) { bestV = v; best = k; }
        }
        if (bins[best] < 25 || bins[best] < 0.08f * total) return 0;
        float t = bins[best];
        return 0xFF000000 | (Math.round(sum[best][0] / t) << 16) | (Math.round(sum[best][1] / t) << 8) | Math.round(sum[best][2] / t);
    }

    static boolean drawFullBleed(Drawable d, Canvas c, RectF r, Paint p) {
        if (d == null || !"android.graphics.drawable.AdaptiveIconDrawable".equals(d.getClass().getName())) return false;
        try {
            Drawable bg = ((android.graphics.drawable.AdaptiveIconDrawable) d).getBackground();
            Drawable fg = ((android.graphics.drawable.AdaptiveIconDrawable) d).getForeground();
            float pad = r.width() * 0.21f;                          // optical safe-zone crop: uniform glyph weight without clipping wide logos
            int l = Math.round(r.left - pad), t = Math.round(r.top - pad), rr = Math.round(r.right + pad), bb = Math.round(r.bottom + pad);
            int n = c.saveLayer(r, p, Canvas.ALL_SAVE_FLAG);
            c.clipRect(r);
            if (bg != null) { bg.setBounds(l, t, rr, bb); bg.draw(c); }
            if (fg != null) { fg.setBounds(l, t, rr, bb); fg.draw(c); }
            c.restoreToCount(n);
            return true;
        } catch (Throwable e) { return false; }
    }

    /** an app's colour for a line or a word on black: its icon's, as the Tokyo Night colour of that hue */
    static int app(Context c, String pkg) { int k = colour(c, pkg); return k == Metro.TILE_BG ? Metro.SUB : tokyo(k); }
    /** the Tokyo Night colour nearest in hue, whatever its shade, so that it can be read on black; a grey is the text's grey (pure) */
    static int tokyo(int k) {
        int hi = Math.max(k >> 16 & 255, Math.max(k >> 8 & 255, k & 255)); if (hi < 24) return Metro.SUB; float q = 255f / hi; int full = 0xFF000000; for (int s = 0; s <= 16; s += 8) full |= Math.min(255, Math.round((k >> s & 255) * q)) << s;
        int n = Palette.nearest(full); return n == Palette.PALE ? Metro.SUB : n;
    }
    /** (pure) */
    static int bright(int k) { for (int i = 0; i < 12 && lum(k) < 0.36f; i++) k = lift(k); return k; }
    private static int lift(int k) { int o = 0xFF000000; for (int s = 0; s <= 16; s += 8) { int v = k >> s & 255; o |= Math.round(v + (255 - v) * 0.12f) << s; } return o; }

    static float lum(int c) { return (0.2126f * ((c >> 16) & 255) + 0.7152f * ((c >> 8) & 255) + 0.0722f * (c & 255)) / 255f; }

    /** text / glyph colour on a tile of this colour */
    static int on(int bg) { return lum(bg) > 0.55f ? 0xFF000000 : 0xFFFFFFFF; }
}

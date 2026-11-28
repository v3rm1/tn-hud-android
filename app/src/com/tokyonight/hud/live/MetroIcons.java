package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.util.HashMap;

/**
 * App artwork for the Metro look, so tiles keep each app's own colour and icon:
 *   colour(pkg)  the icon's dominant colour (cached per package; 0 for grey / white / black icons)
 *   art          a square bitmap of the icon (adaptive icons full bleed, others centred on their colour)
 *   glyph        the adaptive icon's foreground as an alpha mask, tinted on the tile like a Metro glyph
 * Colours are computed on first use and shared by the drawer, start screen, panel and lock screen.
 */
final class MetroIcons {
    static final class Art { int colour; Bitmap art, glyph; }

    private static final HashMap<String, Integer> colours = new HashMap<String, Integer>();

    /** the app's colour, or a Tokyo Night colour picked from the package name when its icon can't be read */
    static int colour(Context c, String pkg) {
        if (pkg == null) return Metro.PALETTE[0];
        synchronized (colours) { Integer k = colours.get(pkg); if (k != null) return k == 0 ? Metro.TILE_BG : k; }
        int col = 0;
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            if (!HudLauncher.drawFullBleed(d, cv, new RectF(0, 0, 48, 48), new Paint(Paint.FILTER_BITMAP_FLAG))) { d.setBounds(0, 0, 48, 48); d.draw(cv); }
            col = dominant(b);
            b.recycle();
        } catch (Throwable e) { col = Metro.colourFor(pkg); }
        synchronized (colours) { colours.put(pkg, col); }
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
        int best = 0;
        for (int k = 1; k < 24; k++) if (bins[k] > bins[best]) best = k;
        if (bins[best] < 25) return 0;
        float t = bins[best];
        return 0xFF000000 | (Math.round(sum[best][0] / t) << 16) | (Math.round(sum[best][1] / t) << 8) | Math.round(sum[best][2] / t);
    }

    static float lum(int c) { return (0.2126f * ((c >> 16) & 255) + 0.7152f * ((c >> 8) & 255) + 0.0722f * (c & 255)) / 255f; }

    /** text / glyph colour on a tile of this colour */
    static int on(int bg) { return lum(bg) > 0.55f ? 0xFF000000 : 0xFFFFFFFF; }

    /** square art and glyph, size px; worker thread */
    static Art render(Context c, Drawable d, String pkg, int size) {
        Art a = new Art();
        a.colour = colour(c, pkg);
        a.art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(a.art);
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF full = new RectF(0, 0, size, size);
        if (!HudLauncher.drawFullBleed(d, cv, full, ip)) {             // legacy icon: centred on its own colour
            cv.drawColor(a.colour);
            int in = Math.round(size * 0.14f);
            d.setBounds(in, in, size - in, size - in); d.draw(cv);
        }
        if (Build.VERSION.SDK_INT >= 26 && d != null && "android.graphics.drawable.AdaptiveIconDrawable".equals(d.getClass().getName())) {
            try {
                Drawable fg = (Drawable) d.getClass().getMethod("getForeground").invoke(d);
                if (fg != null) {
                    Bitmap g = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    int pad = Math.round(size * 0.25f);
                    fg.setBounds(-pad, -pad, size + pad, size + pad);
                    fg.draw(new Canvas(g));
                    int[] px = new int[size * size]; g.getPixels(px, 0, size, 0, 0, size, size);
                    int opaque = 0; for (int p : px) if ((p >>> 24) > 128) opaque++;
                    if (opaque > 0.08f * px.length && opaque < 0.7f * px.length) a.glyph = g.extractAlpha();   // a real shape, not a full plate
                    g.recycle();
                }
            } catch (Throwable ignored) { }
        }
        return a;
    }

    /** the art clipped to a square with the top-right corner cut */
    static final class CutArt extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final Path path = new Path();
        final Bitmap b;
        final float cut;

        CutArt(Bitmap b, float cut) { this.b = b; this.cut = cut; p.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); }

        @Override protected void onBoundsChange(Rect r) {
            path.reset();
            path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom); path.close();
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRectToRect(new RectF(0, 0, b.getWidth(), b.getHeight()), new RectF(r), android.graphics.Matrix.ScaleToFit.FILL);
            p.getShader().setLocalMatrix(m);
        }

        @Override public void draw(Canvas c) { c.drawPath(path, p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

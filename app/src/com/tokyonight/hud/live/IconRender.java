package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Icon bitmap processing helpers extracted out of HudLauncher: Sobel edge outlinize, adaptive full-bleed drawing,
 * Termux add-on tile lookup, and disk cache save/prune helpers.
 */
final class IconRender {
    private IconRender() { }

    static boolean drawFullBleed(Drawable d, Canvas c, RectF r, Paint p) {
        if (Build.VERSION.SDK_INT < 26 || d == null || !"android.graphics.drawable.AdaptiveIconDrawable".equals(d.getClass().getName())) return false;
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

    static Drawable termuxIcon(Context c, String pkg) {
        String n = pkg.equals("com.termux") ? "ic_app_termux" : pkg.equals("com.termux.boot") ? "ic_app_termux_boot"
                : pkg.equals("com.termux.window") ? "ic_app_termux_float" : pkg.equals("com.termux.api") ? "ic_app_termux_api"
                : pkg.equals("com.termux.widget") ? "ic_app_termux_widget" : pkg.equals("com.termux.styling") ? "ic_app_termux_styling"
                : pkg.equals("com.termux.tasker") ? "ic_app_termux_tasker" : null;
        if (n == null) return null;
        try { return c.getDrawable(c.getResources().getIdentifier(n, "drawable", c.getPackageName())); } catch (Throwable t) { return null; }
    }

    static void saveIcon(File f, Bitmap b) {
        FileOutputStream o = null;
        try {
            f.getParentFile().mkdirs();
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            o = new FileOutputStream(tmp);
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            o.close(); o = null;
            tmp.renameTo(f);
        } catch (Throwable ignored) { }
        finally { if (o != null) try { o.close(); } catch (Exception ignored) { } }
    }

    static void rmTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) rmTree(x);
        f.delete();
    }

    static int outlinize(Bitmap b, int size, boolean framed) {
        int w = b.getWidth(), hh = b.getHeight(), n = w * hh;
        int[] px = new int[n];
        b.getPixels(px, 0, w, 0, 0, w, hh);
        float[] lum = new float[n], al = new float[n], bins = new float[36], hsv = new float[3];
        for (int i = 0; i < n; i++) {
            int p = px[i];
            float a = (p >>> 24) / 255f;
            al[i] = a;
            if (a == 0) continue;
            Color.colorToHSV(p | 0xFF000000, hsv);
            lum[i] = lum(p) / 255f;
            bins[((int) (hsv[0] / 10)) % 36] += hsv[1] * hsv[2] * a;
        }
        int bb = 0;
        for (int k = 1; k < 36; k++) if (bins[k] > bins[bb]) bb = k;
        hsv[0] = bins[bb] > n * 0.002f ? bb * 10 + 5 : 197; hsv[1] = bins[bb] > n * 0.002f ? 0.45f : 0.35f; hsv[2] = 0.92f;
        int col = Color.HSVToColor(hsv) & 0xFFFFFF;
        for (int y = 0; y < hh; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (x == 0 || y == 0 || x == w - 1 || y == hh - 1) { px[i] = 0; continue; }
            float e = sob(lum, al, w, i, true);
            if (!framed) e = Math.max(e, sob(lum, al, w, i, false));
            e = Math.min(1f, Math.max(0f, (e - 0.18f) / 0.72f));
            px[i] = e <= 0.02f ? 0 : (Math.round(e * 255) << 24) | col;
        }
        b.setPixels(px, 0, w, 0, 0, w, hh);
        return 0xFF000000 | col;
    }

    static float sob(float[] l, float[] a, int w, int i, boolean bright) {
        float tl = v(l, a, i - w - 1, bright), t = v(l, a, i - w, bright), tr = v(l, a, i - w + 1, bright);
        float ml = v(l, a, i - 1, bright), mr = v(l, a, i + 1, bright);
        float bl = v(l, a, i + w - 1, bright), bo = v(l, a, i + w, bright), br = v(l, a, i + w + 1, bright);
        float gx = (tr + 2 * mr + br) - (tl + 2 * ml + bl), gy = (bl + 2 * bo + br) - (tl + 2 * t + tr);
        return (float) Math.sqrt(gx * gx + gy * gy);
    }

    static float v(float[] l, float[] a, int i, boolean bright) { return bright ? l[i] * a[i] : a[i]; }

    static int lum(int p) { return (54 * ((p >> 16) & 255) + 183 * ((p >> 8) & 255) + 19 * (p & 255)) >> 8; }
}

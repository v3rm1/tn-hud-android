package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.Locale;

/**
 * Icon rendering styles (pref "lnIconMode": 0 Line-art, 1 Blueprint, 2 Duotone) and per-app icon overrides
 * (pref "ico_<app.key>": "" default, "sigil" monogram, or "res:<drawableName>").
 */
final class IconStyle {
    private IconStyle() { }

    static final int LINE = 0, BLUEPRINT = 1, DUOTONE = 2;
    static final String[] NAMES = {"Line-art", "Blueprint", "Duotone"};

    static final String[] OV_LABELS = {"Default icon", "Monogram sigil", "Photo Assist", "Kitchen", "Dossier", "Chronicle", "Insights", "Paths", "Ask"};
    static final String[] OV_VALS = {"", "sigil", "res:ic_app_camera", "res:ic_app_kitchen", "res:ic_app_dossier", "res:ic_app_chronicle", "res:ic_app_insights", "res:ic_app_paths", "res:ic_app_ask"};

    static int mode(Context c) { return Math.max(0, Math.min(2, Prefs.num(c, "lnIconMode", LINE))); }

    static String overrideOf(Context c, String key) { return Prefs.str(c, "ico_" + key, ""); }

    static void setOverride(Context c, String key, String val) {
        if (val == null || val.isEmpty()) Prefs.of(c).edit().remove("ico_" + key).apply();
        else Prefs.of(c).edit().putString("ico_" + key, val).apply();
    }

    static String monogram(String label) {
        if (label == null || label.trim().isEmpty()) return "??";
        String[] parts = label.trim().split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase(Locale.ROOT);
        }
        String s = parts[0].replaceAll("[^A-Za-z0-9]", "");
        if (s.length() >= 2) return s.substring(0, 2).toUpperCase(Locale.ROOT);
        return (s.isEmpty() ? label.substring(0, 1) : s).toUpperCase(Locale.ROOT);
    }

    static Path chamfer(float size, float pad) {
        float a = pad, b = size - pad, k = (b - a) * 0.20f;
        Path p = new Path();
        p.moveTo(a + k, a); p.lineTo(b, a); p.lineTo(b, b - k);
        p.lineTo(b - k, b); p.lineTo(a, b); p.lineTo(a, a + k); p.close();
        return p;
    }

    /** 2-letter monogram sigil inside a Tokyo Night chamfered plate */
    static Bitmap sigil(Context c, String label, int size, int col) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = size * 0.08f;
        Path ch = chamfer(size, pad);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); cv.drawPath(ch, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, size / 36f)); p.setColor(col); cv.drawPath(ch, p);
        // subtle inner corner tick
        p.setStrokeWidth(Math.max(1f, size / 56f)); p.setColor(HomeTimeline.withA(col, 0x66));
        cv.drawLine(pad + size * 0.12f, size - pad - size * 0.14f, size - pad - size * 0.12f, size - pad - size * 0.14f, p);
        p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.semi); p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size * 0.36f); p.setColor(col);
        cv.drawText(monogram(label), size / 2f, Metro.mid(p, size * 0.46f), p);
        return out;
    }

    /** Blueprint style: faint drafting grid + corner crosshairs + line-art wireframe */
    static void decorateBlueprint(Bitmap b, int size, int col) {
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = size * 0.07f, m = size * 0.06f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, size / 64f));
        p.setColor(HomeTimeline.withA(col, 0x33));
        cv.drawLine(size / 2f, pad, size / 2f, size - pad, p);
        cv.drawLine(pad, size / 2f, size - pad, size / 2f, p);
        // corner crosshairs
        p.setStrokeWidth(Math.max(1.2f, size / 44f)); p.setColor(col);
        float[] xs = {pad, size - pad};
        for (float x : xs) for (float y : xs) {
            cv.drawLine(x - m, y, x + m, y, p);
            cv.drawLine(x, y - m, x, y + m, p);
        }
    }

    /** Duotone style: dark cut-corner plate with OKLab Tokyo Night tinted silhouette */
    static Bitmap renderDuotone(Drawable d, int size, int col) {
        if (d == null) return null;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float pad = size * 0.07f;
        Path ch = chamfer(size, pad);
        p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(col, 0x24)); cv.drawPath(ch, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, size / 38f)); p.setColor(col); cv.drawPath(ch, p);
        int in = Math.round(size * 0.22f);
        Bitmap fg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas fc = new Canvas(fg);
        d.setBounds(in, in, size - in, size - in); d.draw(fc);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        tp.setColorFilter(new PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN));
        cv.drawBitmap(fg, 0, 0, tp);
        fg.recycle();
        return out;
    }

    static void pickOverride(final HudLauncher l, final HudLauncher.App a) {
        String cur = overrideOf(l, a.key);
        int sel = 0;
        for (int i = 0; i < OV_VALS.length; i++) if (OV_VALS[i].equals(cur)) sel = i;
        l.glass().list(a.label + " \u00b7 icon", "ICON", OV_LABELS, sel, new Glass.Pick() { public void on(int w) {
            if (w < 0 || w >= OV_VALS.length) return;
            setOverride(l, a.key, OV_VALS[w]);
            l.icons.remove(a.key);
            l.iconGen++;
            l.filter();
            Metro.toast(l, "Icon: " + OV_LABELS[w]);
        } }).show();
    }
}

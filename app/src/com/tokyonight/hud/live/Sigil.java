package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.Locale;

/**
 * A sigil for a contact without a photo: their initials at the centre of a round emblem made from their name, the
 * same every time, in their colour. Two rings of twelve segments each, some lit and some not, ticks between them and
 * a cut-corner frame. Rotational, never mirrored, so it reads as an emblem rather than a face. Drawn in the dossier,
 * the dialler's rows and on the call screen.
 */
final class Sigil {
    private Sigil() { }

    static Paint p; static Path path;                              // made on first draw (not in tests)

    /** {outer ring, inner ring, ticks}: 12 segments each, lit or not; each ring has 4 to 9 lit */
    static boolean[][] rings(String name) {
        java.util.Random r = new java.util.Random(seed(name));
        boolean[][] out = new boolean[3][12];
        for (int k = 0; k < 3; k++) {
            int lit;
            do { lit = 0; for (int i = 0; i < 12; i++) { out[k][i] = r.nextFloat() < 0.55f; if (out[k][i]) lit++; } } while (k < 2 && (lit < 4 || lit > 9));
        }
        return out;
    }

    /** "AB" from "Anna Berg", "A" from "Anna", "" when no letters */
    static String initials(String name) {
        StringBuilder b = new StringBuilder();
        for (String w : (name == null ? "" : name.trim()).split("\\s+")) {
            if (w.isEmpty() || !Character.isLetter(w.charAt(0))) continue;
            if (b.length() < 2) b.append(Character.toUpperCase(w.charAt(0)));
        }
        if (b.length() == 2) { String[] ws = name.trim().split("\\s+"); b.setCharAt(1, Character.toUpperCase(ws[ws.length - 1].charAt(0))); }
        return b.toString();
    }

    static long seed(String name) {
        String s = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        long h = 1125899906842597L;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return h;
    }

    static void draw(Canvas c, RectF r, String name, int col, float dp) {
        if (p == null) { p = new Paint(Paint.ANTI_ALIAS_FLAG); path = new Path(); }
        boolean[][] g = rings(name);
        float w = Math.min(r.width(), r.height()), stroke = Math.max(1, w / 40f), cx = r.centerX(), cy = r.centerY();
        Metro.ncShape(path, r.left, r.top, r.right, r.bottom, w * 0.2f, 2 * dp, w * 0.3f);
        p.setStyle(Paint.Style.FILL); p.setColor((col & 0xFFFFFF) | 0x1F000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setColor((col & 0xFFFFFF) | 0x99000000); c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        float[] rad = {w * 0.36f, w * 0.29f};
        float rot = (seed(name) & 0xFF) / 255f * 30f;
        for (int k = 0; k < 2; k++) {
            RectF o = new RectF(cx - rad[k], cy - rad[k], cx + rad[k], cy + rad[k]);
            p.setStrokeWidth(k == 0 ? stroke * 1.6f : stroke);
            for (int i = 0; i < 12; i++) {
                p.setColor(g[k][i] ? col : (col & 0xFFFFFF) | 0x33000000);
                c.drawArc(o, rot + i * 30 + 3, 24, false, p);
            }
        }
        p.setStrokeWidth(Math.max(1, stroke * 0.8f)); p.setColor(col);
        for (int i = 0; i < 12; i++) {
            if (!g[2][i]) continue;
            double a = Math.toRadians(rot + i * 30 + 15);
            c.drawLine(cx + (float) Math.cos(a) * rad[1], cy + (float) Math.sin(a) * rad[1], cx + (float) Math.cos(a) * rad[0], cy + (float) Math.sin(a) * rad[0], p);
        }
        String ini = initials(name);
        if (!ini.isEmpty()) {
            p.setStyle(Paint.Style.FILL); p.setColor(col); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(MetroShade.semi); p.setTextSize(w * (ini.length() == 1 ? 0.3f : 0.24f));
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(ini, cx, cy - (fm.ascent + fm.descent) / 2, p);
        }
    }

    /** as a Drawable (the dialler's rows) */
    static final class D extends Drawable {
        final String name; final int col; final float dp;
        D(String name, int col, float dp) { this.name = name; this.col = col; this.dp = dp; }
        @Override public void draw(Canvas c) { RectF r = new RectF(getBounds()); r.inset(dp, dp); Sigil.draw(c, r, name, col, dp); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** a name worth a sigil: has a letter (not a bare number) */
    static boolean named(String s) { return s != null && s.matches(".*\\p{L}.*") && !s.equalsIgnoreCase("private number"); }
}

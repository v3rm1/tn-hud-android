package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.Locale;
import java.util.Random;

/**
 * A sigil for a contact without a photo: an emblem made from their name, the same every time, in their colour. A
 * cut-corner frame around a mirrored 5 x 5 circuit: pads where cells are on, traces joining neighbouring pads, a
 * core diamond when the middle is on, and short data ticks on the frame. Drawn in the dossier, the dialler's rows
 * and on the call screen.
 */
final class Sigil {
    private Sigil() { }

    static Paint p; static Path path;                              // made on first draw (not in tests)

    /** the 5 x 5 cells for a name, mirrored left to right; never empty */
    static boolean[][] cells(String name) {
        Random r = new Random(seed(name));
        boolean[][] on = new boolean[5][5];
        int n = 0;
        for (int y = 0; y < 5; y++) for (int x = 0; x < 3; x++) { boolean b = r.nextFloat() < 0.5f; on[y][x] = b; on[y][4 - x] = b; if (b) n++; }
        if (n < 3) { on[2][2] = true; on[1][1] = on[1][3] = true; on[3][0] = on[3][4] = true; }
        return on;
    }

    static long seed(String name) {
        String s = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        long h = 1125899906842597L;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return h;
    }

    static void draw(Canvas c, RectF r, String name, int col, float dp) {
        if (p == null) { p = new Paint(Paint.ANTI_ALIAS_FLAG); path = new Path(); }
        boolean[][] on = cells(name);
        float w = r.width(), stroke = Math.max(1, w / 48f);
        // the frame
        Metro.ncShape(path, r.left, r.top, r.right, r.bottom, w * 0.2f, 2 * dp, w * 0.3f);
        p.setStyle(Paint.Style.FILL); p.setColor((col & 0xFFFFFF) | 0x26000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setColor(col); c.drawPath(path, p);
        // the circuit
        float pad = w * 0.2f, cell = (w - 2 * pad) / 5, ox = r.left + pad, oy = r.top + pad + (r.height() - w) / 2;
        p.setStrokeWidth(Math.max(1, stroke * 0.9f)); p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor((col & 0xFFFFFF) | 0xAA000000);
        for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++) {
            if (!on[y][x]) continue;
            float cx = ox + (x + 0.5f) * cell, cy = oy + (y + 0.5f) * cell;
            if (x < 4 && on[y][x + 1]) c.drawLine(cx, cy, cx + cell, cy, p);
            if (y < 4 && on[y + 1][x]) c.drawLine(cx, cy, cx, cy + cell, p);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        Random rr = new Random(seed(name) ^ 0x5DEECE66DL);
        for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++) {
            if (!on[y][x]) continue;
            float cx = ox + (x + 0.5f) * cell, cy = oy + (y + 0.5f) * cell, h = cell * 0.26f;
            if (rr.nextFloat() < 0.35f) c.drawCircle(cx, cy, h, p);
            else c.drawRect(cx - h, cy - h, cx + h, cy + h, p);
        }
        if (on[2][2]) {                                            // the core
            float cx = ox + 2.5f * cell, cy = oy + 2.5f * cell, h = cell * 0.55f;
            path.reset(); path.moveTo(cx, cy - h); path.lineTo(cx + h, cy); path.lineTo(cx, cy + h); path.lineTo(cx - h, cy); path.close();
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); c.drawPath(path, p);
        }
        // data ticks on the top edge
        p.setStyle(Paint.Style.FILL);
        int ticks = 2 + rr.nextInt(3);
        for (int i = 0; i < ticks; i++) {
            float x = r.left + w * (0.45f + i * 0.08f);
            c.drawRect(x, r.top + stroke, x + Math.max(1, w * 0.03f), r.top + stroke + w * 0.06f, p);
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

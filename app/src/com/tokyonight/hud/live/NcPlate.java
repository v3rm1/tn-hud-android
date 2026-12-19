package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.Locale;

/**
 * Night City action plate, shared by the holo call screen, the in-call screen and the wake-up screen: a chamfered
 * panel (cut top-right corner, notch bottom-left) with a glowing outline, an edge strip, a title, a mono sub line,
 * chevrons or a mark, and an upload bar that fills while it is held.
 */
final class NcPlate {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final float dp, sd;
    final Typeface mono;

    NcPlate(android.content.Context c) {
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        mono = MetroShade.mono(c);
    }

    void text(Canvas c, String s, float x, float y, float sp, Typeface tf, int col) {
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setTypeface(tf == null ? mono : tf); p.setTextSize(sp * sd); p.setColor(col);
        c.drawText(s, x, y, p);
    }

    /** mark: 0 chevrons, 1 a cross, 2 none; prog 0..1 fills it from the left */
    void draw(Canvas c, RectF r, int k, String title, String sub, float prog, long t, int mark) {
        float cut = 18 * dp, nt = 7 * dp, nl = Math.min(64 * dp, r.width() * 0.3f);
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom);
        path.lineTo(r.left + nl + nt, r.bottom); path.lineTo(r.left + nl, r.bottom - nt); path.lineTo(r.left, r.bottom - nt); path.close();
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor((0x1C << 24) | (k & 0xFFFFFF)); c.drawPath(path, p);
        if (prog > 0) {
            int sv = c.save(); c.clipPath(path);
            p.setColor((0xCC << 24) | (k & 0xFFFFFF)); c.drawRect(r.left, r.top, r.left + r.width() * prog, r.bottom, p);
            c.restoreToCount(sv);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(k); p.setShadowLayer(10 * dp, 0, 0, (0x99 << 24) | (k & 0xFFFFFF));
        c.drawPath(path, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
        c.drawRect(r.left, r.top + 12 * dp, r.left + 4 * dp, r.top + r.height() * 0.55f, p);
        int fg = prog > 0.5f ? 0xFF000000 : k;
        boolean small = r.height() < 70 * dp;
        float ty = small ? r.centerY() + (sub == null ? 9 : 2) * sd : r.top + 44 * dp;
        text(c, title, r.left + (small ? 14 : 22) * dp, ty, small ? 22 : 30, MetroShade.semi, fg);
        if (sub != null) text(c, prog > 0 ? "UPLOADING " + Math.round(prog * 100) + "%" : sub, r.left + (small ? 14 : 22) * dp, small ? ty + 16 * sd : r.top + 66 * dp, small ? 9 : 11, null, prog > 0.5f ? 0xFF000000 : Metro.DIM);
        if (mark == 0) {
            for (int i = 0; i < 3; i++) {
                float a = ((t / 140 + i) % 3) / 3f;
                text(c, "›", r.right - (70 - i * 16) * dp, r.centerY() + 12 * sd, 34, MetroShade.light, ((int) (255 * (0.25f + 0.75f * a)) << 24) | (fg & 0xFFFFFF));
            }
        } else if (mark == 1) text(c, "×", r.right - 44 * dp, r.centerY() + 12 * sd, 34, MetroShade.light, fg);
        if (!small) text(c, String.format(Locale.US, "0x%02X", title.hashCode() & 0xFF), r.right - 28 * dp, r.bottom - 10 * dp, 10, null, prog > 0.5f ? 0xFF000000 : Metro.LINE);
    }

    /** a toggle chip: chamfered outline, filled in its colour when on */
    void chip(Canvas c, RectF r, int k, String label, boolean on) {
        float cut = 10 * dp;
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom); path.close();
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(on ? k : (0x14 << 24) | (k & 0xFFFFFF)); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp); p.setColor(k); c.drawPath(path, p);
        p.setTextAlign(Paint.Align.CENTER);
        text(c, label, r.centerX(), r.centerY() + 5 * sd, 13, MetroShade.semi, on ? 0xFF000000 : k);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** the name decodes in from glyphs over the first 0.7 s */
    static String decode(String s, long t) { return t >= 700 ? s : Metro.scramble(s, t / 700f, t / 45); }
}

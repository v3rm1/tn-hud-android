package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * The deck's cards for a screen drawn on a canvas: next() closes the card before it and opens one at y, end() closes the last.
 * A card is the deck's cut-corner outline (1 dp, the line colour) round what the screen drew inside it.
 */
final class DeckCards {
    private boolean on; private float top, x0, x1; private Canvas cv;
    private final Path path = new Path();

    /** a new card starts at y (the one before ends just above); returns the baseline for the first line inside it */
    float next(Canvas c, float y, float w, float m, float dp, Paint q) {
        close(y - 6 * dp, dp, q);
        on = true; cv = c; top = y; x0 = Math.max(4 * dp, m - 8 * dp); x1 = w - x0;
        return y + 28 * dp;
    }

    /** the last card ends at y */
    void end(Canvas c, float y, float dp, Paint q) { if (cv == c) close(y + 12 * dp, dp, q); }

    /** the one empty, loading or waiting state: a card with a mono label over the message, at y */
    static float state(Canvas c, Paint q, float dp, float w, float y, String label, String body) {
        float m = 16 * dp, x0 = 8 * dp, x1 = w - 8 * dp;
        q.setStyle(Paint.Style.FILL); q.setTypeface(mono()); q.setTextSize(10 * dp); q.setLetterSpacing(0.12f);
        q.setColor(Metro.ACCENT); q.setTextAlign(Paint.Align.LEFT);
        c.drawText(label, m, y + 24 * dp, q);
        q.setLetterSpacing(0);
        q.setTypeface(MetroShade.light); q.setTextSize(14 * dp); q.setColor(Metro.SUB);
        float ty = y + 48 * dp;
        for (String s : Postcard.wrap(q, body == null ? "" : body, w - 2 * m)) { c.drawText(s, m, ty, q); ty += 19 * dp; }
        Path p = new Path();
        Metro.ncShape(p, x0, y, x1, ty - 6 * dp, 8 * dp, 2 * dp, (x1 - x0) * 0.3f);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(Metro.LINE);
        c.drawPath(p, q);
        q.setStyle(Paint.Style.FILL);
        return ty + 10 * dp;
    }

    private static android.graphics.Typeface mono() {
        try { android.graphics.Typeface t = MetroShade.mono(null); if (t != null) return t; } catch (Throwable ignored) { }   // the screen has loaded the fonts already
        return android.graphics.Typeface.MONOSPACE;
    }

    /** one card round the whole screen, from top to bottom (a map or a dial that fills the screen sits inside it) */
    static void frame(Canvas c, float top, float bottom, float w, float m, float dp, Paint q) {
        DeckCards d = new DeckCards();
        d.on = true; d.cv = c; d.top = top; d.x0 = Math.max(4 * dp, m - 8 * dp); d.x1 = w - d.x0;
        d.close(bottom, dp, q);
    }

    private void close(float bottom, float dp, Paint q) {
        if (!on) return;
        on = false;
        Paint.Style st = q.getStyle(); float sw = q.getStrokeWidth(); int col = q.getColor();
        Metro.ncShape(path, x0, top, x1, Math.max(top + 24 * dp, bottom), 8 * dp, 2 * dp, (x1 - x0) * 0.3f);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(Metro.LINE);
        cv.drawPath(path, q);
        Metro.lit(cv, path, Metro.ACCENT, dp, q);
        q.setStyle(st); q.setStrokeWidth(sw); q.setColor(col);
    }
}

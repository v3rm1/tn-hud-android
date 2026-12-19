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
        q.setStyle(st); q.setStrokeWidth(sw); q.setColor(col);
    }
}

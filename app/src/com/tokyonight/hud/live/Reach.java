package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;

/** How far something has run: one straight line under it (a track, a timer, a charge), bright up to there and faint for the rest. */
final class Reach {
    private final Spring lit = new Spring(0, 90, 19); private boolean made;

    /** along y from 0 to w; amount: how much of it is bright. True while it still moves. */
    boolean draw(Canvas c, Paint p, float w, float y, float amount, int col, boolean fx, float dp, long now) {
        float to = Math.max(0, Math.min(1, amount)); if (fx && made) lit.to(to, now); else lit.set(to); made = true;
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(2 * dp);
        p.setColor(Metro.LINE); c.drawLine(0, y, w, y, p); p.setColor(col); if (lit.v > 0) c.drawLine(0, y, w * Math.min(1, lit.v), y, p);
        return fx && !lit.still(to);
    }
}

package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * Draws a subtle 2 dp Tokyo Night solar track around the 24-hour day ring on pure #000000 OLED:
 *   night (00-05, 22-24): Indigo #3B4261
 *   dawn  (05-07):        Rose   #F7768E
 *   day   (07-17):        Cyan   #7DCFFF
 *   gold  (17-19):        Amber  #E0AF68
 *   dusk  (19-22):        Violet #BB9AF7
 */
final class SolarTrack {
    private SolarTrack() { }

    static final int[] SEG_COL = {
        Metro.LINE,       // 00..05 night
        HomeData.RED,     // 05..07 dawn
        HomeData.CYAN,    // 07..17 day
        HomeData.YELLOW,  // 17..19 golden hour
        HomeData.VIOLET,  // 19..22 dusk
        Metro.LINE        // 22..24 night
    };
    static final float[] SEG_START = {0f, 75f, 105f, 255f, 285f, 330f};
    static final float[] SEG_SWEEP = {75f, 30f, 150f, 30f, 45f, 30f};

    static void draw(Canvas c, Paint p, RectF ring, float strokePx, float maxSweepDeg) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(strokePx);
        for (int i = 0; i < SEG_COL.length; i++) {
            float s0 = SEG_START[i];
            if (s0 >= maxSweepDeg) break;
            float sw = Math.min(SEG_SWEEP[i], maxSweepDeg - s0);
            if (sw <= 0.5f) continue;
            p.setColor(HomeTimeline.withA(SEG_COL[i], i == 0 || i == 5 ? 0x66 : 0x55));
            c.drawArc(ring, s0 - 90f, sw, false, p);
        }
    }
}

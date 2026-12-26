package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;

/** The ring's gestures in words, over the ring for nine seconds: once by itself, then from Settings. */
final class DialGuide {
    private DialGuide() { }

    static long until;
    static final String[][] GUIDE = {
        {"ring", "drag: scrub the day  \u00b7  spread: six hours"},
        {"event", "tap: open  \u00b7  hold: move  \u00b7  pull in: what before it"},
        {"free time", "hold: plan it"},
        {"now", "drag the mark: what if I leave then"},
        {"middle", "hold: Ask  \u00b7  swipe: next  \u00b7  up: what now"},
        {"world", "drag: the sky at that hour"},
        {"view name", "tap the bright one: thread or terminal"},
        {"thread", "slide: the time there  \u00b7  pull out: something new"},
        {"rows", "hold, drag: another time"},
    };

    static void show() { until = SystemClock.uptimeMillis() + 9000; HomeDial d = HomeDial.last == null ? null : HomeDial.last.get(); if (d != null) d.postInvalidate(); }

    /** true while it stands in the ring's place */
    static boolean draw(HomeDial d, Canvas c, float cy) {
        long up = SystemClock.uptimeMillis();
        if (until == 0 && !Prefs.bool(d.ms.l, "dlGuide", false)) { Prefs.of(d.ms.l).edit().putBoolean("dlGuide", true).apply(); show(); }
        if (up >= until) return false;
        d.postInvalidateDelayed(until - up);
        float dp = d.dp, sd = d.sd;
        Paint p = d.p; android.text.TextPaint tp = d.tp;
        float h = (GUIDE.length * 20 + 44) * dp, top = cy - h / 2, l = 0, r = d.getWidth();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
        c.drawRect(l, top, r, top + h, p);
        tp.setTypeface(MetroShade.mono(d.ms.l)); tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(13 * sd); tp.setColor(Metro.ACCENT);
        c.drawText(Calm.say("gestures, tap to close"), l, top + 22 * dp, tp);
        tp.setTextSize(11 * sd);
        float kw = 0; for (String[] g : GUIDE) kw = Math.max(kw, tp.measureText(g[0]));
        float kx = l, vx = kx + kw + 10 * dp;
        for (int i = 0; i < GUIDE.length; i++) {
            float y = top + (44 + i * 20) * dp;
            tp.setTextSize(11 * sd); tp.setColor(HomeData.ORANGE);
            c.drawText(Calm.say(GUIDE[i][0]), kx, y, tp);
            tp.setColor(Metro.TEXT);
            c.drawText(Calm.say(Metro.shrink(tp, GUIDE[i][1], r - vx - 8 * dp)), vx, y, tp);
        }
        return true;
    }
}

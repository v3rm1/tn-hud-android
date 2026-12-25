package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;

/**
 * HomeDial's music player (72-segment tape, split playhead, turning reel, chamfered transport keys)
 * and the one-time gesture guide overlay, extracted out of HomeDial to keep it small.
 */
final class DialPlayer {
    private DialPlayer() { }

    static long guideUntil;
    static final String[][] GUIDE = {
        {"centre", "hold: Ask  \u00b7  swipe: next  \u00b7  up: what now"},
        {"now hand", "drag: what if I leave then"},
        {"event", "pull inward: what before it"},
        {"day ring", "drag: scrub  \u00b7  tap: open  \u00b7  hold: move"},
        {"", "hold gap: plan  \u00b7  spread: 6h zoom"},
        {"world", "inner ring: scrub 24h sky & tint"},
        {"rings", "tap: reading  \u00b7  hold: open"},
        {"outer", "drag round: switch view"},
        {"boxes", "drag: scrub  \u00b7  tap: open"},
    };

    /** the clean home has no boxes, and its views are words */
    static final String[][] CLEAN = {GUIDE[0], GUIDE[1], GUIDE[2], GUIDE[3], GUIDE[4], GUIDE[5],
        {"beside", "tap: all three rings"},
        {"view name", "tap the bright one: terminal"},
        {"next up", "hold, drag: another time"},
    };
    static String[][] guide(HomeDial d) { return d != null && d.clean ? CLEAN : GUIDE; }

    static void showGuide() {
        guideUntil = SystemClock.uptimeMillis() + 9000;
        HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
        if (d != null) d.postInvalidate();
    }

    /** The player: the outer ring as a tape of 72 segments, split playhead, turning reel, and three transport keys. */
    static void drawPlayer(HomeDial d, Canvas c, float cx, float cy, Stage st) {
        float dp = d.dp;
        Paint p = d.p; RectF r = d.r;
        boolean playing = Link.mState == 3;
        float f = d.mode == 7 && d.musicF >= 0 ? d.musicF : Math.max(0, st.ring);
        if (Link.mTitle != null && !Link.mTitle.equals(d.tapeTitle)) {
            boolean was = d.tapeTitle != null;
            d.tapeTitle = Link.mTitle; d.tapeAt = Motion.on(d.ms.l) ? Motion.now() : -1;
            if (was && d.tapeAt >= 0) MetroFx.cue(d.ms.l, MetroFx.TAPE);
        }
        if (d.tapeAt >= 0 && d.mode != 7) {
            float lq = Motion.clamp((Motion.now() - d.tapeAt) / 600f);
            if (lq < 1) { f = f * Motion.out(lq); d.postInvalidateOnAnimation(); } else d.tapeAt = -1;
        }
        float sw = Motion.boot(0, 650);
        r.set(cx - 100 * dp, cy - 100 * dp, cx + 100 * dp, cy + 100 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(11 * dp); p.setColor(0xFF000000); c.drawArc(r, 0, 360, false, p);
        p.setStrokeWidth(8 * dp);
        for (int i = 0; i < 72; i++) {
            float a = i * 5;
            if (a > 360 * sw) break;
            boolean lit = a / 360f < f;
            p.setColor(lit ? HomeTimeline.withA(st.col, i % 6 == 0 ? 0xFF : 0xCC) : Metro.RULE);
            c.drawArc(r, a - 90 + 0.8f, 3.4f, false, p);
        }
        float ha = f * 360;
        p.setStrokeWidth(Math.max(1.5f, 2 * dp));
        p.setColor(HomeTimeline.withA(HomeData.RED, 0x99)); c.drawLine(d.px(ha - 1.4f, 92 * dp), d.py(ha - 1.4f, 92 * dp), d.px(ha - 1.4f, 108 * dp), d.py(ha - 1.4f, 108 * dp), p);
        p.setColor(HomeTimeline.withA(HomeData.CYAN, 0x99)); c.drawLine(d.px(ha + 1.4f, 92 * dp), d.py(ha + 1.4f, 92 * dp), d.px(ha + 1.4f, 108 * dp), d.py(ha + 1.4f, 108 * dp), p);
        p.setColor(Metro.TEXT); c.drawLine(d.px(ha, 90 * dp), d.py(ha, 90 * dp), d.px(ha, 110 * dp), d.py(ha, 110 * dp), p);
        r.set(cx - 84 * dp, cy - 84 * dp, cx + 84 * dp, cy + 84 * dp);
        p.setStrokeWidth(11 * dp); p.setColor(0xFF000000); c.drawArc(r, 0, 360, false, p);
        float rot = playing && !Metro.calm && (HudBus.data == null || !HudBus.data.saver) ? (SystemClock.uptimeMillis() % 30000L) / 30000f * 360f : 0;
        p.setStrokeWidth(6 * dp); p.setColor(HomeTimeline.withA(st.col, playing ? 0x88 : 0x44));
        for (int i = 0; i < 12; i++) c.drawArc(r, rot + i * 30 - 90, 18, false, p);
        HudRenderer.Data bd = HudBus.data;
        if (playing && !Metro.calm && d.isShown() && d.hasWindowFocus() && (bd == null || !bd.saver)) d.postInvalidateDelayed(125);
        RectF[] bs = new RectF[3];
        float ks = 26 * dp;
        boolean flash = SystemClock.uptimeMillis() - d.keyAt < 250;
        if (flash) d.postInvalidateDelayed(260);
        for (int k = 0; k < 3; k++) {
            float a = Stage.KEY_DEG[k], kx = d.px(a, 100 * dp), ky = d.py(a, 100 * dp);
            RectF q = new RectF(kx - ks / 2, ky - ks / 2, kx + ks / 2, ky + ks / 2);
            bs[k] = q;
            boolean hot = (d.mode == 8 && d.btnIdx == k) || (flash && d.keyIdx == k);
            d.cut(q, 6 * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(hot ? HomeTimeline.withA(st.col, 0x55) : 0xFF000000); c.drawPath(d.path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, (k == 1 || hot ? 1.6f : 1f) * dp)); p.setColor(k == 1 || hot ? st.col : Metro.LINE); c.drawPath(d.path, p);
            glyph(p, c, k, kx, ky, 6 * dp, playing, k == 1 ? st.col : Metro.TEXT);
        }
        d.musicBtn = bs;
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** a transport glyph centred on (x, y), g its half height: 0 previous, 1 play or pause, 2 next */
    static void glyph(Paint p, Canvas c, int kind, float x, float y, float g, boolean playing, int col) {
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        Path t = new Path();
        if (kind == 1 && playing) { c.drawRect(x - g * 0.8f, y - g, x - g * 0.25f, y + g, p); c.drawRect(x + g * 0.25f, y - g, x + g * 0.8f, y + g, p); return; }
        if (kind == 1) { t.moveTo(x - g * 0.6f, y - g); t.lineTo(x + g, y); t.lineTo(x - g * 0.6f, y + g); t.close(); c.drawPath(t, p); return; }
        float dir = kind == 2 ? 1 : -1;
        t.moveTo(x - dir * g * 0.7f, y - g); t.lineTo(x + dir * g * 0.45f, y); t.lineTo(x - dir * g * 0.7f, y + g); t.close(); c.drawPath(t, p);
        float bx = x + dir * g * 0.55f;
        c.drawRect(Math.min(bx, bx + dir * g * 0.3f), y - g, Math.max(bx, bx + dir * g * 0.3f), y + g, p);
    }

    static void drawGuide(HomeDial d, Canvas c, float cx, float cy) {
        long up = SystemClock.uptimeMillis();
        if (guideUntil == 0 && !Prefs.bool(d.ms.l, "dlGuide", false)) { Prefs.of(d.ms.l).edit().putBoolean("dlGuide", true).apply(); showGuide(); }
        if (up >= guideUntil) return;
        d.postInvalidateDelayed(guideUntil - up);
        float dp = d.dp, sd = d.sd; String[][] G = guide(d);
        Paint p = d.p; android.text.TextPaint tp = d.tp;
        float h = (G.length * 20 + 44) * dp, top = cy - h / 2, l = 14 * dp, r = d.getWidth() - 14 * dp;
        p.setStyle(Paint.Style.FILL); p.setColor(0xF0000000);
        c.drawRect(l, top, r, top + h, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.ACCENT);
        c.drawRect(l, top, r, top + h, p);
        tp.setTypeface(MetroShade.mono(d.ms.l)); tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(10 * sd); tp.setColor(Metro.ACCENT);
        c.drawText("// GESTURES  \u00b7  TAP TO CLOSE", l + 12 * dp, top + 22 * dp, tp);
        tp.setTextSize(11 * sd);
        float kw = 0; for (String[] g : G) kw = Math.max(kw, tp.measureText(g[0]));
        float kx = l + 12 * dp, vx = kx + kw + 10 * dp;
        for (int i = 0; i < G.length; i++) {
            float y = top + (44 + i * 20) * dp;
            tp.setTextSize(11 * sd); tp.setColor(HomeData.ORANGE);
            c.drawText(G[i][0], kx, y, tp);
            tp.setColor(Metro.TEXT);
            c.drawText(Metro.shrink(tp, G[i][1], r - vx - 8 * dp), vx, y, tp);
        }
    }
}

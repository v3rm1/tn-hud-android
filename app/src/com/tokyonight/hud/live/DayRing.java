package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

import java.util.List;

/** The day as a ring in the hours' colours (DayThread.hue), drawn for the home (HomeDial) and the lock (LockClean). Angles run clockwise from where it begins; turn: where that is, from the top. */
final class DayRing {
    float cx, cy, rad, turn, dp; long from, span;
    private final RectF r = new RectF(); private Shader hours; private String hoursOf = "";

    /** where it stands, and which time it shows */
    void at(float cx, float cy, float rad, float dp, long from, long span, float turn) {
        this.cx = cx;
        this.cy = cy;
        this.rad = rad;
        this.dp = dp;
        this.from = from;
        this.span = span;
        this.turn = turn;
    }

    private Shader hours() {
        String k = System.identityHashCode(Look.own) + "|" + System.identityHashCode(Look.photo) + "|" + Film.now + "|" + Look.life + "|" + from + "|" + span + "|" + turn + "|" + cx + "|" + cy; if (hours != null && k.equals(hoursOf)) return hours;
        int[] col = new int[25]; float h0 = DayThread.hour(from); for (int i = 0; i < 25; i++) col[i] = DayThread.hue(h0 + i * span / 3600000f / 24);
        Matrix m = new Matrix(); m.setRotate(turn - 90, cx, cy); hours = new SweepGradient(cx, cy, col, null); hours.setLocalMatrix(m); hoursOf = k; return hours;
    }

    /** a stretch of the day: how wide (dp), how bright, in its hours' colours or (col) one; sweep: how much of the ring is drawn yet */
    void stretch(Canvas c, Paint p, float width, int alpha, int col, long t0, long t1, float sweep) {
        t0 = Math.max(t0, from); t1 = Math.min(t1, from + span); if (t1 <= t0) return;
        float s0 = (t0 - from) * 360f / span, s1 = Math.min(sweep, (t1 - from) * 360f / span); if (s1 <= s0) return;
        r.set(cx - rad, cy - rad, cx + rad, cy + rad); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width * dp);
        p.setColor(col == 0 ? 0xFFFFFFFF : col); p.setShader(col == 0 ? hours() : null); p.setAlpha(alpha); c.drawArc(r, s0 + turn - 90, s1 - s0, false, p); p.setShader(null); p.setAlpha(255);
    }

    private float[] fine; private int fineTo = -1; private Object fineOf;
    /** what is over as fine strokes across the ring, dense where much was going on; false: nothing is known of today yet, or another day is shown */
    boolean grain(Canvas c, Paint p, long now, float sweep) {
        float[] busy = Look.busy;
        if (!Look.fine || busy == null || span != 86400000L || Look.busyDay != from) return false;
        int until = (int) ((now - from) / 60000L);
        if (until != fineTo || fineOf != busy) {
            fineTo = until; fineOf = busy;
            float[][] g = Look.grain(busy, until * 360f / 1440); fine = new float[g.length * 4];
            for (int i = 0; i < g.length; i++) { double q = Math.toRadians(g[i][0] + turn); float s = (float) Math.sin(q), k = (float) Math.cos(q), l = g[i][1] * 3.6f; fine[4 * i] = s * (-l); fine[4 * i + 1] = -k * (-l); fine[4 * i + 2] = s * l * 0.4f; fine[4 * i + 3] = -k * l * 0.4f; place(i, s, k); }
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(0.7f * dp); p.setColor(0xFFFFFFFF); p.setShader(hours()); p.setAlpha(0x8C);
        for (int i = 0; i < fine.length / 4; i++) {
            float s = dir[2 * i], k = dir[2 * i + 1]; double a = (Math.toDegrees(Math.atan2(s, k)) - turn + 720) % 360; int[] sp = Look.spent; if (sp != null) { p.setShader(null); int z = sp[(int) Math.min(95, a / 3.75)]; p.setColor(z == 0 ? Metro.LINE : Figure.SPENT[z]); p.setAlpha(z == 0 ? 0x90 : 0xC8); }        // in the evening: what it went to
            if (a <= sweep) c.drawLine(cx + rad * s + fine[4 * i] * dp, cy - rad * k + fine[4 * i + 1] * dp, cx + rad * s + fine[4 * i + 2] * dp, cy - rad * k + fine[4 * i + 3] * dp, p); }
        p.setShader(null); p.setAlpha(255);
        return true;
    }
    private float[] dir = new float[2 * 6 * 96 + 2]; private void place(int i, float s, float k) { dir[2 * i] = s; dir[2 * i + 1] = k; }

    /** an event: dim once over, whole before; while it is on, what is gone of it goes out behind the mark at now */
    void event(Canvas c, Paint p, float width, long at, long end, long now, int col, float sweep) {
        if (end <= now) stretch(c, p, width, 0x5A, col, at, end, sweep); else if (at >= now) stretch(c, p, width, 0xFF, col, at, end, sweep);
        else { stretch(c, p, width, 0x2C, col, at, now, sweep); stretch(c, p, width, 0xFF, col, now, end, sweep); }
    }

    /** the end of an event as sure as it has been: five fine lines, each as long as it ran on in a fifth of all cases. over: minutes past the end, sorted */
    void fray(Canvas c, Paint p, long end, int[] over, int col, float sweep) {
        float was = rad; for (int i = 0; i < 5; i++) { int o = over[Math.min(over.length - 1, (int) ((i + 0.5f) * over.length / 5))]; if (o <= 0) continue; rad = was + new float[]{0, 1.5f, -1.5f, 0.8f, -0.8f}[i] * dp; stretch(c, p, 0.7f, 0xD0, col, end, end + o * 60000L, sweep); }
        rad = was;
    }

    /** a mark across it at a time */
    void mark(Canvas c, Paint p, long t, float half, int col, float width, float sweep) {
        float a = (t - from) * 360f / span; if (a < 0 || a > sweep) return; double q = Math.toRadians(a + turn); float s = (float) Math.sin(q), k = (float) Math.cos(q);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width * dp);
        p.setColor(col);
        c.drawLine(cx + (rad - half * dp) * s, cy - (rad - half * dp) * k, cx + (rad + half * dp) * s, cy - (rad + half * dp) * k, p);
    }

    /** the day at rest: what is over dim, its events thicker, a mark at now */
    void day(Canvas c, Paint p, List<HomeData.Item> events, long now, float sweep) {
        stretch(c, p, 1.8f, grain(c, p, now, sweep) ? 0x28 : 0x50, 0, from, now, sweep); stretch(c, p, 2, 0xFF, 0, now, from + span, sweep);
        for (HomeData.Item e : events) if (e.kind == HomeData.EVENT && !e.allDay) { long end = Math.max(e.end, e.at + 16 * 60000L); event(c, p, 6, e.at, end, now, e.due ? HomeData.RED : 0, sweep); }
        mark(c, p, now, 9.5f, Metro.TEXT, 2.4f, sweep);
    }

    /** the light on its way from now to the day's end; g: how far (DayThread.glow); alive: how bright */
    void light(Canvas c, Paint p, long now, float g, float alive) {
        float a0 = (now - from) * 360f / span, a = a0 + (360 - a0) * g, fade = alive * (float) Math.sin(Math.PI * Math.min(1, g * 1.15f + 0.02f));
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.6f * dp);
        for (int i = 0; i < 9; i++) {
            float at = a - i * 2.2f;
            if (at < a0) break;
            p.setColor(HomeTimeline.withA(0xFFFFFFFF, Math.round(210 * fade * (1 - i / 9f))));
            c.drawArc(r, at + turn - 90, 2.3f, false, p);
        }
    }
}

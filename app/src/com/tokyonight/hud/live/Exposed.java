package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.List;

/**
 * Double exposure (pref lkDouble): behind the lock today's way through the town over that of the same weekday a week ago, both faint, both in
 * one frame. Only on a day you have been out for a kilometre and a half or more; it stands in place of the ridgelines. Read from the position
 * log every ten minutes, on the phone. frame and length are pure (WatchworksTest).
 */
final class Exposed {
    private Exposed() { }
    static final double LEAST = 1500;

    /** metres along the fixes {time, lat, lon}; jumps under 60 m are the receiver's */
    static double length(List<double[]> f) { double s = 0; double[] was = null; for (double[] p : f) { if (was == null) { was = p; continue; } double d = Geotag.meters(was[1], was[2], p[1], p[2]); if (d < 60) continue; s += d; was = p; } return s; }

    /** both ways in one frame: x y ... each in 0..1 of the longer side, the shorter in the middle; null for one with nothing in it */
    static float[][] frame(List<double[]> a, List<double[]> b) {
        double la0 = 99, la1 = -99, lo0 = 999, lo1 = -999; for (List<double[]> l : java.util.Arrays.asList(a, b)) for (double[] p : l) { la0 = Math.min(la0, p[1]); la1 = Math.max(la1, p[1]); lo0 = Math.min(lo0, p[2]); lo1 = Math.max(lo1, p[2]); }
        double k = Math.cos(Math.toRadians((la0 + la1) / 2)), s = Math.max(1e-6, Math.max((lo1 - lo0) * k, la1 - la0)); float[][] r = new float[2][];
        for (int i = 0; i < 2; i++) { List<double[]> l = i == 0 ? a : b; if (l.size() < 2) continue; r[i] = new float[2 * l.size()]; for (int j = 0; j < l.size(); j++) { r[i][2 * j] = (float) (0.5 + (l.get(j)[2] - (lo0 + lo1) / 2) * k / s); r[i][2 * j + 1] = (float) (0.5 - (l.get(j)[1] - (la0 + la1) / 2) / s); } }
        return r;
    }

    private static volatile float[][] ways; private static volatile long at; private static volatile boolean busy;
    static boolean on(final Context c) {
        if (!Prefs.of(c).getBoolean("lkDouble", true)) return false;
        final long now = System.currentTimeMillis();
        if (now - at > 600000L && !busy) {
            busy = true; at = now;
            Bg.run(new Runnable() { public void run() { try {
                long day = Spend.dayStart(now), week = Spend.dayStart(day - 7 * 86400000L + 43200000L); ArrayList<double[]> a = until(Trace.fixes(c, day), Spend.dayStart(day + 26 * 3600000L)), b = until(Trace.fixes(c, week), Spend.dayStart(week + 26 * 3600000L));
                ways = length(a) < LEAST ? null : frame(a, b);
            } finally { busy = false; } } });
        }
        return ways != null;
    }
    private static ArrayList<double[]> until(ArrayList<double[]> L, long end) { ArrayList<double[]> R = new ArrayList<double[]>(); for (double[] p : L) if (p[0] < end) R.add(p); return R; }

    static void draw(Canvas c, int w, int h, int col) {
        float[][] f = ways; if (f == null) return;
        float s = w * 0.86f, x = (w - s) / 2, y = (h - s) / 2; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i >= 0; i--) {
            if (f[i] == null) continue;
            Path q = new Path(); for (int j = 0; j < f[i].length; j += 2) if (j == 0) q.moveTo(x + f[i][0] * s, y + f[i][1] * s); else q.lineTo(x + f[i][j] * s, y + f[i][j + 1] * s);
            p.setStrokeWidth(w / (i == 0 ? 320f : 480f)); p.setColor(HomeTimeline.withA(i == 0 ? col : HomeData.ORANGE, i == 0 ? 0x4C : 0x2E)); c.drawPath(q, p);
        }
    }
}

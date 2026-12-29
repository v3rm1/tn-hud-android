package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * The moon as a thin curve beside the lock's date, as in the window of a dress watch: only the edge of what is lit, the limb and the line
 * between day and night on it, tilted as it stands in your sky; dimmer while it is below the horizon. Pref lkMoon. edge and tilt are pure
 * (WatchworksTest).
 */
final class Moon {
    private Moon() { }

    /** the edge of the lit part, x y x y ... on a disc of radius one, the lit side to the right. lit: 0 new to 1 full */
    static float[] edge(double lit, int n) {
        float[] o = new float[4 * (n + 1)]; double k = 1 - 2 * lit;                             // the line's half width: 1 at new, -1 at full
        for (int i = 0; i <= n; i++) {
            double a = -Math.PI / 2 + Math.PI * i / n, b = Math.PI / 2 - Math.PI * i / n;
            o[2 * i] = (float) Math.cos(a); o[2 * i + 1] = (float) Math.sin(a);
            o[2 * (n + 1 + i)] = (float) (k * Math.cos(b)); o[2 * (n + 1 + i) + 1] = (float) Math.sin(b);
        }
        return o;
    }
    /** which way the lit side looks as you face the moon, degrees clockwise from the right; {altitude, azimuth} of both */
    static double tilt(double[] moon, double[] sun) {
        double m = Math.toRadians(moon[0]), s = Math.toRadians(sun[0]), d = Math.toRadians(sun[1] - moon[1]);
        return Math.toDegrees(Math.atan2(-(Math.cos(m) * Math.sin(s) - Math.sin(m) * Math.cos(s) * Math.cos(d)), Math.cos(s) * Math.sin(d)));
    }

    private static double[] now; private static long at;
    static void draw(Canvas c, Paint p, HudRenderer.Data d, float cx, float cy, float r, int col) {
        long t = System.currentTimeMillis();
        if (now == null || t - at > 600000L) {
            boolean here = d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon); double[] ph = Astro.moonPhase(t);
            if (here) { double[] m = Astro.pos(Astro.MOON, t, d.obsLat, d.obsLon), s = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon); now = new double[]{ph[0], tilt(m, s), m[0]}; }
            else now = new double[]{ph[0], ph[1] == 1 ? 0 : 180, 90};
            at = t;
        }
        if (now[0] < 0.004) return;                                                       // new: nothing to be seen
        float[] e = edge(now[0], 24); Path path = new Path(); for (int i = 0; i < e.length; i += 2) if (i == 0) path.moveTo(e[0] * r, e[1] * r); else path.lineTo(e[i] * r, e[i + 1] * r);
        path.close(); c.save(); c.translate(cx, cy); c.rotate((float) now[1]);
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(r * 0.13f); p.setColor(HomeTimeline.withA(col, now[2] < 0 ? 0x70 : 0xF0)); c.drawPath(path, p); p.setStyle(Paint.Style.FILL); c.restore();
    }
}

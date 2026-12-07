package com.tokyonight.hud.live;

import java.util.ArrayList;

/**
 * Sun and moon lines (AlignAct): where the Sun and the Moon rise and set from a spot on a day, and the days they rise
 * or set right behind a target (a peak, a tower, any place) seen from there.
 *
 *   rise, set  the body's centre crossing -0.833 degrees (refraction and its half-width), the Moon's parallax included
 *              (Astro.pos), found every 5 minutes and refined.
 *   line-ups   over the next year, each day the body crosses the target's angular height (from the terrain's skyline
 *              when the spot is where you are, else the horizon) going up or down; a line-up when its azimuth is then
 *              within TOL of the target's. The Moon's are kept when it is 85 % lit or more ("full moon behind ...").
 */
final class Align {
    private Align() { }
    static final double H0 = -0.833, TOL = 0.6;
    static final long STEP = 300000L;

    /** {rise ms, rise az, set ms, set az} of a body on the local day starting at day0 (0 and NaN where it doesn't) */
    static double[] riseSet(int body, long day0, double lat, double lon) {
        long r = Astro.crossing(body, day0, day0 + 86400000L, lat, lon, H0, true, STEP);
        long s = Astro.crossing(body, day0, day0 + 86400000L, lat, lon, H0, false, STEP);
        return new double[]{r, r == 0 ? Double.NaN : Astro.pos(body, r, lat, lon)[1], s, s == 0 ? Double.NaN : Astro.pos(body, s, lat, lon)[1]};
    }

    /** -180..180 degrees between two azimuths */
    static double off(double a, double b) { return (a - b + 540) % 360 - 180; }

    /** line-ups over [from, from + days): {ms, rising 1/0, degrees off, lit fraction}; the Moon's only when 85 % lit */
    static ArrayList<double[]> lineUps(int body, double lat, double lon, double az, double ang, long day0, int days) {
        ArrayList<double[]> out = new ArrayList<double[]>();
        double h = Math.max(H0, ang);
        for (int d = 0; d < days; d++) {
            long t0 = day0 + d * 86400000L;
            for (int rising = 1; rising >= 0; rising--) {
                long t = Astro.crossing(body, t0, t0 + 86400000L, lat, lon, h, rising == 1, STEP);
                if (t == 0) continue;
                double o = off(Astro.pos(body, t, lat, lon)[1], az);
                if (Math.abs(o) > TOL) continue;
                double lit = body == Astro.MOON ? Astro.moonPhase(t)[0] : 1;
                if (body == Astro.MOON && lit < 0.85) continue;
                out.add(new double[]{t, rising, o, lit});
            }
        }
        return out;
    }
}

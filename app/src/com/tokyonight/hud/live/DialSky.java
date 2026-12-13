package com.tokyonight.hud.live;

import java.util.Locale;

/**
 * WORLD ring 24-hour sky scrub: given HudRenderer.Data and a target epoch time t (within the next 24 hours),
 * computes the sun's altitude, rising/setting side, sky phase, SkyTint colour preview, forecast temperature/rain,
 * and whether an ISS or Tiangong visible pass falls near t. Pure arithmetic, unit-tested in HouseTest.
 */
final class DialSky {
    private DialSky() { }

    static final class Snap {
        long at;
        double sunAlt;
        boolean rising;
        int tint;
        float temp = Float.NaN;
        int pop = -1;
        String phase = "";
        String pass = "";

        String headline() {
            return Day.hm(at) + " \u00b7 " + phase;
        }

        String detail() {
            if (!pass.isEmpty()) return pass;
            StringBuilder b = new StringBuilder();
            b.append("SUN ").append(Math.round(sunAlt)).append('\u00b0');
            if (!Float.isNaN(temp)) b.append(" \u00b7 ").append(Math.round(temp)).append('\u00b0');
            if (pop >= 0) b.append(" \u00b7 ").append(pop).append('%');
            return b.toString();
        }
    }

    static String phaseOf(double alt, boolean rising) {
        if (alt < -18) return "NIGHT";
        if (alt < -6) return rising ? "DAWN" : "DUSK";
        if (alt < 0) return "BLUE HR";
        if (alt < 6) return "GOLDEN";
        return "DAY";
    }

    static Snap at(HudRenderer.Data d, long t) {
        Snap s = new Snap();
        s.at = t;
        double alt = Double.NaN;
        boolean rising = true;
        if (d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon)) {
            try {
                alt = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon)[0];
                double later = Astro.pos(Astro.SUN, t + 600000L, d.obsLat, d.obsLon)[0];
                rising = later > alt;
            } catch (Throwable ignored) { }
        }
        s.sunAlt = Double.isNaN(alt) ? 0 : alt;
        s.rising = rising;
        s.phase = phaseOf(s.sunAlt, rising);
        double cloud = d == null ? Double.NaN : d.cloud;
        int hi = HomeOne.hourAt(d, t);
        if (hi >= 0 && d != null) {
            s.temp = d.hrTemp[hi];
            s.pop = HomeOne.popAt(d, t);
            if (s.pop >= 60) cloud = Math.max(Double.isNaN(cloud) ? 0 : cloud, 85);
        }
        s.tint = SkyTint.colour(s.sunAlt, rising, cloud);
        if (d != null && d.pass != null) {
            for (int i = 0; i < d.pass.length && i < 2; i++) {
                Sat.Pass ps = d.pass[i];
                if (ps == null || ps.visStart <= 0) continue;
                long mid = ps.peak > 0 ? ps.peak : ps.visStart;
                if (Math.abs(mid - t) <= 20 * 60000L) {
                    s.pass = (i == 0 ? "ISS" : "TIANGONG") + " " + Math.round(ps.maxEl) + "\u00b0 AT " + Day.hm(ps.visStart);
                    break;
                }
            }
        }
        return s;
    }

    /** target epoch time for an angle (degrees clockwise from 12 o'clock) over the next 24h starting at now */
    static long timeForAngle(long now, float deg) {
        long q = Math.round(deg / 360.0 * 96.0) * 15 * 60000L;
        return now + Math.max(0L, Math.min(86400000L - 900000L, q));
    }
}

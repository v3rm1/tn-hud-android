package com.tokyonight.hud.live;

import java.util.Calendar;

/**
 * What to wear (pref lkWear): from the hourly forecast over the rest of your day (until 21:00, or the end of today's last
 * calendar event if later): the coldest it gets, with the wind's chill, picks the layer; a 50 % chance of rain or more
 * adds an umbrella and from when. On the lock screen from 05:00 to 12:00, in the weather line; Ask knows it too.
 */
final class Wear {
    private Wear() { }

    /** "jacket · umbrella after 16", or null without a forecast */
    static String line(HudRenderer.Data d) {
        if (d == null || Float.isNaN(d.wxTemp)) return null;
        long now = System.currentTimeMillis();
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 21); k.set(Calendar.MINUTE, 0);
        long until = k.getTimeInMillis();
        Calendar mid = Calendar.getInstance(); mid.set(Calendar.HOUR_OF_DAY, 23); mid.set(Calendar.MINUTE, 59);
        for (int e = 0; e < d.calN; e++) if (d.calT[e] != null && !d.calAll[e] && d.calE[e] > until && d.calE[e] <= mid.getTimeInMillis()) until = d.calE[e];
        float lo = d.wxTemp; long rainFrom = 0;
        if (d.hrT != null && d.hrTemp != null)
            for (int i = 0; i < d.hrT.length && i < d.hrTemp.length; i++) {
                if (d.hrT[i] + 3600000L < now || d.hrT[i] > until) continue;
                if (!Float.isNaN(d.hrTemp[i])) lo = Math.min(lo, d.hrTemp[i]);
                if (rainFrom == 0 && d.hrPop != null && i < d.hrPop.length && d.hrPop[i] >= 50) rainFrom = Math.max(now, d.hrT[i]);
            }
        return pick(lo, Float.isNaN(d.wxWind) ? 0 : d.wxWind * 3.6f, rainFrom, now);   // the forecast gives m/s
    }

    /** the layer for the coldest temperature (°C) and the wind (km/h); rainFrom 0 when dry */
    static String pick(float lo, float windKmh, long rainFrom, long now) {
        float feel = lo;
        if (lo <= 10 && windKmh > 5) feel = (float) (13.12 + 0.6215 * lo - 11.37 * Math.pow(windKmh, 0.16) + 0.3965 * lo * Math.pow(windKmh, 0.16));   // wind chill
        String layer = feel <= -5 ? "warm coat, hat, gloves" : feel <= 2 ? "winter coat, gloves" : feel <= 8 ? "coat" : feel <= 14 ? "jacket"
                : feel <= 19 ? "light jacket" : feel <= 24 ? "long sleeves" : "t-shirt";
        if (rainFrom > 0) {
            if (rainFrom - now < 3600000L) return layer + " · umbrella";
            Calendar r = Calendar.getInstance(); r.setTimeInMillis(rainFrom);
            return layer + " · umbrella after " + r.get(Calendar.HOUR_OF_DAY);
        }
        return layer;
    }

    static boolean morning() { int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); return h >= 5 && h < 12; }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;

/**
 * The season and the morning's air, from Open-Meteo (one request every 3 hours: two days hourly, 16 days daily):
 *
 *   daylight    today's day length against yesterday's (sunrise and sunset at -0.833 degrees, worked out on the
 *               phone) and the days to the next solstice
 *   frost/snow  the next night at or below 0 degrees and the next day with snow, within 16 days
 *   fog sea     a valley fog with clear air above: from 4 to 11 in the morning, fog or near-saturated low air in the
 *               valley (visibility under 1.5 km, or humidity 97 % with low cloud) under an inversion (a pressure level
 *               above warmer than the one below it), wind under 15 km/h. Its top is the height of that warmer level;
 *               the tallest visible peak within 15 km that rises above it is where to go
 */
final class Season {
    static volatile long at;
    static volatile long fogAt, frostAt, snowAt; static volatile float fogTop = Float.NaN, frostT; static volatile String fogPeak; static volatile float fogPeakEle;

    static void tick(final Context c) {
        final android.location.Location f = Places.fix;
        if (f == null || System.currentTimeMillis() - at < 3 * 3600000L) return;
        if (!c.getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("seOn", true)) return;
        at = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try {
                org.json.JSONObject d = new org.json.JSONObject(Sky.get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&hourly=temperature_2m,relative_humidity_2m,visibility,wind_speed_10m,cloud_cover_low,temperature_975hPa,temperature_950hPa,temperature_925hPa,"
                        + "geopotential_height_975hPa,geopotential_height_950hPa,geopotential_height_925hPa&daily=temperature_2m_min,snowfall_sum&forecast_days=16&timezone=auto&timeformat=unixtime",
                        f.getLatitude(), f.getLongitude())));
                fog(c, d.getJSONObject("hourly"));
                org.json.JSONObject dy = d.getJSONObject("daily");
                org.json.JSONArray t = dy.getJSONArray("time"), tmin = dy.getJSONArray("temperature_2m_min"), sn = dy.getJSONArray("snowfall_sum");
                long fr = 0, sw = 0; float ft = 0;
                for (int i = 1; i < t.length(); i++) {                  // from tomorrow
                    if (fr == 0 && !tmin.isNull(i) && tmin.getDouble(i) <= 0) { fr = t.getLong(i) * 1000; ft = (float) tmin.getDouble(i); }
                    if (sw == 0 && !sn.isNull(i) && sn.getDouble(i) >= 0.5) sw = t.getLong(i) * 1000;
                }
                frostAt = fr; frostT = ft; snowAt = sw;
            } catch (Throwable ignored) { at = System.currentTimeMillis() - 2 * 3600000L; }   // retry in an hour
        } }).start();
    }

    static void fog(Context c, org.json.JSONObject h) throws Exception {
        org.json.JSONArray time = h.getJSONArray("time");
        long now = System.currentTimeMillis(), found = 0; float top = Float.NaN;
        String[] lv = {"975", "950", "925"};
        for (int i = 0; i < time.length(); i++) {
            long t = time.getLong(i) * 1000;
            if (t < now - 3600000L || t > now + 30 * 3600000L) continue;
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
            int hr = k.get(Calendar.HOUR_OF_DAY);
            if (hr < 4 || hr > 11) continue;
            double vis = h.getJSONArray("visibility").optDouble(i, 99999), rh = h.getJSONArray("relative_humidity_2m").optDouble(i, 0),
                    low = h.getJSONArray("cloud_cover_low").optDouble(i, 0), wind = h.getJSONArray("wind_speed_10m").optDouble(i, 99);
            boolean foggy = vis < 1500 || (rh >= 97 && low >= 70);
            if (!foggy || wind >= 15) continue;
            double below = h.getJSONArray("temperature_2m").optDouble(i, Double.NaN);
            for (String l : lv) {
                double tl = h.getJSONArray("temperature_" + l + "hPa").optDouble(i, Double.NaN), z = h.getJSONArray("geopotential_height_" + l + "hPa").optDouble(i, Double.NaN);
                if (Double.isNaN(tl) || Double.isNaN(below)) break;
                if (tl > below + 0.3) { top = (float) z; break; }          // warmer above: the fog's lid
                below = tl;
            }
            if (!Float.isNaN(top)) { found = t; break; }
        }
        fogAt = found; fogTop = top; fogPeak = null;
        if (found == 0) return;
        java.util.ArrayList<Terrain.Peak> P = Terrain.peaks;
        if (P != null) { float best = 0; for (Terrain.Peak p : P) if (p.dist < 15000 && p.ele > top + 40 && p.ele > best) { best = p.ele; fogPeak = p.name; fogPeakEle = p.ele; } }
    }

    /** "FOG SEA 07:00 · GO UP KÖNIGSTUHL (567 M)" or null */
    static String fogLine() {
        long a = fogAt;
        if (a == 0 || a < System.currentTimeMillis() - 2 * 3600000L) return null;
        String hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(a));
        return "FOG SEA " + hm + (fogPeak != null ? " · GO UP " + fogPeak.toUpperCase(Locale.getDefault()) + String.format(Locale.US, " (%d M)", Math.round(fogPeakEle)) : String.format(Locale.US, " · CLEAR ABOVE %d M", Math.round(fogTop)));
    }

    // ================================================================ day length
    static volatile long lenFor; static volatile long[] len;

    /** {today's day length ms, the change since yesterday ms, days to the next solstice} */
    static long[] daylight(double lat, double lon) {
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long d0 = k.getTimeInMillis();
        if (lenFor == d0 && len != null) return len;
        long a = dayLen(d0, lat, lon), b = dayLen(d0 - 86400000L, lat, lon);
        int doy = k.get(Calendar.DAY_OF_YEAR), y = k.get(Calendar.YEAR);
        Calendar s = Calendar.getInstance(); s.clear(); s.set(y, Calendar.JUNE, 21); int jun = s.get(Calendar.DAY_OF_YEAR); s.set(y, Calendar.DECEMBER, 21); int dec = s.get(Calendar.DAY_OF_YEAR);
        int to = doy <= jun ? jun - doy : doy <= dec ? dec - doy : 365 - doy + 172;
        len = new long[]{a, a - b, to}; lenFor = d0;
        return len;
    }

    static long dayLen(long d0, double lat, double lon) {
        long up = 0;
        for (long t = d0; t < d0 + 86400000L; t += 60000L) if (Astro.pos(Astro.SUN, t, lat, lon)[0] > -0.833) up += 60000L;
        return up;
    }

    /** "+2:14 MIN" (minutes:seconds of change) */
    static String change(long ms) {
        long s = Math.abs(ms) / 1000;
        return (ms >= 0 ? "+" : "−") + s / 60 + ":" + String.format(Locale.US, "%02d", s % 60);
    }
}

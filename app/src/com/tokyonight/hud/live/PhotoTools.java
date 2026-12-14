package com.tokyonight.hud.live;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/**
 * Fujifilm X-T50 (40.2 MP X-Trans V APS-C: 1.5x crop, 3.04 um pixel pitch, CoC 0.019 mm)
 * & general photography calculators + Open-Meteo Golden/Blue Hour & cloud-layer light forecast.
 */
final class PhotoTools {
    private PhotoTools() { }

    static final double XT50_COC_MM = 0.019;
    static final double XT50_PITCH_UM = 3.04;

    /** dof <mm> <f/> [distM] -> APS-C hyperfocal, near/far sharp zone, diffraction onset */
    static String dof(String arg) {
        if (arg == null || arg.trim().isEmpty()) return "Usage: dof <mm> <f/> [dist_m]   (e.g. dof 23 8  or  dof 35 2 3)";
        String[] p = arg.trim().replace("mm", "").replace("f/", "").replace("f", "").split("\\s+");
        if (p.length < 2) return "Usage: dof <mm> <f/> [dist_m]";
        try {
            double fl = Double.parseDouble(p[0]);
            double ap = Double.parseDouble(p[1]);
            double distM = p.length >= 3 ? Double.parseDouble(p[2]) : -1;
            if (fl <= 0 || ap <= 0) return "Focal length and aperture must be > 0.";
            double hMm = (fl * fl) / (ap * XT50_COC_MM) + fl;
            double hM = hMm / 1000.0;
            StringBuilder b = new StringBuilder();
            b.append(String.format(Locale.US, "X-T50 DOF \u00b7 %.0fmm (%.0fmm eq) @ f/%.1f\n", fl, fl * 1.5, ap));
            b.append(String.format(Locale.US, "HYPERFOCAL  %.2f m  (sharp %.2f m \u2192 \u221e)", hM, hM / 2.0));
            if (distM > 0) {
                double sMm = distM * 1000.0;
                double nearM = (hMm * sMm) / (hMm + (sMm - fl)) / 1000.0;
                double farDen = hMm - (sMm - fl);
                String farStr = farDen <= 0 ? "\u221e" : String.format(Locale.US, "%.2f m", (hMm * sMm) / farDen / 1000.0);
                b.append(String.format(Locale.US, "\nAT %.2f m   %.2f m \u2192 %s", distM, Math.max(0.05, nearM), farStr));
            }
            if (ap > 8.0) b.append("\nNOTE  40 MP diffraction softening begins past f/8.");
            return b.toString();
        } catch (NumberFormatException e) {
            return "Usage: dof <mm> <f/> [dist_m]";
        }
    }

    /** parses "1/125", "0.5", "2s" to seconds, or -1 on error (pure Java, testable) */
    static double parseShutterSec(String s) {
        if (s == null) return -1;
        String t = s.trim().toLowerCase(Locale.ROOT).replace("s", "");
        try {
            if (t.contains("/")) {
                String[] f = t.split("/", 2);
                double num = Double.parseDouble(f[0]), den = Double.parseDouble(f[1]);
                return den > 0 ? num / den : -1;
            }
            return Double.parseDouble(t);
        } catch (NumberFormatException e) { return -1; }
    }

    static String fmtDuration(double sec) {
        if (sec < 1.0) return String.format(Locale.US, "1/%.0f s (%.3fs)", 1.0 / Math.max(1e-6, sec), sec);
        if (sec < 60.0) return String.format(Locale.US, "%.1f s", sec);
        long s = Math.round(sec);
        return String.format(Locale.US, "%dm %02ds", s / 60, s % 60);
    }

    /** nd <shutter> <stops> -> long-exposure calculation; also offers haptic Bulb timer when >= 3s */
    static String nd(Context c, String arg) {
        if (arg == null || arg.trim().isEmpty()) return "Usage: nd <shutter> <stops>   (e.g. nd 1/125 10)";
        String[] p = arg.trim().split("\\s+");
        if (p.length < 2) return "Usage: nd <shutter> <stops>";
        double base = parseShutterSec(p[0]);
        double stops;
        try { stops = Double.parseDouble(p[1].replace("nd", "").replace("ND", "")); } catch (NumberFormatException e) { return "Invalid stops."; }
        if (base <= 0 || stops < 0 || stops > 20) return "Usage: nd 1/125 10";
        final double outSec = base * Math.pow(2.0, stops);
        if (c != null && outSec >= 3.0) {
            final long ms = Math.round(outSec * 1000.0);
            new Glass(c, true, null).message("ND " + Math.round(stops) + "-stop",
                    "Base " + p[0] + " \u00b7 ND" + (int) Math.pow(2, stops) + "\nExposure: " + fmtDuration(outSec),
                    new String[]{"Start haptic bulb timer", "Close"}, new Glass.Pick() {
                public void on(int w) { if (w == 0) startBulbTimer(c, ms); }
            }).show();
        }
        return String.format(Locale.US, "ND %.0f-STOP (ND%d)  %s \u2192 %s", stops, (int) Math.round(Math.pow(2, stops)), p[0], fmtDuration(outSec));
    }

    static void startBulbTimer(Context c0, final long totalMs) {
        final Context c = c0.getApplicationContext();
        final Handler h = new Handler(Looper.getMainLooper());
        Metro.toast(c, "Bulb timer started (" + fmtDuration(totalMs / 1000.0) + ")");
        buzz(c, 40);
        for (int s = 3; s >= 1; s--) {
            long at = totalMs - s * 1000L;
            if (at > 500) h.postDelayed(new Runnable() { public void run() { buzz(c, 35); } }, at);
        }
        h.postDelayed(new Runnable() { public void run() {
            buzz(c, 220);
            Metro.toast(c, "Bulb exposure done \u2014 close shutter!");
        } }, totalMs);
    }

    private static void buzz(Context c, long ms) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            else v.vibrate(ms);
        } catch (Throwable ignored) { }
    }

    /** npf <mm> <f/> -> exact X-T50 40.2 MP NPF rule max star-pinpoint shutter */
    static String npf(String arg) {
        if (arg == null || arg.trim().isEmpty()) return "Usage: npf <mm> <f/>   (e.g. npf 16 1.4)";
        String[] p = arg.trim().replace("mm", "").replace("f/", "").replace("f", "").split("\\s+");
        if (p.length < 2) return "Usage: npf <mm> <f/>";
        try {
            double fl = Double.parseDouble(p[0]), ap = Double.parseDouble(p[1]);
            if (fl <= 0 || ap <= 0) return "Focal length and aperture must be > 0.";
            double npfSec = (35.0 * ap + 30.0 * XT50_PITCH_UM) / fl;
            double rule500 = 500.0 / (fl * 1.5);
            return String.format(Locale.US, "X-T50 40MP NPF \u00b7 %.0fmm f/%.1f\nPINPOINT  %.1f s  (pitch 3.04 \u00b5m)\n500-RULE  %.1f s  (noticeable trailing on 40MP)", fl, ap, npfSec, rule500);
        } catch (NumberFormatException e) { return "Usage: npf <mm> <f/>"; }
    }

    /** tl <fps> <clipSec> <intervalSec> -> timelapse shot count, shoot time, X-T50 storage */
    static String timelapse(String arg) {
        if (arg == null || arg.trim().isEmpty()) return "Usage: tl <fps> <clip_s> <interval_s>   (e.g. tl 24 15 4)";
        String[] p = arg.trim().replace("fps", "").replace("s", "").split("\\s+");
        if (p.length < 3) return "Usage: tl <fps> <clip_s> <interval_s>";
        try {
            double fps = Double.parseDouble(p[0]), clip = Double.parseDouble(p[1]), iv = Double.parseDouble(p[2]);
            if (fps <= 0 || clip <= 0 || iv <= 0) return "All values must be > 0.";
            int frames = (int) Math.ceil(fps * clip);
            double shootSec = frames * iv;
            double gb = frames * 45.0 / 1024.0;
            return String.format(Locale.US, "TIMELAPSE  %d frames (%.0f fps \u00b7 %.0fs clip)\nSHOOT TIME %s  (every %.1fs)\nX-T50 RAW  ~%.1f GB", frames, fps, clip, fmtDuration(shootSec), iv, gb);
        } catch (NumberFormatException e) { return "Usage: tl <fps> <clip_s> <interval_s>"; }
    }

    /** sunpath [HH:MM] -> solar azimuth, elevation, shadow-length multiplier at current lat/lon */
    static String sunpath(Context c, String arg) {
        double lat = 49.4875, lon = 8.4660;
        HudRenderer.Data d = HudBus.data;
        if (d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon) && (d.obsLat != 0 || d.obsLon != 0)) { lat = d.obsLat; lon = d.obsLon; }
        Calendar cal = Calendar.getInstance();
        String a = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        if (a.startsWith("tomorrow")) { cal.add(Calendar.DAY_OF_YEAR, 1); a = a.replace("tomorrow", "").trim(); }
        if (!a.isEmpty() && a.contains(":")) {
            String[] hm = a.split(":", 2);
            try {
                cal.set(Calendar.HOUR_OF_DAY, Integer.parseInt(hm[0].trim()));
                cal.set(Calendar.MINUTE, Integer.parseInt(hm[1].trim()));
            } catch (NumberFormatException ignored) { }
        }
        double[] ae = solarAzEl(cal.getTimeInMillis(), lat, lon);
        String dir = compass8(ae[0]);
        String shadow = ae[1] <= 0.5 ? "BELOW HORIZON" : String.format(Locale.US, "%.2f\u00d7 object height", 1.0 / Math.tan(Math.toRadians(ae[1])));
        return String.format(Locale.US, "SUNPATH  %s\nAZIMUTH  %.0f\u00b0 (%s)  \u00b7  ELEV %.1f\u00b0\nSHADOW   %s", Day.hm(cal.getTimeInMillis()), ae[0], dir, ae[1], shadow);
    }

    /** NOAA-approximation solar {azimuthDeg, elevationDeg} (pure Java, testable) */
    static double[] solarAzEl(long utcMs, double latDeg, double lonDeg) {
        double jd = utcMs / 86400000.0 + 2440587.5;
        double n = jd - 2451545.0;
        double L = (280.460 + 0.9856474 * n) % 360.0; if (L < 0) L += 360.0;
        double g = Math.toRadians((357.528 + 0.9856003 * n) % 360.0);
        double lam = Math.toRadians(L + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g));
        double eps = Math.toRadians(23.439 - 0.0000004 * n);
        double dec = Math.asin(Math.sin(eps) * Math.sin(lam));
        double ra = Math.toDegrees(Math.atan2(Math.cos(eps) * Math.sin(lam), Math.cos(lam)));
        double gmst = (280.46061837 + 360.98564736629 * n) % 360.0; if (gmst < 0) gmst += 360.0;
        double ha = Math.toRadians(((gmst + lonDeg - ra + 540.0) % 360.0) - 180.0);
        double lat = Math.toRadians(latDeg);
        double sinEl = Math.sin(lat) * Math.sin(dec) + Math.cos(lat) * Math.cos(dec) * Math.cos(ha);
        double el = Math.asin(Math.max(-1.0, Math.min(1.0, sinEl)));
        double cosAz = (Math.sin(dec) - Math.sin(el) * Math.sin(lat)) / Math.max(1e-9, Math.cos(el) * Math.cos(lat));
        double az = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cosAz))));
        if (Math.sin(ha) > 0) az = 360.0 - az;
        return new double[]{az, Math.toDegrees(el)};
    }

    static String compass8(double deg) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return d[(int) Math.round(((deg % 360.0 + 360.0) % 360.0) / 45.0) % 8];
    }

    /** sunset colour quality verdict from low/mid/high cloud layer % (pure Java, testable) */
    static String sunsetVerdict(int low, int mid, int high) {
        if (low >= 75) return "OVERCAST (low cloud blocks sun)";
        if (low <= 30 && (mid >= 25 || high >= 30)) return "FIERY (clean horizon + high canvas)";
        if (low <= 45 && mid + high >= 20) return "GOOD (partial colour)";
        return "CLEAR / FLAT (crisp blue hour)";
    }

    /** blocking Open-Meteo Golden/Blue Hour + cloud-layer forecast for X-T50 shooting */
    static String lightForecast() {
        double lat = 49.4875, lon = 8.4660;
        HudRenderer.Data d = HudBus.data;
        if (d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon) && (d.obsLat != 0 || d.obsLon != 0)) { lat = d.obsLat; lon = d.obsLon; }
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&hourly=cloud_cover_low,cloud_cover_mid,cloud_cover_high&daily=sunrise,sunset&timezone=auto&forecast_days=1",
                lat, lon);
        String raw = DbRail.httpGet(url);
        if (raw == null) return "Open-Meteo unreachable (offline or timeout).";
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject daily = root.getJSONObject("daily");
            String sr = daily.getJSONArray("sunrise").getString(0);
            String ss = daily.getJSONArray("sunset").getString(0);
            String ssHm = DbRail.hhmm(ss);
            int ssHour = 17;
            try { ssHour = Integer.parseInt(ssHm.substring(0, 2)); } catch (Throwable ignored) { }
            JSONObject hr = root.getJSONObject("hourly");
            JSONArray cl = hr.getJSONArray("cloud_cover_low"), cm = hr.getJSONArray("cloud_cover_mid"), ch = hr.getJSONArray("cloud_cover_high");
            int idx = Math.max(0, Math.min(cl.length() - 1, ssHour));
            int low = cl.optInt(idx, 0), mid = cm.optInt(idx, 0), high = ch.optInt(idx, 0);
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, ssHour);
            try { cal.set(Calendar.MINUTE, Integer.parseInt(ssHm.substring(3, 5))); } catch (Throwable ignored) { }
            long ssMs = cal.getTimeInMillis();
            double[] ae = solarAzEl(ssMs, lat, lon);
            return String.format(Locale.US,
                    "LIGHT FORECAST \u00b7 SUNRISE %s \u00b7 SUNSET %s (%.0f\u00b0 %s)\nGOLDEN %s\u2013%s  \u00b7  BLUE %s\u2013%s\nCLOUDS L %d%% \u00b7 M %d%% \u00b7 H %d%%\nSKY    %s",
                    DbRail.hhmm(sr), ssHm, ae[0], compass8(ae[0]),
                    Day.hm(ssMs - 50 * 60000L), ssHm, ssHm, Day.hm(ssMs + 35 * 60000L),
                    low, mid, high, sunsetVerdict(low, mid, high));
        } catch (Throwable t) {
            return "Light forecast parse error.";
        }
    }
}

package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Paths and climbing, on the phone only (pref trOn):
 *
 *   climbing   the barometer (pressure altitude, smoothed) counts metres gained all day, but only while you move (steps
 *              or a moving transport mode), so the weather's pressure drift doesn't add up; 3 m hysteresis. Per day in
 *              pref trElev ("dayKey:metres,..."), the last 60 days; Health Connect's elevation gained (Samsung Health) is
 *              used for a day when it is higher
 *   paths      walking, running and cycling (step cadence, or the transport mode) start a GPS track, 4 s / 4 m; it stops
 *              after four still minutes and is kept when it is 300 m and 5 minutes or more: files/tracks/<start>.trk,
 *              "time lat lon altitude" per point, the last 90 days. GPS is the costliest thing the phone does, so a path
 *              doesn't start while the phone is on Wi-Fi (indoors: pacing the flat or an office isn't a walk, and the
 *              GPS can't see the sky there; walking out drops the Wi-Fi within a minute), and one without a usable fix
 *              after 2 minutes stops and waits 10 before trying again (noFixUntil). A path under way that gets no new
 *              point for 3 minutes of walking (gone indoors) rests the GPS and tries again every 5 minutes off Wi-Fi;
 *              it stays one path. A trail started by hand never rests
 *
 * TracksAct draws the week's paths over each other (a heat map of where you go) with the climbing per day.
 */
final class Tracker {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("trOn", true); }

    // ================================================================ climbing: the barometer
    static volatile float alt = Float.NaN, ref = Float.NaN, gainToday; static volatile int gainDay;
    static SensorEventListener baro;

    static void start(final Context c) {
        if (baro != null || !on(c)) return;
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_PRESSURE);
        if (s == null) return;
        final Context app = c.getApplicationContext();
        int today = Moments.dayKey(Calendar.getInstance());
        gainDay = today; gainToday = logged(app, today);
        baro = new SensorEventListener() {
            public void onSensorChanged(SensorEvent e) { pressure(app, SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0])); }
            public void onAccuracyChanged(Sensor x, int a) { }
        };
        try { sm.registerListener(baro, s, 1000000, 30000000); } catch (Throwable t) { sm.registerListener(baro, s, SensorManager.SENSOR_DELAY_NORMAL); }   // 1 Hz, batched 30 s
    }

    static long savedAt;

    static synchronized void pressure(Context c, float a) {
        alt = Float.isNaN(alt) ? a : alt + 0.15f * (a - alt);         // about 7 s of smoothing at 1 Hz
        int day = Moments.dayKey(Calendar.getInstance());
        if (day != gainDay) { log(c, gainDay, gainToday); gainDay = day; gainToday = 0; }
        boolean moving = Situ.cadence() >= 20 || Habits.mode() != Habits.M_STILL || rec != null;
        if (Float.isNaN(ref) || !moving || AutoFlight.st.up) { ref = alt; return; }   // still, or a plane's cabin: the reference follows
        if (alt - ref >= 3) { gainToday += alt - ref; if (rec != null) recGain += alt - ref; ref = alt; }
        else if (alt < ref - 3) ref = alt;
        if (System.currentTimeMillis() - savedAt > 5 * 60000L) { savedAt = System.currentTimeMillis(); log(c, day, gainToday); }
    }

    static void log(Context c, int day, float m) {
        SharedPreferences p = sp(c);
        StringBuilder b = new StringBuilder(day + ":" + Math.round(m));
        int n = 1;
        for (String e : p.getString("trElev", "").split(",")) if (!e.isEmpty() && !e.startsWith(day + ":") && n++ < 60) b.append(',').append(e);
        p.edit().putString("trElev", b.toString()).apply();
    }

    /** metres climbed on day (dayKey): TN-HUD's barometer count, or Health Connect's when higher */
    static float logged(Context c, int day) {
        float v = 0;
        for (String e : sp(c).getString("trElev", "").split(",")) if (e.startsWith(day + ":")) try { v = Float.parseFloat(e.substring(e.indexOf(':') + 1)); } catch (NumberFormatException ignored) { }
        float hc = sp(c).getFloat("trHcElev_" + day, 0);
        if (day == gainDay) v = Math.max(v, gainToday);
        return Math.max(v, hc);
    }

    // ================================================================ paths: GPS while walking, running, cycling
    static volatile ArrayList<double[]> rec;                     // {time, lat, lon, alt}
    static volatile long recStart, stillSince; static volatile float recGain;
    static volatile boolean manual;                               // started from the trail tile: only the tile ends it

    static void startManual(Context c) { manual = true; if (rec == null) begin(c); else gpsOn(c); }
    static void stopManual(Context c) { manual = false; if (rec != null) end(c); }

    static android.location.LocationListener gps;
    static volatile long pointAt, restAt;                          // the last sign that the GPS is worth running; when it was rested
    static final long LOST = 3 * 60000L, REST = 5 * 60000L;

    /** whether an automatic path's GPS should run: off after LOST without a new point, on again after REST off Wi-Fi */
    static boolean wantGps(boolean running, long now, long pointAt, long restAt, boolean onWifi) {
        return running ? now - pointAt < LOST : now - restAt >= REST && !onWifi;
    }

    static volatile long noFixUntil;                               // no usable fix last time: no automatic path until then

    /** on Wi-Fi (any Wi-Fi network up, a VPN over it too): indoors or beside a building */
    static boolean onWifi(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** every minute (ShadeService; h: its handler, for the look when you set off) and when the phone starts moving: start a path when you set off, end it after four still minutes */
    static void tick(final Context c, android.os.Handler h) {
        if (!on(c)) { disarm(c); if (rec != null) end(c); return; }
        start(c);
        if (h != null) arm(c.getApplicationContext(), h);
        boolean active = active();
        long now = System.currentTimeMillis();
        if (active) stillSince = 0; else if (stillSince == 0) stillSince = now;
        if (manual) { if (rec == null) begin(c); else if (gps == null) gpsOn(c); return; }   // a trail started by hand runs until the tile ends it
        if (rec != null && rec.isEmpty() && now - recStart > 2 * 60000L) { end(c); noFixUntil = now + 10 * 60000L; return; }   // no sky
        if (rec == null && active && now > noFixUntil && !onWifi(c)) begin(c);
        else if (rec != null && !active && now - stillSince > 4 * 60000L) end(c);
        else if (rec != null) rest(c, active, now);
    }

    // ---- setting off: the phone's motion sensor wakes it (TYPE_SIGNIFICANT_MOTION, once each time it is armed), so a path need not wait
    //      for the next minute, which with the screen off may come late
    private static android.hardware.TriggerEventListener off; private static volatile boolean armed;
    private static int looks; private static long lookAt;          // looks one soon after another; the last one (elapsed ms)
    static final int LOOK = 17000;                                 // ms from the first movement until the steps tell walking from picking the phone up

    /** each look keeps the phone awake: three one after another (still on the Wi-Fi of where you left, or in a car), then none for ten minutes (pure) */
    static boolean mayLook(int looks, long since) { return looks < 3 || since >= 10 * 60000L; }
    /** the count with one more look, this long after the last (pure) */
    static int count(int looks, long since) { return since < 3 * 60000L ? looks + 1 : 1; }

    private static synchronized void arm(final Context c, final android.os.Handler h) {
        if (armed || rec != null || !mayLook(looks, android.os.SystemClock.elapsedRealtime() - lookAt)) return;
        final SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION);
        if (s == null) return;
        if (off == null) off = new android.hardware.TriggerEventListener() { @Override public void onTrigger(android.hardware.TriggerEvent e) { armed = false; look(c, h); } };
        armed = sm.requestTriggerSensor(off, s);
    }

    static void disarm(Context c) {
        if (!armed) return;
        armed = false;
        ((SensorManager) c.getSystemService(Context.SENSOR_SERVICE)).cancelTriggerSensor(off, null);
    }

    /** something set the phone moving: awake for LOOK, then the steps are read and a path starts if they say so */
    private static void look(final Context c, final android.os.Handler h) {
        long now = android.os.SystemClock.elapsedRealtime(); looks = count(looks, now - lookAt); lookAt = now;
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        final android.os.PowerManager.WakeLock w = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tnhud:setoff");
        w.setReferenceCounted(false); w.acquire(LOOK + 10000);
        h.postDelayed(new Runnable() { public void run() { Situ.flushSteps(c); } }, LOOK - 2000);
        h.postDelayed(new Runnable() { public void run() {
            try { tick(c, h); } finally { w.release(); }
        } }, LOOK);
    }

    private static boolean active() { int md = Habits.mode(); return Situ.cadence() >= 60 || md == Habits.M_WALK || md == Habits.M_BIKE; }

    /** a path under way: the GPS off while it finds nothing, back on now and then */
    static void rest(Context c, boolean active, long now) {
        if (!active) { pointAt = now; return; }                    // standing still brings no points either: that isn't a lost sky
        boolean want = wantGps(gps != null, now, pointAt, restAt, onWifi(c));
        if (want && gps == null) gpsOn(c);
        else if (!want && gps != null) { gpsOff(c); restAt = now; }
    }

    static void begin(Context c) {
        if (c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) return;
        rec = new ArrayList<double[]>(); recStart = System.currentTimeMillis(); recGain = 0;
        if (!gpsOn(c)) { rec = null; return; }
        Senses.startGait(c);                                     // the step detector's rhythm, for the gait
    }

    static synchronized boolean gpsOn(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || rec == null) return false;             // the path ended meanwhile, on another thread
        if (gps != null) return true;
        gps = new android.location.LocationListener() {
            public void onLocationChanged(Location l) {
                ArrayList<double[]> r = rec;
                if (r == null || (l.hasAccuracy() && l.getAccuracy() > 35)) return;
                if (!r.isEmpty()) { double[] q = r.get(r.size() - 1); if (Transit.metres(q[1], q[2], l.getLatitude(), l.getLongitude()) < 4) return; }
                r.add(new double[]{l.getTime(), l.getLatitude(), l.getLongitude(), Float.isNaN(alt) ? l.getAltitude() : alt});
                pointAt = System.currentTimeMillis();
                Places.fix = Habits.filter(l);                      // the transport mode and places get the good fixes too
            }
            public void onStatusChanged(String p, int s, android.os.Bundle b) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        };
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4000, 4, gps, android.os.Looper.getMainLooper()); } catch (Throwable t) { gps = null; return false; }
        pointAt = System.currentTimeMillis();
        return true;
    }

    static synchronized void gpsOff(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm != null && gps != null) try { lm.removeUpdates(gps); } catch (Throwable ignored) { }
        gps = null;
    }

    static void end(Context c) {
        ArrayList<double[]> r = rec; rec = null;
        gpsOff(c);
        float[] gait = Senses.stopGait(c);
        if (r == null || r.size() < 10) return;
        float km = length(r);
        long dur = (long) (r.get(r.size() - 1)[0] - r.get(0)[0]);
        if (km < (manual ? 0.1f : 0.3f) || dur < (manual ? 60000L : 5 * 60000L)) return;
        File d = new File(c.getFilesDir(), "tracks"); d.mkdirs();
        StringBuilder b = new StringBuilder("# gain " + Math.round(recGain) + "\n");
        if (gait != null) b.append(String.format(Locale.US, "# gait %.1f %.2f\n", gait[0], gait[1]));
        for (double[] q : r) b.append((long) q[0]).append(' ').append(String.format(Locale.US, "%.6f %.6f %.1f", q[1], q[2], q[3])).append('\n');
        final File saved = new File(d, (long) r.get(0)[0] + ".trk");
        try { Disk.write(saved, b.toString()); } catch (Throwable e) { Incidents.fail(c, "Tracker write", e); }
        if (sp(c).getBoolean("pcOn", true)) {                     // smoothed and put on the streets (PathClean)
            final Context app = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() { if (PathClean.clean(app, saved) == PathClean.DONE) cache = null; } }, "tnhud-pathclean").start();
        }
        Track t = new Track();
        t.start = (long) r.get(0)[0]; t.end = t.start + dur; t.km = km; t.kind = kind(km, dur);
        if (!t.kind.equals("RIDE")) Trigger.fire(c, event(t));                       // a rule on a walk or a run of so many kilometres
        File[] old = d.listFiles();
        if (old != null) for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 90 * 86400000L) f.delete();
        cache = null;
    }

    // ================================================================ reading paths back
    static final class Track { long start, end; ArrayList<double[]> pts = new ArrayList<double[]>(); float km, gain, spm, cv; String kind; boolean clean; }
    static volatile ArrayList<Track> cache; static volatile long cacheAt;

    static float length(ArrayList<double[]> r) {
        double m = 0;
        for (int i = 1; i < r.size(); i++) m += Transit.metres(r.get(i - 1)[1], r.get(i - 1)[2], r.get(i)[1], r.get(i)[2]);
        return (float) (m / 1000);
    }

    /** every kept path, newest first (cached a minute) */
    private static String kind(float km, long ms) { float kmh = km / Math.max(0.01f, ms / 3600000f); return kmh >= 13 ? "RIDE" : kmh >= 7.5f ? "RUN" : "WALK"; }

    /** a path as the event a rule waits for: "walked:5.24", "ran:8.10"; a ride is none */
    static String event(Track t) { return String.format(Locale.US, "%s:%.2f", t.kind.equals("RUN") ? "ran" : t.kind.equals("WALK") ? "walked" : "rode", t.km); }

    static ArrayList<Track> tracks(Context c) {
        if (cache != null && System.currentTimeMillis() - cacheAt < 60000L) return cache;
        ArrayList<Track> out = new ArrayList<Track>();
        boolean cleanOn = sp(c).getBoolean("pcOn", true);
        File[] fs = new File(c.getFilesDir(), "tracks").listFiles();
        if (fs != null) for (File f : fs) {
            Track t = new Track();
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                for (String l; (l = r.readLine()) != null; ) {
                    if (l.startsWith("# gain ")) { t.gain = Float.parseFloat(l.substring(7).trim()); continue; }
                    if (l.startsWith("# gait ")) { String[] g = l.substring(7).trim().split(" "); t.spm = Float.parseFloat(g[0]); t.cv = Float.parseFloat(g[1]); continue; }
                    String[] x = l.split(" ");
                    if (x.length >= 4) t.pts.add(new double[]{Long.parseLong(x[0]), Double.parseDouble(x[1]), Double.parseDouble(x[2]), Double.parseDouble(x[3])});
                }
                r.close();
            } catch (Throwable ignored) { continue; }
            File cf = new File(new File(c.getFilesDir(), "tracks_clean"), f.getName());   // the clean path in its place (PathClean)
            if (cleanOn && cf.exists()) try {
                ArrayList<double[]> cp = new ArrayList<double[]>();
                for (String l : Disk.text(cf).split("\n")) {
                    String[] x = l.split(" ");
                    if (x.length >= 4 && !l.startsWith("#")) cp.add(new double[]{Long.parseLong(x[0]), Double.parseDouble(x[1]), Double.parseDouble(x[2]), Double.parseDouble(x[3])});
                }
                if (cp.size() >= 2) { t.pts = cp; t.clean = true; }
            } catch (Throwable ignored) { }
            if (t.pts.size() < 2) continue;
            t.start = (long) t.pts.get(0)[0]; t.end = (long) t.pts.get(t.pts.size() - 1)[0];
            t.km = length(t.pts);
            t.kind = kind(t.km, t.end - t.start);
            out.add(t);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Track>() { public int compare(Track a, Track b) { return Long.compare(b.start, a.start); } });
        cache = out; cacheAt = System.currentTimeMillis();
        return out;
    }

    /** Monday 00:00 of the week `back` weeks ago: calendar weeks, since a clock change makes a week 167 or 169 hours */
    static long weekFrom(int back) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.setTimeInMillis(Moments.weekStart()); k.add(java.util.Calendar.WEEK_OF_YEAR, -back);
        return k.getTimeInMillis();
    }

    /** the paths from Monday 00:00 of the week `back` weeks ago to its Sunday's end */
    static ArrayList<Track> week(Context c, int back) {
        long t0 = weekFrom(back), t1 = weekFrom(back - 1);
        ArrayList<Track> L = new ArrayList<Track>();
        for (Track t : tracks(c)) if (t.start >= t0 && t.start < t1) L.add(t);
        return L;
    }

    /** a path as a line in r (equirectangular around its middle), into paint p */
    static void draw(android.graphics.Canvas cv, android.graphics.RectF r, java.util.List<Track> L, android.graphics.Paint p, double[] box) {
        double la0 = box[0], la1 = box[1], lo0 = box[2], lo1 = box[3];
        double k = Math.cos(Math.toRadians((la0 + la1) / 2));
        double w = Math.max(1e-6, (lo1 - lo0) * k), h = Math.max(1e-6, la1 - la0);
        double s = Math.min(r.width() / w, r.height() / h);
        float ox = (float) (r.centerX() - w * s / 2), oy = (float) (r.centerY() + h * s / 2);
        android.graphics.Path path = new android.graphics.Path();
        for (Track t : L) {
            path.reset();
            for (int i = 0; i < t.pts.size(); i++) {
                double[] q = t.pts.get(i);
                float x = (float) (ox + (q[2] - lo0) * k * s), y = (float) (oy - (q[1] - la0) * s);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            cv.drawPath(path, p);
        }
    }

    /** the lat/lon area that draw() fills in r for this box: {lat0, lat1, lon0, lon1} */
    static double[] extent(android.graphics.RectF r, double[] box) {
        double k = Math.cos(Math.toRadians((box[0] + box[1]) / 2));
        double w = Math.max(1e-6, (box[3] - box[2]) * k), h = Math.max(1e-6, box[1] - box[0]);
        double s = Math.min(r.width() / w, r.height() / h);
        double cLon = (box[2] + box[3]) / 2, cLat = (box[0] + box[1]) / 2;
        double halfLon = r.width() / s / k / 2, halfLat = r.height() / s / 2;
        return new double[]{cLat - halfLat, cLat + halfLat, cLon - halfLon, cLon + halfLon};
    }

    /** {minLat, maxLat, minLon, maxLon} of the paths near the newest one (within 30 km), padded; null when none */
    static double[] box(java.util.List<Track> L) {
        if (L.isEmpty()) return null;
        double[] c0 = L.get(0).pts.get(0);
        double a0 = 90, a1 = -90, o0 = 180, o1 = -180;
        for (Track t : L) {
            if (Transit.metres(c0[1], c0[2], t.pts.get(0)[1], t.pts.get(0)[2]) > 30000) continue;
            for (double[] q : t.pts) { a0 = Math.min(a0, q[1]); a1 = Math.max(a1, q[1]); o0 = Math.min(o0, q[2]); o1 = Math.max(o1, q[2]); }
        }
        double pa = (a1 - a0) * 0.08 + 0.0005, po = (o1 - o0) * 0.08 + 0.0005;
        return new double[]{a0 - pa, a1 + pa, o0 - po, o1 + po};
    }
}

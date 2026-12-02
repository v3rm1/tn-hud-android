package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The day's rhythm, on the phone only:
 *
 *   alertness   Borbely's two-process model: sleep pressure S rises while awake (time constant 18.2 h) and falls in
 *               sleep (4.2 h), from your learnt bedtime and wake-up; the circadian C is a 24-hour wave peaking about
 *               15 h after mid-sleep plus a 12-hour wave for the post-lunch dip. Alertness = C - S, scaled 0..100
 *               across the waking day. A model of a typical day, not a measurement
 *   daylight    minutes outdoors in daylight: once a minute the light sensor (1,500 lux or more), or a walk being
 *               recorded, with the sun up
 *   floors      the barometer's altitude (weather-corrected by the sea-level pressure) against where it was when you
 *               arrived at a place: the floor you're on (3.1 m each) and the floors climbed today
 *   shifts      each day's bedtime, sleep length, steps, screen time and daylight are kept 60 days; a habit has
 *               shifted when 4 of the last 5 days lie the same side of the earlier 30's mean and the difference
 *               exceeds both their spread and a floor (20 min, 1,500 steps ...)
 */
final class Body {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static void tick(Context c) {
        SharedPreferences p = sp(c);
        rollDay(c, p);
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.steps >= 0) steps(c, d.steps);
        if (p.getBoolean("bdDaylight", true)) daylight(c, p);
        if (p.getBoolean("bdFloors", true)) floors(c, p);
    }

    // ================================================================ alertness
    /** {score now 0..100, dip at (ms), best two hours from (ms)} for today, or null before the sleep times are learnt */
    static long[] alertness(Context c) {
        long now = System.currentTimeMillis();
        int[] s = Learn.sleep(c, now);
        if (s == null) return null;
        int bed = s[0], wake = s[1];                                   // minutes of the day; bed may be past 24 h
        float sleepH = ((wake + 24 * 60 - bed % (24 * 60)) % (24 * 60)) / 60f, wakeH = 24 - sleepH;
        double Sw = 0.3;
        for (int i = 0; i < 20; i++) { double Sb = 1 - (1 - Sw) * Math.exp(-wakeH / 18.2); Sw = Sb * Math.exp(-sleepH / 4.2); }   // the steady state
        double mid = (bed % (24 * 60)) / 60.0 + sleepH / 2, peak = mid + 15, dipAt = wake / 60.0 + 7.5;
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
        long d0 = k.getTimeInMillis();
        int n = Math.max(1, Math.round(wakeH * 4));
        double[] A = new double[n];
        double lo = 9, hi = -9;
        for (int i = 0; i < n; i++) {
            double t = wake / 60.0 + i / 4.0, S = 1 - (1 - Sw) * Math.exp(-(i / 4.0) / 18.2);
            double C = 0.12 * Math.cos(2 * Math.PI * (t - peak) / 24) - 0.05 * Math.cos(2 * Math.PI * (t - dipAt) / 12);
            A[i] = C - S; lo = Math.min(lo, A[i]); hi = Math.max(hi, A[i]);
        }
        int iNow = (int) Math.floor(((now - d0) / 3600000.0 - wake / 60.0) * 4), iDip = -1, iBest = 0;
        double bestMean = -9;
        for (int i = (int) (5 * 4); i < Math.min(n, 11 * 4); i++) if (iDip < 0 || A[i] < A[iDip]) iDip = i;
        for (int i = 4; i + 8 < n - 8; i++) { double m = 0; for (int j = 0; j < 8; j++) m += A[i + j]; if (m / 8 > bestMean) { bestMean = m / 8; iBest = i; } }
        long score = iNow >= 0 && iNow < n ? Math.round((A[iNow] - lo) / Math.max(1e-6, hi - lo) * 100) : -1;
        long base = d0 + wake * 60000L;
        return new long[]{score, iDip < 0 ? 0 : base + iDip * 15 * 60000L, base + iBest * 15 * 60000L};
    }

    // ================================================================ daylight
    static volatile float lux = Float.NaN;

    static void daylight(Context c, SharedPreferences p) {
        android.location.Location f = Places.fix;
        if (f == null || Astro.pos(Astro.SUN, System.currentTimeMillis(), f.getLatitude(), f.getLongitude())[0] < 0) return;
        final android.hardware.SensorManager sm = (android.hardware.SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        android.hardware.Sensor s = sm == null ? null : sm.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
        if (s != null) sm.registerListener(new android.hardware.SensorEventListener() {             // one reading, then off
            public void onSensorChanged(android.hardware.SensorEvent e) { lux = e.values[0]; sm.unregisterListener(this); }
            public void onAccuracyChanged(android.hardware.Sensor x, int a) { }
        }, s, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
        boolean out = (!Float.isNaN(lux) && lux >= 1500) || Tracker.rec != null;
        if (out) p.edit().putInt("bdDayLight", p.getInt("bdDayLight", 0) + 1).apply();
        lux = Float.NaN;
    }

    static int daylightToday(Context c) { return sp(c).getInt("bdDayLight", 0); }

    // ================================================================ floors
    static volatile int floor; static volatile String floorAt;

    static void floors(Context c, SharedPreferences p) {
        HudRenderer.Data d = HudBus.data;
        String at = p.getString("plNow", "");
        if (d == null || Float.isNaN(d.altM) || !d.altQnh || at.isEmpty()) { floorAt = null; floor = 0; return; }
        if (!at.equals(p.getString("bdFloorPlace", ""))) {             // arrived: this is the ground floor
            p.edit().putString("bdFloorPlace", at).putFloat("bdFloorBase", d.altM).apply();
            floorAt = at; floor = 0; return;
        }
        float h = d.altM - p.getFloat("bdFloorBase", d.altM);
        int f = Math.round(h / 3.1f);
        if (Math.abs(h - floor * 3.1f) > 2.2f) {                       // hysteresis: a floor change is a clear one
            if (f > floor) p.edit().putInt("bdFloorsUp", p.getInt("bdFloorsUp", 0) + (f - floor)).apply();
            floor = f;
        }
        floorAt = at;
    }

    static int floorsToday(Context c) { return sp(c).getInt("bdFloorsUp", 0); }

    // ================================================================ days and shifts
    static final String[] METRIC = {"bedtime", "sleep", "steps", "screen time", "daylight"};

    /** at the first tick of a new day: yesterday's numbers into the history, today's counters reset */
    static void rollDay(Context c, SharedPreferences p) {
        int today = Moments.dayKey(Calendar.getInstance()), last = p.getInt("bdDay", 0);
        if (last == today) return;
        if (last != 0) {
            Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_YEAR, -1);
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
            long a = k.getTimeInMillis();
            HudRenderer.Data d = HudBus.data;
            float steps = p.getFloat("bdStepsLast", -1);
            float screen = Moments.screen(c, a, a + 86400000L) / 60000f;
            String row = last + ":" + p.getFloat("bdBedLast", -1) + ":" + p.getFloat("bdSleepLast", -1) + ":" + steps + ":" + screen + ":" + p.getInt("bdDayLight", 0);
            String h = p.getString("bdHist", "");
            ArrayList<String> L = new ArrayList<String>();
            for (String x : h.split(";")) if (!x.isEmpty()) L.add(x);
            L.add(row);
            while (L.size() > 60) L.remove(0);
            StringBuilder b = new StringBuilder(); for (String x : L) { if (b.length() > 0) b.append(';'); b.append(x); }
            p.edit().putString("bdHist", b.toString()).apply();
        }
        p.edit().putInt("bdDay", today).putInt("bdDayLight", 0).putInt("bdFloorsUp", 0).putFloat("bdBedLast", -1).putFloat("bdSleepLast", -1).apply();
    }

    /** a night that ended: its bedtime (minutes, past 24 h allowed) and length, for the history */
    static void night(Context c, int bed, int wake) {
        float len = ((wake + 24 * 60 - bed % (24 * 60)) % (24 * 60));
        sp(c).edit().putFloat("bdBedLast", bed).putFloat("bdSleepLast", len).apply();
    }

    /** sleep debt over the last seven nights in minutes: your usual night (the median of the kept history, five
     *  nights at least) less each night's sleep; negative when ahead; Integer.MIN_VALUE before there is enough */
    static int sleepDebt(Context c) {
        ArrayList<Float> all = new ArrayList<Float>();
        for (String x : sp(c).getString("bdHist", "").split(";")) {
            String[] f = x.split(":");
            if (f.length < 3) continue;
            try { float v = Float.parseFloat(f[2]); if (v > 120 && v < 16 * 60) all.add(v); } catch (NumberFormatException ignored) { }
        }
        if (all.size() < 5) return Integer.MIN_VALUE;
        ArrayList<Float> s = new ArrayList<Float>(all); java.util.Collections.sort(s);
        float usual = s.get(s.size() / 2), debt = 0;
        for (int i = Math.max(0, all.size() - 7); i < all.size(); i++) debt += usual - all.get(i);
        return Math.round(debt);
    }

    /** the last n nights' sleep in minutes, oldest first (0 for a night with nothing kept) */
    static float[] nights(Context c, int n) {
        ArrayList<Float> all = new ArrayList<Float>();
        for (String x : sp(c).getString("bdHist", "").split(";")) {
            String[] f = x.split(":");
            if (f.length < 3) continue;
            try { float v = Float.parseFloat(f[2]); all.add(v > 60 && v < 16 * 60 ? v : 0); } catch (NumberFormatException ignored) { }
        }
        float[] r = new float[n];
        for (int i = 0; i < n; i++) { int j = all.size() - n + i; r[i] = j >= 0 ? all.get(j) : 0; }
        return r;
    }

    /** the step count as the day goes (the last one before midnight is the day's) */
    static void steps(Context c, int n) { if (n >= 0) sp(c).edit().putFloat("bdStepsLast", n).apply(); }

    /** the most marked shift: {"SLEEP 40 MIN LATER", "SINCE TUE", z} or null */
    static Object[] shift(Context c) {
        String h = sp(c).getString("bdHist", "");
        ArrayList<float[]> L = new ArrayList<float[]>();
        for (String x : h.split(";")) {
            String[] f = x.split(":");
            if (f.length != 6) continue;
            try { L.add(new float[]{Float.parseFloat(f[0]), Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5])}); }
            catch (NumberFormatException ignored) { }
        }
        if (L.size() < 14) return null;
        float[] floorOf = {20, 20, 1500, 30, 20};
        Object[] best = null; double bz = 0;
        for (int m = 0; m < 5; m++) {
            ArrayList<Float> base = new ArrayList<Float>(), rec = new ArrayList<Float>();
            for (int i = Math.max(0, L.size() - 35); i < L.size(); i++) {
                float v = L.get(i)[m + 1];
                if (v < 0) continue;
                if (i >= L.size() - 5) rec.add(v); else base.add(v);
            }
            if (base.size() < 9 || rec.size() < 4) continue;
            double mu = 0; for (float v : base) mu += v; mu /= base.size();
            double sd = 0; for (float v : base) sd += (v - mu) * (v - mu); sd = Math.sqrt(sd / (base.size() - 1));
            double rm = 0; int up = 0, dn = 0; for (float v : rec) { rm += v; if (v > mu) up++; else if (v < mu) dn++; } rm /= rec.size();
            double diff = rm - mu;
            if (Math.abs(diff) < Math.max(floorOf[m], sd) || Math.max(up, dn) < 4) continue;
            double z = Math.abs(diff) / Math.max(1e-6, sd);
            if (z <= bz) continue;
            bz = z;
            int since = L.size() - rec.size();
            for (int i = L.size() - rec.size(); i < L.size(); i++) { float v = L.get(i)[m + 1]; if (v >= 0 && (v > mu) == (diff > 0)) { since = i; break; } }
            int dk = (int) L.get(since)[0];
            Calendar k = Calendar.getInstance(); k.set(Calendar.YEAR, dk / 1000); k.set(Calendar.DAY_OF_YEAR, dk % 1000);
            String day = new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(k.getTime()).toUpperCase(Locale.getDefault());
            String what;
            switch (m) {
                case 0: what = "BEDTIME " + mins(diff) + (diff > 0 ? " LATER" : " EARLIER"); break;
                case 1: what = "SLEEP " + mins(diff) + (diff > 0 ? " LONGER" : " SHORTER"); break;
                case 2: what = String.format(Locale.US, "STEPS %s %d %%", diff > 0 ? "UP" : "DOWN", Math.round(Math.abs(diff) / Math.max(1, mu) * 100)); break;
                case 3: what = "SCREEN TIME " + (diff > 0 ? "UP " : "DOWN ") + mins(diff) + " A DAY"; break;
                default: what = "DAYLIGHT " + (diff > 0 ? "UP " : "DOWN ") + mins(diff) + " A DAY";
            }
            best = new Object[]{what, "SINCE " + day, (float) z};
        }
        return best;
    }

    static String mins(double m) { int a = (int) Math.round(Math.abs(m)); return a >= 90 ? a / 60 + " H " + a % 60 + " MIN" : a + " MIN"; }
}

package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * What the phone's own sensors and radios tell, beyond position (all on the phone):
 *
 *   pocket       proximity covered and dark while the screen is on: in a pocket or bag. Pop-ups wait, the lock screen
 *                draws nothing and its touch layer ignores touches
 *   pick-up      Samsung's pick-up gesture sensor (or a lift seen by the accelerometer): the now page and the app list's
 *                guesses are worked out before you unlock
 *   tremor       how much the hand shakes while touching (high-passed accelerometer during touches): tile hit areas grow
 *                by up to 10 dp when it is unsteady
 *   gait         the step detector's intervals while a path records: cadence and its variability per walk, the trend
 *                against your usual (a fatigue sign when the variability rises)
 *   crowd        how many Wi-Fi access points and phone hotspots are around (from the system's last scan)
 *   cells        the cell towers seen at each learnt place, so a place is known without GPS or Wi-Fi; where the signal
 *                dropped while moving, so a dead zone ahead can be announced
 *   Bluetooth    what connects where and when (car, earbuds, speaker), as context for the apps for now
 */
final class Senses {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ================================================================ pocket
    static volatile boolean near, dark, pocket; static volatile long pocketAt;
    static SensorEventListener prox, light;

    /** on while the screen is on (ShadeService): proximity and light, both cheap */
    static void startPocket(Context c) {
        if (prox != null || !sp(c).getBoolean("snPocket", true)) return;
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        Sensor p = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY), l = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (p == null || l == null) return;
        final float range = p.getMaximumRange();
        prox = new SensorEventListener() {
            public void onSensorChanged(SensorEvent e) { near = e.values[0] < Math.min(3f, range); update(); }
            public void onAccuracyChanged(Sensor s, int a) { }
        };
        light = new SensorEventListener() {
            public void onSensorChanged(SensorEvent e) { dark = e.values[0] < 4f; update(); }
            public void onAccuracyChanged(Sensor s, int a) { }
        };
        sm.registerListener(prox, p, SensorManager.SENSOR_DELAY_NORMAL);
        sm.registerListener(light, l, SensorManager.SENSOR_DELAY_NORMAL);
    }

    static void stopPocket(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm != null) { if (prox != null) sm.unregisterListener(prox); if (light != null) sm.unregisterListener(light); }
        prox = null; light = null; near = false; dark = false; pocket = false;
    }

    static void update() {
        boolean p = near && dark;
        if (p != pocket) { pocket = p; pocketAt = android.os.SystemClock.uptimeMillis(); MetroLock.kickNow(); }
    }

    /** in a pocket for a second or more (a hand passing over the sensor doesn't count) */
    static boolean inPocket() { return pocket && android.os.SystemClock.uptimeMillis() - pocketAt > 1000; }

    // ================================================================ pick-up
    static SensorEventListener lift; static Object trigger;
    static volatile long pickedAt;
    static Runnable onPick;

    /** Samsung's "Pick Up Gesture" sensor when it is there (a one-shot trigger, re-armed), else nothing */
    static void startPickup(final Context c, final Runnable r) {
        onPick = r;
        if (trigger != null || !sp(c).getBoolean("snPickup", true)) return;
        final SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        Sensor pick = null;
        for (Sensor s : sm.getSensorList(Sensor.TYPE_ALL)) if (s.getName().toLowerCase(Locale.ROOT).contains("pick up")) { pick = s; break; }
        if (pick == null) return;
        final Sensor ps = pick;
        if (ps.getReportingMode() == Sensor.REPORTING_MODE_ONE_SHOT) {
            final android.hardware.TriggerEventListener[] t = new android.hardware.TriggerEventListener[1];
            t[0] = new android.hardware.TriggerEventListener() {
                @Override public void onTrigger(android.hardware.TriggerEvent e) { picked(); sm.requestTriggerSensor(t[0], ps); }
            };
            trigger = t[0];
            sm.requestTriggerSensor(t[0], ps);
        } else {
            lift = new SensorEventListener() {
                public void onSensorChanged(SensorEvent e) { if (e.values.length == 0 || e.values[0] > 0) picked(); }
                public void onAccuracyChanged(Sensor s, int a) { }
            };
            trigger = lift;
            sm.registerListener(lift, ps, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    static void picked() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - pickedAt < 3000) return;
        pickedAt = now;
        Runnable r = onPick;
        if (r != null) r.run();
    }

    // ================================================================ tremor
    static SensorEventListener acc;
    static volatile float tremor = 0;                             // m/s² of hand shake while touching, smoothed
    static volatile boolean touching;
    static float[] lp = new float[3];

    static void startTremor(Context c) {
        if (acc != null || !sp(c).getBoolean("snTremor", true)) return;
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        if (s == null) return;
        acc = new SensorEventListener() {
            public void onSensorChanged(SensorEvent e) {
                if (!touching) return;
                float m = 0;
                for (int i = 0; i < 3; i++) { lp[i] = lp[i] * 0.8f + e.values[i] * 0.2f; float hp = e.values[i] - lp[i]; m += hp * hp; }
                tremor = tremor * 0.97f + (float) Math.sqrt(m) * 0.03f;
            }
            public void onAccuracyChanged(Sensor s, int a) { }
        };
        sm.registerListener(acc, s, SensorManager.SENSOR_DELAY_GAME);
    }

    /** the sensor (a fusion of accelerometer and gyroscope at 50 Hz) only while a finger is on TN-HUD and 3 s after:
     *  it used to run all day, screen off too, for a number read only while touching */
    static final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    static Runnable tremorOff;

    static void touch(final Context c, boolean down) {
        if (tremorOff == null) tremorOff = new Runnable() { public void run() { stopTremor(c.getApplicationContext()); } };
        h.removeCallbacks(tremorOff);
        if (down) startTremor(c.getApplicationContext()); else h.postDelayed(tremorOff, 3000);
    }

    static void stopTremor(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm != null && acc != null) sm.unregisterListener(acc);
        acc = null;
    }

    /** extra hit margin for touch targets, 0..10 dp: steady hands get none */
    static float margin() { return Math.max(0, Math.min(10, (tremor - 0.25f) * 25)); }

    // ================================================================ gait
    static SensorEventListener stepDet;
    static final ArrayList<Long> stepTimes = new ArrayList<Long>();

    static synchronized void startGait(Context c) {
        if (stepDet != null) return;
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
        if (s == null) return;
        stepTimes.clear();
        stepDet = new SensorEventListener() {
            public void onSensorChanged(SensorEvent e) { synchronized (Senses.class) { stepTimes.add(e.timestamp / 1000000L); if (stepTimes.size() > 20000) stepTimes.remove(0); } }
            public void onAccuracyChanged(Sensor x, int a) { }
        };
        sm.registerListener(stepDet, s, SensorManager.SENSOR_DELAY_NORMAL);
    }

    /** {steps per minute, variability %} of the steps since startGait, from walking bouts (gaps under 2 s); null when too few */
    static synchronized float[] stopGait(Context c) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm != null && stepDet != null) sm.unregisterListener(stepDet);
        stepDet = null;
        ArrayList<Float> iv = new ArrayList<Float>();
        for (int i = 1; i < stepTimes.size(); i++) { long d = stepTimes.get(i) - stepTimes.get(i - 1); if (d > 250 && d < 2000) iv.add((float) d); }
        stepTimes.clear();
        if (iv.size() < 60) return null;
        float m = 0; for (float v : iv) m += v; m /= iv.size();
        float var = 0; for (float v : iv) var += (v - m) * (v - m); var /= iv.size();
        return new float[]{60000f / m, (float) Math.sqrt(var) / m * 100};
    }

    // ================================================================ crowd
    static final java.util.regex.Pattern HOTSPOT = java.util.regex.Pattern.compile("(?i)(iphone|android|galaxy|direct-|hotspot|redmi|pixel|oneplus|huawei|moto|xiaomi)");

    /** {access points, phone hotspots} around, from the last system scan; null without Wi-Fi */
    static int[] crowd(Context c) {
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            java.util.List<android.net.wifi.ScanResult> r = w.getScanResults();
            if (r == null) return null;
            int ap = 0, phones = 0;
            for (android.net.wifi.ScanResult s : r) {
                if (s.level < -90) continue;
                ap++;
                if (s.SSID != null && HOTSPOT.matcher(s.SSID).find()) phones++;
            }
            return new int[]{ap, phones};
        } catch (Throwable t) { return null; }
    }

    // ================================================================ cells
    /** the cell ids in view ("mcc-mnc-tac-ci"), from the radio (location permission) */
    static ArrayList<String> cells(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            java.util.List<android.telephony.CellInfo> L = tm.getAllCellInfo();
            if (L != null) for (android.telephony.CellInfo ci : L) {
                String id = null;
                if (ci instanceof android.telephony.CellInfoLte) { android.telephony.CellIdentityLte x = ((android.telephony.CellInfoLte) ci).getCellIdentity(); if (x.getCi() > 0 && x.getCi() != Integer.MAX_VALUE) id = "L" + x.getTac() + "-" + x.getCi(); }
                else if (ci instanceof android.telephony.CellInfoWcdma) { android.telephony.CellIdentityWcdma x = ((android.telephony.CellInfoWcdma) ci).getCellIdentity(); if (x.getCid() > 0 && x.getCid() != Integer.MAX_VALUE) id = "W" + x.getLac() + "-" + x.getCid(); }
                else if (ci instanceof android.telephony.CellInfoGsm) { android.telephony.CellIdentityGsm x = ((android.telephony.CellInfoGsm) ci).getCellIdentity(); if (x.getCid() > 0 && x.getCid() != Integer.MAX_VALUE) id = "G" + x.getLac() + "-" + x.getCid(); }
                else {                                              // 5G NR (API 29): by reflection
                    try { Object x = ci.getClass().getMethod("getCellIdentity").invoke(ci); long nci = (Long) x.getClass().getMethod("getNci").invoke(x); if (nci > 0 && nci != Long.MAX_VALUE) id = "N" + nci; } catch (Throwable ignored) { }
                }
                if (id != null) out.add(id);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** at a known place with a good fix: its cells are learnt (with Flow's Wi-Fi, the same place ids) */
    static void learnCells(Context c) {
        if (!Prefs.of(c).getBoolean("snCells", true)) return;   // switched off in Insights › Setup
        android.location.Location f = Places.fix;
        if (f == null || System.currentTimeMillis() - f.getTime() > 5 * 60000L || f.getAccuracy() > 80) return;
        String id = Places.nowAt;
        Habits.Place pl = id == null ? Habits.at(c, f) : null;
        if (id == null && pl != null) id = Habits.id(pl);
        if (id == null) return;
        ArrayList<String> cs = cells(c);
        if (cs.isEmpty()) return;
        SharedPreferences p = sp(c);
        HashMap<String, Integer> m = Places.counts(p.getString("snCells_" + id, "").replace(",", "\n"));
        for (String x : cs) m.put(x, (m.containsKey(x) ? m.get(x) : 0) + 1);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append(','); b.append(e.getKey()).append('|').append(e.getValue()); }
        java.util.Set<String> ids = new java.util.HashSet<String>(java.util.Arrays.asList(p.getString("snCellPlaces", "").split("\n")));
        ids.add(id); ids.remove("");
        p.edit().putString("snCells_" + id, b.toString()).putString("snCellPlaces", android.text.TextUtils.join("\n", ids)).apply();
    }

    /** the learnt place whose cells include the serving one (most seen there), or null */
    static String cellPlace(Context c) {
        ArrayList<String> cs = cells(c);
        if (cs.isEmpty()) return null;
        String best = null; int bn = 2;
        for (String id : sp(c).getString("snCellPlaces", "").split("\n")) {
            if (id.isEmpty()) continue;
            HashMap<String, Integer> m = Places.counts(sp(c).getString("snCells_" + id, "").replace(",", "\n"));
            Integer n = m.get(cs.get(0));
            if (n != null && n > bn) { bn = n; best = id; }
        }
        return best;
    }

    // ---- dead zones: where the signal dropped while moving
    static volatile boolean lastInService = true;

    /** every minute: losing service while moving marks the spot (up to 40, merged within 300 m) */
    static void signal(Context c) {
        boolean in = true;
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            Object ss = tm.getClass().getMethod("getServiceState").invoke(tm);   // API 26
            in = ss == null || (Integer) ss.getClass().getMethod("getState").invoke(ss) == 0;
        } catch (Throwable t) { return; }
        android.location.Location f = Places.fix;
        if (lastInService && !in && f != null && Habits.mode() != Habits.M_STILL && System.currentTimeMillis() - f.getTime() < 3 * 60000L) {
            SharedPreferences p = sp(c);
            StringBuilder b = new StringBuilder(String.format(Locale.US, "%.5f,%.5f", f.getLatitude(), f.getLongitude()));
            int n = 1;
            for (String e : p.getString("snDead", "").split(";")) {
                String[] q = e.split(",");
                if (q.length != 2 || n >= 40) continue;
                try { if (Transit.metres(Double.parseDouble(q[0]), Double.parseDouble(q[1]), f.getLatitude(), f.getLongitude()) < 300) continue; } catch (NumberFormatException x) { continue; }
                b.append(';').append(e); n++;
            }
            p.edit().putString("snDead", b.toString()).apply();
        }
        lastInService = in;
    }

    /** metres to the nearest known dead zone ahead (within 1.5 km, while moving), or -1 */
    static int deadAhead(Context c) {
        android.location.Location f = Places.fix;
        if (f == null || Habits.mode() == Habits.M_STILL || System.currentTimeMillis() - f.getTime() > 3 * 60000L) return -1;
        double best = 1500;
        for (String e : sp(c).getString("snDead", "").split(";")) {
            String[] q = e.split(",");
            if (q.length != 2) continue;
            try { best = Math.min(best, Transit.metres(Double.parseDouble(q[0]), Double.parseDouble(q[1]), f.getLatitude(), f.getLongitude())); } catch (NumberFormatException ignored) { }
        }
        return best < 1500 && best > 80 ? (int) best : -1;
    }

    // ================================================================ Bluetooth patterns
    /** the connected devices as contexts for learning ("Bcar", "Bearbuds:Galaxy Buds") */
    static ArrayList<String> btContexts() {
        ArrayList<String> out = new ArrayList<String>();
        try { for (Devices.D d : Devices.connected()) out.add("B" + Devices.KIND[d.kind].toLowerCase(Locale.ROOT) + ":" + d.name); } catch (Throwable ignored) { }
        return out;
    }
}

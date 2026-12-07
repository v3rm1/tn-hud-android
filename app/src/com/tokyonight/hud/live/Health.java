package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Calendar;
import java.util.List;

/**
 * Sleep and steps from Health Connect (Android 14+, the platform's android.health.connect API, reached by reflection
 * since TN-HUD compiles against an older jar). Samsung Health writes both there when its Health Connect sync is on.
 *
 *   sleep   the last 21 nights' sessions: mean bedtime and wake-up per weeknight / weekend (prefs lnHcBed*, lnHcWake*);
 *           Learn's quiet hours and the bedtime tile prefer them to the screen-off guess
 *   steps   each of the last 7 days' total, into the step log the week tile reads
 *
 * Read every six hours on a worker thread, only once READ_SLEEP / READ_STEPS are granted (Settings › Learning & model › Learning).
 */
final class Health {
    static final String SLEEP = "android.permission.health.READ_SLEEP", STEPS = "android.permission.health.READ_STEPS", ELEV = "android.permission.health.READ_ELEVATION_GAINED";

    /** metres gained per day (the largest source), for the paths' climbing */
    static void elevation(Context c, List<?> L) {
        java.util.HashMap<String, Double> per = new java.util.HashMap<String, Double>();
        for (Object r : L) {
            try {
                long s = ms(r.getClass().getMethod("getStartTime").invoke(r));
                Object len = r.getClass().getMethod("getElevation").invoke(r);
                double m = (Double) len.getClass().getMethod("getInMeters").invoke(len);
                String src = "";
                try { Object md = r.getClass().getMethod("getMetadata").invoke(r); Object o = md.getClass().getMethod("getDataOrigin").invoke(md); src = (String) o.getClass().getMethod("getPackageName").invoke(o); } catch (Throwable ignored) { }
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(s);
                String key = Moments.dayKey(k) + "|" + src;
                Double v = per.get(key); per.put(key, (v == null ? 0 : v) + m);
            } catch (Throwable ignored) { }
        }
        SharedPreferences.Editor e = Learn.sp(c).edit();
        java.util.HashMap<Integer, Double> day = new java.util.HashMap<Integer, Double>();
        for (java.util.Map.Entry<String, Double> x : per.entrySet()) { int dk = Integer.parseInt(x.getKey().substring(0, x.getKey().indexOf('|'))); Double v = day.get(dk); if (v == null || x.getValue() > v) day.put(dk, x.getValue()); }
        for (java.util.Map.Entry<Integer, Double> x : day.entrySet()) e.putFloat("trHcElev_" + x.getKey(), x.getValue().floatValue());
        java.util.Calendar old = java.util.Calendar.getInstance(); old.add(java.util.Calendar.DAY_OF_YEAR, -60);
        int keep = Moments.dayKey(old);                              // the climbing log keeps 60 days (Tracker.log): older days go
        for (String k : Learn.sp(c).getAll().keySet()) if (k.startsWith("trHcElev_")) try { if (Integer.parseInt(k.substring(9)) < keep) e.remove(k); } catch (NumberFormatException x) { e.remove(k); }
        e.apply();
    }
    static volatile long readAt;

    static boolean available() { return android.os.Build.VERSION.SDK_INT >= 34; }

    static boolean granted(Context c) { return available() && c.checkSelfPermission(SLEEP) == 0 && c.checkSelfPermission(STEPS) == 0; }

    static void refresh(Context c) {
        if (!granted(c) || System.currentTimeMillis() - readAt < 6 * 3600000L) return;
        readAt = System.currentTimeMillis();
        final Context app = c.getApplicationContext();
        read(app, "android.health.connect.datatypes.SleepSessionRecord", 21, new Got() { public void on(List<?> L) { sleep(app, L); } });
        read(app, "android.health.connect.datatypes.StepsRecord", 7, new Got() { public void on(List<?> L) { steps(app, L); } });
        if (c.checkSelfPermission(ELEV) == 0) read(app, "android.health.connect.datatypes.ElevationGainedRecord", 14, new Got() { public void on(List<?> L) { elevation(app, L); } });
    }

    interface Got { void on(List<?> records); }

    static long ms(Object instant) throws Exception { return (Long) instant.getClass().getMethod("toEpochMilli").invoke(instant); }

    /** records of a type over the last `days` days, handed to got on a worker thread */
    static void read(Context c, String type, int days, final Got got) {
        try {
            Class<?> hcm = Class.forName("android.health.connect.HealthConnectManager");
            Object m = c.getSystemService(hcm);
            if (m == null) return;
            Class<?> instant = Class.forName("java.time.Instant");
            Method of = instant.getMethod("ofEpochMilli", long.class);
            long now = System.currentTimeMillis();
            Class<?> fb = Class.forName("android.health.connect.TimeInstantRangeFilter$Builder");
            Object f = fb.getConstructor().newInstance();
            fb.getMethod("setStartTime", instant).invoke(f, of.invoke(null, now - days * 86400000L));
            fb.getMethod("setEndTime", instant).invoke(f, of.invoke(null, now));
            Object filter = fb.getMethod("build").invoke(f);
            Class<?> rb = Class.forName("android.health.connect.ReadRecordsRequestUsingFilters$Builder");
            Object b = rb.getConstructor(Class.class).newInstance(Class.forName(type));
            rb.getMethod("setTimeRangeFilter", Class.forName("android.health.connect.TimeRangeFilter")).invoke(b, filter);
            try { rb.getMethod("setPageSize", int.class).invoke(b, 1000); } catch (Throwable ignored) { }
            Object req = rb.getMethod("build").invoke(b);
            Class<?> oc = Class.forName("android.os.OutcomeReceiver");
            Object cb = Proxy.newProxyInstance(oc.getClassLoader(), new Class<?>[]{oc}, new InvocationHandler() {
                public Object invoke(Object p, Method mt, Object[] a) {
                    try { if ("onResult".equals(mt.getName()) && a != null && a.length == 1) got.on((List<?>) a[0].getClass().getMethod("getRecords").invoke(a[0])); }
                    catch (Throwable ignored) { }
                    return null;
                }
            });
            java.util.concurrent.Executor ex = java.util.concurrent.Executors.newSingleThreadExecutor();
            for (Method mt : hcm.getMethods())
                if (mt.getName().equals("readRecords") && mt.getParameterTypes().length == 3) { mt.invoke(m, req, ex, cb); break; }
        } catch (Throwable ignored) { }
    }

    /** sessions of three hours or more: their mean start and end, per weeknight / weekend (as Learn counts them) */
    static void sleep(Context c, List<?> L) {
        float[] bed = new float[2], wake = new float[2]; int[] n = new int[2];
        for (Object r : L) {
            try {
                long s = ms(r.getClass().getMethod("getStartTime").invoke(r)), e = ms(r.getClass().getMethod("getEndTime").invoke(r));
                if (e - s < 3 * 3600000L || e - s > 16 * 3600000L) continue;
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(s);
                int b = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
                if (b < 12 * 60) b += 24 * 60;                          // after midnight: still that evening's night
                k.setTimeInMillis(e);
                int w = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
                int i = Learn.weekendNight(s) ? 1 : 0;
                bed[i] += b; wake[i] += w; n[i]++;
            } catch (Throwable ignored) { }
        }
        SharedPreferences.Editor ed = Learn.sp(c).edit();
        String[] suf = {"w", "W"};
        for (int i = 0; i < 2; i++) {
            if (n[i] < 3) continue;
            ed.putFloat("lnHcBed" + suf[i], bed[i] / n[i]).putFloat("lnHcWake" + suf[i], wake[i] / n[i]).putInt("lnHcN" + suf[i], n[i]);
        }
        ed.apply();
    }

    /** each day's steps (all sources Health Connect merges) into the step log */
    static void steps(Context c, List<?> L) {
        java.util.HashMap<String, Long> per = new java.util.HashMap<String, Long>();   // "day|source" -> steps
        for (Object r : L) {
            try {
                long s = ms(r.getClass().getMethod("getStartTime").invoke(r));
                long cnt = (Long) r.getClass().getMethod("getCount").invoke(r);
                String src = "";
                try { Object md = r.getClass().getMethod("getMetadata").invoke(r); Object o = md.getClass().getMethod("getDataOrigin").invoke(md); src = (String) o.getClass().getMethod("getPackageName").invoke(o); } catch (Throwable ignored) { }
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(s);
                String key = Moments.dayKey(k) + "|" + src;
                Long v = per.get(key);
                per.put(key, (v == null ? 0 : v) + cnt);
            } catch (Throwable ignored) { }
        }
        java.util.HashMap<Integer, Long> day = new java.util.HashMap<Integer, Long>();   // the same steps come from several apps: the largest count
        for (java.util.Map.Entry<String, Long> e : per.entrySet()) {
            int dk = Integer.parseInt(e.getKey().substring(0, e.getKey().indexOf('|')));
            Long v = day.get(dk);
            if (v == null || e.getValue() > v) day.put(dk, e.getValue());
        }
        int today = Moments.dayKey(Calendar.getInstance());
        SharedPreferences p = Learn.sp(c);
        for (java.util.Map.Entry<Integer, Long> e : day.entrySet()) if (e.getKey() != today) Moments.stepLog(p, e.getKey(), e.getValue());
        Moments.week = null; Moments.weekAt = 0;                      // the week tile adds up again
    }
}

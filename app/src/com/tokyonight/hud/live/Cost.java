package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/**
 * What TN-HUD's own work costs, per feature: the CPU time of each minute task and of composing the now page, and the
 * bytes each feature downloaded (counted where responses are read: Sky.read, Bins.get, SetWallpaper.get, named by the
 * class that asked), added up per day in their own file "cost" (cs_<feature> ms, nb_<feature> bytes, cs_day; kept out
 * of the settings file, which Android rewrites whole on every save); and TN-HUD's share of the battery since the last
 * full charge, from Android's battery stats through Shizuku. Shown in Insights › Phone.
 */
final class Cost {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("cost", Context.MODE_PRIVATE); }

    static void run(Context c, String what, Runnable r) {
        if (!LastUntil.turn(c, what)) return;                       // it rests, so that the charge lasts
        long t0 = android.os.SystemClock.currentThreadTimeMillis();
        try { r.run(); } catch (Throwable ignored) { }
        add(c, what, android.os.SystemClock.currentThreadTimeMillis() - t0);
    }

    static final java.util.HashMap<String, Long> pending = new java.util.HashMap<String, Long>(); static long flushedAt;

    /** a response of n bytes read for whoever called the HTTP helper (kept in memory until the next minute's flush) */
    static void net(long n) {
        String who = "other";
        for (StackTraceElement f : Thread.currentThread().getStackTrace()) {
            String k = f.getClassName();
            if (!k.startsWith("com.tokyonight.hud.live.")) continue;
            k = k.substring(24); int d = k.indexOf('$'); if (d > 0) k = k.substring(0, d);
            if (k.equals("Cost") || k.equals("Sky") && f.getMethodName().matches("read|get") || k.equals("Bins") && f.getMethodName().equals("get")
                    || k.equals("SetWallpaper") && f.getMethodName().equals("get") || k.startsWith("Osm")) continue;
            who = k; break;
        }
        synchronized (Cost.class) { Long v = pending.get("\u0001" + who); pending.put("\u0001" + who, (v == null ? 0 : v) + n); }
    }

    private static final java.util.HashMap<String, long[]> bits = new java.util.HashMap<String, long[]>();
    /** work too short to count by itself: added up, handed on once it makes a fifth of a second (drawing, on the main thread) */
    static void bit(Context c, String what, long nanos) {
        long[] b = bits.get(what);
        if (b == null) bits.put(what, b = new long[1]);
        b[0] += nanos;
        if (b[0] >= 200000000L) { add(c, what, b[0] / 1000000L); b[0] = 0; }
    }

    /** ms of CPU for a feature today (kept in memory, written once a minute) */
    static synchronized void add(Context c, String what, long ms) {
        Long v = pending.get(what); pending.put(what, (v == null ? 0 : v) + Math.max(0, ms));
        long now = System.currentTimeMillis();
        if (now - flushedAt < 60000L) return;
        flushedAt = now;
        SharedPreferences p = sp(c);
        int day = (int) (now / 86400000L);
        SharedPreferences.Editor e = p.edit();
        if (p.getInt("cs_day", -1) != day) { for (String k : p.getAll().keySet()) if ((k.startsWith("cs_") || k.startsWith("nb_")) && !k.equals("cs_day")) e.remove(k); e.putInt("cs_day", day); }
        for (Map.Entry<String, Long> x : pending.entrySet()) {
            String k = x.getKey().startsWith("\u0001") ? "nb_" + x.getKey().substring(1) : "cs_" + x.getKey();   // \u0001: bytes (net)
            e.putLong(k, (p.getInt("cs_day", -1) == day ? p.getLong(k, 0) : 0) + x.getValue());
        }
        e.apply();
        pending.clear();
    }

    /** {feature, ms today}, the most first */
    static ArrayList<String[]> today(Context c) { return today(c, "cs_"); }

    /** {feature (the class that asked), bytes downloaded today}, the most first */
    static ArrayList<String[]> netToday(Context c) { return today(c, "nb_"); }

    static ArrayList<String[]> today(Context c, String px) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        SharedPreferences p = sp(c);
        if (p.getInt("cs_day", -1) != (int) (System.currentTimeMillis() / 86400000L)) return L;
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) if (e.getKey().startsWith(px) && e.getValue() instanceof Long) L.add(new String[]{e.getKey().substring(3), String.valueOf(e.getValue())});
        java.util.Collections.sort(L, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return Long.compare(Long.parseLong(b[1]), Long.parseLong(a[1])); } });
        return L;
    }

    /** TN-HUD's estimated drain since the last full charge ("12.3 mAh, 1.8 % of the phone's"), via Shizuku; null without it. Blocking */
    static String share(Context c) {
        if (!Priv.ready()) return null;
        int uid = android.os.Process.myUid();
        String id = "u0a" + (uid % 100000 - 10000);
        String o = Priv.run("dumpsys batterystats --charged 2>/dev/null | grep -m1 -iE 'Computed drain|Capacity:'; dumpsys batterystats --charged 2>/dev/null | grep -m2 -E '(UID|Uid) " + id + ":'");
        if (o == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:UID|Uid) " + id + ": ([\\d.]+)").matcher(o);
        java.util.regex.Matcher t = java.util.regex.Pattern.compile("Computed drain: ([\\d.]+)").matcher(o);
        if (!m.find()) return null;
        double mine = Double.parseDouble(m.group(1));
        String s = String.format(Locale.US, "%.1f mAh since the last full charge", mine);
        if (t.find()) { double all = Double.parseDouble(t.group(1)); if (all > 0) s += String.format(Locale.US, ", %.1f %% of the phone's", mine / all * 100); }
        return s;
    }
}

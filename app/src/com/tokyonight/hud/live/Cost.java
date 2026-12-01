package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/**
 * What TN-HUD's own work costs, per feature: the CPU time of each minute task and of composing the now page, added up
 * per day (prefs cs_<feature> ms, cs_day); and TN-HUD's share of the battery since the last full charge, from
 * Android's battery stats through Shizuku. Shown in Insights › Phone.
 */
final class Cost {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static void run(Context c, String what, Runnable r) {
        long t0 = android.os.SystemClock.currentThreadTimeMillis();
        try { r.run(); } catch (Throwable ignored) { }
        add(c, what, android.os.SystemClock.currentThreadTimeMillis() - t0);
    }

    static final java.util.HashMap<String, Long> pending = new java.util.HashMap<String, Long>(); static long flushedAt;

    /** ms of CPU for a feature today (kept in memory, written once a minute) */
    static synchronized void add(Context c, String what, long ms) {
        Long v = pending.get(what); pending.put(what, (v == null ? 0 : v) + Math.max(0, ms));
        long now = System.currentTimeMillis();
        if (now - flushedAt < 60000L) return;
        flushedAt = now;
        SharedPreferences p = sp(c);
        int day = (int) (now / 86400000L);
        SharedPreferences.Editor e = p.edit();
        if (p.getInt("cs_day", -1) != day) { for (String k : p.getAll().keySet()) if (k.startsWith("cs_") && !k.equals("cs_day")) e.remove(k); e.putInt("cs_day", day); }
        for (Map.Entry<String, Long> x : pending.entrySet()) e.putLong("cs_" + x.getKey(), (p.getInt("cs_day", -1) == day ? p.getLong("cs_" + x.getKey(), 0) : 0) + x.getValue());
        e.apply();
        pending.clear();
    }

    /** {feature, ms today}, the most first */
    static ArrayList<String[]> today(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        SharedPreferences p = sp(c);
        if (p.getInt("cs_day", -1) != (int) (System.currentTimeMillis() / 86400000L)) return L;
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) if (e.getKey().startsWith("cs_") && e.getValue() instanceof Long) L.add(new String[]{e.getKey().substring(3), String.valueOf(e.getValue())});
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

package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * How often the lock screen is enough: each time the screen comes on locked is a lock view; it ends either in an unlock
 * or with the screen going off again (a glance: what you needed was on the lock). Counted per day (glDay, glViews,
 * glUnlocks, glOnly, glPeeks: lock rows opened to their detail), with the last seven days kept (glHist, "day views
 * unlocks only" per line). The OPS row shows today's share of glances and the week's beside it. ShadeService reports
 * the screen and the unlocks; MetroLock reports a row peeked.
 */
final class Glances {
    private Glances() { }

    static volatile boolean open;                                // a lock view is under way
    static volatile boolean peeked;                              // a lock row was opened to its detail in it

    static SharedPreferences day(Context c) {
        SharedPreferences sp = Prefs.of(c);
        int today = Days.day(System.currentTimeMillis());
        int was = sp.getInt("glDay", -1);
        if (was != today) {
            SharedPreferences.Editor e = sp.edit();
            if (was >= 0 && sp.getInt("glViews", 0) > 0) {
                StringBuilder h = new StringBuilder(was + " " + sp.getInt("glViews", 0) + " " + sp.getInt("glUnlocks", 0) + " " + sp.getInt("glOnly", 0));
                String[] old = sp.getString("glHist", "").split("\n");
                for (int i = 0, n = 0; i < old.length && n < 6; i++) if (!old[i].isEmpty()) { h.append('\n').append(old[i]); n++; }
                e.putString("glHist", h.toString());
            }
            e.putInt("glDay", today).putInt("glViews", 0).putInt("glUnlocks", 0).putInt("glOnly", 0).putInt("glPeeks", 0).commit();
        }
        return sp;
    }

    static void add(SharedPreferences sp, String k) { sp.edit().putInt(k, sp.getInt(k, 0) + 1).apply(); }

    /** the screen came on with the keyguard up */
    static synchronized void on(Context c) { if (open) return; open = true; peeked = false; add(day(c), "glViews"); }

    static synchronized void unlocked(Context c) {
        SharedPreferences sp = day(c);
        add(sp, "glUnlocks");
        if (peeked) add(sp, "glPeeks");
        open = false; peeked = false;
    }

    /** the screen went off: a lock view that ended without an unlock was a glance */
    static synchronized void off(Context c) {
        if (!open) return;
        SharedPreferences sp = day(c);
        add(sp, "glOnly");
        if (peeked) add(sp, "glPeeks");
        open = false; peeked = false;
    }

    static String pct(int part, int all) { return all <= 0 ? "--" : Math.round(100f * part / all) + " %"; }

    /** the OPS row: today's glances out of the lock views, the week's share beside it */
    static HomeData.Row row(Context c) {
        SharedPreferences sp = day(c);
        int v = sp.getInt("glViews", 0), u = sp.getInt("glUnlocks", 0), o = sp.getInt("glOnly", 0), pk = sp.getInt("glPeeks", 0);
        int wv = v, wo = o, days = 1;
        StringBuilder past = new StringBuilder();
        for (String ln : sp.getString("glHist", "").split("\n")) {
            String[] f = ln.trim().split(" ");
            if (f.length < 4) continue;
            try {
                int dv = Integer.parseInt(f[1]), du = Integer.parseInt(f[2]), dn = Integer.parseInt(f[3]);
                wv += dv; wo += dn; days++;
                if (past.length() == 0) past.append("yesterday  ").append(dv).append(" lock views, ").append(du).append(" unlocks, ").append(dn).append(" glances");
            } catch (NumberFormatException ignored) { }
        }
        HomeData.Row r = new HomeData.Row("glances");
        r.value = o + " of " + v + " without unlocking (" + pct(o, v) + ")";
        r.right = days > 1 ? days + " d " + pct(wo, wv) : "";
        r.col = Metro.TEXT;
        r.detail.add(new Object[]{"today  " + v + " lock views, " + u + " unlocks, " + o + " glances", null});
        r.detail.add(new Object[]{"lock rows opened to their detail  " + pk, null});
        // the week as bars: each day's share of lock views that ended without an unlock, oldest first, today last
        java.util.ArrayList<int[]> week = new java.util.ArrayList<int[]>();   // {day, views, only}
        for (String ln : sp.getString("glHist", "").split("\n")) {
            String[] f = ln.trim().split(" ");
            try { if (f.length >= 4) week.add(0, new int[]{Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[3])}); } catch (NumberFormatException ignored) { }
        }
        week.add(new int[]{sp.getInt("glDay", 0), v, o});
        float[] bars = new float[week.size()];
        for (int i = 0; i < bars.length; i++) bars[i] = week.get(i)[1] <= 0 ? 0.01f : Math.max(0.01f, week.get(i)[2] / (float) week.get(i)[1]);
        if (bars.length > 1) r.spark = bars;
        java.text.SimpleDateFormat wd = new java.text.SimpleDateFormat("EEE", Locale.getDefault());
        for (int i = week.size() - 1; i >= 0; i--) {
            int[] dd = week.get(i);
            int n = dd[1] <= 0 ? 0 : Math.round(10f * dd[2] / dd[1]);
            StringBuilder bar = new StringBuilder();
            for (int k = 0; k < 10; k++) bar.append(k < n ? '\u2588' : '\u2591');
            String name = i == week.size() - 1 ? "today" : wd.format(new java.util.Date(Days.start(dd[0])));
            r.detail.add(new Object[]{String.format(Locale.ROOT, "%-5s %s %s  %d of %d", name, bar, pct(dd[2], dd[1]), dd[2], dd[1]), null});
        }
        r.detail.add(new Object[]{"a higher share means the lock answers more without an unlock", null});
        return r;
    }
}

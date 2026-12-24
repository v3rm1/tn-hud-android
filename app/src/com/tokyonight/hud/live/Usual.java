package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/**
 * What you usually open at this hour: from the last 14 days of app launches (Android's usage events), the app you opened on three
 * different days within 45 minutes of now, on the same kind of day (weekday or weekend). One row, a tap opens it. Learnt from launches
 * only, read on the phone, recomputed every 30 minutes off the main thread. pure: rank.
 */
final class Usual {
    private Usual() { }

    static boolean weekend(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); int d = k.get(Calendar.DAY_OF_WEEK); return d == Calendar.SATURDAY || d == Calendar.SUNDAY; }

    static int minute(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); }

    static long dayOf(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); return k.getTimeInMillis(); }

    /** launches {pkg, time}: the package opened on the most days (minDays or more) within windowMin minutes of now, on days of the same kind, not today; null if none */
    static String rank(ArrayList<Object[]> launches, long now, int windowMin, int minDays) {
        HashMap<String, HashSet<Long>> days = new HashMap<String, HashSet<Long>>();
        HashMap<String, Integer> n = new HashMap<String, Integer>();
        boolean we = weekend(now); int nm = minute(now); long today = dayOf(now);
        for (Object[] l : launches) {
            long t = (Long) l[1]; String p = (String) l[0];
            if (dayOf(t) == today || weekend(t) != we || Math.abs(minute(t) - nm) > windowMin) continue;
            HashSet<Long> s = days.get(p); if (s == null) { s = new HashSet<Long>(); days.put(p, s); }
            s.add(dayOf(t)); Integer c = n.get(p); n.put(p, c == null ? 1 : c + 1);
        }
        String best = null; int bd = 0, bn = 0;
        for (Map.Entry<String, HashSet<Long>> e : days.entrySet()) {
            int d = e.getValue().size(), c = n.get(e.getKey());
            if (d >= minDays && (d > bd || (d == bd && c > bn))) { best = e.getKey(); bd = d; bn = c; }
        }
        return best;
    }

    private static volatile long at; private static volatile String pkg, label; private static volatile boolean busy;

    static HomeData.Row row(final Context c) {
        if (!Prefs.of(c).getBoolean("usOn", true)) return null;
        long now = System.currentTimeMillis();
        if (now - at > 1800000L && !busy) {
            busy = true; at = now;
            final Context cc = c.getApplicationContext();
            Bg.run(new Runnable() { public void run() {
                try {
                    android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) cc.getSystemService(Context.USAGE_STATS_SERVICE);
                    long t1 = System.currentTimeMillis();
                    ArrayList<Object[]> L = new ArrayList<Object[]>();
                    if (um != null) {
                        android.app.usage.UsageEvents ev = um.queryEvents(t1 - 14L * 86400000L, t1);
                        android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
                        while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.getEventType() == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) L.add(new Object[]{e.getPackageName(), e.getTimeStamp()}); }
                    }
                    String p = rank(L, t1, 45, 3);
                    if (p != null && (p.equals(cc.getPackageName()) || p.contains("launcher") || p.contains("systemui") || cc.getPackageManager().getLaunchIntentForPackage(p) == null)) p = null;
                    String lb = p;
                    if (p != null) try { lb = cc.getPackageManager().getApplicationLabel(cc.getPackageManager().getApplicationInfo(p, 0)).toString().toLowerCase(Locale.ROOT); } catch (Throwable bad) { lb = p; }
                    pkg = p; label = lb;
                } catch (Throwable e) { Incidents.fail(cc, "usual", e); }
                finally { busy = false; }
            } });
        }
        final String p = pkg;
        if (p == null) return null;
        HomeData.Row r = new HomeData.Row("usual"); r.value = label; r.right = "at this hour"; r.col = HomeData.BLUE;
        r.open = new Runnable() { public void run() { Stage.openPkg(c, p); } };
        return r;
    }
}

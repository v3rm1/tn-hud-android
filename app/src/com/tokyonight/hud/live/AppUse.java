package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;

/**
 * Today's use of each app, for app tiles with nothing else to show: minutes in the foreground since midnight and when it
 * was last used, from Android's usage stats (needs usage access, which the sys sheet's screen time asks for). Read on a
 * worker thread at most every 5 minutes; tiles get the last answer (null until the first one, or without access).
 */
final class AppUse {
    private AppUse() { }

    /** package -> {foreground ms today, last used (wall time)} */
    static volatile HashMap<String, long[]> today;
    static volatile long at; static volatile boolean busy;

    static long[] of(final Context c, String pkg) {
        long now = System.currentTimeMillis();
        if (!busy && now - at > 5 * 60000L) {
            busy = true; at = now;
            final Context ac = c.getApplicationContext();
            new Thread(new Runnable() { public void run() {
                try { today = read(ac); } catch (Throwable ignored) { } finally { busy = false; }
            } }, "tnhud-appuse").start();
        }
        HashMap<String, long[]> m = today;
        return m == null ? null : m.get(pkg);
    }

    static HashMap<String, long[]> read(Context c) {
        android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        if (ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) != android.app.AppOpsManager.MODE_ALLOWED) return null;
        android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        java.util.Map<String, android.app.usage.UsageStats> st = um.queryAndAggregateUsageStats(k.getTimeInMillis(), System.currentTimeMillis());
        HashMap<String, long[]> out = new HashMap<String, long[]>();
        for (java.util.Map.Entry<String, android.app.usage.UsageStats> e : st.entrySet())
            out.put(e.getKey(), new long[]{e.getValue().getTotalTimeInForeground(), e.getValue().getLastTimeUsed()});
        return out;
    }

    /** "41 MIN TODAY", "2 H 5 TODAY"; null when not used today */
    static String todayLine(long[] u) {
        if (u == null || u[0] < 60000) return null;
        long mn = u[0] / 60000;
        return (mn >= 60 ? (mn / 60) + " H " + (mn % 60 == 0 ? "" : (mn % 60) + " ") : mn + " MIN ") + "TODAY";
    }
}

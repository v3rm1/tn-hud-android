package com.tokyonight.hud.live;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;

import java.util.List;

/**
 * Per-app daily time cap (pref "cap_<app.key>" in minutes: 0 = off, else 15/30/60/120).
 * When an app's foreground time today reaches its cap, HudLauncher's pause gate triggers
 * automatically and displays a chamfered usage bar ("42/30 MIN") before opening.
 */
final class AppCap {
    private AppCap() { }

    static final int[] PRESETS = {0, 15, 30, 60, 120};
    static final String[] LABELS = {"No daily limit", "15 minutes / day", "30 minutes / day", "60 minutes / day", "2 hours / day"};

    static int limit(Context c, String key) { return Prefs.num(c, "cap_" + key, 0); }

    static void set(Context c, String key, int min) {
        if (min <= 0) Prefs.of(c).edit().remove("cap_" + key).apply();
        else Prefs.of(c).edit().putInt("cap_" + key, min).apply();
    }

    static int usedTodayMin(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return 0;
        try {
            UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return 0;
            long day0 = HomeData.dayStart(), now = System.currentTimeMillis();
            List<UsageStats> list = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, day0, now);
            if (list == null) return 0;
            long ms = 0;
            for (UsageStats u : list) if (pkg.equals(u.getPackageName()) && u.getLastTimeUsed() >= day0) ms += u.getTotalTimeInForeground();
            return (int) (ms / 60000L);
        } catch (Throwable t) { return 0; }
    }

    static boolean over(Context c, String key, String pkg) {
        int cap = limit(c, key);
        return cap > 0 && usedTodayMin(c, pkg) >= cap;
    }

    /** ASCII progress bar for the pause gate sheet */
    static String bar(int used, int cap) {
        if (cap <= 0) return "";
        int fill = Math.max(0, Math.min(10, Math.round(10f * used / cap)));
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < 10; i++) b.append(i < fill ? '\u2588' : '\u2591');
        return b.append("] ").append(used).append('/').append(cap).append(" MIN").toString();
    }

    static void pick(final HudLauncher l, final HudLauncher.App a) {
        int cur = limit(l, a.key), sel = 0;
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i] == cur) sel = i;
        l.glass().list(a.label + " \u00b7 daily cap", "LIMIT", LABELS, sel, new Glass.Pick() { public void on(int w) {
            if (w < 0 || w >= PRESETS.length) return;
            set(l, a.key, PRESETS[w]);
            Metro.toast(l, PRESETS[w] == 0 ? "Daily limit cleared" : a.label + " capped at " + PRESETS[w] + " min/day");
            l.filter();
        } }).show();
    }
}

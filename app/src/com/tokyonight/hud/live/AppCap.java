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
    static final int DEFAULT_DOOM_MIN = 30;
    static final String[] DOOMSCROLL_PKGS = {
        "com.instagram.android",
        "com.facebook.katana",
        "org.joinmastodon.android",
        "app.tusky",
        "com.reddit.frontpage",
        "xyz.blueskyweb.app",
        "com.instagram.barcelona"
    };

    static boolean isDefaultDoomscroll(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (String p : DOOMSCROLL_PKGS) if (p.equals(pkg)) return true;
        return false;
    }

    static int limit(Context c, String key) { return Prefs.num(c, "cap_" + key, 0); }

    static int limit(Context c, String key, String pkg) {
        android.content.SharedPreferences sp = Prefs.of(c);
        String k = "cap_" + key;
        if (sp.contains(k)) return Prefs.num(sp, k, 0);
        return isDefaultDoomscroll(pkg) ? DEFAULT_DOOM_MIN : 0;
    }

    static void set(Context c, String key, int min) { set(c, key, null, min); }

    static void set(Context c, String key, String pkg, int min) {
        String k = "cap_" + key;
        if (min <= 0) {
            if (isDefaultDoomscroll(pkg)) Prefs.of(c).edit().putInt(k, 0).apply();
            else Prefs.of(c).edit().remove(k).apply();
        } else {
            Prefs.of(c).edit().putInt(k, min).apply();
        }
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
        int cap = limit(c, key, pkg);
        return cap > 0 && usedTodayMin(c, pkg) >= cap;
    }

    /** true once usage hits 80% of the daily cap (gentle pause gate trigger) */
    static boolean approachingOrOver(Context c, String key, String pkg) {
        int cap = limit(c, key, pkg);
        return cap > 0 && usedTodayMin(c, pkg) * 100 >= cap * 80;
    }

    /** calm, data-grounded mono pause line citing today's own stats */
    static String pauseQuote(Context c, String label, int used, int cap) {
        if (cap <= 0) return "";
        int pct = Math.round(100f * used / cap);
        long now = System.currentTimeMillis();
        try {
            for (HomeData.Item e : HomeData.events(c)) {
                if (!e.allDay && e.at > now && e.at - now <= 90 * 60000L) {
                    return pct + "% OF CAP \u00b7 NEXT: " + e.title.toUpperCase(java.util.Locale.getDefault()) + " AT " + Day.hm(e.at);
                }
            }
        } catch (Throwable ignored) { }
        try {
            java.util.HashMap<Integer, Long> pd = FocusTimer.perDay(FocusTimer.sessions(c));
            Long fm = pd.get(Days.day(now));
            if (fm != null && fm >= 15) return pct + "% OF CAP \u00b7 YOU FOCUSED " + fm + "M TODAY \u2014 PROTECT IT";
        } catch (Throwable ignored) { }
        try {
            int open = 0;
            for (String[] g : Tasks.all(c)) if (!"1".equals(g[0])) open++;
            if (open > 0) return pct + "% OF CAP \u00b7 " + open + " OPEN TASK" + (open == 1 ? "" : "S") + " WAITING";
        } catch (Throwable ignored) { }
        return pct >= 100 ? "DAILY CAP REACHED (" + used + "/" + cap + "M) \u2014 STILL WORTH OPENING?" : pct + "% OF TODAY'S " + cap + "M CAP \u2014 BREATHE FIRST";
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
        final String pkg = a.cn.getPackageName();
        int cur = limit(l, a.key, pkg), sel = 0;
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i] == cur) sel = i;
        l.glass().list(a.label + " \u00b7 daily cap", "LIMIT", LABELS, sel, new Glass.Pick() { public void on(int w) {
            if (w < 0 || w >= PRESETS.length) return;
            set(l, a.key, pkg, PRESETS[w]);
            Metro.toast(l, PRESETS[w] == 0 ? "Daily limit cleared" : a.label + " capped at " + PRESETS[w] + " min/day");
            l.filter();
        } }).show();
    }
}

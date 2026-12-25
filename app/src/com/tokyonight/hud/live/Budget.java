package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * A daily screen-time budget per kind of app. Every app falls in one category: the one it declares to Android
 * (ApplicationInfo.category: social, video, games, audio, news, images, maps, productivity), "chat" for the messaging
 * apps the home already knows (HomeData.COMMS), else "other". Each category has a budget in minutes a day (pref
 * bgCat_<name>, 0 off; social, video and games start at an hour, news at half an hour). Today's use comes from AppUse
 * (Android's usage stats; TN-HUD and the launchers don't count). The dock gets a "screen" row once a category reaches
 * 80 % of its budget, with each category's use and its top apps, and a 30-minute focus one tap away; the dial draws the
 * fullest budget as a thin arc inside the day ring (worst).
 */
final class Budget {
    private Budget() { }

    static final String[] CATS = {"social", "video", "games", "chat", "news", "audio", "images", "maps", "productivity", "other"};
    static final int[] DEF = {60, 60, 60, 0, 30, 0, 0, 0, 0, 0};

    static int budget(SharedPreferences sp, int cat) { return sp.getInt("bgCat_" + CATS[cat], DEF[cat]); }

    static final HashMap<String, Integer> catC = new HashMap<String, Integer>();

    static int category(Context c, String pkg) {
        synchronized (catC) { Integer k = catC.get(pkg); if (k != null) return k; }
        int k = 9;
        if (HomeData.COMMS.contains(pkg)) k = 3;
        else try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0);
            switch (ai.category) {
                case ApplicationInfo.CATEGORY_SOCIAL: k = 0; break;
                case ApplicationInfo.CATEGORY_VIDEO: k = 1; break;
                case ApplicationInfo.CATEGORY_GAME: k = 2; break;
                case ApplicationInfo.CATEGORY_NEWS: k = 4; break;
                case ApplicationInfo.CATEGORY_AUDIO: k = 5; break;
                case ApplicationInfo.CATEGORY_IMAGE: k = 6; break;
                case ApplicationInfo.CATEGORY_MAPS: k = 7; break;
                case ApplicationInfo.CATEGORY_PRODUCTIVITY: k = 8; break;
                default: k = 9;
            }
            if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) k = 2;
        } catch (Throwable ignored) { }
        synchronized (catC) { catC.put(pkg, k); }
        return k;
    }

    /** the launchers (TN-HUD itself, One UI's): time on a home screen isn't an app's */
    static boolean counted(String pkg) {
        return !pkg.equals("com.tokyonight.hud.live") && !pkg.equals("com.sec.android.app.launcher") && !pkg.equals("com.android.systemui")
                && !pkg.equals("com.google.android.apps.nexuslauncher") && !pkg.equals("android");
    }

    /** today's foreground minutes per category, and each category's apps with their minutes, most first */
    static long[] perCat(Context c, Map<String, long[]> use, ArrayList<ArrayList<Object[]>> apps) {
        long[] ms = new long[CATS.length];
        for (int i = 0; i < CATS.length; i++) apps.add(new ArrayList<Object[]>());
        if (use == null) return ms;
        for (Map.Entry<String, long[]> e : use.entrySet()) {
            long t = e.getValue()[0];
            if (t < 60000L || !counted(e.getKey())) continue;
            int k = category(c, e.getKey());
            ms[k] += t;
            apps.get(k).add(new Object[]{e.getKey(), t});
        }
        for (ArrayList<Object[]> L : apps)
            java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Long.compare((Long) b[1], (Long) a[1]); } });
        return ms;
    }

    static volatile float worst = -1;                            // the fullest budget's share used (1 = all of it), -1 none
    static volatile int worstCat = -1;

    static String label(Context c, String pkg) {
        try { return String.valueOf(c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0))).toLowerCase(java.util.Locale.getDefault()); }
        catch (Throwable t) { return pkg.substring(pkg.lastIndexOf('.') + 1); }
    }

    /** the dock's row once a category is at 80 % of its budget, else null */
    static HomeData.Row row(final Context c, final MetroStart ms) {
        AppUse.of(c, "");                                        // reads again in the background every 5 minutes
        Map<String, long[]> use = AppUse.today;
        if (use == null) { worst = -1; return null; }
        SharedPreferences sp = Prefs.of(c);
        ArrayList<ArrayList<Object[]>> apps = new ArrayList<ArrayList<Object[]>>();
        long[] ms0 = perCat(c, use, apps);
        float w = -1; int wc = -1;
        for (int i = 0; i < CATS.length; i++) {
            int b = budget(sp, i);
            if (b <= 0) continue;
            float f = ms0[i] / (b * 60000f);
            if (f > w) { w = f; wc = i; }
        }
        worst = w; worstCat = wc;
        if (wc < 0 || w < 0.8f) return null;
        HomeData.Row r = new HomeData.Row("screen");
        r.value = CATS[wc] + " " + Ops.dur(ms0[wc]) + " of " + Ops.min(budget(sp, wc));
        r.col = w >= 1 ? HomeData.RED : HomeData.ORANGE;
        r.right = w >= 1 ? "over by " + Ops.dur(ms0[wc] - budget(sp, wc) * 60000L) : Ops.dur(budget(sp, wc) * 60000L - ms0[wc]) + " left";
        for (int i = 0; i < CATS.length; i++) {
            if (ms0[i] < 60000L) continue;
            int b = budget(sp, i);
            StringBuilder t = new StringBuilder(CATS[i]).append("  ").append(Ops.dur(ms0[i])).append(b > 0 ? " / " + Ops.min(b) : "").append("  ");
            int n = 0;
            for (Object[] a : apps.get(i)) { if (n == 3) break; t.append(n > 0 ? ", " : "").append(label(c, (String) a[0])).append(' ').append(Ops.dur((Long) a[1])); n++; }
            r.detail.add(new Object[]{t.toString(), null});
        }
        r.detail.add(new Object[]{FocusTimer.running(c) ? "focus is on until " + Day.hm(FocusTimer.until(c)) : "start 30 minutes of focus", new Runnable() { public void run() {
            if (!FocusTimer.running(c)) Metro.toast(c, FocusTimer.start(c, 30) ? "Focus for 30 minutes" : "Couldn't start focus: it needs Do Not Disturb access");
            if (ms != null && ms.homeView != null) ms.homeView.refresh(true);
        } }});
        r.open = new Runnable() { public void run() { Actions.run(ms != null ? ms.l : c, "insights"); } };
        return r;
    }

    /** minutes of apps on screen today, 0 without usage access */
    static long screenMinToday(Context c) {
        try {
            android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return 0;
            long day0 = HomeData.dayStart(), now = System.currentTimeMillis();
            java.util.List<android.app.usage.UsageStats> list = usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, day0, now);
            if (list == null) return 0;
            long sum = 0;
            for (android.app.usage.UsageStats u : list) if (u.getLastTimeUsed() >= day0) sum += u.getTotalTimeInForeground();
            return sum / 60000L;
        } catch (Throwable t) { return 0; }
    }
}

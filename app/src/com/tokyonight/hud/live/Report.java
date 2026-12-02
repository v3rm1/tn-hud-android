package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The week in review (Insights › Week, and a Sunday-evening tile on now): sleep, steps, screen time and daylight from
 * Body's daily history (this week's seven days against the seven before), screen time by place (Spots), the walks
 * (Tracker) and the spending (Money). And the battery forecast: when it is likely to run out at today's learnt drain,
 * and the app that used the most since the last charge (AppPower, through Shizuku).
 */
final class Report {
    static volatile ArrayList<String[]> weekCache; static volatile long weekAt;
    static volatile String fcCache; static volatile long fcAt;

    /** {label, this week, against last week (or "")}; worked out at most every five minutes */
    static ArrayList<String[]> week(Context c) {
        if (weekCache != null && System.currentTimeMillis() - weekAt < 5 * 60000L) return weekCache;
        weekCache = week0(c); weekAt = System.currentTimeMillis();
        return weekCache;
    }

    static ArrayList<String[]> week0(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        ArrayList<float[]> days = new ArrayList<float[]>();      // {sleep, steps, screen, daylight}
        for (String x : c.getSharedPreferences("hud", Context.MODE_PRIVATE).getString("bdHist", "").split(";")) {
            String[] f = x.split(":");
            if (f.length < 6) continue;
            try { days.add(new float[]{Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5])}); } catch (NumberFormatException ignored) { }
        }
        String[] lab = {"Sleep a night", "Steps a day", "Screen a day", "Daylight a day"};
        for (int k = 0; k < 4; k++) {
            float a = avg(days, k, 0), b = avg(days, k, 7);
            if (Float.isNaN(a)) continue;
            L.add(new String[]{lab[k], fmt(k, a), Float.isNaN(b) ? "" : change(k, a - b)});
        }
        for (Spots.ByPlace bp : Spots.byPlace(c)) {
            if (bp.screen < 10) continue;
            String nm = bp.place.substring(0, 1).toUpperCase(Locale.getDefault()) + bp.place.substring(1);
            L.add(new String[]{"Screen at " + nm, hm(bp.screen), ""});
        }
        float km = 0, kmB = 0;
        for (Tracker.Track t : Tracker.week(c, 0)) km += t.km;
        for (Tracker.Track t : Tracker.week(c, 1)) kmB += t.km;
        if (km > 0 || kmB > 0) L.add(new String[]{"On foot and wheels", String.format(Locale.US, "%.1f km", km), kmB > 0 ? String.format(Locale.US, "%+.1f km", km - kmB) : ""});
        try {
            Object[] ws = Money.weekSum(c);
            float sp = (Float) ws[0];
            if (sp > 0) L.add(new String[]{"Spent", Money.eur(sp), ""});
        } catch (Throwable ignored) { }
        return L;
    }

    /** the mean of field k over seven days, skip days back from the newest (NaN when fewer than three kept) */
    static float avg(ArrayList<float[]> days, int k, int skip) {
        float s = 0; int n = 0;
        for (int i = days.size() - 1 - skip; i >= 0 && i >= days.size() - 7 - skip; i--) { float v = days.get(i)[k]; if (v > 0) { s += v; n++; } }
        return n < 3 ? Float.NaN : s / n;
    }

    static String hm(long min) { return min >= 60 ? min / 60 + " h " + min % 60 + " min" : min + " min"; }

    static String fmt(int k, float v) { return k == 1 ? String.format(Locale.US, "%,.0f", v) : hm(Math.round(v)); }

    static String change(int k, float d) {
        if (k == 1) return Math.abs(d) < 200 ? "as last week" : String.format(Locale.US, "%+,.0f", d);
        int m = Math.round(d);
        return Math.abs(m) < 10 ? "as last week" : (m > 0 ? "+" : "−") + hm(Math.abs(m));
    }

    /** "EMPTY ABOUT 21:40 · YOUTUBE 18 %" (on battery), or null */
    static String forecast(Context c, HudRenderer.Data d) {
        if (System.currentTimeMillis() - fcAt < 60000L) return fcCache;
        fcAt = System.currentTimeMillis();
        return fcCache = forecast0(c, d);
    }

    static String forecast0(Context c, HudRenderer.Data d) {
        long u = Learn.batteryUntil(c, d);
        if (u < 0) return null;
        AppPower.refresh(c);
        String top = null; float tv = 0;
        for (java.util.Map.Entry<String, Float> e : AppPower.pct.entrySet()) if (e.getValue() > tv && !e.getKey().startsWith("com.android.") && !e.getKey().equals("android")) { tv = e.getValue(); top = e.getKey(); }
        String app = null;
        if (top != null && tv >= 3) try { app = String.valueOf(c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(top, 0))); } catch (Throwable ignored) { }
        boolean today = Day.sameDay(u, 0);
        return "EMPTY " + (today ? "ABOUT " : "TOMORROW ") + Day.hm(u) + (app == null ? "" : String.format(Locale.US, " · %s %.0f %%", app.toUpperCase(Locale.getDefault()), tv));
    }
}

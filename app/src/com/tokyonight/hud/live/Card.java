package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;

/**
 * The model's report card (CardAct): how well what TN-HUD learns predicts you, from outcomes it already sees.
 *   guesses      the app list's grid for now: each launch from it is a hit or a miss, by day (14 days) and by the rank
 *                of the app that was opened (the top guess, the top four, the grid)
 *   calibration  before each outcome, the probability the model gave it: a notification being opened (its app's Beta
 *                mean) and a now tile being tapped rather than refused (that tile's Beta mean in this context); ten
 *                bins of predicted against observed, and the expected calibration error
 *   habits       the now tiles' Beta means against a baseline kept a week earlier: what gained and lost weight
 * Counts fade slowly (about the last 500 outcomes per series). Kept in TN-HUD's preferences, never sent.
 */
final class Card {
    private Card() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ---------------------------------------------------------------- recording (from Learn)

    /** a launch after the grid was shown: rank 0..n-1 of the opened app, -1 when it wasn't in the grid */
    static synchronized void guess(Context c, int rank) {
        SharedPreferences p = sp(c);
        int today = Days.day(System.currentTimeMillis());
        ArrayList<int[]> d = days(p);
        int[] t = d.isEmpty() || d.get(d.size() - 1)[0] != today ? null : d.get(d.size() - 1);
        if (t == null) { t = new int[]{today, 0, 0}; d.add(t); }
        if (rank >= 0) t[1]++;
        t[2]++;
        while (d.size() > 14 || (!d.isEmpty() && today - d.get(0)[0] >= 14)) d.remove(0);
        StringBuilder b = new StringBuilder();
        for (int[] x : d) { if (b.length() > 0) b.append(';'); b.append(x[0]).append(' ').append(x[1]).append(' ').append(x[2]); }
        float[] r = floats(p.getString("cdRank", ""), 9);
        for (int i = 0; i < 9; i++) r[i] *= 0.99f;
        r[rank >= 0 && rank < 8 ? rank : 8] += 1;
        p.edit().putString("cdDays", b.toString()).putString("cdRank", join(r)).apply();
    }

    /** an outcome the model had given probability pr; src "n" notifications, "t" now tiles */
    static synchronized void calib(Context c, String src, float pr, boolean hit) {
        SharedPreferences p = sp(c);
        String key = "cdCal_" + src;
        float[] v = floats(p.getString(key, ""), 20);                 // ten bins of {count}, then ten of {hits}
        for (int i = 0; i < 20; i++) v[i] *= 0.998f;
        int b = Math.max(0, Math.min(9, (int) (pr * 10)));
        v[b] += 1; if (hit) v[10 + b] += 1;
        p.edit().putString(key, join(v)).apply();
    }

    // ---------------------------------------------------------------- reading (CardAct)

    static ArrayList<int[]> days(SharedPreferences p) {
        ArrayList<int[]> d = new ArrayList<int[]>();
        for (String s : p.getString("cdDays", "").split(";")) {
            String[] f = s.trim().split(" ");
            if (f.length == 3) try { d.add(new int[]{Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2])}); } catch (NumberFormatException ignored) { }
        }
        return d;
    }

    static float[] rank(Context c) { return floats(sp(c).getString("cdRank", ""), 9); }

    static float[] cal(Context c, String src) { return floats(sp(c).getString("cdCal_" + src, ""), 20); }

    /** expected calibration error: the count-weighted mean gap between predicted (bin centre) and observed; -1 when empty */
    static float ece(float[] v) {
        float n = 0, e = 0;
        for (int i = 0; i < 10; i++) { if (v[i] < 0.5f) continue; n += v[i]; e += v[i] * Math.abs(v[10 + i] / v[i] - (i + 0.5f) / 10f); }
        return n < 1 ? -1 : e / n;
    }

    static float total(float[] v) { float n = 0; for (int i = 0; i < 10; i++) n += v[i]; return n; }

    /** {name, context, mean before, mean now}: the now tiles whose Beta mean moved most since the week's baseline */
    static ArrayList<Object[]> moves(Context c) {
        SharedPreferences p = sp(c);
        HashMap<String, float[]> now = ab(p.getString("lnAB", "")), then = ab(p.getString("lnABSnap", ""));
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        for (java.util.Map.Entry<String, float[]> e : now.entrySet()) {
            float[] a = e.getValue(), b = then.get(e.getKey());
            if (a[0] + a[1] < 2) continue;
            float m1 = (1 + a[0]) / (2 + a[0] + a[1]), m0 = b == null ? 0.5f : (1 + b[0]) / (2 + b[0] + b[1]);
            if (Math.abs(m1 - m0) < 0.08f) continue;
            int bar = e.getKey().indexOf('|');
            L.add(new Object[]{name(c, e.getKey().substring(bar + 1)), context(e.getKey().substring(0, bar)), m0, m1});
        }
        Collections.sort(L, new Comparator<Object[]>() { public int compare(Object[] x, Object[] y) {
            return Float.compare(Math.abs((Float) y[3] - (Float) y[2]), Math.abs((Float) x[3] - (Float) x[2])); } });
        return new ArrayList<Object[]>(L.subList(0, Math.min(8, L.size())));
    }

    static HashMap<String, float[]> ab(String s) {
        HashMap<String, float[]> m = new HashMap<String, float[]>();
        for (String ln : s.split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length != 5) continue;
            try { m.put(f[0] + "|" + f[1], new float[]{Float.parseFloat(f[2]), Float.parseFloat(f[3])}); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    /** "a:pkg/cls" is an app, "k:12[:key]" a tile kind */
    static String name(Context c, String key) {
        if (key.startsWith("a:")) {
            String cn = key.substring(2), pkg = cn.contains("/") ? cn.substring(0, cn.indexOf('/')) : cn;
            try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Throwable t) { return pkg; }
        }
        if (key.startsWith("k:")) {
            String[] f = key.split(":");
            try { return MetroStart.kindName(Integer.parseInt(f[1])); } catch (Throwable t) { return key; }
        }
        return key;
    }

    /** "hmw" (place, part of day, weekday; a named place is "n" + its name): "home · morning · weekday" */
    static String context(String cx) {
        if (cx.length() < 3) return cx;
        String pl = cx.substring(0, cx.length() - 2);
        char pt = cx.charAt(cx.length() - 2), wk = cx.charAt(cx.length() - 1);
        String place = pl.equals("h") ? "home" : pl.equals("w") ? "work" : pl.equals("o") ? "out" : pl.equals("k") ? "known Wi-Fi"
                : pl.startsWith("n") && pl.length() > 1 ? pl.substring(1) : "a learnt place";
        String part = pt == 'n' ? "night" : pt == 'm' ? "morning" : pt == 'd' ? "day" : pt == 'e' ? "evening" : "late";
        return place + " · " + part + " · " + (wk == 'W' ? "weekend" : "weekday");
    }

    static float[] floats(String s, int n) {
        float[] v = new float[n];
        String[] f = s.split(",");
        for (int i = 0; i < n && i < f.length; i++) try { v[i] = Float.parseFloat(f[i]); } catch (NumberFormatException ignored) { }
        return v;
    }

    static String join(float[] v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(String.format(Locale.US, "%.2f", v[i])); }
        return b.toString();
    }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * When you get such things done. Each task ticked off is noted with its time and place (pref dnLog, the last 200); an open one gets the free
 * time where similar ones were done most, "similar" being the words they share, and where you are likely to be at the place they were done
 * at (Forecast's plays). Below five notes, or when no hour stands out, it goes into the first gap as before. DayPlan lays out the day anew
 * each time it is read, so a task moves on by itself when the day slips. Pure but for the last part (DoingTest).
 */
final class Doing {
    private Doing() { }
    static final int LEAST = 5; private static final int MOST = 200; private static final long M = 60000L, STEP = 15 * M;

    static final class Done { long at; String place, text; Done(long at, String place, String text) { this.at = at; this.place = place; this.text = text; } }

    static ArrayList<Done> list(String s) {
        ArrayList<Done> L = new ArrayList<Done>();
        for (String l : s.split("\n")) { String[] f = l.split("\t", 3); if (f.length == 3 && f[0].matches("\\d+")) L.add(new Done(Long.parseLong(f[0]) * M, f[1], f[2])); }
        return L;
    }
    static String keep(List<Done> L) { StringBuilder b = new StringBuilder(); for (int i = Math.max(0, L.size() - MOST); i < L.size(); i++) b.append(L.get(i).at / M).append('\t').append(L.get(i).place).append('\t').append(L.get(i).text).append('\n'); return b.toString(); }

    private static HashSet<String> words(String s) { HashSet<String> w = new HashSet<String>(); for (String x : s.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}]+")) if (x.length() > 2) w.add(x.length() > 5 ? x.substring(0, 5) : x); return w; }

    /** 0.15 for any two tasks, up to 1 for the same words */
    static double like(String a, String b) {
        HashSet<String> x = words(a), y = words(b); int all = x.size() + y.size();
        x.retainAll(y);
        return 0.15 + 0.85 * (all == 0 ? 0 : 2.0 * x.size() / all);
    }

    /** where you may be: how likely at a place at a time; -1 where nothing is known */
    interface Where { double at(String place, long t); }

    /** the notes as one task sees them, worked out once for all the times tried */
    static final class Fit {
        final double[] v; final int[] minute; final boolean[] weekend; final java.util.HashMap<String, Double> place = new java.util.HashMap<String, Double>(); double all;
        Fit(List<Done> L, String task) {
            int n = L.size(); v = new double[n]; minute = new int[n]; weekend = new boolean[n];
            for (int i = 0; i < n; i++) {
                Done d = L.get(i); Double had = place.get(d.place);
                v[i] = like(task, d.text); minute[i] = Usual.minute(d.at); weekend[i] = Usual.weekend(d.at);
                all += v[i];
                place.put(d.place, (had == null ? 0 : had) + v[i]);
            }
        }
        /** how much a time is one for this task, about 1 on average over the waking day */
        double at(long t, Where w) {
            double s = 0, n = 0, there = 0; int m = Usual.minute(t); boolean we = Usual.weekend(t);
            for (int i = 0; i < v.length; i++) {
                double k = v[i] * (weekend[i] == we ? 1 : 0.4), g = Math.abs(minute[i] - m); g = Math.min(g, 1440 - g);
                n += k;
                s += k * Math.exp(-g * g / (2 * 75.0 * 75)) * 960 / 188;       // 188: what lies under that bell
            }
            if (n == 0) return 1;
            for (String p : place.keySet()) { double q = w == null || p.isEmpty() ? -1 : w.at(p, t); there += place.get(p) * (q < 0 ? 1 : 0.2 + 0.8 * q); }
            return s / n * (there / all);
        }
    }

    /** {gap, start} of the best place for a task in the free time, or null when it fits nowhere. The first that fits, unless another hour is clearly better */
    static long[] slot(List<long[]> gaps, long len, long by, List<Done> L, String task, Where w) {
        long[] first = null, best = null; double most = 0, had = 0; Fit fit = L.size() < LEAST ? null : new Fit(L, task);
        for (int i = 0; i < gaps.size(); i++) for (long t = gaps.get(i)[0]; t + len <= Math.min(gaps.get(i)[1], by); t += STEP) {
            if (fit == null) return new long[]{i, t};
            double f = fit.at(t + len / 2, w);
            if (first == null) { first = new long[]{i, t}; had = f; }
            if (f > most) { most = f; best = new long[]{i, t}; }
        }
        return first == null || most < 1.2 || most < 1.3 * had ? first : best;
    }

    /** one task to place: by when at the latest */
    static final class Want { final String name; final long len, by; Want(String name, long len, long by) { this.name = name; this.len = len; this.by = by; } }
    /** the starts of several tasks, 0 for one that gives way. They go in as they come, unless another order lets more of them in, or suits them clearly better (all orders are tried up to five tasks) */
    static long[] pack(List<long[]> free, List<Want> W, List<Done> L, Where w) {
        int n = W.size(); int[] o = new int[n]; for (int i = 0; i < n; i++) o[i] = i; java.util.HashMap<Long, Double> known = new java.util.HashMap<Long, Double>(); Fit[] fit = new Fit[n]; for (int i = 0; i < n && L.size() >= LEAST; i++) fit[i] = new Fit(L, W.get(i).name);
        double[] best = {0}; long[] r = put(free, W, o, fit, w, known, best); if (n < 2 || n > 5) return r;
        int[] c = new int[n]; for (int i = 0; i < n; ) { if (c[i] < i) { int a = i % 2 == 0 ? 0 : c[i], x = o[a]; o[a] = o[i]; o[i] = x; double[] v = {0}; long[] q = put(free, W, o, fit, w, known, v); if (v[0] > best[0] + 0.3) { best = v; r = q; } c[i]++; i = 0; } else c[i++] = 0; }
        return r;
    }
    private static long[] put(List<long[]> free, List<Want> W, int[] order, Fit[] fit, Where w, java.util.HashMap<Long, Double> known, double[] worth) {
        ArrayList<long[]> gaps = new ArrayList<long[]>(); for (long[] g : free) gaps.add(g.clone()); long[] r = new long[order.length];
        for (int i : order) {
            Want t = W.get(i); long[] first = null, best = null; double most = 0, had = 0;
            all: for (int g = 0; g < gaps.size(); g++) for (long at = gaps.get(g)[0]; at + t.len <= Math.min(gaps.get(g)[1], t.by); at += STEP) {
                if (fit[i] == null) { first = new long[]{g, at}; break all; }
                long key = at / M * 8 + i; Double f = known.get(key); if (f == null) known.put(key, f = fit[i].at(at + t.len / 2, w));
                if (first == null) { first = new long[]{g, at}; had = f; } if (f > most) { most = f; best = new long[]{g, at}; }
            }
            if (first == null) continue; boolean own = fit[i] != null && most >= 1.2 && most >= 1.3 * had; long[] s = own ? best : first; r[i] = s[1]; worth[0] += 10 + (fit[i] == null ? 0 : Math.min(3, own ? most : had)); take(gaps, (int) s[0], s[1], s[1] + t.len);
        }
        return r;
    }

    /** the gap without the stretch taken, and five minutes after it */
    static void take(ArrayList<long[]> gaps, int i, long from, long to) {
        long[] g = gaps.remove(i); long next = DayPlan.roundUp(to + 5 * M);
        if (next < g[1]) gaps.add(i, new long[]{next, g[1]});
        if (from - 5 * M > g[0]) gaps.add(i, new long[]{g[0], from - 5 * M});
    }

    // ---------------------------------------------------------------- on the phone

    static ArrayList<Done> all(Context c) { return list(Prefs.str(c, "dnLog", "")); }
    /** ticked off, or open again after a slip */
    static void ticked(Context c, String text, boolean done) {
        ArrayList<Done> L = all(c); String t = Tasks.clean(text);
        if (done) L.add(new Done(System.currentTimeMillis(), Places.nowAt == null ? "" : Places.nowAt.replace('\t', ' '), t));
        else for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).text.equals(t)) { L.remove(i); break; }
        Prefs.of(c).edit().putString("dnLog", keep(L)).apply();
    }
    static Where where() {
        final Ahead.Plays p = Forecast.plays();
        final java.util.HashMap<Long, ArrayList<Object[]>> known = new java.util.HashMap<Long, ArrayList<Object[]>>();
        return p == null ? null : new Where() { public double at(String place, long t) {
            long q = t / STEP; ArrayList<Object[]> w = known.get(q);
            if (w == null) known.put(q, w = p.where(t));
            if (w.isEmpty()) return -1;
            for (Object[] x : w) if (x[0].equals(place)) return (Double) x[1];
            return 0;
        } };
    }
}

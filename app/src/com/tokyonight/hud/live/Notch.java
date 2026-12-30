package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sliders with a memory: over the values you stopped at here before lies a curve (each a bell, the older the lower), and its peaks are soft
 * notches. Near one the finger is drawn in, between them it moves freely. Each slider has its own at each place; pref lnZ_notch "slider|place
 * TAB parts of a thousand", the last fourteen. peaks and pull are pure (NotchTest).
 */
final class Notch {
    private Notch() { }
    private static final int MOST = 14, STEPS = 200; private static final double WIDE = 0.028, AGE = 0.93, LEAST = 1.4;

    /** how high the curve stands at a value, 0..1; the last one weighs 1 */
    static double at(List<Integer> had, double x) { double s = 0; int n = had.size(); for (int i = 0; i < n; i++) { double o = (x - had.get(i) / 1000.0) / WIDE; s += Math.pow(AGE, n - 1 - i) * Math.exp(-o * o / 2); } return s; }
    /** {value, height} of each notch: where you stopped about twice or more */
    static ArrayList<double[]> peaks(List<Integer> had) {
        ArrayList<double[]> r = new ArrayList<double[]>(); if (had.size() < 2) return r; double a = -1, b = at(had, 0);
        for (int i = 0; i <= STEPS; i++) { double c = i == STEPS ? -1 : at(had, (i + 1) / (double) STEPS); if (b >= LEAST && b > a && b >= c) r.add(new double[]{i / (double) STEPS, b}); a = b; b = c; }
        return r;
    }
    /** where the slider stands when the finger is at x: drawn to a notch that is near, the more the nearer */
    static double pull(List<double[]> notches, double x) {
        for (double[] p : notches) { double w = Math.min(0.055, 0.016 + 0.01 * p[1]), q = (x - p[0]) / w; if (Math.abs(q) < 1) return p[0] + Math.signum(q) * Math.pow(Math.abs(q), 4) * w; }
        return x;
    }
    static boolean on(List<double[]> notches, double x) { for (double[] p : notches) if (Math.abs(p[0] - x) < 0.004) return true; return false; }

    static LinkedHashMap<String, ArrayList<Integer>> list(String s) {
        LinkedHashMap<String, ArrayList<Integer>> m = new LinkedHashMap<String, ArrayList<Integer>>();
        for (String l : s.split("\n")) { String[] f = l.split("\t"); if (f.length != 2) continue; ArrayList<Integer> v = new ArrayList<Integer>(); for (String x : f[1].split(",")) v.add(Integer.parseInt(x)); m.put(f[0], v); }
        return m;
    }
    static String keep(Map<String, ArrayList<Integer>> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<String, ArrayList<Integer>> e : m.entrySet()) { b.append(e.getKey()).append('\t'); for (int i = 0; i < e.getValue().size(); i++) b.append(i == 0 ? "" : ",").append(e.getValue().get(i)); b.append('\n'); } return b.toString(); }
    static void add(LinkedHashMap<String, ArrayList<Integer>> m, String k, double v) {
        ArrayList<Integer> L = m.remove(k); if (L == null) L = new ArrayList<Integer>(); L.add((int) Math.round(Math.max(0, Math.min(1, v)) * 1000)); while (L.size() > MOST) L.remove(0); m.put(k, L);
        while (m.size() > 60) m.remove(m.keySet().iterator().next());
    }

    // ---------------------------------------------------------------- on the phone, main thread

    static boolean on(Context c) { return Prefs.of(c).getBoolean("ntOn", true); }
    private static LinkedHashMap<String, ArrayList<Integer>> had;
    private static LinkedHashMap<String, ArrayList<Integer>> had(Context c) { if (had == null) had = list(Prefs.str(c, "lnZ_notch", "")); return had; }
    private static String key(Context c, String slider) { return slider + "|" + Morph.ctx(c, HudBus.data)[5].replace('\t', ' '); }
    /** the notches of a slider here; asked once as it comes up, so that they stay while the finger is on it */
    static ArrayList<double[]> here(Context c, String slider) { ArrayList<Integer> L = on(c) ? had(c).get(key(c, slider)) : null; return L == null ? new ArrayList<double[]>() : peaks(L); }
    static void stopped(Context c, String slider, double v) { if (!on(c)) return; add(had(c), key(c, slider), v); Prefs.of(c).edit().putString("lnZ_notch", keep(had(c))).apply(); }
    static int known(Context c) { int n = 0; for (ArrayList<Integer> L : had(c).values()) n += peaks(L).size(); return n; }
    static void forget() { had = null; }
}

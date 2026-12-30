package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Where your fingers really land on the letters. For each letter the mean of how far beside its middle you hit it (in key widths and heights,
 * nothing else: no text, no times) moves the place a touch is judged from. Near the edge of a key the letter that is likelier next in the word
 * weighs in too; well inside a key nothing can take a touch from it. Learnt from finished words that were not corrected, and from a letter
 * deleted and typed again beside it: that touch was meant for the second one. Pref lnZ_keys; never read or learnt in password fields.
 * at, add, next, list and keep are pure (OwnTest).
 */
final class Thumb {
    private Thumb() { }
    static final class Off { float x, y, n; }
    /** the part of a key that is only its own, either side of the middle; how wide the fingers scatter; touches before a letter has a place of its own */
    static final float CORE_X = 0.28f, CORE_Y = 0.32f, WIDE = 0.32f, HIGH = 0.40f, OWN = 20; private static final double MOST = 1.2;

    /** the key a touch was meant for: its index among the letters, or `hit`, the one drawn there. dx, dy: from each key's middle, in its widths and heights; next: how likely each letter is now, or null */
    static int at(char[] c, float[] dx, float[] dy, int hit, Map<Character, Off> own, double[] next) {
        if (hit < 0 || Math.abs(dx[hit]) < CORE_X && Math.abs(dy[hit]) < CORE_Y) return hit;
        int b = hit; double best = -1e9;
        for (int i = 0; i < c.length; i++) {
            if (Math.abs(dx[i]) > 1 || Math.abs(dy[i]) > 1) continue;
            float[] o = off(own, c[i]); double x = (dx[i] - o[0]) / WIDE, y = (dy[i] - o[1]) / HIGH, s = -(x * x + y * y) / 2 + (next == null ? 0 : Math.max(-MOST, Math.min(MOST, 0.5 * Math.log((next[i] + 0.004) * c.length))));
            if (s > best) { best = s; b = i; }
        }
        return b;
    }
    /** a letter's own place, drawn towards that of all letters while little is known of it */
    static float[] off(Map<Character, Off> own, char c) {
        float x = 0, y = 0, n = 0; for (Off o : own.values()) { x += o.x * o.n; y += o.y * o.n; n += o.n; }
        x /= n + OWN; y /= n + OWN; Off o = own.get(c); return o == null ? new float[]{x, y} : new float[]{(o.x * o.n + x * OWN) / (o.n + OWN), (o.y * o.n + y * OWN) / (o.n + OWN)};
    }
    static void add(Map<Character, Off> own, char c, float dx, float dy) {
        if (Math.abs(dx) > 0.95f || Math.abs(dy) > 0.95f) return;                              // that wasn't aimed at this key
        Off o = own.get(c); if (o == null) own.put(c, o = new Off()); o.n = Math.min(300, o.n + 1); o.x += (dx - o.x) / o.n; o.y += (dy - o.y) / o.n;
    }
    /** how likely each letter comes next after what is typed of the word, by the words that begin so: the commoner, the more; null when none does */
    static double[] next(char[] c, String word, String[] list, Map<String, Integer> mine) {
        double[] r = new double[c.length]; double all = 0; int n = word.length(); String w = Dict.fold(word);
        for (int i = 0; i < list.length; i++) if (list[i].length() > n && list[i].startsWith(w)) { double v = 1.0 / (i + 20); all += v; plus(r, c, list[i].charAt(n), v); }
        for (Map.Entry<String, Integer> e : mine.entrySet()) if (e.getKey().length() > n && e.getKey().startsWith(w)) { double v = 0.002 * Math.min(50, e.getValue()); all += v; plus(r, c, e.getKey().charAt(n), v); }
        if (all <= 0) return null;
        for (int i = 0; i < r.length; i++) r[i] /= all;
        return r;
    }
    private static void plus(double[] r, char[] c, char x, double v) { for (int i = 0; i < c.length; i++) if (c[i] == x) r[i] += v; }

    static HashMap<Character, Off> list(String s) {
        HashMap<Character, Off> m = new HashMap<Character, Off>();
        for (String l : s.split("\n")) { String[] f = l.split("\\|"); if (f.length != 4 || f[0].length() != 1) continue; Off o = new Off(); o.x = Float.parseFloat(f[1]); o.y = Float.parseFloat(f[2]); o.n = Float.parseFloat(f[3]); m.put(f[0].charAt(0), o); }
        return m;
    }
    static String keep(Map<Character, Off> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<Character, Off> e : m.entrySet()) b.append(e.getKey()).append(String.format(Locale.US, "|%.3f|%.3f|%.0f\n", e.getValue().x, e.getValue().y, e.getValue().n)); return b.toString(); }

    // ---------------------------------------------------------------- on the phone, main thread

    static boolean on(Context c) { return Prefs.of(c).getBoolean("kbThumb", true); }
    private static HashMap<Character, Off> own; private static boolean dirty;
    static HashMap<Character, Off> own(Context c) { if (own == null) own = list(Prefs.str(c, "lnZ_keys", "")); return own; }
    static void learn(Context c, char k, float dx, float dy) { add(own(c), k, dx, dy); dirty = true; }
    static void save(Context c) { if (!dirty || own == null) return; dirty = false; Prefs.of(c).edit().putString("lnZ_keys", keep(own)).apply(); }
    static int touches(Context c) { float n = 0; for (Off o : own(c).values()) n += o.n; return Math.round(n); }
    static void forget() { own = null; dirty = false; }
}

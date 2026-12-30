package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * How fast you walk: metres a minute between two good position fixes while the step counter says you walk (pref lnZ_walk, the last 150, no
 * places). From twenty on, the way to a stop is worked out with the middle of them, and when to leave for a connection with the pace nine
 * walks in ten reach. Until then 75 metres a minute, as before. of, minutes and good are pure (OwnTest).
 */
final class Pace {
    private Pace() { }
    static final int LEAST = 20; private static final int MOST = 150; private static final double USUAL = 75, ROUND = 1.3;          // ROUND: streets are longer than the straight line
    private static final ArrayList<Integer> fresh = new ArrayList<Integer>(); private static volatile int[] known;

    static int[] of(String s) { ArrayList<Integer> L = new ArrayList<Integer>(); for (String x : s.split(",")) if (x.matches("\\d{2,3}")) L.add(Integer.parseInt(x)); int[] r = new int[L.size()]; for (int i = 0; i < r.length; i++) r[i] = L.get(i); return r; }
    /** the pace that share of the walks is slower than */
    static double at(int[] v, double share) { if (v == null || v.length < LEAST) return USUAL; int[] s = v.clone(); Arrays.sort(s); return s[(int) Math.min(s.length - 1, share * s.length)]; }
    static int minutes(double metres, double pace) { return (int) Math.round(metres * ROUND / pace); }
    /** a stretch that tells: one to four minutes long, fixed well, at a walker's speed */
    static boolean good(double metres, double seconds, double off, int cadence) { double v = metres / seconds * 60; return seconds >= 60 && seconds <= 240 && off <= 30 && cadence >= 80 && v >= 40 && v <= 130; }

    static void step(double metres, double seconds, double off, int cadence) { if (good(metres, seconds, off, cadence)) synchronized (fresh) { fresh.add((int) Math.round(metres / seconds * 60)); } }
    static int walk(double metres) { return minutes(metres, at(known, 0.5)); }
    static int late(double metres) { return Math.max(walk(metres), (int) Math.ceil(metres * ROUND / at(known, 0.1) - 0.5)); }
    static boolean own() { int[] k = known; return k != null && k.length >= LEAST; }
    static int walks(Context c) { return of(Prefs.str(c, "lnZ_walk", "")).length; }

    static void tick(Context c) {
        synchronized (fresh) {
            if (known != null && fresh.isEmpty()) return;
            StringBuilder b = new StringBuilder(); int[] had = of(Prefs.str(c, "lnZ_walk", "")); int n = had.length + fresh.size(), skip = Math.max(0, n - MOST);
            for (int i = skip; i < n; i++) b.append(b.length() == 0 ? "" : ",").append(i < had.length ? had[i] : fresh.get(i - had.length));
            if (!fresh.isEmpty()) Prefs.of(c).edit().putString("lnZ_walk", b.toString()).apply();
            fresh.clear(); known = of(b.toString());
        }
    }
    static void forget() { synchronized (fresh) { fresh.clear(); known = null; } }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Your taste, tried out (pref lkTaste): one thing of the home's look at a time in two variants, the day's drawn by lot. For each visit it is
 * noted how long it took to open something and whether that was a slip (left again at once). After ten days of each, and as soon as whole
 * days drawn again and again are 90 % sure of a difference of a twentieth, the better one stays; six weeks without a difference and all
 * stays as it was. Then the next thing. A density you chose yourself is never tried against. cost and verdict are pure (TasteTest).
 */
final class Taste {
    private Taste() { }
    private static final long D = 86400000L; static final int LEAST = 10, LONGEST = 42;
    static final String[] NAMES = {"the space between rows", "how strong the colours are", "how bright the thread's light is"}, A = {"closer", "softer", "fainter"}, B = {"wider", "stronger", "brighter"};

    /** what a visit cost: the seconds until something was opened, longer ones hardly more; a slip as much as twice the time */
    static double cost(double seconds, boolean slip) { return Math.log(1 + Math.min(60, Math.max(0.3, seconds))) + (slip ? Math.log(2) : 0); }

    /** days: {variant, mean cost} of each day. 0 or 1: that variant is better; -1: not known yet; 2: no difference, given up */
    static int verdict(List<double[]> days, Random r) {
        ArrayList<Double> a = new ArrayList<Double>(), b = new ArrayList<Double>();
        for (double[] d : days) (d[0] == 0 ? a : b).add(d[1]);
        if (a.size() >= LEAST && b.size() >= LEAST) {
            int wa = 0, wb = 0;
            for (int k = 0; k < 2000; k++) { double x = draw(a, r) - draw(b, r); if (x < -0.05) wa++; if (x > 0.05) wb++; }
            if (wa >= 1800) return 0;
            if (wb >= 1800) return 1;
        }
        return days.size() >= LONGEST ? 2 : -1;
    }
    private static double draw(ArrayList<Double> v, Random r) { double s = 0; for (int i = 0; i < v.size(); i++) s += v.get(r.nextInt(v.size())); return s / v.size(); }

    static ArrayList<double[]> days(String log) {
        java.util.LinkedHashMap<String, double[]> m = new java.util.LinkedHashMap<String, double[]>(); ArrayList<double[]> R = new ArrayList<double[]>();
        for (String l : log.split("\n")) { String[] f = l.split("\\|"); if (f.length != 3) continue; double[] d = m.get(f[0]); if (d == null) m.put(f[0], d = new double[]{Double.parseDouble(f[1]), 0, 0}); d[1] += Double.parseDouble(f[2]); d[2]++; }
        for (double[] d : m.values()) if (d[2] >= 5) R.add(new double[]{d[0], d[1] / d[2]});        // a day with few visits says little
        return R;
    }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkTaste", true); }
    /** what is being tried: 0.., or -1 */
    private static int trait(Context c) { for (int i = 0; i < NAMES.length; i++) if (Prefs.of(c).getInt("tsWon" + i, -1) < 0 && (i > 0 || !Prefs.of(c).contains("hmDensity"))) return i; return -1; }
    private static long day; private static final int[] use = {-1, -1, -1};
    /** -1 as made, else 0 or 1: worked out once a day, so nothing changes while you look */
    private static synchronized int variant(Context c, int i) {
        long d = Spend.dayStart(System.currentTimeMillis());
        if (d != day) {
            day = d; int t = on(c) ? trait(c) : -1;
            for (int k = 0; k < use.length; k++) { int w = Prefs.of(c).getInt("tsWon" + k, -1); use[k] = !on(c) ? -1 : k == t ? new Random(d / 60000L * 31 + k).nextInt(2) : w == 0 || w == 1 ? w : -1; }
            if (Prefs.of(c).contains("hmDensity")) use[0] = -1;
        }
        return use[i];
    }
    static void changed() { day = 0; }
    static float space(Context c) { int v = variant(c, 0); return v < 0 ? 1 : v == 0 ? 0.6f : 1.6f; }
    static float gain(Context c) { int v = variant(c, 1); return v < 0 ? 1 : v == 0 ? 0.94f : 1.08f; }
    static float light(Context c) { int v = variant(c, 2); return v < 0 ? 1 : v == 0 ? 0.7f : 1.25f; }

    private static double wait = -1;
    /** something was opened from the home, so many seconds after it came to the front */
    static void opened(double seconds) { wait = seconds; }
    /** and it stood, or was left again at once */
    static void settled(Context c, boolean slip) {
        if (wait < 0) return;
        int t = on(c) ? trait(c) : -1; double s = wait; wait = -1;
        if (t < 0) return;
        String log = Prefs.str(c, "tsLog", "") + Spend.dayStart(System.currentTimeMillis()) / 60000L + "|" + variant(c, t) + "|" + Math.round(cost(s, slip) * 1000) / 1000.0 + "\n";
        if (log.length() > 60000) log = log.substring(log.indexOf('\n', log.length() - 60000) + 1);
        Prefs.of(c).edit().putString("tsLog", log).apply();
    }
    /** once a day: is it settled */
    static void tick(Context c) {
        long d = Spend.dayStart(System.currentTimeMillis()); int t = trait(c);
        if (!on(c) || t < 0 || Prefs.of(c).getLong("tsDay", 0) == d) return;
        int v = verdict(days(Prefs.str(c, "tsLog", "")), new Random(1)); android.content.SharedPreferences.Editor e = Prefs.of(c).edit().putLong("tsDay", d);
        if (v >= 0) { e.putInt("tsWon" + t, v).remove("tsLog"); changed(); }
        e.apply();
    }

    static boolean asked(String line) { return line.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[?.!]+$", "").matches("(?:my )?taste|what (?:look|taste) is (?:being )?tried|forget my taste"); }
    static String say(Context c, String line) {
        if (line.toLowerCase(java.util.Locale.ROOT).contains("forget")) { android.content.SharedPreferences.Editor e = Prefs.of(c).edit().remove("tsLog").remove("tsDay"); for (int i = 0; i < NAMES.length; i++) e.remove("tsWon" + i); e.apply(); changed(); return "Forgotten; it begins again."; }
        if (!on(c)) return "\"Taste, tried out\" is off in the settings.";
        StringBuilder b = new StringBuilder(); int t = trait(c);
        for (int i = 0; i < NAMES.length; i++) { int w = Prefs.of(c).getInt("tsWon" + i, -1); if (w >= 0) b.append(NAMES[i]).append(": ").append(w == 2 ? "no difference, as it was" : (w == 0 ? A[i] : B[i]) + " stays").append(".\n"); }
        if (t < 0) return b.append("Nothing is being tried.").toString();
        int[] n = new int[2]; for (double[] x : days(Prefs.str(c, "tsLog", ""))) n[(int) x[0]]++;
        return b.append("Being tried: ").append(NAMES[t]).append(". Today ").append(variant(c, t) == 0 ? A[t] : B[t]).append("; ").append(n[0]).append(" days ").append(A[t]).append(", ").append(n[1]).append(" days ").append(B[t]).append(" so far, ten of each are needed.").toString();
    }
}

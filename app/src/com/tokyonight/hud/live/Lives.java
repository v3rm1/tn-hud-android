package com.tokyonight.hud.live;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The lives you lead: the ordinary one, weeks of working at home, holidays, trips. Each day is seen as one kind (at work, at home by day,
 * elsewhere by day, the night away), and a hidden Markov chain over the days says which life each belongs to: a life goes on for days, so
 * one odd day changes little and two in a row a lot. How often you work from home in the ordinary life is read from your own days. Days of
 * a life like today's count fully for the guesses, the others little (Forecast), so a week away spoils nothing and the next one is known
 * sooner. An all-day event that says holiday counts as a sign for today. Pure (LivesTest).
 */
final class Lives {
    private Lives() { }
    static final int ORDINARY = 0, OFFICE = 1, OFF = 2, TRIP = 3;
    static final String[] NAMES = {"an ordinary week", "working from home", "days off", "a trip"};
    static final int UNKNOWN = -1, WORK = 0, HOME = 1, ELSE = 2, AWAY = 3, FREE = 4, HOLIDAY = 5;
    static final double LEAST = 0.05;
    private static final long M = 60000L, H = 3600000L;

    private static long within(List<Ahead.Stay> L, String place, long a, long b) {
        long n = 0;
        for (Ahead.Stay s : L) if (place == null || s.place.equals(place)) n += Math.max(0, Math.min(s.end, b) - Math.max(s.at, a));
        return n;
    }

    /** the kind of the day that starts at a, as far as it is known now */
    static int kind(List<Ahead.Stay> L, long a, long now) {
        long dawn = a + 5 * H, from = a + 9 * H, to = Math.min(now, a + 17 * H);
        if (now < dawn || within(L, null, a, Math.min(now, a + 24 * H)) < 3 * H) return UNKNOWN;
        if (within(L, null, a + 2 * H, dawn) > 2 * H && within(L, "home", a + 2 * H, dawn) < 30 * M) return AWAY;
        if (Usual.weekend(from)) return FREE;
        if (within(L, "work", a, a + 24 * H) >= 3 * H) return WORK;
        if (to - from < 4 * H) return UNKNOWN;                           // too early to say
        return within(L, "home", from, to) >= 0.6 * (to - from) ? HOME : ELSE;
    }

    /** for each day how likely it belongs to each life. kinds: a day each */
    static double[][] of(int[] kinds) {
        double[] n = {3, 0.6, 0.6}; int out = 0, all = 0;
        for (int k : kinds) { if (k >= WORK && k <= ELSE) n[k]++; if (k == AWAY) out++; if (k != UNKNOWN) all++; }
        double s = n[0] + n[1] + n[2], away = Math.min(0.15, (0.5 + 0.3 * out) / (10 + all));
        double[][] e = {{0.95 * n[0] / s, 0.95 * n[1] / s, 0.95 * n[2] / s, away, 0.95, 0.02}, {0.08, 0.80, 0.10, 0.02, 0.95, 0.02}, {0.03, 0.40, 0.45, 0.12, 0.88, 0.9}, {0.05, 0.02, 0.08, 0.85, 0.10, 0.3}};
        double[][] go = {{0.94, 0.02, 0.02, 0.02}, {0.10, 0.88, 0.01, 0.01}, {0.10, 0.01, 0.87, 0.02}, {0.14, 0.01, 0.03, 0.82}};
        int d = kinds.length; double[][] f = new double[d][4], b = new double[d][4], r = new double[d][4];
        for (int t = 0; t < d; t++) {
            for (int i = 0; i < 4; i++) {
                double p = 0;
                if (t == 0) p = i == 0 ? 0.85 : 0.05; else for (int j = 0; j < 4; j++) p += f[t - 1][j] * go[j][i];
                f[t][i] = p * (kinds[t] == UNKNOWN ? 1 : e[i][kinds[t]]);
            }
            one(f[t]);
        }
        for (int t = d - 1; t >= 0; t--) for (int i = 0; i < 4; i++) {
            if (t == d - 1) b[t][i] = 1; else for (int j = 0; j < 4; j++) b[t][i] += go[i][j] * (kinds[t + 1] == UNKNOWN ? 1 : e[j][kinds[t + 1]]) * b[t + 1][j];
            r[t][i] = f[t][i] * b[t][i];
            if (i == 3) { one(b[t]); one(r[t]); }
        }
        return r;
    }
    private static void one(double[] v) { double s = 0; for (double x : v) s += x; for (int i = 0; i < v.length; i++) v[i] /= s; }

    static int best(double[] p) { int b = 0; for (int i = 1; i < p.length; i++) if (p[i] > p[b]) b = i; return b; }

    /** how much each day counts for the last one: 1 when it belongs to the same life, LEAST when surely not */
    static double[] weights(double[][] life) {
        double[] w = new double[life.length], now = life.length == 0 ? null : life[life.length - 1]; double most = 0;
        for (int t = 0; t < w.length; t++) { for (int i = 0; i < 4; i++) w[t] += life[t][i] * now[i]; most = Math.max(most, w[t]); }
        for (int t = 0; t < w.length; t++) w[t] = Math.max(LEAST, w[t] / most);
        return w;
    }

    static final java.util.regex.Pattern WORDS = java.util.regex.Pattern.compile("(?iu)\\b(holidays?|vacation|day off|days off|leave|urlaub|frei|ferien|br\u00fcckentag|ferie)\\b");
    /** an all-day event that says you are off */
    static boolean off(String title) { return title != null && WORDS.matcher(title).find() && !title.toLowerCase(java.util.Locale.ROOT).matches(".*\\b(birthday|geburtstag|public|bank)\\b.*"); }

    /** the days of a span that count: all but those left out */
    static int[] kinds(List<Ahead.Stay> L, long[] starts, Set<Long> out, long now, boolean off) {
        int[] k = new int[starts.length]; Arrays.fill(k, UNKNOWN);
        for (int i = 0; i < k.length; i++) if (out == null || !out.contains(starts[i])) k[i] = kind(L, starts[i], now);
        if (off && k.length > 0 && k[k.length - 1] != WORK && k[k.length - 1] != AWAY) k[k.length - 1] = HOLIDAY;
        return k;
    }
    static Set<Long> none() { return new HashSet<Long>(); }
}

package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * The sums behind the figures that answer something (Figure, the ring, the inbox): the charge until bed from your own evenings, the chance to
 * catch each departure, the tasks that slip, the sleep left tonight, the free time that is really free, what the day went to, how overdue an
 * answer is by your own measure, where in a long chat something is asked. Pure (AnswersTest).
 */
final class Answers {
    private Answers() { }
    private static final long M = 60000L, H = 3600000L, D = 86400000L;

    // ---------------------------------------------------------------- the charge

    /** the charge from now to an hour, by half hours: a line for each past day that ran this stretch without the charger, as much as it lost then. log: {time, per cent} in order; [day][step], NaN once empty */
    static float[][] evenings(List<long[]> log, int pct, long now, long until) {
        int n = (int) ((until - now) / (30 * M)) + 1; ArrayList<float[]> R = new ArrayList<float[]>();
        for (int d = 1; d <= 28; d++) {
            float[] v = new float[n]; float first = level(log, now - d * D); boolean ok = !Float.isNaN(first); float was = first;
            for (int i = 0; ok && i < n; i++) { float l = level(log, now - d * D + i * 30 * M); ok = !Float.isNaN(l) && l <= was + 1 && l <= 100;                     // 101 stands for the charger
                was = l; v[i] = Math.max(0, pct - (first - l)); }
            if (ok) R.add(v);
        }
        return R.toArray(new float[0][]);
    }
    /** between two notes no more than two hours apart */
    static float level(List<long[]> log, long t) {
        for (int i = 0; i + 1 < log.size(); i++) { long[] a = log.get(i), b = log.get(i + 1); if (a[0] <= t && t <= b[0]) return b[0] - a[0] > 2 * H ? Float.NaN : b[0] == a[0] ? a[1] : a[1] + (b[1] - a[1]) * (t - a[0]) / (float) (b[0] - a[0]); }
        return Float.NaN;
    }
    /** while too few evenings are known: drawn from what each hour usually takes, some evenings heavier than others. drain: per cent an hour, by the hour */
    static float[][] likely(float[] drain, int pct, long now, long until, int many) {
        int n = (int) ((until - now) / (30 * M)) + 1; Random r = new Random(4); float[][] R = new float[many][n];
        for (float[] v : R) { double k = Math.exp(0.35 * r.nextGaussian()); float l = pct; for (int i = 0; i < n; i++) { v[i] = l; l = (float) Math.max(0, l - drain[Usual.minute(now + i * 30 * M) / 60] / 2 * k * Math.exp(0.25 * r.nextGaussian())); } }
        return R;
    }
    static float quantile(float[][] v, int step, double q) { float[] s = new float[v.length]; for (int i = 0; i < s.length; i++) s[i] = v[i][step]; java.util.Arrays.sort(s); return s[(int) Math.min(s.length - 1, q * s.length)]; }

    // ---------------------------------------------------------------- the departures

    /** how likely you catch one that leaves in so many minutes: the way takes as long as your ways do, and getting out of the door up to six minutes */
    static double caught(double minutes, int walk, double[] spread) { int ok = 0, n = 0; for (double s : spread) for (int door = 0; door <= 6; door++) { n++; if (walk * s + door <= minutes) ok++; } return n == 0 ? 0 : ok / (double) n; }
    static String chance(double p) { return p >= 0.9 ? "safe" : p >= 0.6 ? "likely" : p >= 0.4 ? "one in two" : p >= 0.27 ? "one in three" : p >= 0.1 ? "a long shot" : "gone"; }

    // ---------------------------------------------------------------- what slips

    /** noted moves "times TAB first day TAB text": one more for a text */
    static String moved(String log, String text, int day) {
        StringBuilder b = new StringBuilder(); boolean had = false; int k = 0;
        for (String l : log.split("\n")) { String[] f = l.split("\t", 3); if (f.length != 3 || day - Integer.parseInt(f[1]) > 120) continue; if (f[2].equalsIgnoreCase(text)) { had = true; f[0] = String.valueOf(Integer.parseInt(f[0]) + 1); } if (k++ < 80) b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\n'); }
        if (!had) b.insert(0, "1\t" + day + "\t" + text + "\n");
        return b.toString();
    }
    /** of the open tasks those moved most: {text, times, days since the first time} */
    static ArrayList<Object[]> slipped(String log, List<String> open, int day) {
        ArrayList<Object[]> R = new ArrayList<Object[]>();
        for (String l : log.split("\n")) { String[] f = l.split("\t", 3); if (f.length != 3) continue; for (String o : open) if (o.equalsIgnoreCase(f[2])) { R.add(new Object[]{f[2], Integer.parseInt(f[0]), day - Integer.parseInt(f[1])}); break; } }
        Collections.sort(R, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return (Integer) b[1] - (Integer) a[1]; } });
        return R;
    }

    // ---------------------------------------------------------------- free time that is free

    /** the stretches ahead you can use: between the end as it usually is and the time you have to go. at, end, way (minutes, 0: none), over (minutes past the end, 0) in order; {from, to}, twenty minutes at least */
    static ArrayList<long[]> usable(long[] at, long[] end, int[] way, int[] over, long now, long until) {
        ArrayList<long[]> R = new ArrayList<long[]>(); long t = now;
        for (int i = 0; i < at.length; i++) {
            long out = end[i] + Math.max(0, over[i]) * M; if (out <= now) continue;
            long go = at[i] - (way[i] > 0 ? (way[i] + 5) * M : 0); if (go - t >= 20 * M) R.add(new long[]{t, Math.min(go, until)});
            t = Math.max(t, out);
        }
        if (until - t >= 20 * M) R.add(new long[]{t, until});
        return R;
    }

    // ---------------------------------------------------------------- what the day went to

    static final int NONE = 0, PEOPLE = 1, WORK = 2, SCREEN = 3, OUTSIDE = 4; static final String[] SPENT = {"", "people", "work", "screen", "outside"};
    /** what each quarter of an hour of a day went to most: calls and chats, then being out, then work, then other apps */
    static int[] spent(List<Forecast.Open> opens, List<Ahead.Stay> stays, List<long[]> walks, List<long[]> calls, long day, long now) {
        int[] r = new int[96]; long[][] n = new long[96][5];
        for (Forecast.Open o : opens) add(n, day, o.at, Math.min(o.end, now), o.group == AppGroups.SOCIAL ? PEOPLE : o.group == AppGroups.WORK ? WORK : o.group == AppGroups.TNHUD || o.group == AppGroups.TOOLS ? NONE : SCREEN);
        for (long[] c : calls) add(n, day, c[0], Math.min(c[1], now), PEOPLE);
        long[][] at = new long[96][5]; for (Ahead.Stay s : stays) add(at, day, s.at, Math.min(s.end, now), s.place.equals("work") ? WORK : s.place.equals("out") ? OUTSIDE : NONE);
        for (long[] w : walks) add(at, day, w[0], Math.min(w[1], now), OUTSIDE);
        for (int q = 0; q < 96; q++) {
            if (n[q][PEOPLE] >= 4 * M) r[q] = PEOPLE; else if (at[q][OUTSIDE] >= 8 * M) r[q] = OUTSIDE; else if (at[q][WORK] >= 8 * M || n[q][WORK] >= 5 * M) r[q] = WORK; else if (n[q][SCREEN] >= 5 * M) r[q] = SCREEN;
        }
        return r;
    }
    private static void add(long[][] n, long day, long a, long b, int what) { for (long t = Math.max(a, day); t < b && t < day + 96 * 15 * M; ) { int q = (int) ((t - day) / (15 * M)); long e = Math.min(b, day + (q + 1) * 15 * M); n[q][what] += e - t; t = e; } }
    /** quarters of each */
    static int[] sum(int[] spent) { int[] n = new int[5]; for (int s : spent) n[s]++; return n; }

    // ---------------------------------------------------------------- whose turn it is

    /** how much of the time you usually take at most (four of five answers) has gone by, 1 and more: overdue for you; -1: under four answers known */
    static float due(List<Long> mine, long waited) { if (mine.size() < 4) return -1; ArrayList<Long> s = new ArrayList<Long>(mine); Collections.sort(s); return waited / (float) Math.max(10 * M, s.get((int) (0.8 * (s.size() - 1) + 0.5))); }

    private static final Pattern TIME = Pattern.compile("(?iu)\\b(\\d{1,2}[:.]\\d\\d|\\d{1,2} ?(?:uhr|am|pm|h)|today|tonight|tomorrow|heute|morgen|monday|tuesday|wednesday|thursday|friday|saturday|sunday|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|\\d{1,2}\\.\\d{1,2}\\.)\\b"), LINK = Pattern.compile("https?://\\S+");
    /** how much a message wants of you, 0..1: a question most, then a time, then its length */
    static float weight(String s) { String t = LINK.matcher(s).replaceAll(" "); return Math.min(1, 0.12f + (Asked.question(t) != null ? 0.55f : 0) + (TIME.matcher(t).find() ? 0.3f : 0) + Math.min(0.2f, t.length() / 600f)); }
    static String says(List<String> chat) { int q = 0, t = 0; for (String s : chat) { if (Asked.question(LINK.matcher(s).replaceAll(" ")) != null) q++; if (TIME.matcher(s).find()) t++; } return q == 0 && t == 0 ? "nothing asked" : (q == 0 ? "" : q == 1 ? "a question" : q + " questions") + (q > 0 && t > 0 ? ", " : "") + (t == 0 ? "" : t == 1 ? "a time" : t + " times"); }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An experiment on yourself: "does no phone after 22:00 help me sleep". Twenty-eight days in pairs, one day of each pair with it
 * and one without, dealt at random so that a good week can't pass for an effect; a home row says which today is. The figure it
 * is about comes from the days the phone keeps anyway (Body), for sleep and bedtime from the night after. The answer is the mean
 * difference within the pairs, its 95 % interval (bootstrap over the pairs) and the chance of one this large if the days made no
 * difference (every pair's sign flipped at random). Days you say you didn't keep to are left out with their pair, and it says so.
 */
final class Trial {
    private Trial() { }

    static final int PAIRS = 14, FIRST = 7, DRAWS = 4000;         // pairs of days; a look from the seventh on
    static final Pattern ASK = Pattern.compile("^(?:does|do|would|will) (.{3,60}?) (?:help|improve|change|affect|hurt|lower|raise|cut) (?:me |my )(?:to )?(.+?)(?: more| less| better| longer| earlier)*[?.!]*$");

    /** {what to do, the figure's index in Ties.NAME}, or null: only a question about yourself with a figure the phone keeps */
    static Object[] parse(String line) {
        Matcher m = ASK.matcher(line == null ? "" : line.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) return null;
        String y = m.group(2).trim();
        int f = y.matches("sleep|sleep length") ? Ties.SLEEP : y.matches("bedtime|fall asleep|(?:get|go) to (?:bed|sleep)") ? Ties.BED : y.matches("steps|step count|walk|walking") ? 2 : y.matches("screen ?time|phone use|scroll") ? 3 : y.matches("daylight|get outside|outdoors") ? 4 : y.matches("focus|focus time|concentrate") ? 5 : -1;
        return f < 0 ? null : new Object[]{m.group(1).trim(), f};
    }

    static boolean isStop(String l) { return l != null && l.trim().toLowerCase(Locale.ROOT).matches("(?:stop|end|cancel) (?:the |my )?(?:trial|experiment)[.!]?"); }
    static boolean isStatus(String l) { return l != null && l.trim().toLowerCase(Locale.ROOT).matches("(?:how is|how's|show) (?:the |my )?(?:trial|experiment)(?: going)?[?.!]*"); }

    /** whether day n (0..27) is a day with it: in each pair one is, which one is dealt by the seed */
    static boolean with(int n, long seed) { return new Random(seed * 31 + n / 2).nextBoolean() == (n % 2 == 0); }

    /** the figures of each pair as {with, without}; a pair with a day missing or marked is left out */
    static ArrayList<double[]> pairs(double[] byDay, long seed, HashSet<Integer> broken) {
        ArrayList<double[]> L = new ArrayList<double[]>();
        for (int i = 0; i + 1 < byDay.length; i += 2) {
            if (Double.isNaN(byDay[i]) || Double.isNaN(byDay[i + 1]) || broken.contains(i) || broken.contains(i + 1)) continue;
            L.add(with(i, seed) ? new double[]{byDay[i], byDay[i + 1]} : new double[]{byDay[i + 1], byDay[i]});
        }
        return L;
    }

    /** {mean difference, the interval's ends, the chance under no difference} */
    static double[] result(List<double[]> pairs) {
        int n = pairs.size(); double[] d = new double[n]; double mean = 0;
        for (int i = 0; i < n; i++) { d[i] = pairs.get(i)[0] - pairs.get(i)[1]; mean += d[i] / n; }
        Random r = new Random(5); double[] m = new double[DRAWS]; int hit = 0;
        for (int k = 0; k < DRAWS; k++) {
            double b = 0, f = 0;
            for (int i = 0; i < n; i++) { b += d[r.nextInt(n)] / n; f += (r.nextBoolean() ? d[i] : -d[i]) / n; }
            m[k] = b; if (Math.abs(f) >= Math.abs(mean) - 1e-9) hit++;
        }
        Arrays.sort(m);
        return new double[]{mean, m[(int) (DRAWS * 0.025)], m[(int) (DRAWS * 0.975)], (hit + 1) / (double) (DRAWS + 1)};
    }

    static String amount(double v, int fig) { return fig == 2 ? String.format(Locale.UK, "%,d steps", Math.round(Math.abs(v))) : Depart.span(Math.round(Math.abs(v))); }

    static String sided(double v, int fig) { return amount(v, fig) + (fig == Ties.BED ? v < 0 ? " earlier" : " later" : v < 0 ? " less" : " more"); }

    /** what the pairs say, in words */
    static String verdict(String what, int fig, List<double[]> pairs, boolean over) {
        int n = pairs.size();
        if (n < FIRST) return over ? "Only " + n + " complete pairs of days: too few to say anything." : n + " of " + PAIRS + " pairs so far; a first look comes with " + FIRST + ".";
        double[] r = result(pairs);
        String s = "With \u201c" + what + "\u201d: " + Ties.NAME[fig] + " " + sided(r[0], fig) + " on average (" + n + " pairs; 95 % between " + sided(r[1], fig) + " and " + sided(r[2], fig) + "). ";
        boolean clear = r[1] * r[2] > 0 && r[3] < 0.05;
        return s + (clear ? "That is unlikely to be chance." : "That may well be chance" + (over ? ": no effect shown, which isn't proof of none." : ".")) + (over ? "" : " It isn't over: looking early finds effects that aren't there.");
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    static final class T { int start, fig; long seed; String what; HashSet<Integer> broken = new HashSet<Integer>(); }

    /** pref trial: start day, figure, seed, broken days, what (tab between) */
    static T load(Context c) {
        String[] f = Prefs.str(c, "trial", "").split("\t", 5);
        if (f.length < 5) return null;
        T t = new T(); t.start = Integer.parseInt(f[0]); t.fig = Integer.parseInt(f[1]); t.seed = Long.parseLong(f[2]); t.what = f[4];
        for (String x : f[3].split(",")) if (!x.isEmpty()) t.broken.add(Integer.parseInt(x));
        return t;
    }

    static void save(Context c, T t) {
        StringBuilder b = new StringBuilder(); if (t != null) for (int x : t.broken) b.append(b.length() > 0 ? "," : "").append(x);
        Prefs.of(c).edit().putString("trial", t == null ? "" : t.start + "\t" + t.fig + "\t" + t.seed + "\t" + b + "\t" + t.what.replace('\t', ' ')).apply();
    }

    static double[] figures(Context c, T t) {
        Ties.Table tb = Ties.table(c); double[] v = new double[2 * PAIRS]; Arrays.fill(v, Double.NaN);
        int lag = t.fig <= Ties.SLEEP ? 1 : 0;                          // sleep and bedtime: the night after, kept with the day it ended on
        for (int i = 0; i < tb.key.length; i++) { int n = tb.key[i] - t.start - lag; if (n >= 0 && n < v.length) v[n] = tb.day[i][t.fig]; }
        return v;
    }

    static boolean over(T t) { return Days.day(System.currentTimeMillis()) - t.start >= 2 * PAIRS + (t.fig <= Ties.SLEEP ? 1 : 0); }

    static String status(Context c, T t) { return verdict(t.what, t.fig, pairs(figures(c, t), t.seed, t.broken), over(t)); }

    static void run(final Context c, String q, final Extra.Out o) {
        final T now = load(c);
        if (isStop(q)) { o.text(now == null ? "No trial is running." : "Stopped. " + status(c, now)); save(c, null); return; }
        if (isStatus(q)) { o.text(now == null ? "No trial is running. Ask, say, \"does no phone after 22:00 help me sleep\"." : status(c, now)); return; }
        final Object[] p = parse(q);
        if (now != null && !over(now)) { o.text("One at a time: \u201c" + now.what + "\u201d is still running. \"stop the trial\" ends it."); return; }
        o.text("A trial of \u201c" + p[0] + "\u201d on your " + Ties.NAME[(Integer) p[1]] + ": " + 2 * PAIRS + " days from tomorrow, half with it and half without, dealt at random. The home says each day which it is. Not for anything medical.");
        o.plate("START THE TRIAL", new Runnable() { public void run() {
            T t = new T(); t.what = (String) p[0]; t.fig = (Integer) p[1]; t.start = Days.day(System.currentTimeMillis()) + 1; t.seed = System.currentTimeMillis() % 1000000;
            save(c, t);
            o.text("It starts tomorrow. Do as the row says, even when you'd rather not: that is what makes it work.");
        } });
    }

    private static volatile String told; private static volatile int toldDay;

    static HomeData.Row row(final Context c) {
        final T t = load(c); if (t == null) return null;
        final int today = Days.day(System.currentTimeMillis()), n = today - t.start;
        HomeData.Row r = new HomeData.Row("trial"); r.col = HomeData.VIOLET; r.sure = Sure.MEASURED;
        if (n < 0) { r.value = "starts tomorrow: " + t.what; return r; }
        if (n < 2 * PAIRS) {
            boolean w = with(n, t.seed), bad = t.broken.contains(n);
            r.value = (w ? "today WITH " : "today WITHOUT ") + t.what; r.right = "day " + (n + 1) + " of " + 2 * PAIRS;
            r.detail.add(new Object[]{bad ? "marked as not kept to: tap to take that back" : "didn't keep to it today: tap to mark it", new Runnable() { public void run() {
                if (!t.broken.remove(n)) t.broken.add(n);
                save(c, t); if (MetroStart.self != null && MetroStart.self.homeView != null) MetroStart.self.homeView.refresh(true);
            } }});
            return r;
        }
        if (toldDay != today) { toldDay = today; told = null; Bg.run(new Runnable() { public void run() { try { told = status(c, t); } catch (Throwable e) { Incidents.fail(c, "trial", e); } } }); }
        r.value = told == null ? "done: working it out" : told; r.right = "done";
        r.open = new Runnable() { public void run() {
            if (MetroStart.self == null || told == null) return;
            MetroStart.self.l.glass().message("The trial", told, new String[]{"Keep the row", "Done with it"}, new Glass.Pick() {
                public void on(int w) {
                    if (w == 1) {
                        save(c, null);
                        if (MetroStart.self != null && MetroStart.self.homeView != null) MetroStart.self.homeView.refresh(true);
                    }
                }
            }).show();
        } };
        return r;
    }
}

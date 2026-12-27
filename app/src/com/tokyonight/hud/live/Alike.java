package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Days like this one: the three days of the last sixty closest to today by what is known of today already (weekday or weekend, the
 * calendar, last night's sleep, warmth and rain), and how they went. "days like this" to Ask; and while the ring is scrubbed into the
 * hours still to come, each of the three is a faint line inside it for the time you were out (the position log). Each figure is taken
 * by its own spread, so none counts for more by its unit; a day needs half of them. near and say are pure (HindsightTest).
 */
final class Alike {
    private Alike() { }
    static final int DAYS = 3, ENOUGH = 14;
    /** what a day is compared by; a weekend is never like a weekday */
    static final int COUNT = 0, FIRST = 1, LAST = 2, SLEEP = 3, WARM = 4, RAIN = 5, FIGURES = 6;

    // ---------------------------------------------------------------- pure

    /** the rows closest to today's figures, the closest first; NaN: not known */
    static int[] near(final double[] today, double[][] past, boolean weekend, boolean[] weekends, int most) {
        double[] spread = new double[FIGURES];
        for (int f = 0; f < FIGURES; f++) {
            double s = 0, q = 0; int n = 0;
            for (double[] p : past) if (!Double.isNaN(p[f])) { s += p[f]; q += p[f] * p[f]; n++; }
            spread[f] = n < 2 ? 0 : Math.sqrt(Math.max(0, q / n - s / n * s / n));
        }
        final double[] far = new double[past.length]; ArrayList<Integer> L = new ArrayList<Integer>();
        for (int i = 0; i < past.length; i++) {
            double d = 0; int n = 0;
            for (int f = 0; f < FIGURES; f++) {
                if (Double.isNaN(today[f]) || Double.isNaN(past[i][f])) continue;
                n++;
                if (spread[f] > 0) d += Math.pow((today[f] - past[i][f]) / spread[f], 2);
            }
            if (weekends[i] != weekend || n < FIGURES / 2) continue;
            far[i] = d / n;
            L.add(i);
        }
        Collections.sort(L, new Comparator<Integer>() { public int compare(Integer a, Integer b) { return Double.compare(far[a], far[b]); } });
        int[] r = new int[Math.min(most, L.size())];
        for (int i = 0; i < r.length; i++) r[i] = L.get(i);
        return r;
    }

    /** how one day went, in a line */
    static String say(String date, double steps, double screen, double km, double eur, List<long[]> out, long dayStart) {
        ArrayList<String> a = new ArrayList<String>();
        if (!out.isEmpty()) a.add("out " + Trace.clock((out.get(0)[0] - dayStart) / 60000.0) + " to " + Trace.clock((out.get(out.size() - 1)[1] - dayStart) / 60000.0));
        if (km >= 0.3) a.add(String.format(Locale.UK, "%.1f km on foot", km));
        else if (!Double.isNaN(steps)) a.add(String.format(Locale.UK, "%,d steps, no walk", Math.round(steps)));
        if (eur > 0) a.add(Math.round(eur) + " \u20ac");
        if (!Double.isNaN(screen)) a.add(Depart.span(Math.round(screen)) + " on the phone");
        StringBuilder b = new StringBuilder(date).append(": ");
        for (int i = 0; i < a.size(); i++) b.append(i == 0 ? "" : ", ").append(a.get(i));
        return a.isEmpty() ? b.append("little is kept").toString() : b.toString();
    }

    static boolean asked(String line) { return line.trim().toLowerCase(Locale.ROOT).matches("(?:show |find |what (?:were|are) )?(?:the |my )?days? like (?:this|today|this one)\\??|when was a day like (?:this|today)\\??"); }

    // ---------------------------------------------------------------- on the phone

    /** a day's figures from its events; sleep and weather are the caller's */
    private static double[] figures(Context c, int day) {
        double[] v = new double[FIGURES]; Arrays.fill(v, Double.NaN);
        v[COUNT] = 0;
        for (HomeData.Item e : HomeData.eventsOn(c, Days.start(day))) {
            if (e.allDay) continue;
            v[COUNT]++;
            double m = (e.at - Days.start(day)) / 60000.0, z = (e.end - Days.start(day)) / 60000.0;
            if (Double.isNaN(v[FIRST]) || m < v[FIRST]) v[FIRST] = m;
            if (Double.isNaN(v[LAST]) || z > v[LAST]) v[LAST] = z;
        }
        return v;
    }

    /** {the kept days, the rows of it that are closest}; null while there are too few. Blocking */
    private static Object[] find(Context c) {
        Ties.Table t = Ties.table(c);
        if (t.key.length < ENOUGH) return null;
        double[][] past = new double[t.key.length][];
        for (int i = 0; i < past.length; i++) {
            past[i] = figures(c, t.key[i]);
            past[i][SLEEP] = t.day[i][Ties.SLEEP];
            past[i][WARM] = t.day[i][Ties.WARM];
            past[i][RAIN] = t.day[i][Ties.RAIN];
        }
        long now = System.currentTimeMillis();
        double[] today = figures(c, Days.day(now));
        float s = Prefs.of(c).getFloat("bdSleepLast", -1);
        if (s > 0) today[SLEEP] = s;
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.hrTemp != null) for (int i = 0; i < d.hrTemp.length && i < d.hrT.length; i++) if (Days.day(d.hrT[i]) == Days.day(now) && !(today[WARM] >= d.hrTemp[i])) today[WARM] = d.hrTemp[i];
        return new Object[]{t, near(today, past, Usual.weekend(now), t.weekend, DAYS)};
    }

    private static ArrayList<long[]> out(Context c, int day) {
        double[] home = Places.place(c, "home");
        ArrayList<long[]> L = home == null ? new ArrayList<long[]>() : Trace.away(Trace.fixes(c, Days.start(day)), home[0], home[1]);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0] >= Days.start(day + 1)) L.remove(i);        // the morning after
        return L;
    }

    static String answer(Context c) {
        Object[] f = find(c);
        if (f == null) return "Fewer than " + ENOUGH + " days are kept so far; ask again in a while.";
        Ties.Table t = (Ties.Table) f[0]; int[] r = (int[]) f[1];
        if (r.length == 0) return "No day kept is like this one.";
        StringBuilder b = new StringBuilder("Closest to today by calendar, sleep and weather:");
        for (int i : r) {
            long a = Days.start(t.key[i]), z = Days.start(t.key[i] + 1) - 1; double km = 0, eur = 0;
            for (Trace.Bit x : Trace.read(c, Trace.WALK | Trace.PAY, a, z)) if (x.kind == Trace.PAY) { if (x.more.equals("EUR")) eur += x.n; } else if (!x.what.equals("ride")) km += x.n;
            b.append('\n').append(say(new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(a + 12 * Trace.H)), t.day[i][2], t.day[i][3], km, eur, out(c, t.key[i]), a));
        }
        return b.append("\nFrom ").append(t.key.length).append(" days.").toString();
    }

    static void run(final Context c, Extra.Out o) { Trace.later(c, o, new Trace.Work() { public String run() { return answer(c); } }); }

    // ---- inside the ring

    /** when you were out on the closest days, as times of a day in ms; empty until read once */
    private static volatile ArrayList<ArrayList<long[]>> ghosts = new ArrayList<ArrayList<long[]>>(); private static volatile long at; private static volatile boolean busy;

    static ArrayList<ArrayList<long[]>> ghosts(final Context c, final Runnable ready) {
        final long now = System.currentTimeMillis();
        if (busy || now - at < 3 * Trace.H && Days.day(at) == Days.day(now)) return ghosts;
        busy = true;
        at = now;
        final Context app = c.getApplicationContext();
        Bg.thread(new Runnable() { public void run() {
            try {
                ArrayList<ArrayList<long[]>> G = new ArrayList<ArrayList<long[]>>(); Object[] f = find(app);
                if (f != null) for (int i : (int[]) f[1]) {
                    int day = ((Ties.Table) f[0]).key[i]; ArrayList<long[]> L = new ArrayList<long[]>();
                    for (long[] s : out(app, day)) L.add(new long[]{s[0] - Days.start(day), s[1] - Days.start(day)});
                    G.add(L);
                }
                ghosts = G;
                ready.run();
            } catch (RuntimeException e) { Incidents.fail(app, "days alike", e); } finally { busy = false; }
        } }, "tnhud-alike").start();
        return ghosts;
    }
}

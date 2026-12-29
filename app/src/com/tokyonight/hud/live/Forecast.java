package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * What comes next, guessed in several ways, with a referee over them. Each way gives every app a chance of being the next one opened:
 *
 *   counting    by the place and the part of the day, older days counting less. The yardstick for the others
 *   phase       by the phase of the day (Phases, a hidden semi-Markov model)
 *   chain       by the last four apps (a Markov chain of variable order, Chance.Table)
 *   period      counting, but days from a stretch of life like this one count most (Chance.periods)
 *   leaving     by how long it is until you leave (the stays of Ahead)
 *
 * The model goes through the last days in order, and at every opening each way must commit itself before the answer is seen. How well each
 * did sets its weight in the mix. The mix moves something (Learn.predict: the words under the home, the likely apps) only once it beat
 * plain counting by a twentieth over these days and the bootstrap over whole days is 90 % sure of it; until then all stays as it was.
 *
 * Kept: which app was opened when and where, the stays and the rows opened, 90 days, in forecast.txt on the phone; nothing leaves it.
 * Model is pure (ForecastTest).
 */
final class Forecast {
    private Forecast() { }
    static final long M = 60000L, Q = 15 * M, D = 86400000L;
    static final String[] WAYS = {"counting", "phase", "chain", "period", "leaving"};
    static final int COUNT = 0, PHASE = 1, CHAIN = 2, PERIOD = 3, LEAVE = 4, APPS = 40, PHASES = 7, JUDGED = 9, LEAD = 30;
    static final double MARGIN = Math.log(1.05);                      // what the mix must gain: averaging alone wins a hair even where there is no habit
    private static final int[] SIZES = {12, 2, 8, 16, 2, 2};         // two hours of the day, weekend, place, kind of app (15: none), an event, a walk

    /** an app opened; group: AppGroups */
    static final class Open { long at, end; String pkg, place; int group; Open(long at, long end, String pkg, String place, int group) { this.at = at; this.end = end; this.pkg = pkg; this.place = place; this.group = group; } }

    // ---------------------------------------------------------------- the model, pure

    /** a phase as the map of the day shows it (PhasesAct): when it usually begins, how long it lasts, its share of all time, and how often each other one follows */
    static final class Place { int phase, minutes; float hour; double share; String name; double[] to; }

    static final class Model {
        final List<Open> opens; final ArrayList<Ahead.Stay> stays; final List<long[]> events, walks; final long now;
        final ArrayList<String> apps = new ArrayList<String>(), places = new ArrayList<String>();
        double[] weight = new double[WAYS.length]; final double[] loss = new double[WAYS.length + 1]; double sure; int judged, days; int[] cuts = {0};
        Phases phases; long first; java.util.Set<Long> out = Lives.none(); boolean off; double[] life; private Chance.Table[] table; private int[] app; private int[] phase;

        /** opens and stays in order, stays finished; events: {start, end, 1 if elsewhere}; walks: {start, end} */
        Model(List<Open> opens, ArrayList<Ahead.Stay> stays, List<long[]> events, List<long[]> walks, long now) {
            this.opens = opens; this.stays = stays; this.events = events; this.walks = walks; this.now = now;
            final HashMap<String, Integer> n = new HashMap<String, Integer>(), w = new HashMap<String, Integer>();
            for (Open o : opens) { add(n, o.pkg, 1); }
            for (Ahead.Stay s : stays) if (!s.place.equals("out")) add(w, s.place, (int) ((s.end - s.at) / M));
            apps.addAll(top(n, APPS));
            places.addAll(top(w, SIZES[2] - 2));
            app = new int[opens.size()];
            for (int i = 0; i < app.length; i++) app[i] = index(opens.get(i).pkg);
            Arrays.fill(weight, 1.0 / WAYS.length);
        }
        private static void add(HashMap<String, Integer> m, String k, int v) { Integer o = m.get(k); m.put(k, (o == null ? 0 : o) + v); }
        private static List<String> top(final HashMap<String, Integer> m, int max) {
            ArrayList<String> L = new ArrayList<String>(m.keySet());
            java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { int d = m.get(b) - m.get(a); return d != 0 ? d : a.compareTo(b); } });
            return L.subList(0, Math.min(max, L.size()));
        }
        private int index(String pkg) { int i = apps.indexOf(pkg); return i < 0 ? apps.size() : i; }
        private int size() { return apps.size() + 1; }

        /** goes through the days: each way guesses, is told, and is judged */
        Model learn() {
            if (opens.isEmpty()) return this;
            first = Spend.dayStart(opens.get(0).at);
            days = day(now) + 1;
            ArrayList<double[]> L = new ArrayList<double[]>(); ArrayList<Integer> on = new ArrayList<Integer>();
            int[][] x = signs(first, now);
            int from = Math.max(3, days - 1 - JUDGED), at = 0;
            while (at < app.length && day(opens.get(at).at) < from) at++;
            for (int d = from; d < days; d++) {
                if (phases == null || (d - from) % 3 == 0) refit(x, d);              // on the days before only, so that no guess knows its answer
                prepare(d);
                for (; at < app.length && day(opens.get(at).at) == d; at++) {
                    if (left(d)) continue;
                    Open o = opens.get(at); double[] gave = new double[WAYS.length]; double mix = 0;
                    double[] ph = new double[PHASES]; ph[phase[at]] = 1;
                    double[][] p = guess(o.at, o.place, ph, last(at), until(o.at, o.place, null));
                    for (int k = 0; k < WAYS.length; k++) { gave[k] = p[k][app[at]]; mix += weight[k] * gave[k]; loss[k] -= Math.log(gave[k]); }
                    loss[WAYS.length] -= Math.log(mix);
                    L.add(new double[]{-Math.log(gave[COUNT]) - MARGIN, -Math.log(mix)}); on.add(d);
                    weight = Chance.reweigh(weight, gave);
                    tell(at, 1);
                }
            }
            judged = L.size();
            for (int k = 0; k < loss.length; k++) loss[k] /= Math.max(1, judged);
            int seen = new java.util.HashSet<Integer>(on).size();
            sure = seen < 5 ? 0 : Chance.better(L, on, 2000, new Random(1));
            double[] w = Lives.weights(lives(days, true));
            for (Ahead.Stay s : stays) { int d = day(s.at); s.weight = d < 0 || d >= w.length ? Lives.LEAST : left(d) ? 0 : w[d]; }
            if (days >= 5 && phases != null) map = map(Arrays.copyOfRange(x, Math.max(0, x.length - 21 * 96), x.length));
            return this;
        }
        /** a day you left out */
        private boolean left(int d) { return !out.isEmpty() && out.contains(Spend.dayStart(start(d) + D / 2)); }
        /** the life each of the first n days belongs to (Lives); last: the last one is today */
        private double[][] lives(int n, boolean last) {
            long[] a = new long[n];
            for (int i = 0; i < n; i++) a[i] = Spend.dayStart(start(i) + D / 2);
            double[][] r = Lives.of(Lives.kinds(stays, a, out, last ? now : start(n), last && off));
            if (last && n > 0) life = r[n - 1];
            return r;
        }
        private ArrayList<Place> map = new ArrayList<Place>();
        ArrayList<Place> map() { return map; }

        private ArrayList<Place> map(int[][] x) {
            int[] path = phases.split(x); ArrayList<Place> R = new ArrayList<Place>(); ArrayList<String> names = new ArrayList<String>(); int[] of = new int[PHASES];
            for (int s = 0; s < PHASES; s++) { String n = name(s); if (!names.contains(n)) names.add(n); of[s] = names.indexOf(n); }       // two that read the same are one here
            double[][] go = new double[names.size()][names.size()]; ArrayList<ArrayList<int[]>> runs = new ArrayList<ArrayList<int[]>>();
            for (int s = 0; s < names.size(); s++) runs.add(new ArrayList<int[]>());
            for (int t = 0; t < path.length; ) { int b = t; while (t < path.length && of[path[t]] == of[path[b]]) t++; runs.get(of[path[b]]).add(new int[]{b, t - b}); if (t < path.length) go[of[path[b]]][of[path[t]]]++; }
            for (int s = 0; s < names.size(); s++) {
                if (runs.get(s).size() < 2) continue;
                Place p = new Place(); ArrayList<Integer> len = new ArrayList<Integer>(); ArrayList<Float> begin = new ArrayList<Float>(); int all = 0;
                for (int[] r : runs.get(s)) { len.add(r[1] * 15); all += r[1]; begin.add(hourOf(now - (path.length - r[0]) * Q)); }
                java.util.Collections.sort(len);
                p.phase = s; p.minutes = len.get(len.size() / 2); p.share = all / (double) path.length; p.hour = usual(begin); p.name = names.get(s);
                R.add(p);
            }
            java.util.Collections.sort(R, new java.util.Comparator<Place>() { public int compare(Place a, Place b) { return Float.compare((a.hour + 19) % 24, (b.hour + 19) % 24); } });      // the day begins at five
            for (Place p : R) {
                double n = 0; p.to = new double[R.size()];
                for (int i = 0; i < R.size(); i++) n += p.to[i] = go[p.phase][R.get(i).phase];
                if (n > 0) for (int i = 0; i < p.to.length; i++) p.to[i] /= n;
            }
            return R;
        }
        /** the hour most of them lie near: a mean of morning and evening would be noon */
        static float usual(List<Float> h) {
            float best = 0; int most = -1;
            for (float a : h) { int n = 0; for (float b : h) { float d = Math.abs(a - b); if (Math.min(d, 24 - d) <= 1) n++; } if (n > most) { most = n; best = a; } }
            return best;
        }
        private static float hourOf(long t) { return Usual.minute(t) / 60f; }
        boolean good() { return sure >= 0.9; }

        private int day(long t) { return (int) Math.round((Spend.dayStart(t) - first) / (double) D); }
        private long start(int d) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(first); k.add(Calendar.DAY_OF_YEAR, d); return k.getTimeInMillis(); }

        /** the phases from the days before d, and the phase each opening fell in as it could be judged then */
        private void refit(int[][] x, int d) {
            int n = Math.min(x.length, (int) ((start(d) - first) / Q)), b = Math.max(0, n - 21 * 96);
            phases = Phases.learn(Arrays.copyOfRange(x, b, n), SIZES, PHASES, 2, 7);
            double[][] p = phases.follow(x, null);
            phase = new int[app.length];
            for (int i = 0; i < app.length; i++) { int q = (int) Math.min(x.length - 1, Math.max(0, (opens.get(i).at - first) / Q - 1)); phase[i] = most(p[q]); }   // the quarter before: this one holds the answer
        }
        static int most(double[] v) { int b = 0; for (int i = 1; i < v.length; i++) if (v[i] > v[b]) b = i; return b; }

        /** all ways told again of the days before d, the older ones less */
        private void prepare(int d) {
            table = new Chance.Table[WAYS.length];
            for (int k = 0; k < table.length; k++) table[k] = new Chance.Table();
            double[] like = alike(d), w = Lives.weights(lives(d, d >= days - 1));
            for (int i = 0; i < like.length && i < w.length; i++) like[i] *= w[i];
            for (int i = 0; i < app.length; i++) { int e = day(opens.get(i).at); if (e >= d) break; if (!left(e)) tell(i, Math.pow(0.5, (d - e) / 14.0), like[e]); }
        }
        private void tell(int i, double w) { tell(i, w, 1); }
        private void tell(int i, double w, double like) {
            Open o = opens.get(i); long l = left(o.at); String[] now = when(o.at, o.place);
            table[COUNT].learn(now, app[i], w);
            table[PHASE].learn(new String[]{"*", "P" + phase[i], "P" + phase[i] + o.place}, app[i], w);
            table[CHAIN].learn(last(i), app[i], w);
            table[PERIOD].learn(now, app[i], Math.max(w * 0.05, like));
            if (l > 0) table[LEAVE].learn(new String[]{"*", "L" + step(l - o.at)}, app[i], w);
        }

        /** when the stay an opening fell in ended; 0: not known yet */
        private long left(long t) { for (int i = stays.size() - 1; i >= 0; i--) { Ahead.Stay s = stays.get(i); if (s.at <= t) return t < s.end ? s.end : 0; } return 0; }
        static int step(long ms) { return (int) Math.min(Ahead.STEPS, Math.max(0, ms) / (Ahead.STEP * M)); }

        static String[] when(long t, String place) {
            int h = hour(t); String part = h < 6 ? "n" : h < 10 ? "m" : h < 17 ? "d" : h < 22 ? "e" : "l";
            return new String[]{"*", part, place + part, place + part + (Usual.weekend(t) ? "W" : "w")};
        }
        static int hour(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.get(Calendar.HOUR_OF_DAY); }

        /** the apps before the i-th opening as contexts, one to four back; a pause of half an hour ends the chain */
        String[] last(int i) { return chain(i, i < app.length ? opens.get(i).at : now); }
        String[] chain(int i, long at) {
            ArrayList<String> L = new ArrayList<String>(); StringBuilder b = new StringBuilder(); long t = at;
            L.add("*");
            for (int k = 1; k <= 4; k++) {
                boolean end = i - k < 0 || t - Math.max(opens.get(i - k).at, opens.get(i - k).end) > 30 * M;
                b.append('>').append(end ? "^" : String.valueOf(app[i - k]));
                L.add(b.toString());
                if (end) break;
                t = opens.get(i - k).at;
            }
            return L.toArray(new String[0]);
        }

        /** how likely you leave in each ten-minute step from t on; the last: later */
        double[] until(long t, String place, List<long[]> must) {
            long since = t; ArrayList<Ahead.Stay> past = new ArrayList<Ahead.Stay>();
            for (Ahead.Stay s : stays) { if (s.end <= t) { past.add(s); since = s.end; } else break; }
            if (must == null) { must = new ArrayList<long[]>(); for (long[] e : events) if (e[2] == 1 && e[0] > t && e[0] < t + D) must.add(new long[]{e[0], LEAD * M}); }
            return Ahead.until(past, place, since, t, must);
        }

        /** each way's chances for every app */
        private double[][] guess(long t, String place, double[] ph, String[] chain, double[] leave) {
            double[][] p = new double[WAYS.length][]; int n = size(); String[] now = when(t, place);
            p[COUNT] = table[COUNT].p(now, n);
            p[CHAIN] = table[CHAIN].p(chain, n);
            p[PERIOD] = table[PERIOD].p(now, n);
            p[PHASE] = new double[n];
            p[LEAVE] = new double[n];
            for (int s = 0; s < ph.length; s++) if (ph[s] > 0.01) mix(p[PHASE], table[PHASE].p(new String[]{"*", "P" + s, "P" + s + place}, n), ph[s]);
            for (int s = 0; s < leave.length; s++) if (leave[s] > 0.005) mix(p[LEAVE], table[LEAVE].p(new String[]{"*", "L" + s}, n), leave[s]);
            for (double[] v : p) { double all = 0; for (double z : v) all += z; for (int i = 0; i < n; i++) v[i] /= all; }
            return p;
        }
        private static void mix(double[] a, double[] b, double w) { for (int i = 0; i < a.length; i++) a[i] += w * b[i]; }

        /** the chance of each app to be opened next, at a moment after everything the model knows */
        HashMap<String, Double> next(long t, String place, double[] ph, String[] chain, double[] leave) {
            HashMap<String, Double> R = new HashMap<String, Double>();
            if (table == null) return R;
            double[][] p = guess(t, place, ph, chain, leave);
            for (int i = 0; i < apps.size(); i++) { double s = 0; for (int k = 0; k < WAYS.length; k++) s += weight[k] * p[k][i]; R.put(apps.get(i), s); }
            return R;
        }

        /** how much each day before d is like the stretch of life d is in */
        private double[] alike(int d) {
            double[] r = new double[Math.max(1, d)]; Arrays.fill(r, 1);
            if (d < 6) return r;
            double[][] v = new double[d][apps.size() + 1 + SIZES[2]];
            for (int i = 0; i < app.length; i++) { int e = day(opens.get(i).at); if (e < d) v[e][app[i]] += 0.2; }     // openings come in bursts: five say as much as one that stood alone
            for (Ahead.Stay s : stays) for (long t = s.at; t < s.end; t += 60 * M) { int e = day(t); if (e >= 0 && e < d) v[e][size() + place(s.place)] += 0.25; }
            cuts = Chance.periods(v, 1 / 60.0);
            double[] cur = sum(v, cuts[cuts.length - 1], d);
            for (int c = 0; c < cuts.length - 1; c++) {
                double a = Math.pow(Math.max(0, (Chance.alike(sum(v, cuts[c], cuts[c + 1]), cur) - 0.5) / 0.5), 2);
                Arrays.fill(r, cuts[c], cuts[c + 1], a);
            }
            return r;
        }
        private static double[] sum(double[][] v, int a, int b) { double[] s = new double[v[0].length]; for (int i = a; i < b; i++) for (int j = 0; j < s.length; j++) s[j] += v[i][j]; return s; }
        private int place(String p) { int i = places.indexOf(p); return p.equals("out") ? SIZES[2] - 1 : i < 0 ? SIZES[2] - 2 : i; }

        /** the signs of every quarter of an hour from a to b */
        int[][] signs(long a, long b) {
            int n = Math.max(1, (int) ((b - a) / Q)); int[][] x = new int[n][SIZES.length]; int s = 0, o = 0;
            for (int i = 0; i < n; i++) {
                long t = a + i * Q, mid = t + Q / 2;
                if (!out.isEmpty() && out.contains(Spend.dayStart(mid))) { Arrays.fill(x[i], -1); continue; }
                x[i][0] = hour(t) / 2;
                x[i][1] = Usual.weekend(t) ? 1 : 0;
                while (s < stays.size() && stays.get(s).end <= mid) s++;
                x[i][2] = s < stays.size() && stays.get(s).at <= mid ? place(stays.get(s).place) : -1;
                long most = 0; x[i][3] = 15;
                while (o < opens.size() && opens.get(o).end <= t && opens.get(o).at < t) o++;
                for (int k = o; k < opens.size() && opens.get(k).at < t + Q; k++) { long l = Math.min(opens.get(k).end, t + Q) - Math.max(opens.get(k).at, t); if (l > most) { most = l; x[i][3] = Math.min(14, opens.get(k).group); } }
                x[i][4] = within(events, mid);
                x[i][5] = within(walks, mid);
            }
            return x;
        }
        private static int within(List<long[]> L, long t) { for (long[] e : L) if (e[0] <= t && t < e[1]) return 1; return 0; }

        /** a phase in words: where, what with, when */
        String name(int s) {
            int p = phases.typical(s, 2), g = phases.typical(s, 3); double none = phases.share(s, 3, 15);
            String where = p == SIZES[2] - 1 ? "out" : p < places.size() ? "at " + places.get(p) : "elsewhere";
            return where + (none > 0.75 ? ", the phone aside" : g < AppGroups.NAMES.length && g != AppGroups.SAMSUNG && g != AppGroups.TOOLS && g != AppGroups.OTHER && g != AppGroups.TNHUD ? ", " + AppGroups.NAMES[g] : "") + (phases.share(s, 4, 1) > 0.5 ? ", an event on" : "") + (phases.share(s, 5, 1) > 0.5 ? ", on foot" : "");
        }
    }

    // ---------------------------------------------------------------- on the phone

    static volatile Model model; private static volatile HashMap<String, Double> chances; private static volatile Phases.Now phase; private static volatile Ahead.Plays plays;
    private static volatile String here; private static volatile double[] leave; private static final HashMap<String, double[]> hazards = new HashMap<String, double[]>();
    private static volatile long builtAt, readAt; private static volatile boolean busy;

    private static File file(Context c) { return new File(c.getFilesDir(), "forecast.txt"); }
    private static String place() { return Places.nowAt == null ? "out" : Places.nowAt; }

    /** a row of the home opened: kept with its time, for how long before leaving it is wanted */
    static void row(final Context c, final String key) {
        final long now = System.currentTimeMillis(); final Context a = c.getApplicationContext();
        Bg.run(new Runnable() { public void run() {
            synchronized (Forecast.class) {
                try (FileOutputStream o = new FileOutputStream(file(a), true)) { o.write(("R|" + now / M + "|" + key.replace('|', ' ') + "\n").getBytes("UTF-8")); }
                catch (IOException e) { Incidents.fail(a, "forecast row", e); }
            }
        } });
    }

    /** what is kept, brought up to date from Android's app log and the place log */
    private static synchronized ArrayList<String[]> log(Context c, long now) throws IOException {
        File f = file(c); ArrayList<String[]> L = new ArrayList<String[]>(); long since = Prefs.of(c).getLong("fcSince", 0), app = Math.max(since, now - 14 * D), stay = since;
        if (f.exists()) for (String l : Disk.text(f).split("\n")) {
            String[] x = l.split("\\|", -1);
            if (x.length < 3 || !x[1].matches("\\d+")) continue;
            long t = Long.parseLong(x[1]) * M;
            if (t < now - 90 * D) continue;
            L.add(x);
            if (x[0].equals("O")) app = Math.max(app, Long.parseLong(x[2])); else if (x[0].equals("S")) stay = Math.max(stay, t);
        }
        ArrayList<Trace.Bit> at = Trace.read(c, Trace.AT, now - 60 * D, now);
        for (Trace.Bit b : at) if (b.at > stay && b.end < now) L.add(new String[]{"S", "" + b.at / M, "" + b.end / M, b.what.replace('|', ' ')});
        for (Trace.Use u : Trace.uses(c, app + 1, now - M)) {
            String w = "out";
            for (Trace.Bit b : at) if (b.at <= u.at && u.at < b.end) w = b.what.replace('|', ' ');
            L.add(new String[]{"O", "" + u.at / M, "" + u.end, u.pkg, w, "" + u.at});
        }
        StringBuilder b = new StringBuilder();
        for (String[] x : L) { for (int i = 0; i < x.length; i++) b.append(i == 0 ? "" : "|").append(x[i]); b.append('\n'); }
        Disk.write(f, b.toString());
        return L;
    }

    /** goes through everything again: at the start, then every six hours */
    static void build(Context c) {
        long now = System.currentTimeMillis();
        try {
            ArrayList<Open> O = new ArrayList<Open>(); ArrayList<Trace.Bit> S = new ArrayList<Trace.Bit>(); HashMap<String, ArrayList<Long>> rows = new HashMap<String, ArrayList<Long>>(); HashMap<String, Integer> group = new HashMap<String, Integer>();
            for (String[] x : log(c, now)) {
                long t = Long.parseLong(x[1]) * M;
                if (x[0].equals("S")) S.add(new Trace.Bit(Trace.AT, t, Long.parseLong(x[2]) * M, x[3], ""));
                else if (x[0].equals("R")) { ArrayList<Long> r = rows.get(x[2]); if (r == null) rows.put(x[2], r = new ArrayList<Long>()); r.add(t); }
                else if (x.length >= 6) {
                    Integer g = group.get(x[3]);
                    if (g == null) group.put(x[3], g = AppGroups.pkg(c, x[3], null));
                    O.add(new Open(Long.parseLong(x[5]), Long.parseLong(x[2]), x[3], x[4], g));
                }
            }
            Trace.sort(S);
            java.util.Collections.sort(O, new java.util.Comparator<Open>() { public int compare(Open a, Open b) { return Long.compare(a.at, b.at); } });
            ArrayList<long[]> E = new ArrayList<long[]>(), W = new ArrayList<long[]>();
            ArrayList<Trace.Bit> EV = Trace.read(c, Trace.EVENT, now - 90 * D, now + D);
            After.learn(EV, O, now);
            for (Trace.Bit b : EV) E.add(new long[]{b.at, b.end, EventSheet.isPhysicalLoc(b.more) && Moments.placeLike(b.more) ? 1 : 0});
            for (Trace.Bit b : Trace.read(c, Trace.WALK, now - 90 * D, now)) W.add(new long[]{b.at, b.end});
            Model m = new Model(O, Ahead.chain(S), E, W, now); m.out = Yester.out(c).keySet();
            for (HomeData.Item e : HomeData.eventsOn(c, Spend.dayStart(now))) m.off |= e.allDay && Lives.off(e.title);
            m.learn(); ArrayList<Long> left = new ArrayList<Long>();
            for (Ahead.Stay s : m.stays) if (!s.place.equals("out")) left.add(s.end);
            synchronized (hazards) { hazards.clear(); for (String k : rows.keySet()) if (rows.get(k).size() >= 4) hazards.put(k, Ahead.hazard(rows.get(k), left, rows.get(k).get(0))); }
            model = m;
            Look.learn(c, m, now);
            Visit.build(c);
        } catch (IOException e) { Incidents.fail(c, "forecast", e); } catch (RuntimeException e) { Incidents.fail(c, "forecast", e); }
    }

    /** now: the phase, the last apps, the plays of the day */
    static void refresh(final Context c) {
        Model m = model;
        if (m == null || m.phases == null) return;
        long now = System.currentTimeMillis(), since = now; String at = place();
        try {
            ArrayList<Open> O = new ArrayList<Open>(); HashMap<String, Integer> group = new HashMap<String, Integer>();
            for (Open o : m.opens) { if (o.at >= now - 2 * D) O.add(o); group.put(o.pkg, o.group); }
            for (Trace.Use u : Trace.uses(c, Math.max(m.now - M, now - D), now)) if (O.isEmpty() || u.at > O.get(O.size() - 1).at) { Integer g = group.get(u.pkg); O.add(new Open(u.at, u.end, u.pkg, at, g == null ? AppGroups.OTHER : g)); }
            ArrayList<Trace.Bit> S = Trace.read(c, Trace.AT, now - 14 * D, now); ArrayList<Ahead.Stay> done = new ArrayList<Ahead.Stay>(m.stays);
            if (!S.isEmpty()) { Trace.Bit b = S.get(S.size() - 1); since = b.end < now ? b.end : b.at; if (b.end < now && (done.isEmpty() || done.get(done.size() - 1).at < b.at - M)) done.add(new Ahead.Stay(b.what, b.at, b.end)); }
            Model n = new Model(O, done, m.events, m.walks, now);
            n.places.clear(); n.places.addAll(m.places); n.apps.clear(); n.apps.addAll(m.apps);
            for (int i = 0; i < n.app.length; i++) n.app[i] = n.index(O.get(i).pkg);
            if (since < now) done.add(new Ahead.Stay(at, since, now));                // the stay that is on, for the signs
            Phases.Now p = new Phases.Now();
            m.phases.follow(n.signs(now - 2 * D, now), p);
            if (since < now) done.remove(done.size() - 1);
            ArrayList<long[]> must = new ArrayList<long[]>();
            for (long[] e : m.events) if (e[2] == 1 && e[0] > now && e[0] < now + D) must.add(new long[]{e[0], LEAD * M});
            long night = Spend.dayStart(now + D + 2 * 3600000L);
            Ahead.Plays a = Ahead.play(done, at, since, now, night, must, new Random(now / Q));
            all = a;
            stayed = done.size();
            if (choice == null && loaded != Spend.dayStart(now)) {                                                       // the answer to yesterday evening's question
                loaded = Spend.dayStart(now);
                String s = Prefs.str(c, "fcChoice", ""); int i = s.indexOf('|');
                if (i > 0 && Long.parseLong(s.substring(0, i)) > now) { choiceAt = Long.parseLong(s.substring(0, i)); choice = s.substring(i + 1); }
            }
            Ahead.Plays b = choice != null && choiceAt > now ? a.keep(choice, choiceAt) : a;
            leave = b == a ? Ahead.until(done, at, since, now, must) : b.steps();
            ArrayList<Long> opened = new ArrayList<Long>();
            for (Open o : m.opens) if (o.at < now - 2 * D) opened.add(o.at);
            for (Open o : O) opened.add(o.at);
            Look.day(opened, m.events, m.walks, now);
            Figure.opened(opened);
            if (Usual.minute(now) >= 19 * 60) {
                ArrayList<long[]> calls = new ArrayList<long[]>(); for (Trace.Bit b0 : Trace.read(c, Trace.CALL, Spend.dayStart(now), now)) if (b0.end > b0.at) calls.add(new long[]{b0.at, b0.end});
                ArrayList<Ahead.Stay> st = new ArrayList<Ahead.Stay>(done); if (since < now) st.add(new Ahead.Stay(at, since, now));
                Look.spent = Answers.spent(O, st, m.walks, calls, Spend.dayStart(now), now);
            } else Look.spent = null;
            differs = Differs.gone(done, at, since, now);
            if (differs == null) differs = Differs.pace(opened, now);
            chances = m.next(now, at, p.soon(), n.chain(O.size(), now), leave);
            here = at; phase = p; plays = b; readAt = now;
            Yester.keep(c, plays(), at);
            if (now - askedAt > Q && OneAsk.on(c)) {
                askedAt = now;
                OneAsk.read(c, plays(), plays() == null || OneAsk.part(Usual.minute(now)) != 2 || !OneAsk.free(c, now) ? null : Ahead.play(done, at, since, now, Spend.dayStart(night + 26 * 3600000L), must, new Random(now / Q)));
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { NextWord.read(); } });
        } catch (RuntimeException e) { Incidents.fail(c, "forecast now", e); }
    }

    /** each minute from the service, and when the home comes back (soon): the model every six hours, now each minute; every quarter of an hour with the screen off */
    static void tick(final Context c, final boolean soon) {
        long now = System.currentTimeMillis(); android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        final boolean build = !soon && now - builtAt > 6 * 3600000L;
        if (busy || !Adapt.on(c) || !build && now - readAt < (soon ? 5000 : pm != null && pm.isInteractive() ? M - 5000 : Q)) return;
        busy = true;
        if (build) builtAt = now;
        final Context a = c.getApplicationContext();
        Bg.run(new Runnable() { public void run() { try { if (build) build(a); refresh(a); } finally { busy = false; } } });
    }

    private static volatile Ahead.Plays all; private static volatile int stayed; private static volatile String choice, differs; private static volatile long choiceAt, loaded, askedAt;
    private static boolean fresh() { return System.currentTimeMillis() - readAt < 20 * M; }

    /** the plays of today once enough stays are known to draw from (a week, a dozen stays), else null */
    static Ahead.Plays plays() { Model m = model; return m == null || !fresh() || m.days < 8 || stayed < 12 ? null : plays; }
    static String here() { return here; }

    /** counts on being at a place at a time today: the plays that go another way are left out; null: undecided again */
    static void choose(String place, long at) {
        Ahead.Plays p = all;
        choice = place;
        choiceAt = at;
        if (p == null) return;
        plays = place == null ? p : p.keep(place, at);
        leave = plays.steps();
    }
    static String chosen() { long now = System.currentTimeMillis(); return choice != null && choiceAt > now && choiceAt < Spend.dayStart(now) + D ? choice : null; }

    /** what is left out or counted changed: learnt again at the next tick */
    static void again(Context c) { builtAt = 0; readAt = 0; tick(c, false); }
    /** the life you are in when it isn't the ordinary one, or null */
    static String life() { Model m = model; if (m == null || m.life == null || m.days < 8) return null; int b = Lives.best(m.life); return b == Lives.ORDINARY || m.life[b] < 0.6 ? null : Lives.NAMES[b]; }

    /** what is different today, or null */
    static String differs(Context c) { return !Ghosts.on(c) || !fresh() ? null : differs != null ? differs : life(); }

    /** the app that comes next, when the mix has proved itself and this one is clearly ahead; else null */
    static String sure() { return sure(0.3); }
    static String sure(double least) {
        Model m = model; HashMap<String, Double> p = chances; String b = null; double first = 0, second = 0;
        if (m == null || p == null || !m.good() || !fresh()) return null;
        for (String k : p.keySet()) { double v = p.get(k); if (v > first) { second = first; first = v; b = k; } else second = Math.max(second, v); }
        return first >= least && first >= 1.5 * second ? b : null;
    }

    /** the phase that is on, by name (Adapt's corrections are kept by it), or null; and its place on the map, -1 */
    static String phaseName() { Model m = model; Phases.Now p = phase; return m == null || p == null || m.days < 5 || !fresh() ? null : m.name(p.best()); }
    static int phaseNow() { Model m = model; Phases.Now p = phase; if (m != null && p != null && fresh()) for (int i = 0; i < m.map().size(); i++) if (m.map().get(i).name.equals(m.name(p.best()))) return i; return -1; }

    /** the likeliest of these apps, or null while the mix has not proved itself */
    static ArrayList<String> best(ArrayList<String> keys, int max) {
        Model m = model; final HashMap<String, Double> p = chances;
        if (m == null || p == null || !m.good() || System.currentTimeMillis() - readAt > 20 * M) return null;
        ArrayList<String> L = new ArrayList<String>(); java.util.HashSet<String> had = new java.util.HashSet<String>(); final HashMap<String, Double> s = new HashMap<String, Double>();
        for (String k : keys) { int i = k.indexOf('/'); String g = i > 0 ? k.substring(0, i) : k; Double v = p.get(g); if (v != null && v > 0.01 && had.add(g)) { L.add(k); s.put(k, v); } }
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return Double.compare(s.get(b), s.get(a)); } });
        return L.isEmpty() ? null : new ArrayList<String>(L.subList(0, Math.min(max, L.size())));
    }

    /** 0 to 1: how likely a row is wanted now because you are about to leave */
    static float soon(String row) {
        double[] h, l = leave;
        synchronized (hazards) { h = hazards.get(row); }
        return h == null || l == null || System.currentTimeMillis() - readAt > 20 * M ? 0 : (float) Math.min(1, Ahead.soon(h, l));
    }

    /** true when you leave within half an hour in most cases, seen on enough stays */
    static boolean leaving() {
        double[] l = leave; Ahead.Plays p = plays;
        return l != null && p != null && !"out".equals(here) && System.currentTimeMillis() - readAt < 20 * M && l[0] + l[1] + l[2] >= 0.6;
    }

    static void forget(Context c) {
        synchronized (Forecast.class) { File f = file(c); if (f.exists() && !f.delete()) Incidents.fail(c, "forecast forget", new IOException("not deleted")); }
        Prefs.of(c).edit().putLong("fcSince", System.currentTimeMillis()).apply();
        synchronized (hazards) { hazards.clear(); }
        model = null; chances = null; phase = null; plays = null; all = null; leave = null; choice = null; differs = null; builtAt = 0;
        Visit.forget();
        Yester.forget(c);
        Pause.forget(c);
        Prefs.of(c).edit().remove("dnLog").apply();
    }

    // ---------------------------------------------------------------- Ask

    /** 1: the day ahead, 2: where at a time, 3: how good the guesses are; 0: none of these */
    static int asked(String line) {
        String l = line.trim().toLowerCase(Locale.ROOT).replaceAll("[?.!]+$", "");
        if (l.matches("how (?:does|will) my day (?:go|go on|look from here)|(?:play|simulate) my day|what do you expect(?: today)?|(?:my |the )?day ahead")) return 1;
        if (l.matches("(?:which|what) film(?: is (?:it|this|in|loaded))?")) return 8;
        if (Taste.asked(line)) return 7;
        if (Pause.asked(line)) return 5;
        if (Reckon.parse(line) != null) return 4;
        if (l.matches("(?:what|which) (?:sort of )?(?:life|week) is (?:it|this)")) return 6;
        if (l.matches("where (?:will|am) i (?:be )?(?:at|around|by) \\d{1,2}(?:[:.]\\d\\d)?")) return 2;
        return l.matches("how good are your guesses|are your guesses any good|(?:the )?referee|what (?:phase|part) of (?:the|my) day is (?:it|this)") ? 3 : 0;
    }

    static void run(final Context c, final String line, Extra.Out o) {
        final int k = asked(line);
        if (k == 8) { o.text(Film.now == Film.NONE ? "No film: \"The film of the hour\" is off, or the place is not known." : Character.toUpperCase(Film.NAMES[Film.now].charAt(0)) + Film.NAMES[Film.now].substring(1) + ", by the light outside."); return; }
        if (k == 7) { o.text(Taste.say(c, line)); return; }
        if (k == 5) { o.text(Pause.say(c)); return; }
        Trace.later(c, o, new Trace.Work() { public String run() {
            if (!Adapt.on(c)) return "\"Views follow the situation\" is off in the settings, so nothing is learnt.";
            if (model == null) { build(c); builtAt = System.currentTimeMillis(); }
            refresh(c);
            if (model == null || plays == null) return "Too little is known yet: this needs a few days of apps opened and places visited.";
            if (k == 4) { Model m = model; return Reckon.answer(c, Reckon.parse(line), plays, m.stays, here); }
            if (k == 6) return lives();
            return k == 3 ? referee() : k == 2 ? where(line) : ahead();
        } });
    }

    private static String clock(long t) { return new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new java.util.Date(t)); }

    private static String lives() {
        Model m = model; StringBuilder b = new StringBuilder(); double[] p = m.life;
        if (p == null || m.days < 8) return "Too little is known yet: this needs about a week.";
        int best = Lives.best(p);
        b.append("This looks like ").append(Lives.NAMES[best]).append(" (").append(Math.round(p[best] * 100)).append(" %)");
        for (int i = 0; i < 4; i++) if (i != best && p[i] >= 0.05) b.append(", ").append(Lives.NAMES[i]).append(' ').append(Math.round(p[i] * 100)).append(" %");
        double n = 0;
        for (double w : Lives.weights(m.lives(m.days, true))) n += w;
        return b.append(". The guesses go by the days like it, as many as ").append(Math.round(n)).append(" of ").append(m.days).append(m.out.isEmpty() ? "." : "; " + m.out.size() + " left out by you.").toString();
    }

    private static String ahead() {
        Ahead.Plays p = plays; StringBuilder b = new StringBuilder(Ahead.say(p, here, Locale.UK));
        long hour = p.now - p.now % 3600000L + 3600000L; String was = null;
        for (long t = hour; t < p.now + p.at.get(0).length * Q; t += 3600000L) {
            ArrayList<Object[]> w = p.where(t);
            if (w.isEmpty() || w.get(0)[0].equals(was)) continue;
            was = (String) w.get(0)[0];
            b.append('\n').append(clock(t)).append(": ").append(was).append(", ").append(Math.round((Double) w.get(0)[1] * 100)).append(" %");
        }
        return b.append("\nFrom ").append(Ahead.PLAYS).append(" plays of the day, drawn from ").append(model.stays.size()).append(" stays.").toString();
    }

    private static String where(String line) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2})(?:[:.](\\d\\d))?").matcher(line);
        if (!m.find()) return "At what time?";
        Calendar k = Calendar.getInstance(); long now = k.getTimeInMillis();
        k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(1)) % 24); k.set(Calendar.MINUTE, m.group(2) == null ? 0 : Integer.parseInt(m.group(2)) % 60);
        ArrayList<Object[]> w = k.getTimeInMillis() < now - Q ? new ArrayList<Object[]>() : plays.where(Math.max(now, k.getTimeInMillis()));
        if (w.isEmpty()) return "Only the rest of today can be played.";
        StringBuilder b = new StringBuilder("At " + clock(k.getTimeInMillis()) + ": ");
        for (int i = 0; i < Math.min(3, w.size()); i++) b.append(i == 0 ? "" : ", ").append(w.get(i)[0]).append(' ').append(Math.round((Double) w.get(i)[1] * 100)).append(" %");
        return b.append('.').toString();
    }

    /** the phase that is on, for "why this view" too; null: not known */
    static String phase() {
        Model m = model; Phases.Now p = phase;
        if (m == null || p == null || m.days < 5) return null;
        int s = p.best(), h = p.half();
        return "Phase: " + m.name(s) + " (" + Math.round(p.p[s] * 100) + " %), " + (h >= Phases.LONGEST ? "no end in sight." : "even odds that it is over by " + clock(readAt + Math.max(1, h) * Q) + ".");
    }

    private static String referee() {
        Model m = model; StringBuilder b = new StringBuilder(); String ph = phase();
        if (ph != null) b.append(ph).append('\n');
        if (m.judged == 0) return b.append("No guess judged yet: that starts on the fourth day.").toString();
        b.append(m.judged).append(" openings guessed in advance. The chance given to the app you then opened, on average:");
        for (int k = 0; k < WAYS.length; k++) b.append('\n').append(WAYS[k]).append(": ").append(Math.round(Math.exp(-m.loss[k]) * 100)).append(" %, weight ").append(Math.round(m.weight[k] * 100)).append(" %");
        b.append("\nall mixed: ").append(Math.round(Math.exp(-m.loss[WAYS.length]) * 100)).append(" %");
        b.append("\n").append(m.good() ? "The mix clearly beats counting (" + Math.round(m.sure * 100) + " % sure), so it chooses the likely apps." : "The mix is not clearly better than counting (" + Math.round(m.sure * 100) + " %, 90 are needed), so it moves nothing yet.");
        if (m.cuts.length > 1) b.append("\nLife changed last on ").append(new java.text.SimpleDateFormat("d MMMM", Locale.UK).format(new java.util.Date(m.start(m.cuts[m.cuts.length - 1])))).append("; days like the ones since then count most.");
        if (Visit.said() != null) b.append('\n').append(Visit.said());
        return b.toString();
    }
}

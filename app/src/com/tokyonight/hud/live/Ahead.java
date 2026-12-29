package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * The rest of the day, played a few hundred times over (Monte Carlo) from how your days went: a Markov renewal chain over the places you
 * were at. From each place it draws a stay like this one, by the hour it began and the sort of day, takes how long that one lasted, given
 * that it lasts at least as long as this one already does, and where you went from there; then the next, until midnight. An event with a
 * place ends a stay in time for it. Out of the plays come when you leave, where you are at some hour, when you are home. Also how long
 * before leaving an app is opened (a hazard over ten-minute steps, with the leaving time taken from the plays). Pure (AheadTest).
 */
final class Ahead {
    private Ahead() { }
    static final int PLAYS = 400; private static final long M = 60000L, H = 3600000L;

    static final class Stay { String place; long at, end; double weight = 1; Stay(String place, long at, long end) { this.place = place; this.at = at; this.end = end; } }

    /** the plays: for each when the stay you are in ends, where it goes on, and where you are at each quarter of an hour from now on */
    static final class Plays {
        long now; long[] leave = new long[PLAYS]; String[] to = new String[PLAYS]; ArrayList<String[]> at = new ArrayList<String[]>(); long[] home = new long[PLAYS];

        /** the time by which so many of the plays have left, 0: they don't today */
        long leaves(double part) { long[] s = leave.clone(); Arrays.sort(s); long v = s[(int) Math.min(s.length - 1, part * s.length)]; return v == Long.MAX_VALUE ? 0 : v; }
        double stays() { int n = 0; for (long l : leave) if (l == Long.MAX_VALUE) n++; return n / (double) leave.length; }
        long homeBy(double part) { long[] s = home.clone(); Arrays.sort(s); long v = s[(int) Math.min(s.length - 1, part * s.length)]; return v == Long.MAX_VALUE ? 0 : v; }

        /** only the plays that are at a place at a time; the same when none is */
        Plays keep(String place, long t) {
            int q = (int) ((t - now) / (15 * M)); ArrayList<Integer> k = new ArrayList<Integer>(); Plays p = new Plays();
            for (int i = 0; i < at.size(); i++) if (q >= 0 && q < at.get(i).length && place.equals(at.get(i)[q])) k.add(i);
            if (k.isEmpty()) return this;
            p.now = now; p.leave = new long[k.size()]; p.home = new long[k.size()]; p.to = new String[k.size()];
            for (int i = 0; i < k.size(); i++) { p.leave[i] = leave[k.get(i)]; p.home[i] = home[k.get(i)]; p.to[i] = to[k.get(i)]; p.at.add(at.get(k.get(i))); }
            return p;
        }
        /** the share of plays that leave in each ten minutes from now on, for the ring */
        float[] glow() { float[] g = new float[144]; for (long l : leave) if (l != Long.MAX_VALUE) { int k = (int) ((l - now) / (STEP * M)); if (k >= 0 && k < g.length) g[k] += 1f / leave.length; } return g; }
        /** how likely it leaves in each of the hazard's steps, the last: later */
        double[] steps() { double[] r = new double[STEPS + 1]; for (long l : leave) r[l == Long.MAX_VALUE ? STEPS : (int) Math.min(STEPS, Math.max(0, l - now) / (STEP * M))] += 1.0 / leave.length; return r; }

        /** {place, how likely} at a time, the likeliest first */
        ArrayList<Object[]> where(long t) {
            int q = (int) ((t - now) / (15 * M)); HashMap<String, Integer> n = new HashMap<String, Integer>(); ArrayList<Object[]> R = new ArrayList<Object[]>();
            for (String[] p : at) { String w = q < 0 || q >= p.length ? null : p[q]; if (w != null) { Integer k = n.get(w); n.put(w, k == null ? 1 : k + 1); } }
            for (Map.Entry<String, Integer> e : n.entrySet()) R.add(new Object[]{e.getKey(), e.getValue() / (double) at.size()});
            java.util.Collections.sort(R, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Double.compare((Double) b[1], (Double) a[1]); } });
            return R;
        }
        /** where it goes on from here, the likeliest: {place, how likely}, or null when no play leaves */
        Object[] next() {
            HashMap<String, Integer> n = new HashMap<String, Integer>(); String b = null; int all = 0;
            for (String w : to) if (w != null) { Integer k = n.get(w); n.put(w, k == null ? 1 : k + 1); all++; if (b == null || n.get(w) > n.get(b)) b = w; }
            return b == null ? null : new Object[]{b, n.get(b) / (double) to.length};
        }
    }

    /** the stays in order without gaps: what lies between two is "out", unless it is most of a day; one under ten minutes is passed over */
    static ArrayList<Stay> chain(List<Trace.Bit> stays) {
        ArrayList<Stay> R = new ArrayList<Stay>();
        for (Trace.Bit b : stays) {
            if (b.end - b.at < 10 * M) continue;
            Stay last = R.isEmpty() ? null : R.get(R.size() - 1);
            if (last != null && last.place.equals(b.what) && b.at - last.end < 10 * M) { last.end = b.end; continue; }
            if (last != null && b.at - last.end >= 10 * M && b.at - last.end < 20 * H) R.add(new Stay("out", last.end, b.at)); else if (last != null && b.at - last.end < 10 * M) last.end = b.at;
            R.add(new Stay(b.what, b.at, b.end));
        }
        return R;
    }

    private static int minute(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); }

    /** how much a stay in the past is like one that began then: the same sort of day, near in the hour, in a period like this one */
    private static double like(Stay s, int minute, boolean weekend) {
        double d = Math.abs(minute(s.at) - minute); d = Math.min(d, 1440 - d);
        return s.weight * Math.exp(-d * d / (2 * 90 * 90)) * (Usual.weekend(s.at) == weekend ? 1 : 0.25);
    }

    /** past: finished stays, in order; here: where you are and since when; must: {when, how long before to leave} of events with a place, in ms */
    static Plays play(List<Stay> past, String here, long since, long now, long until, List<long[]> must, Random r) {
        Plays P = new Plays(); P.now = now; int quarters = (int) ((until - now) / (15 * M)) + 1;
        for (int k = 0; k < PLAYS; k++) {
            String place = here; long from = since, t = now; String[] w = new String[quarters]; boolean first = true;
            P.home[k] = here.equals("home") ? now : Long.MAX_VALUE;
            for (int hop = 0; hop < 20 && t < until; hop++) {
                double all = 0; long gone = t - from; int m = minute(from); boolean we = Usual.weekend(from);
                double[] weight = new double[past.size()];
                for (int i = 0; i + 1 < past.size(); i++) { Stay s = past.get(i); if (s.place.equals(place) && s.end - s.at > gone) all += weight[i] = like(s, m, we); }
                long end; String to;
                if (all < 1e-6) { end = until; to = null; }
                else {
                    double x = r.nextDouble() * all; int i = 0;
                    while (i < weight.length - 1 && (x -= weight[i]) > 0) i++;
                    while (weight[i] == 0 && i > 0) i--;
                    Stay s = past.get(i);
                    end = Math.max(t + M, from + s.end - s.at + (long) (r.nextGaussian() * 5 * M));
                    to = past.get(i + 1).place;
                }
                for (long[] e : must) { long go = e[0] - e[1]; if (go > t && go < end) { end = go; to = "the event"; } }
                for (int q = (int) Math.max(0, (t - now + 15 * M - 1) / (15 * M)); q < quarters && now + q * 15 * M < end; q++) w[q] = place;
                if (first) { P.leave[k] = to == null || end >= until ? Long.MAX_VALUE : end; P.to[k] = P.leave[k] == Long.MAX_VALUE ? null : to; first = false; }
                if (to == null) break;
                place = to.equals("the event") ? "out" : to;
                from = t = end;
                if (place.equals("home") && t < until) P.home[k] = Math.min(P.home[k], t);
            }
            if (first) P.leave[k] = Long.MAX_VALUE;
            P.at.add(w);
        }
        return P;
    }

    // ---------------------------------------------------------------- how long before leaving

    static final int STEP = 10, STEPS = 9;

    /** of all times you left, the share in which it was opened so many ten-minute steps before: [0] in the last ten minutes. from: when it was first there to be opened */
    static double[] hazard(List<Long> opened, List<Long> all, long from) {
        double[] h = new double[STEPS]; ArrayList<Long> left = new ArrayList<Long>();
        for (long l : all) if (l >= from) left.add(l);
        if (left.size() < 4) return h;
        for (long l : left) {
            boolean[] in = new boolean[STEPS];
            for (long o : opened) { long d = l - o; if (d >= 0 && d < STEPS * STEP * M) in[(int) (d / (STEP * M))] = true; }
            for (int i = 0; i < STEPS; i++) if (in[i]) h[i]++;
        }
        for (int i = 0; i < STEPS; i++) h[i] /= left.size();
        return h;
    }

    /** how likely you leave in each ten-minute step from now on, the last: later. The same stays as in play, weighed instead of drawn */
    static double[] until(List<Stay> past, String here, long since, long now, List<long[]> must) {
        double[] r = new double[STEPS + 1]; double all = 0; int m = minute(since); boolean we = Usual.weekend(since); long go = Long.MAX_VALUE;
        for (long[] e : must) if (e[0] - e[1] > now) go = Math.min(go, e[0] - e[1]);
        for (int i = 0; i + 1 < past.size(); i++) {
            Stay s = past.get(i);
            if (!s.place.equals(here) || s.end - s.at <= now - since) continue;
            double w = like(s, m, we); long k = (Math.min(go, since + s.end - s.at) - now) / (STEP * M);
            r[(int) Math.min(STEPS, k)] += w;
            all += w;
        }
        if (all < 1e-6) { r = new double[STEPS + 1]; r[go == Long.MAX_VALUE ? STEPS : (int) Math.min(STEPS, (go - now) / (STEP * M))] = 1; return r; }
        for (int i = 0; i < r.length; i++) r[i] /= all;
        return r;
    }

    /** how likely it is opened in the next ten minutes because you are about to leave; until: how likely you leave in each step */
    static double soon(double[] hazard, double[] until) { double s = 0; for (int i = 0; i < STEPS; i++) s += hazard[i] * until[i]; return s; }

    // ---------------------------------------------------------------- said

    static String say(Plays p, String here, Locale l) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", l); StringBuilder b = new StringBuilder(); double stay = p.stays(); String at = here.equals("out") ? "You are out" : "You are at " + here;
        b.append(at);
        if (stay > 0.8) b.append("; in ").append(Math.round(stay * 100)).append(" of 100 plays you stay until midnight.");
        else {
            long a = p.leaves(0.1), m = p.leaves(0.5), z = p.leaves(0.9); Object[] n = p.next();
            b.append(m > 0 ? "; you leave about " + f.format(new java.util.Date(m)) + ", " + (z > 0 ? "between " + f.format(new java.util.Date(a)) + " and " + f.format(new java.util.Date(z)) : "from " + f.format(new java.util.Date(a)) + " on") + " in most plays" : "; you may leave from " + f.format(new java.util.Date(a)) + " on");
            if (n != null) b.append(", next ").append(n[0]).append(" (").append(Math.round((Double) n[1] * 100)).append(" %)");
            b.append('.');
        }
        long h = p.homeBy(0.5);
        if (!here.equals("home") && h > 0) b.append(" Home about ").append(f.format(new java.util.Date(h))).append('.');
        return b.toString();
    }
}

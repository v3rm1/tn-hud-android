package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * The figure under the last row, where there is room (pref hmFigure): one at a time, only when it has something to say, and it says it in
 * words above the lines; over them stands what it is (what), under them how to read it (how). Nothing in it moves. Which one stands there is the one that tells most now (pick):
 *
 *   go        the next departures, each as tall as your chance to catch it from here, when you are about to leave or stand near the stop
 *   charge    the charge until your bedtime as it went on your own evenings, when it may run short
 *   sleep     your last seven nights and tonight's up to the alarm, late in the evening
 *   slipped   the tasks you put off most, from four times on
 *   today     what the day went to, from eight in the evening; the ring's strokes have the same colours
 *   rain      the chance of rain over the next hours, when it is about to turn: until when it is dry, or when it stops
 *   pace      how often you took up the phone today against the middle half of your days like this one, when today lies outside it
 *   evening   the ways the evening may go, as a fan from now: two dozen of Ahead's plays, apart where it is open, together where it is settled
 *   knots     plans that wait for each other this week as strands that cross, the crossing thicker the less time lies between
 *   people    how close you are to the few you are most in touch with, against your own rhythm with them, when one has gone quiet
 *   land      today hour by hour against your usual day of this name, when it is fuller or emptier
 *   week      the coming seven days as hills, high where events lie close: which evening is free
 *
 * (The sums are Answers'.) A tap opens what it is about; swiped to the left it does not come back here for a while (Adapt.unlike). turn, shares, band, hills, free,
 * open, holds, tide and over are pure (FigureTest).
 */
final class Figure {
    private Figure() { }
    private static final long M = 60000L, H = 3600000L, D = 86400000L;
    static final float ROOM = 172, HIGH = 92;                       // dp: what it needs under the rows, and how high the lines stand

    // ---------------------------------------------------------------- pure

    /** when the chance of rain crosses a half in the next eight hours: {the time, 1 it begins or 0 it stops}; null: it doesn't. t: the hours, pop: per cent */
    static long[] turn(long[] t, float[] pop, long now) {
        int n = Math.min(t.length, pop.length), at = -1;
        for (int i = 0; i < n; i++) if (t[i] <= now) at = i;
        if (at < 0) return null;
        boolean wet = pop[at] >= 50;
        for (int i = at + 1; i < n && t[i] <= now + 8 * H; i++) if (pop[i] >= 50 != wet) {
            float q = Math.max(0, Math.min(1, (50 - pop[i - 1]) / (pop[i] - pop[i - 1])));       // between the two hours
            return new long[]{t[i - 1] + Math.round(q * (t[i] - t[i - 1])), wet ? 0 : 1};
        }
        return null;
    }

    /** how likely each place is at each quarter of an hour from now on: [place][quarter] */
    static float[][] shares(Ahead.Plays p, List<String> places) {
        int n = p.at.isEmpty() ? 0 : p.at.get(0).length; float[][] r = new float[places.size()][n];
        for (String[] w : p.at) for (int q = 0; q < n; q++) { int i = w[q] == null ? -1 : places.indexOf(w[q]); if (i >= 0) r[i][q] += 1f / p.at.size(); }
        return r;
    }

    /** how many by each half hour of a day: {today, a quarter of the days, the middle, three quarters}[48], today only up to now (-1 after); null below six days of this sort. opens in order */
    static float[][] band(List<Long> opens, long now) {
        java.util.TreeMap<Long, int[]> days = new java.util.TreeMap<Long, int[]>(); long today = Spend.dayStart(now); boolean we = Usual.weekend(now);
        for (long t : opens) {
            if (t < now - 36 * D || t > now) continue;
            long d = Spend.dayStart(t); if (d != today && Usual.weekend(t) != we) continue;
            int[] c = days.get(d); if (c == null) days.put(d, c = new int[48]); c[Math.min(47, (int) ((t - d) / (30 * M)))]++;
        }
        int[] mine = days.remove(today); if (days.size() > 0) days.pollFirstEntry();                       // the first day is seldom whole
        if (mine == null || days.size() < 6) return null;
        float[][] r = new float[4][48]; int[] sum = new int[days.size()]; int own = 0, last = (int) ((now - today) / (30 * M));
        for (int h = 0; h < 48; h++) {
            int k = 0; for (int[] c : days.values()) sum[k++] += c[h];
            int[] s = sum.clone(); java.util.Arrays.sort(s); int n = s.length; own += mine[h];
            r[0][h] = h <= last ? own : -1; r[1][h] = s[(n - 1) / 4]; r[2][h] = s[n / 2]; r[3][h] = s[n - 1 - (n - 1) / 4];
        }
        return r;
    }

    /** how high the hill of a day stands at each quarter of an hour from seven to midnight, 0..1 of the highest: a bell on each stretch of its events. events: {start, end} */
    static float[][] hills(List<List<long[]>> days, long[] starts) {
        float[][] r = new float[days.size()][68]; float most = 0.001f;
        for (int d = 0; d < r.length; d++) for (int q = 0; q < 68; q++) {
            double t = starts[d] + 7 * H + (q + 0.5) * 15 * M;
            for (long[] e : days.get(d)) { double off = t < e[0] ? e[0] - t : t > e[1] ? t - e[1] : 0; r[d][q] += Math.exp(-off * off / (2.0 * (25 * M) * (25 * M))); }
            most = Math.max(most, r[d][q]);
        }
        for (float[] x : r) for (int q = 0; q < 68; q++) x[q] /= most;
        return r;
    }
    /** the first of the days whose evening (six to eleven) has least in it */
    static int free(List<List<long[]>> days, long[] starts) {
        int b = 0; long least = Long.MAX_VALUE;
        for (int d = 0; d < days.size(); d++) { long s = 0; for (long[] e : days.get(d)) s += Math.max(0, Math.min(e[1], starts[d] + 23 * H) - Math.max(e[0], starts[d] + 18 * H)); if (s < least) { least = s; b = d; } }
        return b;
    }

    /** how open each quarter is, 0 (settled) to 1: the entropy of the places, over that of two as likely as each other. shares: [place][quarter] */
    static float[] open(float[][] shares) {
        float[] r = new float[shares.length == 0 ? 0 : shares[0].length];
        for (int q = 0; q < r.length; q++) { double h = 0; for (float[] p : shares) if (p[q] > 0) h -= p[q] * Math.log(p[q]) / Math.log(2); r[q] = (float) Math.min(1, h); }
        return r;
    }
    /** how many later plans of the day each one pushes back when it runs `by` minutes over; end, day: as given, way: minutes to each from the one before it */
    static int[] holds(long[] at, long[] end, int[] way, int[] day, int by) {
        int[] r = new int[at.length];
        for (int i = 0; i < r.length; i++) { long late = by * M; for (int j = i + 1; j < r.length && day[j] == day[i]; j++) { late = end[j - 1] + late + way[j] * M - at[j]; if (late <= 0) break; r[i]++; } }
        return r;
    }
    /** how close you were on each of the last `n` days against your usual: 1 as usual. days: when you were in touch; usual: days between */
    static float[] tide(java.util.Collection<Integer> days, int usual, int today, int n) {
        float[] r = new float[n]; double w = Math.max(5, usual), all = w * Math.sqrt(2 * Math.PI) / usual;
        for (int i = 0; i < n; i++) { double s = 0; int d = today - n + 1 + i; for (int x : days) { double o = (x - d) / w; if (Math.abs(o) < 4) s += Math.exp(-o * o / 2); } double seen = d + 4 * w > today ? half((today - d) / w) : 1; r[i] = (float) Math.min(2.5, s / (all * seen)); }
        return r;
    }
    /** the share of a bell that lies before z */
    private static double half(double z) { return 1 / (1 + Math.exp(-1.7 * z)); }
    /** the longest run of hours that differ by 20 minutes or more the same way: {from, to (after it), minutes more}, null when it makes less than an hour. now, usual: minutes taken in each hour */
    static int[] over(float[] now, float[] usual) {
        int[] b = null;
        for (int i = 0; i < now.length; i++) { float s = Math.signum(now[i] - usual[i]), sum = 0; int j = i; while (j < now.length && (now[j] - usual[j]) * s >= 20) sum += now[j++] - usual[j - 1]; if (j > i && Math.abs(sum) >= 60 && (b == null || Math.abs(sum) > Math.abs(b[2]))) b = new int[]{i, j, Math.round(sum)}; if (j > i) i = j - 1; }
        return b;
    }

    // ---------------------------------------------------------------- on the phone

    static final class F { String key, says, what, how; int col; long at, made; float[][] v; List<String> names; long[] t; float[] pop; int best; long turn; int[] n; List<String[]> runs; Runnable open; }

    private static volatile List<Long> opens = new ArrayList<Long>(); private static volatile List<List<long[]>> week; private static volatile long[] starts; private static volatile long weekAt; private static F now; private static long pickedAt;
    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmFigure", true); }
    /** from Forecast.refresh: when apps were opened, in order */
    static void opened(List<Long> L) { opens = L; }

    /** the one to show, or null. It stays for half an hour, so that it doesn't change while you look */
    static F now(final MetroStart ms) {
        final Context c = ms.l; long t = System.currentTimeMillis();
        if (!on(c)) return now = null;
        if (now != null && t - now.made < M && !Adapt.unliked(c, "figure " + now.key)) return now;
        if (now != null && t - pickedAt < 30 * M) { F f = make(ms, now.key, t); if (ok(c, f)) return now = f; }                    // the same one, with the minute's figures
        if (now == null && t - pickedAt < M) return null;
        pickedAt = t; now = null;
        for (String k : ORDER) { F f = make(ms, k, t); if (ok(c, f)) return now = f; }
        return null;
    }
    static final String[] ORDER = {"go", "rain", "charge", "sleep", "pace", "evening", "slipped", "knots", "people", "land", "today", "week"};
    private static F make(MetroStart ms, String k, long t) {
        F f = null;
        try { f = k.equals("go") ? go(ms, t) : k.equals("rain") ? rain(ms, t) : k.equals("charge") ? charge(ms, t) : k.equals("sleep") ? sleep(ms, t) : k.equals("pace") ? pace(ms, t) : k.equals("evening") ? evening(ms, t) : k.equals("slipped") ? slipped(ms, t) : k.equals("today") ? today(ms, t) : k.equals("knots") ? knots(ms, t) : k.equals("people") ? people(ms, t) : k.equals("land") ? land(ms, t) : week(ms, t); }
        catch (RuntimeException e) { Incidents.fail(ms.l, "figure " + k, e); }
        if (f != null) f.made = t;
        return f;
    }
    private static boolean ok(Context c, F f) { return f != null && !Keep.out(c, "figure " + f.key) && !Adapt.unliked(c, "figure " + f.key); }
    static void again() { pickedAt = 0; now = null; }

    private static F go(final MetroStart ms, long t) {
        ArrayList<Transit.Dep> L = Transit.deps; if (L == null || L.isEmpty() || Transit.stop == null || t - Transit.fetchedAt > 6 * M || Transit.stopM > 1200) return null;
        HomeData.Item e = Adapt.next(ms.l, t); boolean soon = Forecast.leaving() || e != null && e.at - t < 90 * M || Places.nowAt == null && Transit.stopM < 400; if (!soon) return null;
        int walk = Transit.walkMin(Transit.stopM); ArrayList<Transit.Dep> D = new ArrayList<Transit.Dep>(); for (Transit.Dep d : L) if (d.at > t && d.at < t + 60 * M && D.size() < 6) D.add(d);
        F f = new F(); f.key = "go"; f.at = t; f.t = new long[D.size()]; f.pop = new float[D.size()]; f.names = new ArrayList<String>(); int safe = -1;
        for (int i = 0; i < D.size(); i++) { f.t[i] = D.get(i).at; f.pop[i] = (float) Answers.caught((D.get(i).at - t) / (double) M, walk, Odds.spread); f.names.add(String.valueOf(D.get(i).line)); if (safe < 0 && f.pop[i] >= 0.9f) safe = i; }
        if (D.isEmpty()) return null;
        int hope = -1; for (int i = 0; i < (safe < 0 ? D.size() : safe); i++) if (f.pop[i] >= 0.1f) hope = i;
        if (safe < 0 && hope < 0) return null;
        f.best = safe < 0 ? hope : safe; f.col = HomeData.CYAN; f.what = "departures, " + walk + " min on foot to " + Transit.stop + (Transit.destLabel != null ? ", towards " + Transit.destLabel : ""); f.how = "taller: surer to catch it from here"; f.says = "line " + f.names.get(f.best) + " at " + Day.hm(f.t[f.best]) + (safe < 0 ? " is " + Answers.chance(f.pop[hope]) : " is safe" + (hope >= 0 ? ", the " + Day.hm(f.t[hope]) + " " + Answers.chance(f.pop[hope]) : ""));
        f.open = new Runnable() { public void run() { ms.setHomeView(HomeViews.WORLD); } };
        return f;
    }
    private static List<long[]> chargeLog; private static String chargeOf;
    private static F charge(final MetroStart ms, long t) {
        HudRenderer.Data d = HudBus.data; android.content.SharedPreferences p = Prefs.of(ms.l); if (d == null || d.charging || d.battery <= 0 || Usual.minute(t) < 13 * 60 && d.battery > 30) return null;
        long bed = Learn.bedtime(ms.l, Spend.dayStart(t - 5 * H)); if (bed - t < 90 * M || bed - t > 14 * H) return null;
        String s = Prefs.str(ms.l, "btLog", ""); if (!s.equals(chargeOf)) { chargeLog = Smart.parse(s); chargeOf = s; }
        float[][] v = Answers.evenings(chargeLog, d.battery, t, bed); boolean own = v.length >= 5;
        if (!own) { if (Learn.drainHours(ms.l) < 8) return null; float[] h = new float[24]; for (int i = 0; i < 24; i++) h[i] = Learn.drain(p, i); v = Answers.likely(h, d.battery, t, bed, 24); }
        int n = v[0].length - 1; float mid = Answers.quantile(v, n, 0.5), low = Answers.quantile(v, n, 0.15); if (mid > 30 && low > 12) return null;                     // it lasts: nothing to say
        F f = new F(); f.key = "charge"; f.what = "battery until bedtime, " + d.battery + " % now"; f.how = own ? "thin: your own evenings, thick: the middle" : "thin: how it could go, thick: the middle"; f.at = t; f.turn = bed; f.v = v; f.col = low <= 3 ? HomeData.RED : HomeData.ORANGE; int empty = 0; for (float[] x : v) if (x[n] <= 1) empty++;
        f.says = mid <= 1 ? "likely empty before " + Day.hm(bed) : "about " + Math.round(mid) + " % left at " + Day.hm(bed) + (empty * 5 >= v.length ? ", empty on " + Math.round(100f * empty / v.length) + " % of evenings" : "");
        f.open = new Runnable() { public void run() { Actions.run(ms.l, "battery"); } };
        return f;
    }
    private static F sleep(final MetroStart ms, long t) {
        int[] s = Learn.sleep(ms.l, t); if (s == null || !"home".equals(Places.nowAt)) return null;
        long eve = Spend.dayStart(t - 5 * H), bed = eve + (s[0] < 720 ? s[0] + 1440 : s[0]) * M; if (t < bed - 75 * M || t > bed + 4 * H) return null;
        long al = Moments.nextAlarm(ms.l), up = al > t + 2 * H && al < t + 14 * H ? al : eve + D + s[1] % 1440 * M; ArrayList<float[]> N = new ArrayList<float[]>();
        for (String x : Prefs.str(ms.l, "bdHist", "").split(";")) { String[] q = x.split(":"); if (q.length < 3) continue; float b = Float.parseFloat(q[1]), l = Float.parseFloat(q[2]); if (b >= 18 * 60 && l > 120 && l < 960) N.add(new float[]{b, b + l}); }
        while (N.size() > 7) N.remove(0); if (N.size() < 3) return null;
        N.add(new float[]{(t - eve) / (float) M, (up - eve) / (float) M}); F f = new F(); f.key = "sleep"; f.what = "your last " + (N.size() - 1) + " nights, and tonight"; f.how = "a line for each night, bright: tonight"; f.at = t; f.v = N.toArray(new float[0][]); f.col = HomeData.VIOLET;
        f.says = Depart.span(Math.max(0, (up - t) / M / 5 * 5)) + " if you go to bed now" + (up == al ? ", until the alarm" : ""); f.open = new Runnable() { public void run() { Actions.run(ms.l, "orbit"); } };
        return f;
    }
    private static F slipped(final MetroStart ms, long t) {
        if (Usual.minute(t) < 9 * 60) return null;
        ArrayList<Object[]> L = Answers.slipped(Prefs.str(ms.l, "tkMoved", ""), Tasks.open(ms.l), Days.day(t)); if (L.isEmpty() || (Integer) L.get(0)[1] < 4) return null;
        F f = new F(); f.key = "slipped"; f.what = "tasks you keep putting off"; f.names = new ArrayList<String>(); int n = Math.min(4, L.size()); f.n = new int[n]; f.t = new long[n]; for (int i = 0; i < n; i++) { f.names.add((String) L.get(i)[0]); f.n[i] = (Integer) L.get(i)[1]; f.t[i] = Math.max(1, (Integer) L.get(i)[2]); }
        f.col = HomeData.ORANGE; f.says = f.names.get(0) + ", moved " + f.n[0] + " times"; f.open = new Runnable() { public void run() { ms.setHomeView(HomeViews.FOCUS); } };
        return f;
    }
    static final int[] SPENT = {Metro.LINE, HomeData.VIOLET, HomeData.BLUE, HomeData.ORANGE, HomeData.GREEN};
    private static F today(final MetroStart ms, long t) {
        int[] s = Look.spent; if (s == null || Look.busyDay != Spend.dayStart(t) || Usual.minute(t) < 20 * 60) return null;
        int[] n = Answers.sum(s); int b = 1; for (int i = 2; i < 5; i++) if (n[i] > n[b]) b = i; if (n[1] + n[2] + n[3] + n[4] < 12) return null;
        F f = new F(); f.key = "today"; f.what = "what your day went to"; f.n = n; f.best = b; f.says = "today was mostly " + Answers.SPENT[b] + ", " + Depart.span(n[b] * 15); f.open = new Runnable() { public void run() { Actions.run(ms.l, "score"); } };
        return f;
    }
    private static F rain(final MetroStart ms, long t) {
        HudRenderer.Data d = HudBus.data; if (d == null || d.hrT == null || d.hrPop == null) return null;
        long[] w = turn(d.hrT, d.hrPop, t); if (w == null) return null;
        F f = new F(); f.key = "rain"; f.what = "chance of rain, the next nine hours"; f.how = "higher: likelier; the mark is at 50 %"; f.t = d.hrT; f.pop = d.hrPop; f.turn = w[0]; f.at = t; f.col = HomeData.BLUE;
        String q = Day.hm((w[0] + 15 * M / 2) / (15 * M) * (15 * M)); f.says = w[1] == 1 ? "dry until about " + q : "rain until about " + q;
        f.open = new Runnable() { public void run() { ms.setHomeView(HomeViews.WORLD); } };
        return f;
    }
    private static F pace(final MetroStart ms, long t) {
        if (Usual.minute(t) < 11 * 60) return null;
        float[][] b = band(opens, t); if (b == null) return null;
        int h = Math.min(47, Usual.minute(t) / 30); float mine = b[0][h]; if (mine >= b[1][h] && mine <= b[3][h] || b[2][h] < 6) return null;
        F f = new F(); f.key = "pace"; f.what = "apps opened today, hour by hour"; f.how = "coloured: today, grey: most " + (Usual.weekend(t) ? "weekend days" : "weekdays"); f.v = b; f.at = t; f.col = mine > b[3][h] ? HomeData.ORANGE : HudFrame.TEAL;
        f.says = Math.round(mine) + " apps opened, usually " + Math.round(b[2][h]) + " by now";
        f.open = new Runnable() { public void run() { Actions.run(ms.l, "phases"); } };
        return f;
    }
    private static final int[] WAYS = {HomeData.VIOLET, HomeData.ORANGE, HomeData.CYAN, HomeData.GREEN};
    private static F evening(final MetroStart ms, long t) {
        Ahead.Plays p = Forecast.plays(); int m = Usual.minute(t); if (p == null || m < 10 * 60 || m > 21 * 60 || !Ghosts.on(ms.l)) return null;
        long eight = Math.max(t + H, HomeData.dayStart() + 20 * H); ArrayList<Object[]> w = p.where(eight); if (w.isEmpty() || (Double) w.get(0)[1] >= 0.85) return null;      // as good as sure: the rows say it
        F f = new F(); f.key = "evening"; f.what = "the ways your evening may go, from now"; f.how = "each line one way it may go, coloured by where at " + Day.hm(eight) + "; close: settled"; f.best = (int) ((eight - p.now) / (15 * M)); f.at = p.now; f.names = new ArrayList<String>(); for (Object[] x : w) if ((Double) x[1] >= 0.08 && f.names.size() < 3) f.names.add((String) x[0]);
        if (Forecast.here() != null && !f.names.contains(Forecast.here())) f.names.add(Forecast.here());
        f.runs = new ArrayList<String[]>(); for (int i = 0; i < 24; i++) f.runs.add(p.at.get(i * p.at.size() / 24));
        f.v = shares(p, f.names); f.says = "at " + Day.hm(eight) + " " + w.get(0)[0] + " " + Math.round((Double) w.get(0)[1] * 100) + " %" + (w.size() > 1 ? ", " + w.get(1)[0] + " " + Math.round((Double) w.get(1)[1] * 100) + " %" : "");
        f.open = new Runnable() { public void run() { ms.l.startActivity(AskAct.open(ms.l, "text", "how does my day go")); } };
        return f;
    }
    /** what the calendar and the people figures need, read once an hour by a worker */
    private static void read(Context a, long t) {
        if (t - weekAt <= H) return; weekAt = t; final Context c = a.getApplicationContext();
        Bg.run(new Runnable() { public void run() {
            try {
                List<List<long[]>> W = new ArrayList<List<long[]>>(); long[] s = new long[7]; ArrayList<HomeData.Item> plans = new ArrayList<HomeData.Item>(); ArrayList<Integer> way = new ArrayList<Integer>(), day = new ArrayList<Integer>();
                for (int i = 0; i < 7; i++) {
                    s[i] = HomeData.dayAt(i + 1); ArrayList<long[]> L = new ArrayList<long[]>(); ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); for (HomeData.Item e : HomeData.eventsOn(c, s[i])) if (!e.allDay && e.end > e.at) { L.add(new long[]{e.at, e.end}); ev.add(e); } W.add(L);
                    int[] w = Knock.ways(c, ev); for (int k = 0; k < w.length; k++) { plans.add(ev.get(k)); way.add(w[k]); day.add(i); }
                }
                float[][] L = new float[2][17]; int seen = 0; for (HomeData.Item e : HomeData.eventsOn(c, HomeData.dayAt(0))) taken(L[0], e, HomeData.dayAt(0));
                for (int k = 1; k <= 5; k++) { long d = HomeData.dayAt(-7 * k); float[] one = new float[17]; for (HomeData.Item e : HomeData.eventsOn(c, d)) taken(one, e, d); float all = 0; for (float x : one) all += x; if (all > 0) { seen++; for (int h = 0; h < 17; h++) L[1][h] += Math.min(60, one[h]); } }
                for (int h = 0; h < 17; h++) { L[0][h] = Math.min(60, L[0][h]); L[1][h] /= Math.max(1, seen); }
                ArrayList<Bonds.Who> P = new ArrayList<Bonds.Who>(); for (Bonds.Who w : Bonds.touch(c).values()) if (w.days.size() >= 8) P.add(w); java.util.Collections.sort(P, new java.util.Comparator<Bonds.Who>() { public int compare(Bonds.Who x, Bonds.Who y) { return y.days.size() - x.days.size(); } });
                people = new ArrayList<Bonds.Who>(P.subList(0, Math.min(12, P.size()))); strands = new Object[]{plans, way, day}; hours = seen >= 3 ? L : null; hoursDay = HomeData.dayAt(0); starts = s; week = W;
            } catch (RuntimeException e) { Incidents.fail(c, "figures of the week", e); }
        } });
    }
    /** the minutes of each hour from seven to midnight an event takes */
    private static void taken(float[] r, HomeData.Item e, long d) { if (e.allDay || e.end <= e.at) return; for (int h = 0; h < 17; h++) r[h] += Math.max(0, Math.min(e.end, d + (8 + h) * H) - Math.max(e.at, d + (7 + h) * H)) / (float) M; }
    private static volatile List<Bonds.Who> people; private static volatile Object[] strands; private static volatile float[][] hours; private static volatile long hoursDay;

    @SuppressWarnings("unchecked")
    private static F knots(final MetroStart ms, long t) {
        read(ms.l, t); Object[] S = strands; if (S == null) return null; ArrayList<HomeData.Item> P = (ArrayList<HomeData.Item>) S[0]; int n = P.size(); long[] at = new long[n], end = new long[n]; int[] way = new int[n], day = new int[n];
        for (int i = 0; i < n; i++) { at[i] = P.get(i).at; end[i] = P.get(i).end; way[i] = ((ArrayList<Integer>) S[1]).get(i); day[i] = ((ArrayList<Integer>) S[2]).get(i); }
        int[] h = holds(at, end, way, day, 30); int b = -1; for (int i = 0; i < n; i++) if (h[i] > 0 && (b < 0 || h[i] > h[b])) b = i; if (b < 0 || h[b] < 2) return null;
        int from = b; while (from > 0 && day[from - 1] == day[b] && h[from - 1] > 0) from--; int to = b + h[b]; while (to - from > 4) { if (from < b) from++; else to--; }
        final F f = new F(); f.key = "knots"; f.names = new ArrayList<String>(); f.pop = new float[to - from + 1]; f.best = b - from; f.at = t; f.col = HomeData.ORANGE;
        for (int i = from; i <= to; i++) { f.names.add(P.get(i).title); f.pop[i - from] = i == from ? 0 : Math.max(0, (at[i] - end[i - 1]) / (float) M - way[i]); }                            // minutes between
        String on = new java.text.SimpleDateFormat("EEEE", java.util.Locale.UK).format(new java.util.Date(at[b])); f.what = "plans of " + on + " that wait for each other"; f.how = "a crossing: the next one waits; thicker: less time between";
        f.says = P.get(b).title + " half an hour over moves " + h[b] + " others"; f.open = new Runnable() { public void run() { Actions.run(ms.l, "weekahead"); } }; return f;
    }
    private static F people(final MetroStart ms, long t) {
        read(ms.l, t); List<Bonds.Who> P = people; if (P == null) return null; int today = Days.day(t); ArrayList<Object[]> L = new ArrayList<Object[]>();
        for (Bonds.Who w : P) { Interval.I i = Interval.of(w.name, new ArrayList<Integer>(w.days), today); if (i != null && i.usual <= 30) L.add(new Object[]{w, i}); }
        java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Float.compare(((Interval.I) b[1]).full(), ((Interval.I) a[1]).full()); } });
        if (L.isEmpty() || ((Interval.I) L.get(0)[1]).full() < 2) return null; int n = Math.min(3, L.size()); Interval.I q = (Interval.I) L.get(0)[1];
        F f = new F(); f.key = "people"; f.at = t; f.col = HomeData.VIOLET; f.names = new ArrayList<String>(); f.v = new float[n][]; for (int i = 0; i < n; i++) { Bonds.Who w = (Bonds.Who) L.get(i)[0]; f.names.add(w.name.split("\\s+")[0]); f.v[i] = tide(w.days, ((Interval.I) L.get(i)[1]).usual, today, 84); }
        f.what = "in touch, the last twelve weeks"; f.how = "over the grey line: closer than usual for you two, under it: quieter"; f.says = f.names.get(0) + ": " + q.since + " days quiet, usually every " + q.usual; f.open = new Runnable() { public void run() { Actions.run(ms.l, "service"); } }; return f;
    }
    private static F land(final MetroStart ms, long t) {
        read(ms.l, t); float[][] L = hours; if (L == null || hoursDay != Spend.dayStart(t) || Usual.minute(t) >= 15 * 60) return null; int[] o = over(L[0], L[1]); if (o == null || 7 + o[1] <= Usual.minute(t) / 60) return null;
        String day = new java.text.SimpleDateFormat("EEEE", java.util.Locale.UK).format(new java.util.Date(t)); F f = new F(); f.key = "land"; f.at = t; f.v = L; f.n = o; f.col = o[2] > 0 ? HomeData.ORANGE : HudFrame.TEAL; f.what = "today's plans, hour by hour"; f.how = "higher: more of the hour taken; grey: your usual " + day;
        f.says = (o[2] > 0 ? "fuller" : "freer") + " than a usual " + day + " from " + (7 + o[0]) + " to " + (7 + o[1]); f.open = new Runnable() { public void run() { Actions.run(ms.l, "solve"); } }; return f;
    }
    private static F week(final MetroStart ms, long t) {
        read(ms.l, t);
        List<List<long[]>> W = week; long[] s = starts; if (W == null || s == null) return null;
        int n = 0; for (List<long[]> d : W) n += d.size(); if (n < 3) return null;
        F f = new F(); f.key = "week"; f.what = "your calendar, the next seven days"; f.how = "higher: more on then; bright: the freest"; f.v = hills(W, s); f.t = s; f.best = free(W, s); f.at = t; f.col = HomeData.VIOLET;
        f.says = "freest evening: " + new java.text.SimpleDateFormat("EEEE", java.util.Locale.UK).format(new java.util.Date(s[f.best] + 12 * H));
        f.open = new Runnable() { public void run() { Actions.run(ms.l, "weekahead"); } };
        return f;
    }

    // ---------------------------------------------------------------- drawn

    /** from l to r, its words at y; returns what a finger can touch */
    static RectF draw(Canvas c, Paint p, android.text.TextPaint tp, F f, float l, float r, float y, float dp, float sd) {
        RectF box = new RectF(l, y - 8 * dp, r, y + (ROOM - 8) * dp);
        tp.setTypeface(MetroShade.regular); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(11 * sd); tp.setColor(Metro.DIM); if (f.what != null) c.drawText(Metro.shrink(tp, f.what, r - l), l, y + 10 * dp, tp); if (f.how != null) c.drawText(Metro.shrink(tp, f.how, r - l), l, y + (17 + 34 + HIGH - 18 + 32) * dp, tp); y += 17 * dp;
        float top = y + 34 * dp, foot = top + (HIGH - 18) * dp, w = r - l;
        tp.setTypeface(MetroShade.regular); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(13 * sd); tp.setColor(Metro.SUB); c.drawText(Metro.shrink(tp, f.says, w), l, y + 13 * dp, tp);
        p.setShader(null); p.setPathEffect(null); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        if (f.key.equals("go")) {
            long b = f.at + 60 * M; p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.LINE); c.drawLine(l, foot, r, foot, p); float free = l - 99 * dp; tp.setTextSize(11 * sd); float bx = l + w * (f.t[f.best] - f.at) / (float) (b - f.at), bw = tp.measureText(f.names.get(f.best)) / 2, last = l - 99 * dp;
            for (int i = 0; i < f.t.length; i++) {
                float X = l + w * (f.t[i] - f.at) / (float) (b - f.at), high = Math.max(2 * dp, f.pop[i] * (foot - top)); boolean best = i == f.best; p.setStrokeWidth((best ? 2.6f : 1.6f) * dp); p.setColor(best ? Metro.TEXT : HomeTimeline.withA(f.col, f.pop[i] < 0.1f ? 0x50 : 0xD0)); c.drawLine(X, foot, X, foot - high, p);
                tp.setTextSize(11 * sd); float nw = tp.measureText(f.names.get(i)) / 2, nx = Math.max(l + nw, Math.min(r - nw, X));                  // the line's name over its stroke, the best one's first
                if (best || nx - nw > last + 4 * dp && Math.abs(nx - bx) > nw + bw + 4 * dp) { tp.setTextAlign(Paint.Align.CENTER); tp.setColor(best ? Metro.TEXT : Metro.SUB); c.drawText(f.names.get(i), nx, foot - high - 4 * dp, tp); tp.setTextAlign(Paint.Align.LEFT); last = nx + nw; }
                String at = Day.hm(f.t[i]); float tw = tp.measureText(at); if (X - tw / 2 > free + 6 * dp && X + tw / 2 <= r + 2 * dp) { tick(c, tp, at, Math.max(l + tw / 2, X), foot, Paint.Align.CENTER, dp, sd); free = Math.max(l + tw / 2, X) + tw / 2; }
            }
        } else if (f.key.equals("charge")) {
            int n = f.v[0].length; float m = 100; for (float[] x : f.v) m = Math.max(1, x[0]);
            p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.LINE); c.drawLine(l, foot, r, foot, p); p.setColor(HomeTimeline.withA(f.col, 0x38));
            for (float[] x : f.v) { Path q = new Path(); for (int i = 0; i < n; i++) { float X = l + w * i / (n - 1f), v = foot - x[i] / m * (foot - top); if (i == 0) q.moveTo(X, v); else q.lineTo(X, v); } c.drawPath(q, p); }
            Path q = new Path(); for (int i = 0; i < n; i++) { float X = l + w * i / (n - 1f), v = foot - Answers.quantile(f.v, i, 0.5) / m * (foot - top); if (i == 0) q.moveTo(X, v); else q.lineTo(X, v); } p.setStrokeWidth(2 * dp); p.setColor(f.col); c.drawPath(q, p);
            hours(c, tp, f.at, f.turn, l, w - 34 * dp, foot, dp, sd); tick(c, tp, "bed", r, foot, Paint.Align.RIGHT, dp, sd);
        } else if (f.key.equals("sleep")) {
            float a = 1e9f, z = 0; for (float[] x : f.v) { a = Math.min(a, x[0]); z = Math.max(z, x[1]); } float lane = (foot - top) / f.v.length;
            for (int i = 0; i < f.v.length; i++) { float v = top + (i + 0.5f) * lane; boolean now0 = i == f.v.length - 1; p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth((now0 ? 3 : 2) * dp); p.setColor(now0 ? Metro.TEXT : HomeTimeline.withA(f.col, 0x60 + 0x70 * i / f.v.length)); c.drawLine(l + w * (f.v[i][0] - a) / (z - a), v, l + w * (f.v[i][1] - a) / (z - a), v, p); p.setStrokeCap(Paint.Cap.BUTT); }
            for (int h = (int) Math.ceil(a / 120) * 2; h * 60 < z; h += 2) tick(c, tp, String.valueOf(h % 24), l + w * (h * 60 - a) / (z - a), foot, Paint.Align.CENTER, dp, sd);
        } else if (f.key.equals("slipped")) {
            long most = 1; for (long x : f.t) most = Math.max(most, x); float lane = Math.min(26 * dp, (foot - top) / f.t.length);
            for (int i = 0; i < f.t.length; i++) { float v = top + (i + 0.75f) * lane; tp.setTextSize(12 * sd); tp.setColor(i == 0 ? Metro.TEXT : Metro.SUB); c.drawText(Metro.shrink(tp, f.names.get(i), w * 0.5f), l, v, tp); float x0 = l + w * 0.54f, x1 = x0 + (w * 0.46f) * f.t[i] / most; p.setStrokeWidth(1.4f * dp); p.setColor(HomeTimeline.withA(f.col, i == 0 ? 0xF0 : 0x90)); c.drawLine(x0, v - 4 * dp, x1, v - 4 * dp, p); for (int k = 0; k < f.n[i]; k++) { float X = x0 + (x1 - x0) * k / Math.max(1, f.n[i] - 1f); c.drawLine(X, v - 7 * dp, X, v - dp, p); } }
            tick(c, tp, "each mark a move, " + most + (most == 1 ? " day" : " days") + " in all", l, top + f.t.length * lane - 4 * dp, Paint.Align.LEFT, dp, sd);
        } else if (f.key.equals("today")) {
            int most = 1, k = 0; for (int i = 1; i < 5; i++) most = Math.max(most, f.n[i]);
            for (int i = 1; i < 5; i++) { if (f.n[i] == 0) continue; float v = top + (k++ + 0.7f) * 22 * dp; tp.setTextSize(12 * sd); tp.setColor(i == f.best ? Metro.TEXT : Metro.SUB); c.drawText(Answers.SPENT[i], l, v, tp); float x0 = l + 62 * dp, x1 = x0 + (r - x0 - 62 * dp) * f.n[i] / most; p.setStrokeWidth(0.8f * dp); p.setColor(SPENT[i]); for (float X = x0; X <= x1; X += 3 * dp) c.drawLine(X, v - 9 * dp, X, v, p); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.DIM); c.drawText(Depart.span(f.n[i] * 15), r, v, tp); tp.setTextAlign(Paint.Align.LEFT); }
            tick(c, tp, "longer: more time; colours as on the ring", l, top + k * 22 * dp - 3 * dp, Paint.Align.LEFT, dp, sd);
        } else if (f.key.equals("rain")) {
            long a = f.at, b = a + 9 * H; Path q = new Path(); boolean on = false; float half = foot - 0.5f * (foot - top);
            p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.LINE); c.drawLine(l, foot, r, foot, p);
            for (int x = 0; x <= 90; x++) { long t = a + (b - a) * x / 90; float v = foot - at(f.t, f.pop, t) / 100 * (foot - top), X = l + w * x / 90; if (on) q.lineTo(X, v); else q.moveTo(X, v); on = true; }
            p.setStrokeWidth(1.8f * dp); p.setColor(f.col); c.drawPath(q, p);
            for (int x = 1; x < 90; x++) { long t = a + (b - a) * x / 90; float k = at(f.t, f.pop, t); if (k < 50) continue; float X = l + w * x / 90; p.setStrokeWidth(Math.max(1, 0.8f * dp)); p.setColor(HomeTimeline.withA(f.col, 0x60)); c.drawLine(X, foot - k / 100 * (foot - top) + 3 * dp, X, foot, p); }        // where it is likely, strokes as rain falls
            float X = l + w * (f.turn - a) / (float) (b - a); p.setStrokeWidth(1.4f * dp); p.setColor(Metro.TEXT); c.drawLine(X, half - 7 * dp, X, half + 7 * dp, p);
            hours(c, tp, a, b, l, w, foot, dp, sd);
        } else if (f.key.equals("pace")) {
            float most = 1; for (int h = 0; h < 48; h++) most = Math.max(most, Math.max(f.v[3][h], f.v[0][h])); int from = 12;
            for (int k = 1; k <= 3; k++) { p.setStrokeWidth((k == 2 ? 1 : 0.7f) * dp); p.setColor(k == 2 ? Metro.DIM : Metro.LINE); c.drawPath(line(f.v[k], from, 48, l, w, foot, top, most), p); }
            int last = from; while (last < 48 && f.v[0][last] >= 0) last++;
            p.setStrokeWidth(2 * dp); p.setColor(f.col); c.drawPath(line(f.v[0], from, last, l, w, foot, top, most), p);
            float X = l + w * (last - 1 - from) / 35f, v = foot - f.v[0][last - 1] / most * (foot - top); c.drawCircle(X, v, 3 * dp, p);
            tick(c, tp, "6", l, foot, Paint.Align.LEFT, dp, sd); tick(c, tp, "12", l + w * 12 / 35, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "18", l + w * 24 / 35, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "24", r, foot, Paint.Align.RIGHT, dp, sd);
        } else if (f.key.equals("evening")) {
            int n = f.v[0].length, k = f.names.size(); long b = f.at + n * 15 * M; float right = r; tp.setTextSize(12 * sd); for (String x : f.names) right = Math.min(right, r - tp.measureText(x) - 10 * dp); float w1 = right - l, mid = (top + foot) / 2, lane = (foot - top) / Math.max(2, k); float[] open = open(f.v), y0 = new float[k];
            for (int i = 0; i < k; i++) y0[i] = mid + (i == 0 ? 0 : i % 2 == 1 ? -(i + 1) / 2 : i / 2) * lane * (k == 2 ? 0.8f : 1); if (k == 2) { y0[0] += lane * 0.4f; y0[1] += lane * 0.4f; }
            p.setStrokeWidth(Math.max(1, 0.8f * dp));
            for (int z = 0; z < f.runs.size(); z++) {
                String[] a = f.runs.get(z); Path q = new Path(); float Y = 0; int last = 0; for (int x = 0; x < n; x++) { int i = a[x] == null ? -1 : f.names.indexOf(a[x]); if (i < 0) i = last; float to = y0[i] + (z / (f.runs.size() - 1f) - 0.5f) * lane * 0.6f * (0.12f + 0.88f * open[x]); Y = x == 0 ? to : Y + (to - Y) * 0.5f; float X = l + w1 * x / (n - 1f); if (x == 0) q.moveTo(X, Y); else q.lineTo(X, Y); last = i; }
                int e = Math.max(0, f.names.indexOf(a[Math.min(n - 1, f.best)])); p.setColor(HomeTimeline.withA(WAYS[e % 4], 0xA0)); c.drawPath(q, p);
            }
            for (int i = 0; i < k; i++) { tp.setTextSize(12 * sd); tp.setColor(WAYS[i % 4]); c.drawText(f.names.get(i), right + 8 * dp, Metro.mid(tp, y0[i]), tp); }
            hours(c, tp, f.at, b, l, w1, foot, dp, sd);
        } else if (f.key.equals("knots")) {
            int k = f.names.size(); float lane = (foot - top + 8 * dp) / k, left = l + w * 0.42f, col = (r - left) / k; int[] in = new int[k]; for (int i = 0; i < k; i++) in[i] = i;
            tp.setTextSize(12 * sd); for (int i = 0; i < k; i++) { tp.setColor(i == f.best ? Metro.TEXT : Metro.SUB); c.drawText(Metro.shrink(tp, f.names.get(i), w * 0.40f), l, Metro.mid(tp, top + (i + 0.5f) * lane), tp); }
            Path[] q = new Path[k]; for (int i = 0; i < k; i++) { q[i] = new Path(); q[i].moveTo(left, top + (i + 0.5f) * lane); q[i].lineTo(left + col * 0.3f, top + (i + 0.5f) * lane); }
            for (int z = 1; z < k; z++) {                                                             // the plan and the one that waits for it change lanes
                float x0 = left + col * (z - 0.7f), x1 = left + col * (z + 0.3f), xm = (x0 + x1) / 2; int a = in[z - 1], b = in[z];
                for (int i = 0; i < k; i++) { int s = in[i], to = s == a ? z : s == b ? z - 1 : i; float v0 = top + (i + 0.5f) * lane, v1 = top + (to + 0.5f) * lane; q[s].cubicTo(xm, v0, xm, v1, x1, v1); }
                float v0 = top + (z - 0.5f) * lane, v1 = top + (z + 0.5f) * lane, thick = 5 * (1 - Math.min(1, f.pop[z] / 45)) + 1; Path n = new Path(); n.moveTo(x0, v0); n.cubicTo(xm, v0, xm, v1, x1, v1); p.setStrokeWidth(thick * dp); p.setColor(HomeTimeline.withA(f.col, 0x70)); c.drawPath(n, p); in[z - 1] = b; in[z] = a;
            }
            for (int i = 0; i < k; i++) q[in[i]].lineTo(r, top + (i + 0.5f) * lane);
            for (int i = 0; i < k; i++) { p.setStrokeWidth((i == f.best ? 2 : 1.1f) * dp); p.setColor(i == f.best ? Metro.TEXT : HomeTimeline.withA(f.col, 0xC0)); c.drawPath(q[i], p); }
        } else if (f.key.equals("people")) {
            int k = f.v.length, n = f.v[0].length; float left = l, lane = (foot - top) / k; tp.setTextSize(12 * sd); for (String x : f.names) left = Math.max(left, l + Math.min(w * 0.3f, tp.measureText(x)) + 12 * dp);
            for (int i = 0; i < k; i++) {
                float mid = top + (i + 0.55f) * lane, high = lane * 0.48f; tp.setTextSize(12 * sd); tp.setColor(i == 0 ? Metro.TEXT : Metro.SUB); c.drawText(Metro.shrink(tp, f.names.get(i), w * 0.3f), l, Metro.mid(tp, mid), tp); p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.LINE); c.drawLine(left, mid, r, mid, p);
                Path q = new Path(); for (int x = 0; x < n; x++) { float X = left + (r - left) * x / (n - 1f), v = mid - Math.max(-1, Math.min(1.1f, f.v[i][x] - 1)) * high; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); } p.setStrokeWidth((i == 0 ? 1.9f : 1.2f) * dp); p.setColor(HomeTimeline.withA(f.col, i == 0 ? 0xFF : 0xA0)); c.drawPath(q, p);
            }
            tick(c, tp, "12 weeks ago", left, foot, Paint.Align.LEFT, dp, sd); tick(c, tp, "today", r, foot, Paint.Align.RIGHT, dp, sd);
        } else if (f.key.equals("land")) {
            for (int z = 1; z >= 0; z--) {
                Path q = new Path(); for (int x = 0; x <= 170; x++) { float h = Math.max(0, Math.min(16, x / 10f - 0.5f)); int i = (int) h, j = Math.min(16, i + 1); float g = h - i; g = g * g * (3 - 2 * g); float v = foot - (f.v[z][i] + (f.v[z][j] - f.v[z][i]) * g) / 60 * (foot - top), X = l + w * x / 170; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); if (z == 0 && x % 2 == 0 && x >= f.n[0] * 10 && x <= f.n[1] * 10 && foot - v > 5 * dp) { p.setStrokeWidth(Math.max(1, 0.8f * dp)); p.setColor(HomeTimeline.withA(f.col, 0x60)); c.drawLine(X, v + 4 * dp, X, foot, p); } }
                p.setStrokeWidth((z == 0 ? 1.9f : 1.2f) * dp); p.setColor(z == 0 ? f.col : Metro.DIM); c.drawPath(q, p);
            }
            for (int h = 9; h <= 21; h += 3) tick(c, tp, String.valueOf(h), l + w * (h - 7) / 17, foot, Paint.Align.CENTER, dp, sd);
        } else {
            float left = l + 38 * dp, lane = (foot - top) / 7; java.text.SimpleDateFormat e = new java.text.SimpleDateFormat("EEE", java.util.Locale.UK);
            for (int d = 0; d < 7; d++) {
                float base = top + (d + 1) * lane; Path q = new Path(); for (int x = 0; x < 68; x++) { float X = left + (r - left) * x / 67f, v = base - f.v[d][x] * lane * 0.92f; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); }
                boolean best = d == f.best; p.setStrokeWidth((best ? 1.8f : 1.1f) * dp); p.setColor(best ? Metro.TEXT : HomeTimeline.withA(f.col, 0xB0)); c.drawPath(q, p);
                if (d % 2 == 0 || best) { if (best || Math.abs(d - f.best) > 1) { tp.setTextSize(11 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(best ? Metro.TEXT : Metro.DIM); c.drawText(e.format(new java.util.Date(f.t[d] + 12 * H)), l, base, tp); } }
            }
            tick(c, tp, "7", left, foot, Paint.Align.LEFT, dp, sd); tick(c, tp, "12", left + (r - left) * 5 / 17, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "18", left + (r - left) * 11 / 17, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "24", r, foot, Paint.Align.RIGHT, dp, sd);
        }
        p.setStyle(Paint.Style.FILL);
        return box;
    }
    private static Path line(float[] v, int a, int b, float l, float w, float foot, float top, float most) { Path q = new Path(); for (int h = a; h < b; h++) { float x = l + w * (h - a) / (47f - a), y = foot - v[h] / most * (foot - top); if (h == a) q.moveTo(x, y); else q.lineTo(x, y); } return q; }
    /** between two hours, smoothly */
    static float at(long[] t, float[] v, long x) { int n = Math.min(t.length, v.length); for (int i = 0; i + 1 < n; i++) if (t[i] <= x && x < t[i + 1]) { float q = (x - t[i]) / (float) (t[i + 1] - t[i]); q = q * q * (3 - 2 * q); return v[i] + (v[i + 1] - v[i]) * q; } return n == 0 ? 0 : x < t[0] ? v[0] : v[n - 1]; }
    private static void tick(Canvas c, android.text.TextPaint tp, String s, float x, float foot, Paint.Align al, float dp, float sd) { tp.setTextSize(11 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(al); c.drawText(s, x, foot + 16 * dp, tp); tp.setTextAlign(Paint.Align.LEFT); }
    private static void hours(Canvas c, android.text.TextPaint tp, long a, long b, float l, float w, float foot, float dp, float sd) {
        long step = (b - a) > 7 * H ? 3 * H : H * ((b - a) > 3 * H ? 2 : 1), day = Spend.dayStart(a);
        for (long t = day; t < b; t += step) { if (t < a + 12 * M || t > b - 12 * M) continue; tick(c, tp, String.valueOf(Usual.minute(t) / 60), l + w * (t - a) / (float) (b - a), foot, Paint.Align.CENTER, dp, sd); }
    }
}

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
 *   evening   where the rest of the day goes, each place as wide as it is likely (Ahead's plays), while it is open
 *   week      the coming seven days as hills, high where events lie close: which evening is free
 *
 * (The sums are Answers'.) A tap opens what it is about; swiped to the left it does not come back here for a while (Adapt.unlike). turn, shares, band, hills and
 * free are pure (FigureTest).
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

    // ---------------------------------------------------------------- on the phone

    static final class F { String key, says, what, how; int col; long at, made; float[][] v; List<String> names; long[] t; float[] pop; int best; long turn; int[] n; Runnable open; }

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
    static final String[] ORDER = {"go", "rain", "charge", "sleep", "pace", "evening", "slipped", "today", "week"};
    private static F make(MetroStart ms, String k, long t) {
        F f = null;
        try { f = k.equals("go") ? go(ms, t) : k.equals("rain") ? rain(ms, t) : k.equals("charge") ? charge(ms, t) : k.equals("sleep") ? sleep(ms, t) : k.equals("pace") ? pace(ms, t) : k.equals("evening") ? evening(ms, t) : k.equals("slipped") ? slipped(ms, t) : k.equals("today") ? today(ms, t) : week(ms, t); }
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
    private static F evening(final MetroStart ms, long t) {
        Ahead.Plays p = Forecast.plays(); int m = Usual.minute(t); if (p == null || m < 10 * 60 || m > 21 * 60 || !Ghosts.on(ms.l)) return null;
        long eight = Math.max(t + H, HomeData.dayStart() + 20 * H); ArrayList<Object[]> w = p.where(eight); if (w.isEmpty() || (Double) w.get(0)[1] >= 0.85) return null;      // as good as sure: the rows say it
        F f = new F(); f.key = "evening"; f.what = "where you are likely to be"; f.how = "wider: likelier at that hour"; f.at = p.now; f.names = new ArrayList<String>(); for (Object[] x : w) if ((Double) x[1] >= 0.08 && f.names.size() < 3) f.names.add((String) x[0]);
        if (Forecast.here() != null && !f.names.contains(Forecast.here())) f.names.add(0, Forecast.here());
        f.v = shares(p, f.names); f.says = "at " + Day.hm(eight) + " " + w.get(0)[0] + " " + Math.round((Double) w.get(0)[1] * 100) + " %" + (w.size() > 1 ? ", " + w.get(1)[0] + " " + Math.round((Double) w.get(1)[1] * 100) + " %" : "");
        f.open = new Runnable() { public void run() { ms.l.startActivity(AskAct.open(ms.l, "text", "how does my day go")); } };
        return f;
    }
    private static F week(final MetroStart ms, long t) {
        final Context c = ms.l.getApplicationContext();
        if (t - weekAt > H) {
            weekAt = t;
            Bg.run(new Runnable() { public void run() {
                List<List<long[]>> W = new ArrayList<List<long[]>>(); long[] s = new long[7];
                for (int i = 0; i < 7; i++) { s[i] = HomeData.dayAt(i + 1); ArrayList<long[]> L = new ArrayList<long[]>(); for (HomeData.Item e : HomeData.eventsOn(c, s[i])) if (!e.allDay && e.end > e.at) L.add(new long[]{e.at, e.end}); W.add(L); }
                starts = s; week = W;
            } });
        }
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
            int n = f.v[0].length, k = f.v.length; float lane = (foot - top) / k; long b = f.at + n * 15 * M; float left = l;
            tp.setTextSize(12 * sd); for (String s : f.names) left = Math.max(left, l + tp.measureText(s) + 12 * dp);
            for (int i = 0; i < k; i++) {
                float mid = top + (i + 0.5f) * lane, half = lane * 0.42f; int col = Look.kind(f.names.get(i), 20 * 60, -1, -1); Path up = new Path(), down = new Path();
                tp.setColor(Metro.DIM); c.drawText(f.names.get(i), l, Metro.mid(tp, mid), tp);
                for (int s = -2; s <= 2; s++) { Path q = new Path(); for (int x = 0; x < n; x++) { float X = left + (r - left) * x / (n - 1f), v = mid + s / 2f * half * f.v[i][x]; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); } p.setStrokeWidth((Math.abs(s) == 2 ? 1.4f : 0.7f) * dp); p.setColor(HomeTimeline.withA(col, Math.abs(s) == 2 ? 0xE0 : 0x70)); c.drawPath(q, p); }
            }
            hours(c, tp, f.at, b, left, r - left, foot, dp, sd);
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

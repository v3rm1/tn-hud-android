package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * The odds of the day: the rest of today played a thousand times. Each time the ways take as long as your trips have varied
 * (Life's log of the trips between home and work, against their median), you set off a few minutes late, and events run over
 * now and then; an event's odds are the share of the plays in which you were there in time. How long events run over isn't
 * measured anywhere, so that part is a plain assumption (LATE_END). The same day gives the same odds until something changes.
 * play() and onTime() are pure.
 */
final class Odds {
    private Odds() { }

    static final int PLAYS = 1000, GRACE = 2;                     // minutes late that still count as on time
    static final double[] USUAL = {0.85, 0.9, 0.95, 1, 1, 1.05, 1.1, 1.2, 1.35, 1.6};   // the ways' spread until six trips are known
    static final int[] LATE_END = {0, 0, 0, 0, 0, 5, 5, 10, 15, 25};   // minutes an event runs over: half the time not at all
    static final int[] SLIP = {0, 1, 2, 3, 5, 8};                   // minutes between meaning to leave and leaving
    static final long M = 60000L;

    /** the share of plays each event is reached in time, -1 when nothing can delay it (no way known, nothing before it).
     *  at, end: the events in time order; way: minutes from the one before (the first: from here); leave: when you mean to set off for the first */
    static double[] play(long[] at, long[] end, int[] way, long leave, long now, double[] spread, long seed) {
        int n = at.length; double[] p = new double[n]; int[] ok = new int[n]; boolean[] told = new boolean[n];
        Random r = new Random(seed);
        for (int k = 0; k < PLAYS; k++) {
            double free = now;                                        // when the event before let go of you
            for (int i = 0; i < n; i++) {
                double there = at[i];
                if (end[i] <= now) continue;
                if (at[i] > now && (way[i] > 0 || i > 0 && end[i - 1] > now)) {
                    long mean = i == 0 || end[i - 1] <= now ? leave > 0 ? leave : at[i] - (way[i] + 5) * M : at[i] - (way[i] + 5) * M;
                    double go = Math.max(Math.max(now, mean) + SLIP[r.nextInt(SLIP.length)] * M, free);
                    there = way[i] == 0 ? Math.max(at[i], free) : go + way[i] * spread[r.nextInt(spread.length)] * M;
                    told[i] = true;
                    if (there <= at[i] + GRACE * M) ok[i]++;
                }
                double late = Math.max(0, there - at[i]);
                free = Math.max(end[i], end[i] + late / 2) + LATE_END[r.nextInt(LATE_END.length)] * M;   // arriving late, half of it is made up
            }
        }
        for (int i = 0; i < n; i++) p[i] = told[i] ? ok[i] / (double) PLAYS : -1;
        return p;
    }

    /** the odds of a way of `travel` minutes fitting with `spare` more to go, over every slip and spread: exact, for the leave marker */
    static double onTime(int travel, long spare, double[] spread) {
        int ok = 0;
        for (double s : spread) for (int l : SLIP) if (travel * s + l <= travel + spare + GRACE) ok++;
        return ok / (double) (spread.length * SLIP.length);
    }

    /** the trips' lengths against the median of their direction (Life's log: "from>to:minute:length:when;..."), or USUAL under six */
    static double[] spread(String trips) {
        HashMap<String, ArrayList<Integer>> by = new HashMap<String, ArrayList<Integer>>();
        for (String x : (trips == null ? "" : trips).split(";")) {
            String[] f = x.split(":");
            if (f.length != 4) continue;
            int len; try { len = Integer.parseInt(f[2]); } catch (NumberFormatException e) { continue; }
            if (len <= 0) continue;
            ArrayList<Integer> L = by.get(f[0]); if (L == null) by.put(f[0], L = new ArrayList<Integer>()); L.add(len);
        }
        ArrayList<Double> R = new ArrayList<Double>();
        for (ArrayList<Integer> L : by.values()) {
            if (L.size() < 3) continue;
            ArrayList<Integer> S = new ArrayList<Integer>(L); java.util.Collections.sort(S); double med = S.get(S.size() / 2);
            for (int v : L) R.add(Math.max(0.6, Math.min(2.5, v / med)));
        }
        if (R.size() < 6) return USUAL;
        double[] a = new double[R.size()]; for (int i = 0; i < a.length; i++) a[i] = R.get(i);
        Arrays.sort(a);
        return a;
    }

    /** "83 %", never quite 0 or 100: a thousand plays don't know that */
    static String say(double p) { return p > 0.99 ? "99 %" : p < 0.01 ? "1 %" : Math.round(p * 100) + " %"; }

    static int col(double p) { return p >= 0.85 ? HomeData.GREEN : p >= 0.6 ? HomeData.ORANGE : HomeData.RED; }

    // ---------------------------------------------------------------------------------------------- on the phone

    static volatile HashMap<Long, Double> today = new HashMap<Long, Double>();   // event id: its odds
    static volatile double[] spread = USUAL;

    /** each minute, off the main thread */
    static void tick(Context c) {
        if (!Prefs.of(c).getBoolean("odOn", true)) { today = new HashMap<Long, Double>(); return; }
        long now = System.currentTimeMillis();
        spread = spread(Prefs.str(c, "lfTrips", ""));
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item x : HomeData.events(c)) if (!x.allDay && x.end > x.at) ev.add(x);
        Fork.sort(ev);
        int n = ev.size(); long[] at = new long[n], end = new long[n]; int[] way = Knock.ways(c, ev); long leave = 0;
        for (int i = 0; i < n; i++) { at[i] = ev.get(i).at; end[i] = ev.get(i).end; }
        Moments.Leave lv = Moments.leave(c, HudBus.data, false);
        if (lv != null) for (int i = 0; i < n; i++) if (at[i] == lv.start) { if (i == 0 || end[i - 1] <= now) leave = lv.by; way[i] = lv.min; }
        double[] p = play(at, end, way, leave, now, spread, HomeData.dayStart());
        HashMap<Long, Double> m = new HashMap<Long, Double>();
        for (int i = 0; i < n; i++) if (p[i] >= 0 && at[i] > now) m.put(ev.get(i).id, p[i]);
        today = m;
    }

    /** a row while an event's odds are under 85 %: the worst one */
    static HomeData.Row row(List<HomeData.Item> events) {
        HashMap<Long, Double> m = today; HomeData.Item w = null; double wp = 0.85;
        HomeData.Row r = new HomeData.Row("odds");
        for (HomeData.Item x : events) {
            Double p = m.get(x.id); if (p == null) continue;
            r.detail.add(new Object[]{Tomorrow.hm(x.at) + "  " + x.title + ": " + say(p) + " on time", x.open});
            if (p < wp) { wp = p; w = x; }
        }
        if (w == null) return null;
        r.value = say(wp) + " on time for " + w.title; r.col = col(wp); r.alert = wp < 0.6; r.sure = Sure.FORECAST;
        return r;
    }
}

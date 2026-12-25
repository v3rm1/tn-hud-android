package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fork the day: today a second time, to try things in. While it is open the dial's day ring holds day B (its events are dragged
 * without a question; day A's places stay as faint arcs inside), and the rows compare the two: free time, the longest stretch,
 * clashes, time on the way, rain, the end of the day and the charge then. Keeping it moves the changed events in the calendar,
 * dropping it changes nothing. It lives in memory only and ends with the day. score() is pure.
 */
final class Fork {
    private Fork() { }

    static final long M = 60000L;

    private static final Map<Long, long[]> moved = new LinkedHashMap<Long, long[]>();   // event id: its time in day B
    private static volatile long day = -1;                          // the day it was opened on, -1 closed

    static boolean on() { return day >= 0 && day == HomeData.dayStart(); }
    static synchronized void open() { moved.clear(); day = HomeData.dayStart(); }
    static synchronized void close() { moved.clear(); day = -1; }
    static synchronized int count() { return moved.size(); }
    static synchronized boolean has(long id) { return moved.containsKey(id); }

    /** an event at a time in day B; back at its own time it is no longer moved */
    static synchronized void move(HomeData.Item a, long at, long end) { if (a.at == at && a.end == end) moved.remove(a.id); else moved.put(a.id, new long[]{at, end}); }

    /** day A's events as they lie in day B */
    static synchronized ArrayList<HomeData.Item> day(List<HomeData.Item> a) {
        ArrayList<HomeData.Item> B = new ArrayList<HomeData.Item>();
        for (HomeData.Item x : a) {
            long[] t = moved.get(x.id);
            if (t == null) { B.add(x); continue; }
            HomeData.Item y = new HomeData.Item();
            y.kind = x.kind; y.id = x.id; y.title = x.title; y.col = x.col; y.loc = x.loc; y.open = x.open; y.sub = x.sub; y.at = t[0]; y.end = t[1];
            B.add(y);
        }
        sort(B);
        return B;
    }

    static void sort(ArrayList<HomeData.Item> L) { Collections.sort(L, new Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } }); }

    // ---------------------------------------------------------------------------------------------- comparing

    static final class Score { long free, longest, last; int clashes, way, wet; }

    /** a day from `now` to `until`: events in time order as {from, to}, the way to each from the one before (minutes), the chance of rain at its start (-1 unknown) */
    static Score score(long[][] ev, int[] way, int[] pop, long now, long until) {
        Score s = new Score(); long t = now;
        for (int i = 0; i < ev.length; i++) {
            if (ev[i][1] <= now) continue;
            if (i > 0 && ev[i][0] < ev[i - 1][1] + way[i] * M) s.clashes++;
            long gap = Math.min(ev[i][0] - way[i] * M, until) - t;
            if (gap >= 15 * M) { s.free += gap; s.longest = Math.max(s.longest, gap); }
            t = Math.max(t, ev[i][1]); s.way += way[i]; s.last = Math.max(s.last, ev[i][1]);
            if (pop[i] >= 50) s.wet++;
        }
        if (until - t >= 15 * M) { s.free += until - t; s.longest = Math.max(s.longest, until - t); }
        return s;
    }

    private static Score score(Context c, HudRenderer.Data d, List<HomeData.Item> L, long now) {
        ArrayList<HomeData.Item> E = new ArrayList<HomeData.Item>();
        for (HomeData.Item x : L) if (!x.allDay && x.end > x.at) E.add(x);
        int n = E.size(); long[][] ev = new long[n][]; int[] way = new int[n], pop = new int[n];
        for (int i = 0; i < n; i++) {
            HomeData.Item x = E.get(i); ev[i] = new long[]{x.at, x.end}; pop[i] = HomeOne.popAt(d, x.at);
            if (i > 0 && Moments.placeLike(E.get(i - 1).loc) && Moments.placeLike(x.loc)) way[i] = Math.max(0, DayPlan.travel(Moments.geocode(c, E.get(i - 1).loc.trim()), Moments.geocode(c, x.loc.trim()), x.at));
        }
        return score(ev, way, pop, now, HomeData.dayStart() + 22 * 3600000L);
    }

    private static HomeData.Row row(String key, String a, String b, int better, int sure) {
        HomeData.Row r = new HomeData.Row(key); r.value = a.equals(b) ? a : "A " + a + " \u00b7 B " + b; r.right = a.equals(b) ? "same" : "";
        r.col = better > 0 ? HomeData.GREEN : better < 0 ? HomeData.RED : Metro.TEXT; r.sure = sure; return r;
    }

    /** the comparison as rows (off the main thread: the ways may be looked up) */
    static ArrayList<HomeData.Row> rows(final MetroStart ms, HudRenderer.Data d) {
        final Context c = ms.l; long now = System.currentTimeMillis();
        ArrayList<HomeData.Item> A = HomeData.events(c);
        Score a = score(c, d, A, now), b = score(c, d, day(A), now);
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        int n = count();
        HomeData.Row f = new HomeData.Row("day b"); f.value = n == 0 ? "hold an event on the dial and drag it" : n + (n == 1 ? " event moved" : " events moved"); f.col = HomeData.ORANGE; f.sure = Sure.MEASURED;
        final Runnable keep = new Runnable() { public void run() { keep(ms); } }, drop = new Runnable() { public void run() { end(ms); Metro.toast(c, "Day B dropped"); } };
        f.keys = new String[]{"\u2715", "\u2713"}; f.keyRun = new Runnable[]{drop, keep};
        f.open = new Runnable() { public void run() { ms.l.glass().list("Day B", "KEEP IT?", new String[]{"Keep: move them in the calendar", "Drop it", "Go on trying"}, -1, new Glass.Pick() { public void on(int w) { if (w == 0) keep.run(); else if (w == 1) drop.run(); } }).show(); } };
        R.add(f);
        R.add(row("free", Depart.span(a.free / M), Depart.span(b.free / M), Long.compare(b.free / M, a.free / M), Sure.MEASURED));
        R.add(row("longest", Depart.span(a.longest / M), Depart.span(b.longest / M), Long.compare(b.longest / M, a.longest / M), Sure.MEASURED));
        R.add(row("clashes", a.clashes == 0 ? "none" : "" + a.clashes, b.clashes == 0 ? "none" : "" + b.clashes, a.clashes - b.clashes, Sure.MEASURED));
        if (a.way + b.way > 0) R.add(row("way", a.way + " min", b.way + " min", a.way - b.way, Sure.FORECAST));
        R.add(row("wet", a.wet == 0 ? "no event" : a.wet + " in the rain", b.wet == 0 ? "no event" : b.wet + " in the rain", a.wet - b.wet, Sure.FORECAST));
        if (a.last > 0 && b.last > 0) {
            R.add(row("done at", Tomorrow.hm(a.last), Tomorrow.hm(b.last), Long.compare(a.last / M, b.last / M), Sure.MEASURED));
            float[] cone = Depart.cone(c, d);
            if (cone != null) {
                int la = Sure.left(Math.round(cone[0]), (a.last - now) / 3600000.0, cone[2]), lb = Sure.left(Math.round(cone[0]), (b.last - now) / 3600000.0, cone[2]);
                R.add(row("cell", la + " % then", lb + " % then", lb - la, Sure.FORECAST));
            }
        }
        return R;
    }

    // ---------------------------------------------------------------------------------------------- keeping it

    static void end(MetroStart ms) { close(); if (HomeDial.last != null && HomeDial.last.get() != null) HomeDial.last.get().forkRows(); if (ms.homeView != null) ms.homeView.refresh(true); }

    static void keep(final MetroStart ms) {
        final Context c = ms.l;
        final ArrayList<HomeData.Item> A = new ArrayList<HomeData.Item>(HomeData.events(c)); final HashMap<Long, long[]> to;
        synchronized (Fork.class) { to = new HashMap<Long, long[]>(moved); }
        if (to.isEmpty()) { end(ms); return; }
        StringBuilder b = new StringBuilder();
        for (HomeData.Item x : A) { long[] t = to.get(x.id); if (t != null) b.append(x.title).append(": ").append(Tomorrow.hm(x.at)).append(" to ").append(Tomorrow.hm(t[0])).append('\n'); }
        ms.l.glass().message("Move in the calendar?", b.toString().trim(), new String[]{"Cancel", "Move"}, new Glass.Pick() { public void on(int w) {
            if (w != 1) return;
            final ArrayList<Object[]> done = new ArrayList<Object[]>(); StringBuilder bad = new StringBuilder();
            for (HomeData.Item x : A) {
                long[] t = to.get(x.id); if (t == null) continue;
                String why = Cal.move(c, x.id, t[0], t[1]);
                if (why == null) done.add(new Object[]{x.id, x.at, x.end}); else bad.append(x.title).append(": ").append(why).append('\n');
            }
            HomeData.eventsChanged(); end(ms);
            if (bad.length() > 0) ms.l.glass().message("Not moved", bad.toString().trim(), new String[]{"OK"}, null).show();
            if (!done.isEmpty()) Undo.offer(ms, done.size() + (done.size() == 1 ? " event moved" : " events moved"), new Runnable() { public void run() {
                for (Object[] o : done) { String why = Cal.move(c, (Long) o[0], (Long) o[1], (Long) o[2]); if (why != null) Metro.toast(c, why); }
                HomeData.eventsChanged(); if (ms.homeView != null) ms.homeView.refresh(true);
            } });
        } }).show();
    }

    /** opened from search, Ask or a gesture; null when the home isn't there */
    static String begin() {
        MetroStart ms = MetroStart.self; HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get();
        if (ms == null || dl == null) return null;
        open();
        final HomeDial d0 = dl; final MetroStart m0 = ms;
        ms.view.post(new Runnable() { public void run() { m0.setHomeView(HomeViews.NOW); d0.refresh(true); d0.forkRows(); } });
        return "Day B: drag events on the dial's day ring";
    }
}

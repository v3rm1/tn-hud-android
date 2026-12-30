package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The week, solved: the open tasks laid over the free time of the next seven days so that as many as can be are done by their deadline. The
 * one due first is placed first, the longer before the shorter, each where it suits best (where you do such things, sooner rather than later,
 * no more than three hours of tasks a day). One that finds no place may take that of a task due later, if that one still finds another. What
 * fits nowhere gives way, and it is said why. Nothing goes into the calendar before it is tapped. lay, room and best are pure (WeekTest).
 */
final class Solve {
    private Solve() { }
    static final long M = 60000L, H = 3600000L, STEP = 15 * M, A_DAY = 3 * H; static final int DAYS = 7;

    static final class Task { final String name; final long len, by; long at; String why; Task(String name, long len, long by) { this.name = name; this.len = len; this.by = by; } boolean due() { return by > 0; } }
    /** how well a time suits a task, about 1 on average */
    interface Suits { double at(Task t, long mid); }

    /** places the tasks: at is set for those that fit, why for those that give way. days: the midnights */
    static void lay(List<Task> tasks, List<long[]> free, long[] days, Suits s) {
        ArrayList<Task> todo = new ArrayList<Task>(tasks), in = new ArrayList<Task>();
        Collections.sort(todo, new Comparator<Task>() { public int compare(Task x, Task y) { long a = x.due() ? x.by : Long.MAX_VALUE, b = y.due() ? y.by : Long.MAX_VALUE; return a != b ? Long.compare(a, b) : Long.compare(y.len, x.len); } });
        for (Task t : todo) {
            t.at = best(t, in, free, days, s);
            for (int i = in.size() - 1; i >= 0 && t.at == 0 && t.due(); i--) {
                Task o = in.get(i); if (o.due() && o.by <= t.by) continue;
                long had = o.at; in.remove(i); t.at = best(t, in, free, days, s);
                if (t.at != 0) { in.add(t); o.at = best(o, in, free, days, s); in.remove(t); if (o.at == 0) t.at = 0; }
                if (t.at == 0) o.at = had;
                in.add(i, o);
            }
            if (t.at != 0) in.add(t); else t.why = room(t, free) ? "the days before it are full" : "no free stretch of " + Depart.span(t.len / M) + (t.due() ? " before it is due" : "");
        }
    }
    /** is there a stretch long enough at all */
    static boolean room(Task t, List<long[]> free) { for (long[] g : free) if ((t.due() ? Math.min(g[1], t.by) : g[1]) - g[0] >= t.len) return true; return false; }
    private static long best(Task t, List<Task> in, List<long[]> free, long[] days, Suits s) {
        long b = 0; double most = -1;
        for (long[] g : free) {
            int d = 0; while (d + 1 < days.length && days[d + 1] <= g[0]) d++;
            long had = 0; for (Task o : in) if (o.at >= days[d] && (d + 1 >= days.length || o.at < days[d + 1])) had += o.len;
            if (had > 0 && had + t.len > A_DAY) continue;
            next: for (long at = g[0]; at + t.len <= (t.due() ? Math.min(g[1], t.by) : g[1]); at += STEP) {
                for (Task o : in) if (at < o.at + o.len + 5 * M && o.at < at + t.len + 5 * M) continue next;
                double v = s.at(t, at + t.len / 2) * (1 - 0.05 * d) - 0.002 * (at - g[0]) / STEP; if (v > most + 1e-9) { most = v; b = at; }
            }
        }
        return b;
    }

    // ---------------------------------------------------------------- on the phone

    /** the free time of the next seven days between eight and ten in the evening, and the days it lies in; blocking */
    static ArrayList<long[]> free(Context c, long now, ArrayList<HomeData.Item> all) {
        ArrayList<long[]> R = new ArrayList<long[]>();
        for (int i = 0; i < DAYS; i++) {
            long d = HomeData.dayAt(i); ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); for (HomeData.Item e : HomeData.eventsOn(c, d)) if (!e.allDay && e.end > e.at) ev.add(e);
            all.addAll(ev); long from = Math.max(now, d + 8 * H - 5 * M), to = d + 22 * H; if (to - from > 20 * M) R.addAll(DayPlan.gaps(ev, from, to));
        }
        return R;
    }
    static long[] days() { long[] d = new long[DAYS]; for (int i = 0; i < DAYS; i++) d[i] = HomeData.dayAt(i); return d; }
    /** by when you finish such things; while too few are known, not in the hours most people work */
    static Suits suits(Context c) {
        final ArrayList<Doing.Done> did = Doing.all(c); final java.util.HashMap<String, Doing.Fit> fit = new java.util.HashMap<String, Doing.Fit>();
        return new Suits() { public double at(Task t, long mid) {
            if (did.size() < Doing.LEAST) { int m = Usual.minute(mid); return !Usual.weekend(mid) && m >= 9 * 60 && m < 17 * 60 ? 0.5 : 1; }
            Doing.Fit f = fit.get(t.name); if (f == null) fit.put(t.name, f = new Doing.Fit(did, t.name)); return f.at(mid, null);
        } };
    }
    /** the open tasks, laid out; those that stand in the calendar already are left out. Blocking */
    static ArrayList<Task> week(Context c) {
        long now = System.currentTimeMillis(); ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); ArrayList<long[]> free = free(c, now, ev); ArrayList<Task> L = new ArrayList<Task>();
        next: for (String[] g : Tasks.all(c)) {
            String name = g[2].trim(); if ("1".equals(g[0]) || name.isEmpty()) continue;
            for (HomeData.Item e : ev) if (e.title.trim().equalsIgnoreCase(name)) continue next;
            long by = Long.parseLong(g[1]); L.add(new Task(name, DayPlan.length(name), by > now ? by : 0)); if (by > 0 && by <= now) L.get(L.size() - 1).why = "overdue";
        }
        lay(L, free, days(), suits(c)); return L;
    }
    static ArrayList<Task> placed(List<Task> L) { ArrayList<Task> r = new ArrayList<Task>(); for (Task t : L) if (t.at > 0) r.add(t); Collections.sort(r, new Comparator<Task>() { public int compare(Task a, Task b) { return Long.compare(a.at, b.at); } }); return r; }
}

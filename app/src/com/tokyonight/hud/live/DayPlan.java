package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The day checked and planned, for the timeline (HomeData.day adds what it finds):
 *   feasibility  two timed events in a row with places: the trip between them (the planner's when it has one, else an
 *                estimate from the straight-line distance, as Moments.leave does) against the gap. One that can't be made
 *                turns red and says by how much.
 *   leave by     the next event with a place you are not at: a slim line at the time to leave (Moments.leave).
 *   packing      the open tasks fitted into today's free gaps: earliest deadline first, each where you usually do such
 *                things (Doing), else into the first gap that is long enough and ends before its deadline, in another order when more of them fit so (Doing.pack; a task's length from "30m", "1h", "1.5 h" in its text,
 *                else 30 minutes; gaps keep 10 minutes either side of an event, between now and 22:00). They show as
 *                ghost cards where they fit, in place of their own card; a tap blocks the slot in the calendar, a swipe
 *                ticks the task off.
 */
final class DayPlan {
    private DayPlan() { }

    static final long MARGIN = 10 * 60000L, DEFAULT_LEN = 30 * 60000L;
    static final Pattern LEN = Pattern.compile("(?<![\\w.])(\\d+(?:[.,]\\d+)?)\\s*(h|hr|hrs|hours?|m|min|mins|minutes?)\\b", Pattern.CASE_INSENSITIVE);

    /** a task's length from its text, in ms */
    static long length(String text) {
        Matcher m = LEN.matcher(text == null ? "" : text);
        if (!m.find()) return DEFAULT_LEN;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        long ms = m.group(2).toLowerCase(Locale.ROOT).startsWith("h") ? Math.round(v * 3600000L) : Math.round(v * 60000L);
        return Math.max(5 * 60000L, Math.min(8 * 3600000L, ms));
    }

    /** minutes from a to b: walking under 1.5 km, else by transit (the planner's trip when there is one), estimated
     *  from the straight-line distance with a detour factor; -1 when either place isn't known yet */
    static int travel(double[] a, double[] b, long arriveBy) {
        if (a == null || b == null) return -1;
        float[] res = new float[1];
        android.location.Location.distanceBetween(a[0], a[1], b[0], b[1], res);
        float km = res[0] / 1000f;
        if (km < 0.25f) return 0;
        if (km > 300) return -1;                                   // a geocoding miss
        if (km <= 1.5f) return (int) Math.ceil(km * 1.3f / 5f * 60f);
        if (Habits.mode() == Habits.M_CAR) return (int) Math.ceil(km * 1.3f / 40f * 60f + 5);
        Moments.Trip tp = Moments.trip(a[0], a[1], b[0], b[1], arriveBy - 5 * 60000L);
        if (tp != null && tp.arrive > tp.leave) return (int) ((tp.arrive - tp.leave) / 60000);
        return (int) Math.ceil(km * 1.4f / 25f * 60f + 10);
    }

    /** checks and plans the day's items in place (L: today's items, any order) */
    static void apply(final Context c, HudRenderer.Data d, ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis();
        // ---- feasibility: timed events with places, in order
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.EVENT && it.end > it.at && !it.allDay) ev.add(it);
        Collections.sort(ev, new Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } });
        for (int i = 1; i < ev.size(); i++) {
            HomeData.Item a = ev.get(i - 1), b = ev.get(i);
            if (b.at < now || !Moments.placeLike(a.loc) || !Moments.placeLike(b.loc)) continue;
            int need = travel(Moments.geocode(c, a.loc.trim()), Moments.geocode(c, b.loc.trim()), b.at);
            long gap = (b.at - a.till()) / 60000;
            if (need > 0 && need > gap) {
                b.due = true; b.col = HomeData.RED;
                if (!b.sub.startsWith("can't make it")) b.sub = "can't make it: ~" + need + " min from " + a.title + ", " + Math.max(0, gap) + " min between \u00b7 " + b.sub;
            }
        }
        for (HomeData.Item e : ev) { String s = Spare.of(e); if (s != null && !e.due && !e.sub.contains(s)) e.sub = e.sub.isEmpty() ? s : e.sub + " \u00b7 " + s; }
        // ---- leave by
        try {
            Moments.Leave lv = Moments.leave(c, d, false);
            if (lv != null && lv.by > now - 5 * 60000L) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.LEAVE; it.at = lv.by; it.col = lv.by - now < 15 * 60000L ? HomeData.RED : HomeData.YELLOW;
                it.title = "leave by " + Day.hm(lv.by); it.sub = lv.title + " \u00b7 " + lv.mode + " ~" + lv.min + " min";
                final Moments.Leave l0 = lv;
                it.open = new Runnable() {
                    public void run() {
                        try {
                            c.startActivity(Moments.navigate(l0.place, l0.ll, l0.mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Throwable ignored) { }
                    }
                };
                L.add(it);
            }
        } catch (Throwable ignored) { }
        // ---- packing: free gaps between now and 22:00
        long dayEnd = HomeData.dayStart() + 22 * 3600000L;
        if (now >= dayEnd - DEFAULT_LEN) return;
        ArrayList<long[]> gaps = gaps(ev, now, dayEnd);
        ArrayList<HomeData.Item> todo = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.TASK && !it.done && (it.deadline <= 0 || it.deadline > now)) todo.add(it);
        Collections.sort(todo, new Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) {   // earliest deadline first, then shortest
            long dx = x.deadline > 0 ? x.deadline : Long.MAX_VALUE, dy = y.deadline > 0 ? y.deadline : Long.MAX_VALUE;
            return dx != dy ? Long.compare(dx, dy) : Long.compare(length(x.title), length(y.title));
        } });
        ArrayList<HomeData.Item> placed = new ArrayList<HomeData.Item>(); ArrayList<Doing.Done> did = Doing.all(c); Doing.Where where = did.size() < Doing.LEAST ? null : Doing.where();
        ArrayList<Doing.Want> W = new ArrayList<Doing.Want>(); for (HomeData.Item task : todo) W.add(new Doing.Want(task.title, length(task.title), task.deadline > 0 ? Math.min(task.deadline, dayEnd) : dayEnd)); long[] starts = Doing.pack(gaps, W, did, where);
        for (int i = 0; i < starts.length; i++) {
            if (starts[i] == 0) continue; HomeData.Item task = todo.get(i); final long from = starts[i], to = from + W.get(i).len; boolean usual = !gaps.isEmpty() && from != gaps.get(0)[0] && gaps.get(0)[1] - gaps.get(0)[0] >= W.get(i).len;
            final String what = task.title;
            HomeData.Item it = new HomeData.Item(); it.kind = HomeData.PLAN; it.at = from; it.end = to; it.by = W.get(i).by; it.col = HomeData.CYAN;
            it.title = what; it.sub = (usual ? "when you usually do such things, " : "fits ") + Day.hm(from) + "-" + Day.hm(to) + (task.deadline > 0 ? " \u00b7 due " + Day.hm(task.deadline) : "") + " \u00b7 tap to block it";
            it.open = new Runnable() { public void run() { block(c, what, from, to); } };
            it.clear = task.open;                                 // a swipe ticks it off, as on its own card
            L.add(it); placed.add(task);
        }
        L.removeAll(placed);                                      // a task fitted into a gap shows there only, not at its deadline as well
    }

    /** the free gaps {from, to} between now and dayEnd around the timed events ev, MARGIN either side of each */
    static ArrayList<long[]> gaps(ArrayList<HomeData.Item> ev, long now, long dayEnd) {
        ArrayList<long[]> busy = new ArrayList<long[]>();
        for (HomeData.Item it : ev) busy.add(new long[]{it.at - MARGIN, it.till() + MARGIN});
        Collections.sort(busy, new Comparator<long[]>() { public int compare(long[] x, long[] y) { return Long.compare(x[0], y[0]); } });
        ArrayList<long[]> gaps = new ArrayList<long[]>();
        long t = roundUp(now + 5 * 60000L);
        for (long[] bz : busy) {
            if (bz[1] <= t) continue;
            if (bz[0] > t) gaps.add(new long[]{t, Math.min(bz[0], dayEnd)});
            t = Math.max(t, bz[1]);
            if (t >= dayEnd) break;
        }
        if (t < dayEnd) gaps.add(new long[]{t, dayEnd});
        return gaps;
    }

    /** today's plan as Ask reads it: free time, where the open tasks fit, what doesn't fit, when to leave */
    static String facts(Context c, HudRenderer.Data d) {
        ArrayList<HomeData.Item> L = HomeData.day(c, MetroStart.self, d);
        long now = System.currentTimeMillis(), dayEnd = HomeData.dayStart() + 22 * 3600000L;
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.EVENT && it.end > it.at && !it.allDay) ev.add(it);
        StringBuilder b = new StringBuilder("Today's plan (from the timeline; tasks are fitted earliest deadline first into free time, 10 min clear of events):\n");
        StringBuilder g = new StringBuilder();
        if (now < dayEnd) for (long[] x : gaps(ev, now, dayEnd)) g.append(g.length() > 0 ? ", " : "").append(Day.hm(x[0])).append("-").append(Day.hm(x[1]))
                .append(" (").append((x[1] - x[0]) / 60000).append(" min)");
        b.append("Free time until 22:00: ").append(g.length() == 0 ? "none" : g).append('\n');
        for (HomeData.Item it : L) {
            if (it.kind == HomeData.PLAN) b.append("Task fits: ").append(it.title).append(", ").append(Day.hm(it.at)).append("-").append(Day.hm(it.end)).append('\n');
            else if (it.kind == HomeData.TASK && !it.done) b.append("Task not fitted today: ").append(it.title).append(" (").append(length(it.title) / 60000).append(" min")
                    .append(it.deadline > 0 ? ", due " + Day.hm(it.deadline) : "").append(")\n");
            else if (it.kind == HomeData.LEAVE) b.append("Leave by ").append(Day.hm(it.at)).append(": ").append(it.sub).append('\n');
            else if (it.kind == HomeData.EVENT && it.due && it.sub != null && it.sub.startsWith("can't make it")) b.append(it.title).append(": ").append(it.sub).append('\n');
        }
        return b.toString();
    }

    /** to the next quarter hour */
    static long roundUp(long t) { long q = 15 * 60000L; return (t + q - 1) / q * q; }

    /** the slot into the calendar: Google Calendar's new-event screen, filled in (busy) */
    static void block(Context c, String what, long from, long to) {
        Intent i = new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, from).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, to)
                .putExtra(android.provider.CalendarContract.Events.TITLE, what)
                .putExtra(android.provider.CalendarContract.Events.AVAILABILITY, android.provider.CalendarContract.Events.AVAILABILITY_BUSY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(new Intent(i).setPackage("com.google.android.calendar")); }
        catch (Throwable e) { try { c.startActivity(i); } catch (Throwable ignored) { Metro.toast(c, "No calendar app"); } }
    }
}

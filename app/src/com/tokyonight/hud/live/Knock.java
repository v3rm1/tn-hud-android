package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;

/**
 * Knock-on: when the way to an event runs late (the train, or you haven't left), or an event was moved, what that does to the
 * rest of the day, event by event until one has the time to take it up. The timeline runs a line through them, each saying
 * whether it still holds; the terminal has a row. run() is pure.
 */
final class Knock {
    private Knock() { }

    static final long M = 60000L, SHOWN = 45 * M;

    /** an event it reaches: minutes late (over 0) or to spare (0 or less) */
    static final class Effect { final int event; final long late; Effect(int event, long late) { this.event = event; this.late = late; } }

    /** from event `first`, reached `late` ms after its start (negative: before it), on: each later event is reached when the one
     *  before ends, as late as it began, and the way between is done. Stops after the first that holds */
    static ArrayList<Effect> run(long[] at, long[] end, int[] travel, int first, long late) {
        ArrayList<Effect> L = new ArrayList<Effect>();
        for (int i = first; i < at.length; i++) {
            if (i > first) late = end[i - 1] + Math.max(0, late) + travel[i] * M - at[i];
            L.add(new Effect(i, late / M));
            if (i > first && late <= 0) break;
        }
        return L;
    }

    static String say(long late) { return late > 0 ? "late by " + Depart.span(late) : late > -10 ? "just holds, " + Depart.span(-late) + " spare" : "holds, " + Depart.span(-late) + " spare"; }

    // ---------------------------------------------------------------------------------------------- on the phone

    /** the minutes from each event to the one after, 0 when a place isn't known (the first: 0) */
    static int[] ways(Context c, ArrayList<HomeData.Item> ev) {
        int[] w = new int[ev.size()];
        for (int i = 1; i < w.length; i++) {
            HomeData.Item a = ev.get(i - 1), b = ev.get(i);
            if (Moments.placeLike(a.loc) && Moments.placeLike(b.loc)) w[i] = Math.max(0, DayPlan.travel(Moments.geocode(c, a.loc.trim()), Moments.geocode(c, b.loc.trim()), b.at));
        }
        return w;
    }

    private static HashMap<Long, long[]> seen; private static long seenDay;   // the events' times at the last look
    private static long movedId = -1, movedAt;                                 // the event last moved, and when that was seen
    static volatile String why;                                                // what set it off, or null when nothing is

    /** marks today's events it reaches (HomeData.Item.note); L: today's items */
    static synchronized void apply(Context c, HudRenderer.Data d, ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis();
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.EVENT) { it.note = null; if (!it.allDay && it.end > it.at) ev.add(it); }
        Collections.sort(ev, new Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } });
        HashMap<Long, long[]> is = new HashMap<Long, long[]>();
        for (HomeData.Item it : ev) {
            long[] was = seen == null || seenDay != HomeData.dayStart() ? null : seen.get(it.id);
            if (was != null && it.end > now && (was[0] != it.at || was[1] != it.end)) { movedId = it.id; movedAt = now; }
            is.put(it.id, new long[]{it.at, it.end});
        }
        seen = is; seenDay = HomeData.dayStart();
        int n = ev.size(), first = -1; long late = 0; String w = null;
        long[] at = new long[n], end = new long[n]; int[] travel = ways(c, ev);
        for (int i = 0; i < n; i++) { at[i] = ev.get(i).at; end[i] = ev.get(i).end; }
        Moments.Leave lv = Moments.leave(c, d, false);
        if (lv != null) for (int i = 0; i < n; i++) if (at[i] == lv.start) {
            if (now > lv.by + 2 * M) { first = i; late = now + lv.min * M - lv.start; w = "not left for " + lv.title + " yet"; }
            else if (lv.trip != null && lv.trip.delay > 0) {
                first = i;
                late = lv.trip.arrive - lv.start;
                w = (lv.trip.line == null ? "the way" : lv.trip.line) + " is " + lv.trip.delay + " min late";
            }
        }
        if (first < 0 && now - movedAt < SHOWN) for (int i = 0; i < n; i++) if (ev.get(i).id == movedId && i + 1 < n) {
            first = i; late = i > 0 ? end[i - 1] + travel[i] * M - at[i] : -24 * 60 * M; w = ev.get(i).title + " moved to " + Tomorrow.hm(at[i]);
        }
        if (first >= 0) for (Effect e : run(at, end, travel, first, late)) {
            HomeData.Item it = ev.get(e.event);
            it.note = e.event == first && e.late < -12 * 60 ? "moved here" : say(e.late); it.noteCol = e.late > 0 ? HomeData.RED : e.late > -10 ? HomeData.ORANGE : HomeData.GREEN;
        }
        why = w;
    }

    static HomeData.Row row(ArrayList<HomeData.Item> events) {
        String w = why;
        if (w == null) return null;
        HomeData.Row r = new HomeData.Row("knock-on"); r.value = w; r.sure = Sure.FORECAST; r.col = HomeData.ORANGE;
        for (HomeData.Item it : events) if (it.note != null) { r.detail.add(new Object[]{Tomorrow.hm(it.at) + "  " + it.title + ": " + it.note, it.open}); r.alert |= it.noteCol == HomeData.RED; }
        return r.detail.isEmpty() ? null : r;
    }
}

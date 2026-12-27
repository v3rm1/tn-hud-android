package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * "What now": a swipe up on the dial's centre lists what one could do in the time that is free right now, each with its
 * cost in minutes and the reason it is ranked where it is. The free time is the gap to the next timed event (10 minutes
 * clear of it, as the day plan packs tasks), or to 22:00; the candidates are today's open tasks (cost from DayPlan.length)
 * and the moments the dock is showing (a minute or two: a look, a tap). A task that fits and is due soon leads; one
 * that no longer fits the gap is listed last, marked with what it would need. Unlike a random pick the list says why,
 * and a pick opens the thing.
 */
final class Decide {
    private Decide() { }

    static final class Opt {
        String what, why; long cost; float score; Runnable open; boolean fits;
    }

    /** the minutes free from now: to the next timed event less the margin, or to 22:00; 0 when there is none */
    static long freeMin(ArrayList<HomeData.Item> day, long now) {
        long end = HomeData.dayStart() + 22 * 3600000L, next = end;
        for (HomeData.Item it : day) if (it.kind == HomeData.EVENT && !it.allDay && it.at > now - 60000L && it.at < next && it.end > it.at) {
            if (it.at <= now) continue;                               // one under way is not a deadline for what comes before it
            next = it.at - DayPlan.MARGIN;
        }
        return Math.max(0, Math.min(next - now, 6 * 3600000L)) / 60000L;
    }

    static ArrayList<Opt> options(Context c, MetroStart ms, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        ArrayList<HomeData.Item> day = HomeData.day(c, ms, d);
        long free = freeMin(day, now);
        ArrayList<Opt> L = new ArrayList<Opt>();
        for (HomeData.Item it : day) {
            if ((it.kind != HomeData.TASK && it.kind != HomeData.PLAN) || it.done) continue;
            Opt o = new Opt();
            o.what = it.title;
            o.cost = DayPlan.length(it.title) / 60000L;
            o.fits = o.cost <= free;
            long due = it.deadline;
            float urgency = due <= 0 ? 0.1f : due < now ? 1f : Math.max(0.1f, 1f - (due - now) / (float) (8 * 3600000L));
            o.score = urgency + (o.fits ? 0.6f : -0.5f) + (float) Math.min(0.3, 0.3 * (1 - o.cost / (double) Math.max(1, Math.max(free, o.cost))));
            StringBuilder w = new StringBuilder();
            if (due > 0) w.append(due < now ? "overdue" : "due " + Day.hm(due)); else w.append("no deadline");
            w.append(o.fits ? ", fits the " + free + " free" : ", needs " + (o.cost - free) + " more than the " + free + " free");
            o.why = w.toString();
            o.open = it.open;
            L.add(o);
        }
        try {
            int n = 0;
            for (HomeData.Row r : HomeData.momentRows(c, ms, d)) {
                if (r.score < 0.5f || r.open == null || n >= 3) continue;
                Opt o = new Opt();
                o.what = r.label() + (r.value == null || r.value.isEmpty() ? "" : " " + r.value);
                o.cost = 2; o.fits = free >= 2; o.score = 0.4f + 0.5f * r.score;
                o.why = (r.reason == null || r.reason.isEmpty() ? "the moment fits" : r.reason) + " (rule " + Math.round(r.score * 100) + " %)";
                o.open = r.open;
                L.add(o); n++;
            }
        } catch (Throwable ignored) { }
        Collections.sort(L, new Comparator<Opt>() { public int compare(Opt a, Opt b) { return Float.compare(b.score, a.score); } });
        return L;
    }

    /** one list line: "25 min · call the dentist" */
    static String label(Opt o) { return o.cost + " min · " + (o.what.length() > 44 ? o.what.substring(0, 43) + "…" : o.what) + (o.fits ? "" : "  (too long now)"); }

    /** the header: how long is free and until what */
    static String head(ArrayList<HomeData.Item> day, long now) {
        long free = freeMin(day, now);
        long end = HomeData.dayStart() + 22 * 3600000L, next = end; String what = "22:00";
        for (HomeData.Item it : day) if (it.kind == HomeData.EVENT && !it.allDay && it.at > now && it.at < next) {
            next = it.at;
            what = it.title.toLowerCase(Locale.getDefault()) + " " + Day.hm(it.at);
        }
        return free + " min free until " + what;
    }

    /** the swipe: built off the main thread (the day is read), then shown as a list; a pick opens the thing */
    static void show(final MetroStart ms) {
        Bg.thread(new Runnable() { public void run() {
            final HudRenderer.Data d = HudBus.data;
            if (d == null) return;
            final ArrayList<Opt> L = options(ms.l, ms, d);
            final String head = head(HomeData.day(ms.l, ms, d), System.currentTimeMillis());
            ms.l.runOnUiThread(new Runnable() { public void run() {
                if (L.isEmpty()) { Metro.toast(ms.l, "Nothing to do now: " + head); return; }
                String[] items = new String[Math.min(6, L.size())];
                for (int i = 0; i < items.length; i++) items[i] = label(L.get(i));
                ms.l.glass().list(head + (L.get(0).why == null ? "" : " · first: " + L.get(0).why), "WHAT NOW", items, -1, new Glass.Pick() { public void on(int w) {
                    Opt o = L.get(w);
                    if (o.open != null) o.open.run();
                } }).show();
            } });
        } }).start();
    }
}

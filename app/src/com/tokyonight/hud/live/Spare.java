package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Room to spare: how many minutes each plan ahead can run over before you are late for the one after it, the way between taken off, from the
 * day as Odds plays it. Under three quarters of an hour the event says so itself; the tightest stands among the figures. of is pure (WeekTest).
 */
final class Spare {
    private Spare() { }
    static final int NONE = Integer.MIN_VALUE;
    /** minutes after each event; NONE for one that is over or has nothing after it. way: minutes to each from the one before */
    static int[] of(long[] at, long[] end, int[] way, long now) {
        int[] r = new int[at.length];
        for (int i = 0; i < r.length; i++) { r[i] = NONE; if (end[i] <= now) continue; for (int j = i + 1; j < r.length; j++) if (at[j] > at[i]) { r[i] = (int) Math.max(0, (at[j] - end[i]) / 60000L - (j == i + 1 ? way[j] : 0)); break; } }
        return r;
    }
    static String say(int min) { return min <= 0 ? "nothing to spare" : Depart.span(min) + " to spare"; }

    private static volatile HashMap<Long, Integer> now = new HashMap<Long, Integer>();
    /** from Odds, each minute; null: nothing is known */
    static void read(Odds.Day d) { HashMap<Long, Integer> m = new HashMap<Long, Integer>(); if (d != null) { int[] s = of(d.at, d.end, d.way, d.now); for (int i = 0; i < s.length; i++) if (s[i] != NONE) m.put(d.id[i], s[i]); } now = m; }
    /** what an event says of itself, or null */
    static String of(HomeData.Item e) { Integer v = now.get(e.id); return v == null || v >= 45 || e.end <= System.currentTimeMillis() ? null : say(v) + " after it"; }

    static HomeData.Row row(ArrayList<HomeData.Item> events) {
        HashMap<Long, Integer> m = now; HomeData.Item b = null; int least = 90; HomeData.Row r = new HomeData.Row("spare"); long t = System.currentTimeMillis();
        for (HomeData.Item e : events) { Integer v = m.get(e.id); if (v == null || e.end <= t) continue; r.detail.add(new Object[]{Tomorrow.hm(e.at) + "  " + e.title + ": " + say(v) + " after it", e.open}); if (v < least) { least = v; b = e; } }
        if (b == null) return null;
        r.value = say(least) + " after " + b.title; r.col = least < 5 ? HomeData.ORANGE : Metro.TEXT; r.sure = Sure.FORECAST; return r;
    }
}

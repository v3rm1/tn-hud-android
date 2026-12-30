package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What earns its place: for each thing the launcher shows by itself (a figure, a kind of guess, the next app, the question, what follows an
 * event, a search that starts ahead) the days it was shown, how often it was used and how often sent away (pref kpLog). After four weeks the
 * page "learnt" says which of them you never touched or mostly send away, and once a month a row on the thread says so. Nothing is removed
 * by itself: "leave it out" is yours to tap (pref kpOut). line, note and verdict are pure (KnownTest).
 */
final class Keep {
    private Keep() { }
    static final int DAYS = 28, ENOUGH = 10; static final int SHOWN = 0, USED = 1, AWAY = 2;
    static final String[][] NAME = {{"guess", "the guesses on the thread"}, {"next", "the next app above the keys"}, {"ask", "the question of the day"}, {"after", "what follows an event"}, {"ahead", "searches before you type"}, {"figure go", "the figure of departures"}, {"figure rain", "the figure of rain"}, {"figure charge", "the figure of the charge"},
            {"figure sleep", "the figure of tonight's sleep"}, {"figure pace", "the figure of your pace"}, {"warn", "the early warning in the morning"}, {"figure knots", "the figure of plans that wait for each other"}, {"figure people", "the figure of people gone quiet"}, {"figure land", "the figure of today against your usual day"}, {"figure evening", "the figure of the evening"}, {"figure slipped", "the figure of what slips"}, {"figure today", "the figure of what today went to"}, {"figure week", "the figure of the week"}};
    static String name(String id) { for (String[] n : NAME) if (n[0].equals(id)) return n[1]; return id; }

    /** since: the first day; last: the last day it was shown */
    static final class K { int since, last, days, used, away; }
    static LinkedHashMap<String, K> list(String s) {
        LinkedHashMap<String, K> m = new LinkedHashMap<String, K>();
        for (String l : s.split("\n")) { String[] f = l.split("\\|"); if (f.length != 6) continue; K k = new K(); k.since = Integer.parseInt(f[1]); k.last = Integer.parseInt(f[2]); k.days = Integer.parseInt(f[3]); k.used = Integer.parseInt(f[4]); k.away = Integer.parseInt(f[5]); m.put(f[0], k); }
        return m;
    }
    static String line(Map<String, K> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<String, K> e : m.entrySet()) { K k = e.getValue(); b.append(e.getKey()).append('|').append(k.since).append('|').append(k.last).append('|').append(k.days).append('|').append(k.used).append('|').append(k.away).append('\n'); } return b.toString(); }
    /** true when it changed */
    static boolean note(Map<String, K> m, String id, int what, int day) {
        K k = m.get(id); if (k == null) { m.put(id, k = new K()); k.since = day; k.last = -1; }
        if (what == SHOWN) { if (k.last == day) return false; k.last = day; k.days++; } else if (what == USED) k.used++; else k.away++;
        return true;
    }
    /** why it might go, or null: known for four weeks, shown on ten days or more, and sent away more often than used, or never touched. A figure is read, not tapped: only sending it away counts */
    static String verdict(String id, K k, int day) {
        if (day - k.since < DAYS || k.days < ENOUGH) return null;
        if (k.away >= 3 && k.away > k.used) return "sent away " + k.away + " times, used " + (k.used == 0 ? "never" : k.used == 1 ? "once" : k.used + " times");
        return k.used == 0 && !id.startsWith("figure ") ? "shown on " + k.days + " days, never used" : null;
    }

    // ---------------------------------------------------------------- on the phone

    private static LinkedHashMap<String, K> log;
    private static LinkedHashMap<String, K> log(Context c) { if (log == null) log = list(Prefs.str(c, "kpLog", "")); return log; }
    private static synchronized void put(Context c, String id, int what) { if (c != null && note(log(c), id, what, Days.day(System.currentTimeMillis()))) Prefs.of(c).edit().putString("kpLog", line(log)).apply(); }
    static void shown(Context c, String id) { put(c, id, SHOWN); }
    static void used(Context c, String id) { put(c, id, USED); }
    static void away(Context c, String id) { put(c, id, AWAY); }
    static boolean out(Context c, String id) { return HomeMenu.set(Prefs.of(c), "kpOut").contains(id); }
    static void leave(Context c, String id, boolean out) { java.util.Set<String> s = HomeMenu.set(Prefs.of(c), "kpOut"); if (out) s.add(id); else s.remove(id); HomeMenu.put(Prefs.of(c), "kpOut", s); Figure.again(); }
    /** {id, why} of what might go */
    static synchronized ArrayList<String[]> weak(Context c) {
        ArrayList<String[]> R = new ArrayList<String[]>(); int day = Days.day(System.currentTimeMillis());
        for (Map.Entry<String, K> e : log(c).entrySet()) { String v = out(c, e.getKey()) ? null : verdict(e.getKey(), e.getValue(), day); if (v != null) R.add(new String[]{e.getKey(), v}); }
        return R;
    }
    /** once a month, from the first on, a row that stands there until it is opened or sent away */
    static ArrayList<HomeData.Item> items(final Context c) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); final int month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1;
        if (Prefs.of(c).getInt("kpTold", 0) == month) return R;
        ArrayList<String[]> W = weak(c); if (W.isEmpty()) return R;
        HomeData.Item e = new HomeData.Item(); long now = System.currentTimeMillis(); e.kind = HomeData.SCRIPT; e.script = "keep"; e.at = now; e.when = ""; e.end = HomeData.dayAt(1); e.col = Metro.SUB; e.side = "once a month"; e.title = W.size() == 1 ? "One thing here might go" : W.size() + " things here might go"; e.sub = name(W.get(0)[0]) + ": " + W.get(0)[1];
        final Runnable told = new Runnable() { public void run() { Prefs.of(c).edit().putInt("kpTold", month).apply(); } };
        e.open = new Runnable() { public void run() { told.run(); Actions.run(c, "learnt"); } }; e.clear = told; e.own = new Options.Opts(); e.own.add("look at them", e.open); e.own.add("not now", told); R.add(e); return R;
    }
}

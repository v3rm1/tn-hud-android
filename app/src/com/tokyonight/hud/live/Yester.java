package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * A past day as it was guessed and as it was. The first guesses of each day are kept (guesses.txt, 30 days); a past day on the thread shows
 * them beside the time it really was, with what went differently in orange. The first row says whether the day counts for the guesses: swiped
 * to the left it is left out ("ill", "a holiday", pref fcOut), and Forecast learns again without it. beside is pure (YesterTest).
 */
final class Yester {
    private Yester() { }
    private static final long M = 60000L, H = 3600000L, D = 86400000L; static final long NEAR = 30 * M;

    static final class Row { long at; String title, side; double share = 1; boolean off; Row(long at, String title, String side) { this.at = at; this.title = title; this.side = side; } }

    /** guesses against the stays of that day (Ahead.chain); what nobody guessed and lasted comes too */
    static ArrayList<Row> beside(List<Ghosts.Guess> G, List<Ahead.Stay> S, long a, long b) {
        ArrayList<Row> R = new ArrayList<Row>(); HashSet<Long> told = new HashSet<Long>();
        for (Ghosts.Guess g : G) {
            boolean leave = g.what.startsWith("leave "); long near = 0;
            for (Ahead.Stay s : S) if (s.place.equals(g.place)) { long t = leave ? s.end : s.at; if (t >= a && t < b && Math.abs(t - g.at) < 5 * H && (near == 0 || Math.abs(t - g.at) < Math.abs(near - g.at))) near = t; }
            Row r = new Row(g.at, g.what, near == 0 ? "not so" : Day.hm(near));
            long by = near - g.at;
            if (near != 0 && Math.abs(by) > NEAR) r.side = Depart.span(Math.abs(by) / M) + (by > 0 ? " later" : " earlier");
            r.off = near == 0 || Math.abs(by) > NEAR;
            r.share = g.share;
            if (near != 0) told.add(near);
            R.add(r);
        }
        for (Ahead.Stay s : S) {
            if (s.place.equals("out") || s.end - s.at < H || s.at < a || s.at >= b || told.contains(s.at)) continue;
            Row r = new Row(s.at, Ghosts.name(s.place), "not guessed");
            r.off = true;
            R.add(r);
        }
        java.util.Collections.sort(R, new java.util.Comparator<Row>() { public int compare(Row x, Row y) { return Long.compare(x.at, y.at); } });
        return R;
    }

    static ArrayList<Ghosts.Guess> of(String text, long day) {
        ArrayList<Ghosts.Guess> R = new ArrayList<Ghosts.Guess>();
        for (String l : text.split("\n")) { String[] f = l.split("\\|", -1); if (f.length == 5 && f[0].equals("" + day / M)) R.add(new Ghosts.Guess(Long.parseLong(f[1]) * M, f[2], f[3], Integer.parseInt(f[4]) / 100.0)); }
        return R;
    }

    // ---------------------------------------------------------------- on the phone

    private static File file(Context c) { return new File(c.getFilesDir(), "guesses.txt"); }
    private static String text(Context c) { File f = file(c); try { return f.exists() ? Disk.text(f) : ""; } catch (IOException e) { Incidents.fail(c, "guesses", e); return ""; } }

    /** the day's first guesses, once, from five in the morning */
    static void keep(Context c, Ahead.Plays p, String here) {
        long now = System.currentTimeMillis(), day = Spend.dayStart(now);
        if (p == null || now < day + 5 * H || now > day + 12 * H || Prefs.of(c).getLong("gsDay", 0) == day) return;
        StringBuilder b = new StringBuilder();
        for (String l : text(c).split("\n")) { int i = l.indexOf('|'); if (i > 0 && Long.parseLong(l.substring(0, i)) * M > now - 30 * D) b.append(l).append('\n'); }
        for (Ghosts.Guess g : Ghosts.path(p, here)) b.append(day / M).append('|').append(g.at / M).append('|').append(g.what.replace('|', ' ')).append('|').append(g.place.replace('|', ' ')).append('|').append(Math.round(g.share * 100)).append('\n');
        try { Disk.write(file(c), b.toString()); } catch (IOException e) { Incidents.fail(c, "guesses", e); return; }
        Prefs.of(c).edit().putLong("gsDay", day).apply();
    }
    static void forget(Context c) { File f = file(c); if (f.exists() && !f.delete()) Incidents.fail(c, "guesses forget", new IOException("not deleted")); Prefs.of(c).edit().remove("gsDay").remove("fcOut").remove("fcChoice").apply(); }

    /** the days left out, by their midnight, and why */
    static java.util.HashMap<Long, String> out(Context c) {
        java.util.HashMap<Long, String> m = new java.util.HashMap<Long, String>();
        for (String l : Prefs.str(c, "fcOut", "").split("\n")) { int i = l.indexOf('|'); if (i > 0) m.put(Long.parseLong(l.substring(0, i)) * M, l.substring(i + 1)); }
        return m;
    }
    private static void set(Context c, long day, String why) {
        java.util.HashMap<Long, String> m = out(c); StringBuilder b = new StringBuilder();
        if (why == null) m.remove(day); else m.put(day, why);
        for (long d : m.keySet()) if (d > System.currentTimeMillis() - 100 * D) b.append(d / M).append('|').append(m.get(d)).append('\n');
        Prefs.of(c).edit().putString("fcOut", b.toString()).apply();
        Forecast.again(c);
    }

    /** the rows of a past day: does it count, and guessed against real */
    static ArrayList<HomeData.Item> items(final Context c, final HomeTimeline tl, final long day, ArrayList<HomeData.Item> L) {
        long next = Spend.dayStart(day + 26 * H);
        if (!Ghosts.on(c)) return L;
        ArrayList<Ahead.Stay> S = Ahead.chain(Trace.read(c, Trace.AT, day - D, next + D)); ArrayList<Ghosts.Guess> G = of(text(c), day); final String why = out(c).get(day); boolean any = !G.isEmpty();
        for (Ahead.Stay s : S) any |= s.at < next && s.end > day;
        if (!any) return L;
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(L);
        if (!G.isEmpty()) for (Row r : beside(G, S, day, next)) {
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.GUESS; e.at = r.at; e.title = r.title; e.side = r.side; e.sure = (float) r.share; e.due = r.off; e.own = new Options.Opts();
            R.add(e);
        }
        java.util.Collections.sort(R, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item a, HomeData.Item b) { return Long.compare(a.at, b.at); } });
        HomeData.Item e = new HomeData.Item();
        e.kind = HomeData.SCRIPT; e.script = "counts" + day; e.at = day; e.end = next; e.allDay = true; e.col = why == null ? Metro.SUB : Metro.DIM;
        e.title = why == null ? "Counts for the guesses" : "Not counted, " + why;
        e.side = why == null ? "swipe out" : "";
        e.own = new Options.Opts();
        if (why != null) e.own.add("count it again", put(c, tl, day, null));
        else {
            e.clear = put(c, tl, day, "left out");
            for (String w : new String[]{"ill", "a holiday", "not a usual day"}) e.own.add(w, put(c, tl, day, w));
        }
        R.add(0, e);
        return R;
    }
    private static Runnable put(final Context c, final HomeTimeline tl, final long day, final String why) { return new Runnable() { public void run() { set(c, day, why); tl.refresh(true); } }; }
}

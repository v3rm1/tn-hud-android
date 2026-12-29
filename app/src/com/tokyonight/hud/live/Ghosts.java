package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The day as it is expected, on the thread below what is planned (pref hmGhosts): when you leave, where you will be, each with how many of
 * Ahead's plays say so. The surer, the brighter. When the evening splits, both ways stand there: a tap on one counts on it, and the plays
 * that go the other way are left out until midnight. Held, a guess becomes an event; swiped to the left, it is not guessed here again for a
 * while (Adapt.unlike). path and fork are pure (GhostsTest).
 */
final class Ghosts {
    private Ghosts() { }
    private static final long M = 60000L, Q = 15 * M;

    static final class Guess { long at; String what, place; double share; boolean either; Guess(long at, String what, String place, double share) { this.at = at; this.what = what; this.place = place; this.share = share; } }

    /** an evening that goes two ways: both places at eight, or in an hour when it is later; null: it doesn't */
    static Guess[] fork(Ahead.Plays p, long eight, long midnight) {
        long t = Math.max(eight, p.now + 60 * M);
        if (t > midnight - 60 * M) return null;
        ArrayList<Object[]> w = p.where(t);
        if (w.size() < 2 || (Double) w.get(1)[1] < 0.25 || (Double) w.get(0)[1] + (Double) w.get(1)[1] < 0.7) return null;
        Guess[] g = new Guess[2];
        for (int i = 0; i < 2; i++) { g[i] = new Guess(t, name((String) w.get(i)[0]), (String) w.get(i)[0], (Double) w.get(i)[1]); g[i].either = true; }
        return g;
    }

    static String name(String place) { return place.equals("work") ? "at work" : place; }

    /** when you leave and where you are after that, as most plays have it; a short way between two places is no stop */
    static ArrayList<Guess> path(Ahead.Plays p, String here) {
        ArrayList<Guess> R = new ArrayList<Guess>(); long go = p.leaves(0.5);
        if (go > 0 && !here.equals("out")) {
            int near = 0;
            for (long l : p.leave) if (l != Long.MAX_VALUE && Math.abs(l - go) <= 30 * M) near++;
            R.add(new Guess(go, "leave " + here, here, near / (double) p.leave.length));
        }
        int n = p.at.isEmpty() ? 0 : p.at.get(0).length; String was = here;
        for (int q = 1; q < n; ) {
            ArrayList<Object[]> w = p.where(p.now + q * Q);
            if (w.isEmpty()) break;
            String place = (String) w.get(0)[0]; int e = q; double share = 0;
            while (e < n) { ArrayList<Object[]> x = p.where(p.now + e * Q); if (x.isEmpty() || !x.get(0)[0].equals(place)) break; share = Math.max(share, (Double) x.get(0)[1]); e++; }
            if (!place.equals(was) && e - q >= (place.equals("out") ? 4 : 2) && share >= 0.45) {
                Guess last = R.isEmpty() ? null : R.get(R.size() - 1);
                if (place.equals("out") && last != null && last.what.startsWith("leave ") && p.now + q * Q - last.at < 45 * M) { last.what += ", then out"; last.share = Math.min(last.share, share); }
                else R.add(new Guess(p.now + q * Q, name(place), place, share));
                was = place;
            }
            q = e;
        }
        return R;
    }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmGhosts", true) && Adapt.on(c); }

    /** how sure one must be to be shown (pref gsSure, in per cent): slid by a finger on a guess (HomeTimeline) */
    static int trial = -1;
    static double least(Context c) { return (trial >= 0 ? trial : Prefs.of(c).getInt("gsSure", 0)) / 100.0; }
    /** those sure enough; the surest always, so that there is one to slide back (pure) */
    static ArrayList<Guess> sure(List<Guess> G, double least) {
        ArrayList<Guess> R = new ArrayList<Guess>(); Guess top = null;
        for (Guess g : G) if (top == null || g.share > top.share) top = g;
        for (Guess g : G) if (g == top || g.share >= least) R.add(g);
        return R;
    }

    /** the day's items with the guesses among them, in order */
    static ArrayList<HomeData.Item> among(final MetroStart ms, final HomeTimeline tl, ArrayList<HomeData.Item> L) {
        final Ahead.Plays p = Forecast.plays(); final Context c = ms.l;
        if (p == null || !on(c) || Keep.out(c, "guess")) return L;
        long now = System.currentTimeMillis();
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 20); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        ArrayList<Guess> G = path(p, Forecast.here()); Guess[] two = fork(p, k.getTimeInMillis(), HomeData.dayAt(1));
        if (two != null) {
            for (int i = G.size() - 1; i >= 0; i--) if (!G.get(i).what.startsWith("leave ") && (G.get(i).place.equals(two[0].place) || G.get(i).place.equals(two[1].place))) G.remove(i);
            G.add(two[0]);
            G.add(two[1]);
        }
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(L);
        for (int i = G.size() - 1; i >= 0; i--) if (G.get(i).at < now + 5 * M || taken(L, G.get(i)) || Adapt.unliked(c, "guess " + G.get(i).what)) G.remove(i);
        for (final Guess g : sure(G, least(c))) {
            final HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.GUESS;
            e.at = (g.at + 5 * M / 2) / (5 * M) * (5 * M);
            e.title = g.what;
            e.side = Math.round(g.share * 100) + " %";
            e.sure = (float) g.share;
            e.clear = new Runnable() { public void run() { unlike(ms, tl, g.what); } };
            if (g.either) e.open = new Runnable() { public void run() { choose(ms, tl, g.place, g.at); } };
            else e.own = options(ms, tl, g, e);
            R.add(e);
            Keep.shown(c, "guess");
        }
        java.util.Collections.sort(R, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item a, HomeData.Item b) { return a.allDay != b.allDay ? (a.allDay ? -1 : 1) : Long.compare(a.at, b.at); } });
        return R;
    }

    /** something planned stands there already, or the time to leave is known */
    static boolean taken(List<HomeData.Item> L, Guess g) {
        for (HomeData.Item e : L) {
            if (e.kind == HomeData.LEAVE && g.what.startsWith("leave ") && Math.abs(e.at - g.at) < 60 * M) return true;
            if (e.kind == HomeData.EVENT && !e.allDay && Math.abs(e.at - g.at) < Q) return true;
        }
        return false;
    }

    private static Options.Opts options(final MetroStart ms, final HomeTimeline tl, final Guess g, final HomeData.Item e) {
        Options.Opts o = new Options.Opts(); final long t = e.at;
        o.add("make it an event", new Runnable() { public void run() { event(ms.l, e); } });
        if (g.what.startsWith("leave ")) o.add("alarm before", new Runnable() { public void run() { Options.alarm(ms.l, t - 10 * M, g.what); } });
        if (Forecast.chosen() != null) o.add("undecided again", new Runnable() { public void run() { choose(ms, tl, null, 0); } });
        o.add("not like this", e.clear);
        return o;
    }

    /** the calendar opens with it filled in */
    static void event(Context c, HomeData.Item e) { Keep.used(c, "guess"); DayPlan.block(c, e.title.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + e.title.substring(1), e.at, e.at + 3600000L); }

    private static void unlike(final MetroStart ms, final HomeTimeline tl, final String what) {
        Adapt.unlike(ms.l, "guess " + what, 1);
        Keep.away(ms.l, "guess");
        tl.refresh(true);
        Undo.offer(ms, "\u201c" + what + "\u201d is not guessed here for a while", new Runnable() { public void run() { Adapt.unlike(ms.l, "guess " + what, -1); tl.refresh(true); } });
    }

    private static void choose(final MetroStart ms, final HomeTimeline tl, String place, long at) {
        if (place != null) Keep.used(ms.l, "guess");
        Forecast.choose(place, at);
        tl.refresh(true);
        HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
        if (d != null) d.invalidate();
        if (place != null) Undo.offer(ms, "counting on " + place, new Runnable() { public void run() { Forecast.choose(null, 0); tl.refresh(true); } });
    }
}

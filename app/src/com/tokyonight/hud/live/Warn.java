package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * Early warning (pref ewOn): in the morning the plan of today that most likely goes wrong, and the one small change that helps most, played
 * through a thousand times: leave earlier for it, or end what comes before it sooner. "Leave 10 min earlier: 62 % to 91 %". Nothing while
 * all plans stand well, and once sent away nothing until tomorrow. best is pure (WeekTest).
 */
final class Warn {
    private Warn() { }
    static final double LOW = 0.85, WORTH = 0.1; private static final long M = 60000L;
    /** event: which; leave: that many minutes earlier (0: none); end: that much sooner the one before ends; from, to: the odds */
    static final class W { int event, leave, end; double from, to; }

    private static double share(double[] late) { if (late == null) return -1; int ok = 0; for (double l : late) if (l <= Odds.GRACE) ok++; return ok / (double) late.length; }
    static W best(Odds.Day d) {
        double[] p = Odds.play(d.at, d.end, d.way, d.over, d.slips, d.leave, d.now, d.spread, d.seed); int w = -1; for (int i = 0; i < p.length; i++) if (p[i] >= 0 && d.at[i] > d.now && p[i] < LOW && (w < 0 || p[i] < p[w])) w = i; if (w < 0) return null;
        W r = new W(); r.event = w; r.from = r.to = p[w];
        if (d.way[w] > 0) for (int m = 5; m <= 30; m += 5) { double q = share(Odds.plays(d.at, d.end, d.way, d.over, d.slips, d.leave, d.now, d.spread, d.seed, w, -m * M)[w]); if (q > r.to + 0.04) { r.to = q; r.leave = m; } }
        if (w > 0 && d.end[w - 1] > d.now) for (int m = 5; m <= 20; m += 5) { long[] e = d.end.clone(); e[w - 1] = Math.max(d.at[w - 1], e[w - 1] - m * M); double q = share(Odds.plays(d.at, e, d.way, d.over, d.slips, d.leave, d.now, d.spread, d.seed, -1, 0)[w]); if (q > r.to + 0.04) { r.to = q; r.leave = 0; r.end = m; } }
        if (r.to - r.from < WORTH) { r.leave = r.end = 0; r.to = r.from; }
        return r;
    }

    // ---------------------------------------------------------------- on the phone

    private static volatile W now; private static volatile Odds.Day day;
    /** from Odds, each minute */
    static void read(Context c, Odds.Day d) { int m = Usual.minute(System.currentTimeMillis()); now = d == null || m < 300 || m >= 720 || !Prefs.of(c).getBoolean("ewOn", true) ? null : best(d); day = d; }
    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); final W w = now; final Odds.Day d = day; long t = System.currentTimeMillis();
        if (w == null || d == null || d.name == null || w.event >= d.id.length || d.at[w.event] <= t || Prefs.of(c).getInt("ewDay", 0) == Days.day(t) || Keep.out(c, "warn")) return R;
        HomeData.Item on = null; for (HomeData.Item e : HomeData.events(c)) if (e.id == d.id[w.event]) on = e; if (on == null) return R; Keep.shown(c, "warn");
        HomeData.Item e = new HomeData.Item(); e.kind = HomeData.SCRIPT; e.script = "early warning"; e.at = t; e.end = HomeData.dayAt(1); e.col = HomeData.ORANGE; e.when = ""; String it = d.name[w.event]; e.side = w.to > w.from ? Odds.say(w.from) + " to " + Odds.say(w.to) : Odds.say(w.from) + " on time";
        e.title = w.leave > 0 ? "leave " + w.leave + " min earlier for " + it : w.end > 0 ? "end " + d.name[w.event - 1] + " " + w.end + " min sooner" : it + " will hardly hold";
        e.sub = w.to > w.from ? "the chance to be on time for " + it + " at " + Day.hm(d.at[w.event]) + ", today's weak point" : "no small change helps: move it, or say so now";
        final HomeData.Item event = on; e.own = new Options.Opts(); e.open = new Runnable() { public void run() { Keep.used(c, "warn"); OddsView.show(event); } }; e.own.add("see the odds", e.open);
        if (w.leave > 0) { final long go = d.leaveAt(w.event) - w.leave * M; if (go > t) e.own.add("remind me at " + Day.hm(go), new Runnable() { public void run() { Keep.used(c, "warn"); done(c); Tasks.add(c, "Leave for " + event.title, go); Metro.toast(c, "On the thread at " + Day.hm(go)); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } }); }
        e.clear = new Runnable() { public void run() { done(c); Keep.away(c, "warn"); } }; e.own.add("not today", e.clear); R.add(e); return R;
    }
    private static void done(Context c) { Prefs.of(c).edit().putInt("ewDay", Days.day(System.currentTimeMillis())).apply(); }
}

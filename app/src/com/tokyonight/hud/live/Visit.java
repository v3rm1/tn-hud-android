package com.tokyonight.hud.live;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Why the phone was unlocked: for a glance (under forty seconds) or for longer. A Markov chain over your unlocks: how long the phone lay
 * there, what the last visit was, the place and the part of the day, each leaning on the broader ones (Chance.Table). It goes through the
 * last days in order and commits before each answer; only when its confident guesses held in nearly all likelihood at least 65 times in 100,
 * and beat the plain share of glances, does the home act on one (Density.ONE). Model is pure (VisitTest).
 */
final class Visit {
    private Visit() { }
    static final int SHORT = 40; static final double SURE = 0.75; private static final long D = 86400000L;

    static final class One { long at, end; String place; One(long at, long end, String place) { this.at = at; this.end = end; this.place = place; } boolean glance() { return end - at < SHORT * 1000L; } }

    static final class Model {
        final Chance.Table t = new Chance.Table(); One last; int said, held, all, glances; double sure;

        Model learn(List<One> L) {
            long from = L.isEmpty() ? 0 : L.get(0).at + 2 * D;
            for (One v : L) {
                String[] k = keys(v.at, v.place);
                if (v.at >= from) { all++; if (v.glance()) glances++; if (t.p(k, 2)[1] >= SURE) { said++; if (v.glance()) held++; } }
                t.learn(k, v.glance() ? 1 : 0, 1);
                last = v;
            }
            Random r = new Random(1); int won = 0;
            for (int i = 0; i < 2000; i++) if (Chance.beta(1 + held, 1 + said - held, r) > 0.65) won++;
            sure = won / 2000.0;
            return this;
        }
        /** the contexts of an unlock, the broadest first */
        String[] keys(long at, String place) {
            long g = last == null ? D : at - last.end; String gap = g < 60000 ? "0" : g < 5 * 60000 ? "1" : g < 20 * 60000 ? "2" : g < 90 * 60000 ? "3" : "4", was = last == null ? "-" : last.glance() ? "g" : "l"; int h = Usual.minute(at) / 240;
            return new String[]{"*", gap, gap + was, gap + was + place, gap + was + place + h};
        }
        double p(long at, String place) { return t.p(keys(at, place), 2)[1]; }
        boolean good() { return said >= 20 && sure >= 0.9 && held / (double) said > glances / (double) Math.max(1, all) + 0.05; }
    }

    // ---------------------------------------------------------------- on the phone

    private static volatile Model model;

    /** the unlocks Android still remembers, about a week; off the main thread */
    static void build(Context c) {
        long now = System.currentTimeMillis(); UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE); UsageEvents ev = um == null ? null : um.queryEvents(now - 14 * D, now);
        if (ev == null) return;
        ArrayList<One> L = new ArrayList<One>(); ArrayList<Trace.Bit> at = Trace.read(c, Trace.AT, now - 14 * D, now); UsageEvents.Event e = new UsageEvents.Event(); long from = 0;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            if (e.getEventType() == 18 && from == 0) from = e.getTimeStamp();                 // the lock gone
            else if ((e.getEventType() == 16 || e.getEventType() == 17) && from > 0) {        // the screen off, or the lock back
                String w = "out";
                for (Trace.Bit b : at) if (b.at <= from && from < b.end) w = b.what;
                L.add(new One(from, e.getTimeStamp(), w));
                from = 0;
            }
        }
        model = new Model().learn(L);
    }

    static void forget() { model = null; }
    /** {sure calls so far, how many of them held} (KnownAct) */
    static int[] known() { Model m = model; return m == null ? new int[]{0, 0} : new int[]{m.said, m.held}; }

    /** the visit that ended when the screen went off is not in the model until it is built again: only what it was counts */
    static void ended(long at, long end) { Model m = model; if (m != null && at > 0) m.last = new One(at, end, ""); }

    static boolean glance(Context c) { Model m = model; return m != null && m.good() && m.p(System.currentTimeMillis(), Places.nowAt == null ? "out" : Places.nowAt) >= SURE; }

    /** what a glance is most likely for: who wrote since the last look, the way out when you are about to leave, else what comes next */
    static HomeData.Item answer(Context c) {
        MetroStart ms = MetroStart.self; long now = System.currentTimeMillis(), off = Prefs.of(c).getLong("lnOffAt", now - 3600000L); HomeData.Item chat = null, next = null;
        if (ms == null) return null;
        for (HomeData.Item e : HomeViews.items(c, ms, HudBus.data, HomeViews.NOW)) {
            if (e.kind == HomeData.CHAT && e.at >= off && (chat == null || e.at > chat.at)) chat = e;
            if (e.kind == HomeData.EVENT && !e.allDay && !TimelinePlain.over(e, now) && e.at < now + 2 * 3600000L && next == null) next = e;
        }
        if (chat != null) { chat.side = Depart.span(Math.max(1, (now - chat.at) / 60000L)) + " ago"; return chat; }
        if (Forecast.leaving() || next != null && EventSheet.isPhysicalLoc(next.loc)) for (Transit.Dep d : Transit.deps) if (d.at > now + 60000L && now - Transit.fetchedAt < 5 * 60000L) {
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.TRANSIT; e.at = d.at; e.title = d.line + " " + d.dest; e.sub = Transit.stop == null ? "" : "from " + Transit.stop + (d.delay > 0 ? ", " + d.delay + " min late" : ""); e.col = HomeData.CYAN;
            return e;
        }
        return next;
    }

    static String said() {
        Model m = model;
        if (m == null || m.all == 0) return null;
        return "Unlocks: " + Math.round(100.0 * m.glances / m.all) + " % are glances. Called in advance " + m.said + " times, right " + m.held + "; " + (m.good() ? "a sure one gets one answer." : "not good enough yet to act on.");
    }
}

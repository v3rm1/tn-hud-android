package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * One thing becomes the next: for twenty minutes after an event its row turns into what usually follows. The app you mostly opened within a
 * quarter of an hour after events of this name, the way home when it was elsewhere, a note, the next task; the one you usually choose leads
 * (Wont). Swiped to the left it is gone. follows is pure (AfterTest).
 */
final class After {
    private After() { }
    private static final long M = 60000L; static final long FOR = 20 * M;

    /** by the name of an event, the app opened after three or more of them and at least half. events: {start, end}, the names beside them; opens in order */
    static HashMap<String, String> follows(List<String> names, List<long[]> events, List<Forecast.Open> opens) {
        HashMap<String, HashMap<String, Integer>> n = new HashMap<String, HashMap<String, Integer>>(); HashMap<String, Integer> all = new HashMap<String, Integer>(); HashMap<String, String> R = new HashMap<String, String>();
        if (opens.isEmpty()) return R;
        long first = opens.get(0).at, last = opens.get(opens.size() - 1).at;
        for (int i = 0; i < names.size(); i++) {
            long end = events.get(i)[1]; String k = names.get(i);
            if (end < first || end > last) continue;
            Integer a = all.get(k); all.put(k, a == null ? 1 : a + 1);
            HashMap<String, Integer> m = n.get(k); if (m == null) n.put(k, m = new HashMap<String, Integer>());
            HashSet<String> had = new HashSet<String>();
            for (Forecast.Open o : opens) if (o.at >= end - 2 * M && o.at < end + 15 * M && had.add(o.pkg)) { Integer v = m.get(o.pkg); m.put(o.pkg, v == null ? 1 : v + 1); }
        }
        HashMap<String, Integer> days = new HashMap<String, Integer>(); int spans = 0;                                    // what you open all the time follows nothing in particular
        for (long t = first; t < last; t += 97 * M) { HashSet<String> had = new HashSet<String>(); for (Forecast.Open o : opens) if (o.at >= t && o.at < t + 17 * M && had.add(o.pkg)) { Integer v = days.get(o.pkg); days.put(o.pkg, v == null ? 1 : v + 1); } if (!had.isEmpty()) spans++; }
        for (String k : n.keySet()) {
            String b = null; double most = 0;
            for (String p : n.get(k).keySet()) {
                int v = n.get(k).get(p); double share = v / (double) all.get(k), usual = days.containsKey(p) ? days.get(p) / (double) spans : 0;
                if (v >= 3 && share >= 0.5 && share >= 1.5 * usual && share > most) { most = share; b = p; }
            }
            if (b != null) R.put(k, b);
        }
        return R;
    }
    static String name(String title) { return title.trim().toLowerCase(java.util.Locale.ROOT); }

    // ---------------------------------------------------------------- on the phone

    static volatile HashMap<String, String> next = new HashMap<String, String>(); private static final HashSet<String> gone = new HashSet<String>();

    /** from Forecast.build */
    static void learn(List<Trace.Bit> events, List<Forecast.Open> opens, long now) {
        ArrayList<String> N = new ArrayList<String>(); ArrayList<long[]> E = new ArrayList<long[]>();
        for (Trace.Bit b : events) if (b.end < now) { N.add(name(b.what)); E.add(new long[]{b.at, b.end}); }
        next = follows(N, E, opens);
    }

    static ArrayList<HomeData.Item> among(final MetroStart ms, final HomeTimeline tl, ArrayList<HomeData.Item> L) {
        final Context c = ms.l; long now = System.currentTimeMillis(); HomeData.Item last = null;
        if (!Prefs.of(c).getBoolean("hmAfter", true) || Keep.out(c, "after")) return L;
        for (HomeData.Item e : HomeData.events(c)) { if (!e.allDay && e.at <= now && e.end > now) return L; if (!e.allDay && e.end <= now && now - e.end < FOR && (last == null || e.end > last.end)) last = e; }      // another one is on: nothing between
        if (last == null || gone.contains(HomeSeen.key(last))) return L;
        final HomeData.Item was = last; Options.Opts o = new Options.Opts(); String pkg = next.get(name(was.title));
        final HudLauncher.App a = pkg == null || AppCap.isDefaultDoomscroll(pkg) ? null : ms.byPkg(pkg);
        if (a != null) o.add("open " + a.label, new Runnable() { public void run() { ms.l.launch(a); } });
        final double[] home = Places.place(c, "home");
        if (home != null && EventSheet.isPhysicalLoc(was.loc) && !"home".equals(Places.nowAt)) o.add("the way home", new Runnable() { public void run() {
            try { c.startActivity(Moments.navigate(home[0] + "," + home[1], home, "transit").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { Incidents.fail(c, "the way home", e); }
        } });
        o.add("a note", new Runnable() { public void run() { ScratchSheet.show(c); } });
        for (final HomeData.Item t : L) if (t.kind == HomeData.PLAN || t.kind == HomeData.TASK && !t.done) { o.add("next: " + t.title, new Runnable() { public void run() { Options.focus(c, 25); } }); break; }
        Options.Opts s = Wont.sort(c, "after", o); Keep.shown(c, "after"); for (int i = 0; i < s.size(); i++) { final Runnable r = s.does.get(i); s.does.set(i, new Runnable() { public void run() { Keep.used(c, "after"); r.run(); } }); }
        HomeData.Item e = new HomeData.Item();
        e.kind = HomeData.SCRIPT; e.as = HomeSeen.key(was); e.script = "after"; e.at = was.end; e.end = was.end + FOR; e.col = Metro.ACCENT;
        e.title = s.word.get(0).substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.word.get(0).substring(1); e.sub = "now that " + was.title + " is over"; e.side = "then"; e.own = s;
        e.clear = new Runnable() { public void run() { gone.add(HomeSeen.key(was)); Keep.away(c, "after"); } };
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(L); int i = 0;
        while (i < R.size() && (R.get(i).allDay || R.get(i).at <= e.at)) i++;
        R.add(i, e);
        return R;
    }
}

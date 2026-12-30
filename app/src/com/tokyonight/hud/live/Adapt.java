package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The launcher follows what you do, where you are and what is planned. Three things move, and each can say why:
 *
 *   the view    of the home and the lock: focus or a busy event first, then trouble with the phone, then a plan with a place to go to in
 *               the next hour and a quarter (WORLD: the way there), then the view you usually pick yourself at this place and time of day
 *               (four picks or more, six in ten of them), then WORLD while you are out, else NOW
 *   the rows    of a view: those you open here and at this time come up (HomeViews.rank)
 *   the words   under the home that you have not set yourself: the messages' and the mail's place go to what you open most in this
 *               context, once a dozen launches in it are known; the feeds never get one. One you choose stays
 *
 *   a trial   now and then one row you don't open here stands third for two hours, and comes back only if you use it (tried)
 *
 * Forecast adds what it learnt: rows wanted before you leave, WORLD when you usually leave within half an hour, and the likely apps.
 *
 * Nothing moves under the finger: a view you pick holds for half an hour and is learnt from, a touch holds everything for a minute, and
 * the words change only while the home is not in front. Places are Places' and Trust's, the context is Morph's. Pref homeAuto. Ask "why
 * this view", or "forget what the launcher learnt". decide is pure (AdaptTest).
 */
final class Adapt {
    private Adapt() { }
    static final int SOON = 75, PICKS = 4; private static final float SHARE = 0.6f;

    static final class Now { boolean focus, trouble, out, leaving; String busy, plan, place; int planMin = -1; float[] picks = new float[4]; }
    static final class Pick { int view; String why; Pick(int view, String why) { this.view = view; this.why = why; } }

    // ---------------------------------------------------------------- pure

    static Pick decide(Now n) {
        if (n.focus) return new Pick(HomeViews.FOCUS, "you are focusing");
        if (n.busy != null) return new Pick(HomeViews.FOCUS, n.busy + " is on");
        if (n.trouble) return new Pick(HomeViews.OPS, "something on the phone needs a look");
        if (n.plan != null && n.planMin >= 0 && n.planMin <= SOON) return new Pick(HomeViews.WORLD, n.plan + (n.planMin == 0 ? " begins now" : " in " + Depart.span(n.planMin)) + ", and it is elsewhere");
        int best = learnt(n.picks);
        if (best >= 0) return new Pick(best, "you usually pick " + HomeViews.NAMES[best].toLowerCase(Locale.ROOT) + (n.place != null ? " at " + n.place : n.out ? " when you are out," : "") + " around this time");
        if (n.out) return new Pick(HomeViews.WORLD, "you are out");
        if (n.leaving) return new Pick(HomeViews.WORLD, "you usually leave within half an hour from now");
        return new Pick(HomeViews.NOW, "nothing else asks for the screen");
    }

    /** the view picked by hand often enough and mostly, or -1 */
    static int learnt(float[] picks) {
        float all = 0; int best = 0;
        for (int i = 0; i < picks.length; i++) { all += picks[i]; if (picks[i] > picks[best]) best = i; }
        return picks[best] >= PICKS - 0.5f && picks[best] >= SHARE * all ? best : -1;
    }

    static boolean asked(String line) { return line.trim().toLowerCase(Locale.ROOT).matches("why (?:this|that) (?:view|home|screen)\\??|why (?:is|does) (?:the |my )?(?:home|launcher) (?:like this|showing this|look like this)\\??|what has the launcher learnt\\??|forget what the launcher learnt"); }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("homeAuto", true); }

    /** the place, the part of the day and the sort of day, without the headphones */
    private static String key(Context c) { return "V" + Morph.ctx(c, HudBus.data)[1]; }

    static Now read(Context c, HudRenderer.Data d) {
        Now n = new Now(); long now = System.currentTimeMillis(); android.location.Location f = Places.fix; boolean fresh = f != null && now - f.getTime() < 30 * 60000L;
        n.focus = Moments.focusing(c) || FocusTimer.running(c);
        n.busy = Moments.busyNow(c) == null ? null : "an event";
        n.trouble = Condition.of(c, d).level <= 2;
        n.place = Places.nowAt != null ? Places.nowAt : fresh ? Places.at(c, f) : null;
        n.out = fresh && n.place == null;
        n.leaving = Forecast.leaving();
        HomeData.Item e = next(c, now);
        if (e != null) { n.plan = e.title; n.planMin = (int) ((e.at - now + 59999L) / 60000L); }
        Morph.load(Prefs.of(c));
        String k = key(c);
        for (int i = 0; i < 4; i++) n.picks[i] = Morph.count(k, "v" + i);
        return n;
    }

    /** the next timed event today with a place you are not at; an address the phone can't place counts as elsewhere */
    static HomeData.Item next(Context c, long now) {
        for (HomeData.Item e : HomeData.events(c)) {
            if (e.allDay || e.at < now || !EventSheet.isPhysicalLoc(e.loc) || !Moments.placeLike(e.loc)) continue;
            double[] p = Moments.geocode(c, e.loc); android.location.Location f = Places.fix;
            if (p != null && f != null && Places.metres(p[0], p[1], f.getLatitude(), f.getLongitude()) < 250) continue;
            return e;
        }
        return null;
    }

    static int view(Context c, HudRenderer.Data d) { return decide(read(c, d)).view; }

    /** a view picked with a finger: counted for this place and time */
    static void picked(Context c, int view) {
        android.content.SharedPreferences p = Prefs.of(c);
        Morph.load(p);
        synchronized (Morph.class) { Morph.bump(key(c), "v" + view, Morph.today()); }
        Morph.save(p);
    }

    /** a row opened: counted for the place and time it was opened in */
    static void opened(Context c, String row) {
        android.content.SharedPreferences p = Prefs.of(c);
        Forecast.row(c, row);
        Morph.load(p);
        String[] x = Morph.ctx(c, HudBus.data);
        synchronized (Morph.class) { for (int i = 1; i < 3; i++) Morph.bump("T" + x[i], row, Morph.today()); }
        Morph.save(p);
    }

    /** 0 to 1: how much a row is opened here and now, of all rows opened here and now */
    static float row(Context c, String[] ctx, String row) {
        if (!on(c)) return 0;
        Morph.load(Prefs.of(c));
        float s = 0;
        for (int i = 1; i < 3; i++) { float all = Morph.total("T" + ctx[i]); if (all >= 3) s = Math.max(s, Morph.count("T" + ctx[i], row) / all); }
        return Math.min(1, s * 2);
    }

    // ---- the words under the home
    private static final String[] word = new String[3];

    /** the app for a place under the home nobody chose, or null: the usual one then */
    static String word(Context c, int slot) { return on(c) && slot > 0 ? word[slot] : null; }

    /** works out the words again; only while the home is not in front, so none moves under the finger */
    static void words(HudLauncher l, MetroStart ms) {
        java.util.Arrays.fill(word, null);
        if (!on(l)) return;
        Morph.load(Prefs.of(l));
        Morph.totals.clear();
        String[] x = Morph.ctx(l, HudBus.data);
        if (Morph.total(x[1]) < 12) return;                                     // too little is known of this place and time
        ArrayList<String> keys = new ArrayList<String>(), taken = new ArrayList<String>();
        for (int i = 0; i < 3; i++) if (i == 0 || Prefs.of(l).contains(MetroStart.TRAY[i])) taken.add(ms.tray(i));
        for (HudLauncher.App a : l.apps) { String p = a.cn.getPackageName(); if (!l.hidden(a) && !p.startsWith("com.tokyonight.hud") && !AppCap.isDefaultDoomscroll(p) && !taken.contains(a.key)) keys.add(a.key); }
        ArrayList<String> best = Learn.predict(l, keys, 2);
        for (int i = 1; i < 3; i++) {                                           // one that stays among the two keeps its place
            String usual = ms.defaultTray(i);
            if (!Prefs.of(l).contains(MetroStart.TRAY[i]) && best.remove(usual)) word[i] = usual;
        }
        for (int i = 1; i < 3; i++) if (!Prefs.of(l).contains(MetroStart.TRAY[i]) && word[i] == null && !best.isEmpty()) word[i] = best.remove(0);
    }

    /** each minute: the view follows also while the screen is off or the lock shows, so it is right at the next look */
    static void tick(final Context c) {
        final MetroStart ms = MetroStart.self;
        if (ms == null || !on(c)) return;
        ms.view.post(new Runnable() { public void run() {
            if (ms.l.hasWindowFocus()) { if (ms.homeView != null) ms.homeView.refresh(false); return; }      // in front it looks after itself (MetroStart.hud)
            ms.autoView(HudBus.data);
            words(ms.l, ms);
            ms.fillTray();
        } });
    }

    static void run(final Context c, String line, Extra.Out o) {
        android.content.SharedPreferences p = Prefs.of(c);
        if (line.trim().toLowerCase(Locale.ROOT).startsWith("forget")) {
            Morph.load(p);
            synchronized (Morph.class) { for (java.util.Iterator<String> i = Morph.use.keySet().iterator(); i.hasNext(); ) { String k = i.next(); if (k.startsWith("V") || k.startsWith("T") || k.startsWith("X") || k.startsWith("N") || k.startsWith("B") || k.startsWith("K") || k.startsWith("U")) i.remove(); } Morph.totals.clear(); }
            Morph.save(p);
            Forecast.forget(c);
            android.content.SharedPreferences.Editor e = p.edit().remove("rsLog"); for (String k : p.getAll().keySet()) if (k.startsWith("lnZ_")) e.remove(k); e.apply();
            Thumb.forget(); Found.forget(); Pace.forget(); Pops.forget(); Hold.forget(); Notch.forget(); Order.forget(); Purse.forget(); Stale.forget();
            o.text("Forgotten: the views, rows, switches and searches you pick, by place and time, what the forecast knew, and the measures of your fingers, steps and departures. The apps you open are still known to the app list.");
            return;
        }
        final Now n = read(c, HudBus.data); Pick k = decide(n); int shown = HomeViews.of(c); MetroStart ms = MetroStart.self;
        StringBuilder b = new StringBuilder();
        if (!on(c)) b.append("The launcher doesn't follow you: \"Views follow the situation\" is off in the settings.\n");
        b.append("Shown: ").append(HomeViews.NAMES[shown].toLowerCase(Locale.ROOT)).append(". It would choose ").append(HomeViews.NAMES[k.view].toLowerCase(Locale.ROOT)).append(": ").append(k.why).append('.');
        if (shown != k.view && ms != null && System.currentTimeMillis() - ms.viewManualAt < 30 * 60000L) b.append(" You picked this one; it holds for half an hour.");
        b.append("\nPlace: ").append(n.place == null ? n.out ? "out" : "not known" : n.place).append('.');
        if (n.plan != null) b.append("\nNext with a place: ").append(n.plan).append(" in ").append(Depart.span(n.planMin)).append('.');
        float all = 0; for (float v : n.picks) all += v;
        b.append("\nPicked by hand here around this time: ").append(Math.round(all)).append(all < PICKS ? ", four are needed to learn from." : ".");
        String ph = Forecast.phase();
        if (ph != null) b.append('\n').append(ph);
        o.text(b.toString());
    }

    // ---------------------------------------------------------------- not like this

    /** where a correction holds: the place and the phase of the day, or its part while the phase is not known */
    private static String spot(Context c) { String p = Forecast.phaseName(); return "N" + (p == null ? Morph.ctx(c, HudBus.data)[2] : p.replace('|', ' ')); }

    /** pushed away here (by 1), or that taken back (-1) */
    static void unlike(Context c, String what, int by) {
        android.content.SharedPreferences p = Prefs.of(c); String k = spot(c);
        Morph.load(p);
        synchronized (Morph.class) { if (by > 0) Morph.bump(k, what, Morph.today()); else Morph.use.put(k + "|" + what, new float[]{Math.max(0, Morph.count(k, what) - 1), Morph.today()}); }
        Morph.save(p);
    }

    /** pushed away here, and not long ago */
    static boolean unliked(Context c, String what) { Morph.load(Prefs.of(c)); return Morph.count(spot(c), what) >= 0.5f; }

    // ---------------------------------------------------------------- one row tried

    private static long triedAt = -1; private static String tried;

    /** a row to try near the top for two hours: one you don't open here, drawn by how it did when it was tried before (Thompson). Null: none is worth it */
    static synchronized String tried(Context c, String[] ctx, ArrayList<String> rows) {
        long now = System.currentTimeMillis() / (2 * 3600000L);
        if (!on(c)) return null;
        if (now == triedAt) return tried;
        android.content.SharedPreferences p = Prefs.of(c);
        Morph.load(p);
        java.util.Random r = new java.util.Random(now * 7919); String at = ctx[2]; double best = 0.45;
        triedAt = now;
        tried = null;
        for (String k : rows) {
            if (row(c, ctx, k) >= 0.2f || unliked(c, k)) continue;                               // stands on its own feet
            float yes = Morph.count("T" + at, k), shown = Morph.count("X" + at, k); double v = Chance.beta(1 + yes, 4 + Math.max(0, shown - yes), r);
            if (v > best) { best = v; tried = k; }
        }
        if (tried == null) return null;
        synchronized (Morph.class) { Morph.bump("X" + at, tried, Morph.today()); }
        Morph.save(p);
        return tried;
    }

    /** one chosen as the row to try, or null: for "why it is here" */
    static synchronized boolean trying(String row) { return row.equals(tried); }
}

package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * One question a day, and only when its answer settles much (pref hmAsk). In the morning about today, from six in the evening about tomorrow:
 * among the hours where the plays go two ways, the one whose answer says most about all the other hours (mutual information, added up).
 * The row has the two answers; the one tapped is counted on (Forecast.choose). Swiped to the left it is not asked again that day, and after
 * three days without an answer it is silent for a week. question is pure (OneAskTest).
 */
final class OneAsk {
    private OneAsk() { }
    private static final long M = 60000L, H = 3600000L; static final double WORTH = 2;

    static final class Q { long at; String a, b; double worth; }

    /** how much knowing where you are at one time says about another, in bits */
    static double tells(Ahead.Plays p, int q, int r) {
        HashMap<String, Integer> x = new HashMap<String, Integer>(), y = new HashMap<String, Integer>(), xy = new HashMap<String, Integer>(); double n = 0, s = 0;
        for (String[] w : p.at) {
            if (q >= w.length || r >= w.length || w[q] == null || w[r] == null) continue;
            n++;
            add(x, w[q]); add(y, w[r]); add(xy, w[q] + "\t" + w[r]);
        }
        for (String k : xy.keySet()) { int t = k.indexOf('\t'); double j = xy.get(k); s += j / n * Math.log(j * n / (x.get(k.substring(0, t)) * (double) y.get(k.substring(t + 1)))) / Math.log(2); }
        return s;
    }
    private static void add(HashMap<String, Integer> m, String k) { Integer v = m.get(k); m.put(k, v == null ? 1 : v + 1); }

    /** the question worth asking about the hours from a to b, or null. until: the end of that day */
    static Q question(Ahead.Plays p, long a, long b, long until) {
        Q best = null;
        for (long t = Math.max(a, p.now + H); t <= b; t += H) {
            ArrayList<Object[]> w = p.where(t);
            if (w.size() < 2 || (Double) w.get(1)[1] < 0.25 || (Double) w.get(0)[1] + (Double) w.get(1)[1] < 0.75) continue;
            double s = 0;
            for (long u = Math.max(a, p.now); u < until; u += H) s += tells(p, (int) ((t - p.now) / (15 * M)), (int) ((u - p.now) / (15 * M)));
            if (s < WORTH || best != null && s <= best.worth + 0.05) continue;
            best = new Q();
            best.at = t; best.worth = s; best.a = (String) w.get(0)[0]; best.b = (String) w.get(1)[0];
        }
        return best;
    }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmAsk", true) && Ghosts.on(c); }
    /** the part of the day it is asked in: 1 the morning, 2 the evening */
    static int part(int minute) { return minute >= 300 && minute < 720 ? 1 : minute >= 1080 ? 2 : 0; }
    /** nothing has been asked today, and none of the last three was passed over within the week */
    static boolean free(Context c, long now) { return Prefs.of(c).getLong("oqDone", 0) != Spend.dayStart(now) && now >= Prefs.of(c).getLong("oqRest", 0); }

    static volatile Q now;
    /** from Forecast.refresh: tomorrow may be null */
    static void read(Context c, Ahead.Plays today, Ahead.Plays tomorrow) {
        long t = System.currentTimeMillis(), d = Spend.dayStart(t), e = Spend.dayStart(d + 26 * H); int part = part(Usual.minute(t));
        if (!on(c) || !free(c, t) || part == 0) { now = null; return; }
        Q was = now;
        if (was != null && was.at > t + H / 2 && (was.at >= e) == (part == 2)) return;                                 // it doesn't change its mind while you read it
        now = part == 1 ? today == null ? null : question(today, t, d + 18 * H, e) : tomorrow == null ? null : question(tomorrow, e + 8 * H, e + 20 * H, e + 24 * H);
    }
    private static void done(Context c, boolean answered) {
        long t = System.currentTimeMillis(); int n = answered ? 0 : Prefs.of(c).getInt("oqNo", 0) + 1;
        Prefs.of(c).edit().putLong("oqDone", Spend.dayStart(t)).putInt("oqNo", n >= 3 ? 0 : n).putLong("oqRest", n >= 3 ? t + 7 * 24 * H : 0).apply();
        now = null;
    }
    static String word(String place) { return place.equals("work") ? "work" : place; }

    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); final Q q = now; long t = System.currentTimeMillis();
        if (q == null || !on(c) || !free(c, t) || Keep.out(c, "ask")) return R;
        Keep.shown(c, "ask");
        HomeData.Item e = new HomeData.Item(); boolean tomorrow = q.at >= HomeData.dayAt(1);
        e.kind = HomeData.SCRIPT; e.script = "one question"; e.at = t; e.end = HomeData.dayAt(1); e.col = Metro.ACCENT; e.side = "a question"; e.when = "";
        e.title = word(q.a) + " or " + word(q.b) + (tomorrow ? " tomorrow?" : "?");
        e.title = e.title.substring(0, 1).toUpperCase(Locale.ROOT) + e.title.substring(1);
        e.sub = "at " + Day.hm(q.at) + "; the guesses follow";
        e.own = new Options.Opts();
        for (final String p : new String[]{q.a, q.b}) e.own.add(word(p), new Runnable() { public void run() {
            done(c, true);
            Keep.used(c, "ask");
            Forecast.choose(p, q.at);
            Prefs.of(c).edit().putString("fcChoice", q.at + "|" + p).apply();
            if (ms != null && ms.homeView != null) ms.homeView.refresh(true);
        } });
        e.clear = new Runnable() { public void run() { done(c, false); Keep.away(c, "ask"); } };
        e.own.add("not today", e.clear);
        R.add(e);
        return R;
    }
}

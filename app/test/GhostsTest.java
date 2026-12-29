package com.tokyonight.hud.live;

import java.util.*;

/** The guesses on the thread, from made-up plays. */
public class GhostsTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static long at(int min) { return AheadTest.at(28, min); }
    /** plays that leave work about five; so many of them are home from six, the others out until midnight */
    static Ahead.Plays plays(int homes) {
        Ahead.Plays p = new Ahead.Plays(); p.now = at(900); p.leave = new long[100]; p.to = new String[100]; p.home = new long[100]; Random r = new Random(1);
        for (int k = 0; k < 100; k++) {
            int go = 1000 + r.nextInt(15); p.leave[k] = at(go); p.to[k] = "out"; p.home[k] = k < homes ? at(go + 30) : Long.MAX_VALUE; String[] w = new String[37];
            for (int q = 0; q < 37; q++) { int m = 900 + q * 15; w[q] = m < go ? "work" : m < go + 30 || k >= homes ? "out" : "home"; }
            p.at.add(w);
        }
        return p;
    }
    static String say(List<Ghosts.Guess> G) { StringBuilder b = new StringBuilder(); for (Ghosts.Guess g : G) b.append(g.what).append(' ').append((g.at - at(0)) / 3600000).append(' ').append(Math.round(g.share * 100)).append("; "); return b.toString(); }
    public static void main(String[] a) {
        is("a habit", say(Ghosts.path(plays(97), "work")), "leave work 16 100; home 17 97; ");
        is("which goes one way", Ghosts.fork(plays(97), at(1200), at(1440)) == null, true);
        Ghosts.Guess[] f = Ghosts.fork(plays(60), at(1200), at(1440));
        is("an evening that splits", say(Arrays.asList(f)), "home 20 60; out 20 40; ");
        is("too late for that", Ghosts.fork(plays(60), at(1200), at(1230)) == null, true);
        Ahead.Plays k = plays(60).keep("out", at(1200));
        is("counted on", k.leave.length + " " + (Ghosts.fork(k, at(1200), at(1440)) == null) + " " + say(Ghosts.path(k, "work")), "40 true leave work, then out 16 100; ");
        is("a place in no play", plays(60).keep("moon", at(1200)).leave.length, 100);
        float s = 0, m = 0; for (float v : plays(60).glow()) { s += v; m = Math.max(m, v); }
        is("the glow is narrow", Math.round(s * 100) + " " + (m > 0.4), "100 true");
        HomeData.Item e = new HomeData.Item(); e.kind = HomeData.EVENT; e.at = at(1205); ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); L.add(e);
        is("not beside an event", Ghosts.taken(L, f[0]), true);
        e.kind = HomeData.LEAVE; e.at = at(1000); is("the time to leave is known", Ghosts.taken(L, Ghosts.path(plays(97), "work").get(0)), true);
        System.out.println(fails == 0 ? "GhostsTest ok" : "GhostsTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

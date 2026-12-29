package com.tokyonight.hud.live;

import java.util.*;

/** The question that settles most. */
public class OneAskTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    static Ahead.Plays plays(int split) { Ahead.Plays p = new Ahead.Plays(); p.now = at(28, 360); for (int i = 0; i < 100; i++) { String[] w = new String[72]; for (int q = 0; q < 72; q++) w[q] = q < 10 || q > 48 ? "home" : i < split ? "work" : "home"; p.at.add(w); } return p; }
    public static void main(String[] a) {
        OneAsk.Q q = OneAsk.question(plays(55), at(28, 360), at(28, 1080), at(29, 0));
        is("work or home", q == null ? null : q.a + " " + q.b + " " + (q.worth > 6), "work home true");
        is("asked about a time it differs", q.at >= at(28, 510) && q.at < at(28, 1090), true);
        is("nearly sure: no question", OneAsk.question(plays(85), at(28, 360), at(28, 1080), at(29, 0)), null);
        is("it settles little", OneAsk.question(plays(50), at(28, 1000), at(28, 1080), at(28, 1060)), null);
        is("one bit", Math.round(OneAsk.tells(plays(50), 20, 30) * 100) + " " + Math.round(OneAsk.tells(plays(50), 20, 60) * 100), "100 0");
        is("when", OneAsk.part(420) + " " + OneAsk.part(800) + " " + OneAsk.part(1140), "1 0 2");
        System.out.println(fails == 0 ? "OneAskTest ok" : "OneAskTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

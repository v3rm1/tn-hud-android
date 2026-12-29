package com.tokyonight.hud.live;

import java.util.*;

/** Which life a day belongs to, from made-up weeks. */
public class LivesTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    static double[] now(int... k) { double[][] r = Lives.of(k); return r[r.length - 1]; }
    static int[] weeks(int n, int... then) { int[] r = new int[7 * n + then.length]; for (int i = 0; i < 7 * n; i++) r[i] = i % 7 < 5 ? Lives.WORK : Lives.FREE; System.arraycopy(then, 0, r, 7 * n, then.length); return r; }
    public static void main(String[] a) {
        is("weeks at work", Lives.best(now(weeks(4))), Lives.ORDINARY);
        is("one day at home changes nothing", Lives.best(now(weeks(4, Lives.HOME))), Lives.ORDINARY);
        is("two or three do", Lives.best(now(weeks(4, Lives.HOME, Lives.HOME, Lives.HOME))), Lives.OFFICE);
        is("one night away is no trip yet", now(weeks(4, Lives.AWAY))[Lives.TRIP] < 0.7, true);
        is("two are one", Lives.best(now(weeks(4, Lives.AWAY, Lives.AWAY))), Lives.TRIP);
        is("the calendar says holiday", Lives.best(now(weeks(4, Lives.HOLIDAY))) + " " + Lives.best(now(weeks(4, Lives.ELSE, Lives.ELSE, Lives.ELSE))), "2 2");
        is("back at work after the trip", Lives.best(now(weeks(4, Lives.AWAY, Lives.AWAY, Lives.AWAY, Lives.WORK, Lives.WORK))), Lives.ORDINARY);
        int[] mix = new int[35]; for (int i = 0; i < 35; i++) mix[i] = i % 7 > 4 ? Lives.FREE : i % 7 == 1 || i % 7 == 3 ? Lives.HOME : Lives.WORK;
        is("two days at home each week are ordinary", Lives.best(now(mix)), Lives.ORDINARY);
        double[] w = Lives.weights(Lives.of(weeks(4, Lives.AWAY, Lives.AWAY, Lives.AWAY, Lives.WORK, Lives.WORK, Lives.WORK)));
        is("the trip hardly counts at home: " + w[29], w[29] < 0.25 && w[3] > 0.9 && w[w.length - 1] > 0.8, true);
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26));
        is("a day at work, a Saturday, no record", Lives.kind(C, at(1, 0), at(20, 0)) + " " + Lives.kind(C, at(5, 0), at(20, 0)) + " " + Lives.kind(C, at(60, 0), at(61, 0)), "0 4 -1");
        ArrayList<Ahead.Stay> H = new ArrayList<Ahead.Stay>(); H.add(new Ahead.Stay("home", at(0, -300), at(0, 1300))); H.add(new Ahead.Stay("hotel", at(0, 1400), at(2, 600)));
        is("at home, and the night away", Lives.kind(H, at(0, 0), at(3, 0)) + " " + Lives.kind(H, at(1, 0), at(3, 0)) + " " + Lives.kind(H, at(0, 0), at(0, 600)), "1 3 -1");
        is("the words", Lives.off("Urlaub") + " " + Lives.off("Summer vacation") + " " + Lives.off("Mia's birthday") + " " + Lives.off("bank holiday"), "true true false false");
        is("nothing", Lives.of(new int[0]).length + Lives.weights(new double[0][]).length, 0);
        System.out.println(fails == 0 ? "LivesTest ok" : "LivesTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

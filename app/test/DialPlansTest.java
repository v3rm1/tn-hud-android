package com.tokyonight.hud.live;

import java.util.ArrayList;

/** DialPlans: where the leave marker catches, and how many beads a pull brings */
public class DialPlansTest {
    static int fail;
    static final long M = 60000L, NOW = 1000000L * 3600000L;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static String at(ArrayList<long[]> L) { StringBuilder b = new StringBuilder(); for (long[] s : L) b.append((s[0] - NOW) / M).append(':').append(s[1]).append(' '); return b.toString().trim(); }
    public static void main(String[] a) {
        float[] S = {26, 56};
        is("free between stops", DialPlans.hold(40, S)[0] + " " + DialPlans.hold(40, S)[1], "40.0 -1.0");
        is("caught, and yielding a little", Math.round(DialPlans.hold(30, S)[0] * 100) + " " + DialPlans.hold(30, S)[1], "2664 0.0");
        is("on it", DialPlans.hold(56, S)[0] + " " + DialPlans.hold(56, S)[1], "56.0 1.0");
        is("then it lets go", DialPlans.hold(32.1f, S)[1], -1.0f);
        is("between two close ones, the nearer", DialPlans.hold(33, new float[]{30, 35})[1], 1.0f);
        is("a snap forward of five degrees", DialPlans.hold(32.1f, S)[0] - DialPlans.hold(31.9f, S)[0] > 5, true);

        Depart.In in = new Depart.In(); in.walk = 5; in.sure = Sure.FORECAST; in.travel = 20;
        in.depAt = new long[]{NOW + 6 * M, NOW + 20 * M, NOW + 27 * M, NOW + 50 * M, NOW + 500 * M}; in.depArr = in.depAt; in.depLine = new String[]{"5", "4", "1", "5", "5"};
        in.evAt = new long[]{NOW + 90 * M}; in.evTitle = new String[]{"x"};
        is("departures less the walk; not one already going, too close or past the ring", at(DialPlans.stops(in, NOW)), "15:1 45:3");
        in.depAt = new long[0];
        is("none known: the last minute for an event", at(DialPlans.stops(in, NOW)), "70:-1");
        in.sure = Sure.GUESS;
        is("nor when the way is a guess", at(DialPlans.stops(in, NOW)), "");

        is("beads", DialPlans.beads(10, 4) + " " + DialPlans.beads(24, 4) + " " + DialPlans.beads(35, 4) + " " + DialPlans.beads(66, 4) + " " + DialPlans.beads(66, 2), "0 1 2 4 2");
        System.out.println(fail == 0 ? "DialPlansTest ok" : "DialPlansTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

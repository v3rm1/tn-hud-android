package com.tokyonight.hud.live;

import java.util.*;

/** What is different today. */
public class DiffersTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    public static void main(String[] a) {
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26));
        is("still at work at six", Differs.gone(C, "work", AheadTest.at(28, 510), AheadTest.at(28, 1080)), "usually gone by now");
        is("at four it is not", Differs.gone(C, "work", AheadTest.at(28, 510), AheadTest.at(28, 960)), null);
        is("nor at a place seldom seen", Differs.gone(C, "gym", AheadTest.at(28, 510), AheadTest.at(28, 1080)), null);
        ArrayList<Long> O = new ArrayList<Long>(), Q = new ArrayList<Long>();
        for (int d = 0; d < 28; d++) /* the first day may be half a day: left out */ for (int k = 0; k < 30 + d % 5; k++) O.add(AheadTest.at(d, 420 + k * 20));
        Q.addAll(O); for (int k = 0; k < 6; k++) Q.add(AheadTest.at(28, 430 + k * 60));
        is("quiet", Differs.pace(Q, AheadTest.at(28, 900)), "quietest Monday in 3 weeks");
        Q = new ArrayList<Long>(O); for (int k = 0; k < 60; k++) Q.add(AheadTest.at(28, 430 + k * 7));
        is("busy", Differs.pace(Q, AheadTest.at(28, 900)), "busiest Monday in 3 weeks");
        Q = new ArrayList<Long>(O); for (int k = 0; k < 24; k++) Q.add(AheadTest.at(28, 420 + k * 20));
        is("as ever", Differs.pace(Q, AheadTest.at(28, 900)), null);
        is("too early", Differs.pace(O, AheadTest.at(28, 540)), null);
        is("too little known", Differs.pace(Q.subList(Q.size() - 200, Q.size()), AheadTest.at(28, 900)), null);
        System.out.println(fails == 0 ? "DiffersTest ok" : "DiffersTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

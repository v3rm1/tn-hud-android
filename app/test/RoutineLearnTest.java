package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;

public class RoutineLearnTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        String st = "", recent = "";
        long t0 = 1000000000L;
        for (int d = 0; d < 3; d++) {
            long t = t0 + d * 86400000L;
            recent = RoutineLearn.event(recent, "plugged", t);
            st = RoutineLearn.did(st, recent, "winddown", t + 120000, d);
            st = RoutineLearn.did(st, recent, "winddown", t + 180000, d);        // twice on one day is one day
        }
        ArrayList<RoutineLearn.Pair> p = RoutineLearn.propose(st, new ArrayList<String>(), "");
        is("three days make a proposal", p.size(), 1);
        is("pair", p.isEmpty() ? "" : p.get(0).event + ">" + p.get(0).action + " " + p.get(0).days, "plugged>winddown 3");
        is("not after two days", RoutineLearn.propose(st.replace("\t3\t", "\t2\t"), new ArrayList<String>(), "").size(), 0);
        is("already a rule", RoutineLearn.propose(st, Arrays.asList("plugged\twinddown"), "").size(), 0);
        is("dismissed", RoutineLearn.propose(st, new ArrayList<String>(), "plugged\twinddown\n").size(), 0);
        String late = RoutineLearn.did("", RoutineLearn.event("", "plugged", t0), "x", t0 + 11 * 60000L, 1);
        is("eleven minutes later is not related", late, "");
        String r = RoutineLearn.event(RoutineLearn.event("", "plugged", t0), "bt:Buds", t0 + 1000);
        String both = RoutineLearn.did("", r, "radio", t0 + 5000, 1);
        is("both recent events are paired", both.split("\n").length, 2);
        is("words", RoutineLearn.words("bt:Galaxy Buds"), "Galaxy Buds connects");
        is("words arrive", RoutineLearn.words("arrive:home"), "you arrive at home");
        String many = ""; for (int i = 0; i < 60; i++) many = RoutineLearn.did(many, "e" + i + "\t" + t0 + "\n", "act", t0 + 1, 1);
        is("pairs are capped", many.split("\n").length, RoutineLearn.MAX_PAIRS);
        System.out.println(fail == 0 ? "RoutineLearnTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

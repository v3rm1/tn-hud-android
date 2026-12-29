package com.tokyonight.hud.live;

import java.util.*;

/** A difference has to be one. */
public class TasteTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static List<double[]> days(int n, double by, long seed) { Random r = new Random(seed); List<double[]> L = new ArrayList<double[]>(); for (int i = 0; i < n; i++) { int v = r.nextInt(2); L.add(new double[]{v, 1.4 + 0.15 * r.nextGaussian() + (v == 1 ? by : 0)}); } return L; }
    public static void main(String[] a) {
        is("the first is better", Taste.verdict(days(40, 0.3, 1), new Random(1)), 0);
        is("the second is", Taste.verdict(days(40, -0.3, 1), new Random(1)), 1);
        is("too few days", Taste.verdict(days(12, 0.5, 1), new Random(1)), -1);
        is("given up", Taste.verdict(days(42, 0, 5), new Random(1)), 2);
        int fooled = 0; for (int s = 0; s < 60; s++) { int v = Taste.verdict(days(30, 0, 100 + s), new Random(1)); if (v == 0 || v == 1) fooled++; }
        is("chance seldom wins: " + fooled + " of 60", fooled <= 9, true);
        is("a slip costs", Taste.cost(2, true) > Taste.cost(2, false) && Taste.cost(600, false) == Taste.cost(60, false), true);
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 6; i++) b.append("1|0|1.0\n"); b.append("2|1|3.0\n"); is("a day with one visit is left out", Taste.days(b.toString()).size(), 1);
        is("asked", Taste.asked("taste") + " " + Taste.asked("Forget my taste.") + " " + Taste.asked("taste of cherry"), "true true false");
        System.out.println(fails == 0 ? "TasteTest ok" : "TasteTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

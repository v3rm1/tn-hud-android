package com.tokyonight.hud.live;

import java.util.*;

/** The small mathematics behind Forecast. */
public class ChanceTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    public static void main(String[] a) {
        Chance.Table t = new Chance.Table();
        for (int i = 0; i < 20; i++) { t.learn(new String[]{"*", "a"}, 0, 1); t.learn(new String[]{"*", "b"}, 1, 1); }
        double[] p = t.p(new String[]{"*", "a"}, 3), q = t.p(new String[]{"*", "new"}, 3);
        is("the narrow context decides", p[0] > 0.9, true);
        is("an unknown one leans on the broad", Math.abs(q[0] - q[1]) < 1e-9 && q[2] < 0.1, true);
        is("adds up", Math.round((p[0] + p[1] + p[2]) * 1e6), 1000000);
        double[] w = {0.5, 0.5}; for (int i = 0; i < 20; i++) w = Chance.reweigh(w, new double[]{0.1, 0.4});
        is("the better one leads, the other is not lost", w[0] > 0.005 && w[0] < 0.05, true);
        for (int i = 0; i < 8; i++) w = Chance.reweigh(w, new double[]{0.4, 0.1});
        is("and may come back", w[0] > 0.9, true);
        ArrayList<double[]> L = new ArrayList<double[]>(), N = new ArrayList<double[]>(); ArrayList<Integer> D = new ArrayList<Integer>(); Random r = new Random(3);
        for (int i = 0; i < 300; i++) { double x = r.nextGaussian(); L.add(new double[]{2 + x * 0.5, 1.7}); N.add(new double[]{2 + (i / 30 % 2 == 0 ? 1 : -1) * 0.5, 2}); D.add(i / 30); }
        is("surely better", Chance.better(L, D, 1000, new Random(1)) > 0.95, true);
        is("not sure of a tie", Chance.better(N, D, 1000, new Random(1)) < 0.8, true);
        double[][] days = new double[24][3];
        for (int i = 0; i < 24; i++) { days[i][i < 15 ? 0 : 1] = 5 + i % 3; days[i][2] = 3; }
        is("where life changed", Arrays.toString(Chance.periods(days, 1 / 60.0)), "[0, 15]");
        for (int i = 0; i < 24; i++) { days[i][0] = 5 + i % 3; days[i][1] = i % 7 > 4 ? 2 : 1; }
        is("a weekend is no change", Arrays.toString(Chance.periods(days, 1 / 60.0)), "[0]");
        is("alike", Math.round(Chance.alike(new double[]{1, 2}, new double[]{2, 4}) * 100) + " " + Math.round(Chance.alike(new double[]{1, 0}, new double[]{0, 1}) * 100), "100 0");
        is("best places", Arrays.toString(Chance.assign(new double[][]{{5, 4, 0}, {5, 1, 0}, {0, 0, 1}})), "[1, 0, 2]");
        is("by score", Arrays.toString(Chance.order(new double[]{0.2, 0.9, 0.5}, new int[]{-1, -1, -1}, 0.01)), "[1, 2, 0]");
        is("a tie stays", Arrays.toString(Chance.order(new double[]{0.5, 0.5, 0.5}, new int[]{-1, -1, -1}, 0.01)), "[0, 1, 2]");
        is("a little more is not worth the move", Arrays.toString(Chance.order(new double[]{0.50, 0.53}, new int[]{0, 1}, 0.01)), "[0, 1]");
        is("much more is", Arrays.toString(Chance.order(new double[]{0.50, 0.90}, new int[]{0, 1}, 0.01)), "[1, 0]");
        ArrayList<ArrayList<String>> f = new ArrayList<ArrayList<String>>();
        for (String s : new String[]{"dinner 19:00 leave 18:30", "leave 18:30", "rain at 21:00", ""}) f.add(Chance.facts(s));
        is("said already", Arrays.toString(Chance.spread(new double[]{1, 0.8, 0.7, 0.2}, f, 0.5)), "[1.0, 0.4, 0.7, 0.2]");
        double m = 0; for (int i = 0; i < 4000; i++) m += Chance.beta(2, 6, r) / 4000;
        is("a beta's mean", Math.round(m * 100) / 100.0, 0.25);
        System.out.println(fails == 0 ? "ChanceTest ok" : "ChanceTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

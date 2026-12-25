package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;

/** Trial: days dealt in pairs, and what they show */
public class TrialTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static String p(String s) { Object[] o = Trial.parse(s); return o == null ? "none" : o[0] + "|" + Ties.NAME[(Integer) o[1]]; }
    /** 28 days of sleep around 450 min, `effect` more on the days with it */
    static double[] days(double effect, long seed, long noise) { Random r = new Random(noise); double[] v = new double[28]; for (int i = 0; i < 28; i++) v[i] = 450 + 20 * r.nextGaussian() + (Trial.with(i, seed) ? effect : 0); return v; }
    public static void main(String[] a) {
        is("asked", p("Does no phone after 22:00 help me sleep?"), "no phone after 22:00|sleep");
        is("another figure", p("would a morning walk raise my steps"), "a morning walk|steps");
        is("better", p("does tea help me sleep better?"), "tea|sleep");
        is("a question about the world", p("does coffee affect sleep") + " " + p("does rain help my tomatoes"), "none none");
        is("stop and status", Trial.isStop("stop the trial") + " " + Trial.isStatus("how is the experiment going?") + " " + Trial.isStop("stop the timer"), "true true false");

        for (long s = 0; s < 50; s++) for (int i = 0; i < 28; i += 2) if (Trial.with(i, s) == Trial.with(i + 1, s)) is("one of each pair", s + ":" + i, "");
        int first = 0; for (long s = 0; s < 400; s++) if (Trial.with(0, s)) first++;
        is("either may come first (" + first + ")", first > 150 && first < 250, true);

        double[] r = Trial.result(Trial.pairs(days(40, 9, 1), 9, new HashSet<Integer>()));
        is("forty minutes more is found", r[1] > 0 && r[2] > r[0] && r[0] > 20 && r[0] < 60 && r[3] < 0.05, true);
        int wrong = 0; for (int k = 0; k < 40; k++) { r = Trial.result(Trial.pairs(days(0, k, 100 + k), k, new HashSet<Integer>())); if (r[3] < 0.05) wrong++; }
        is("nothing there: seldom found (" + wrong + " of 40)", wrong <= 5, true);

        double[] v = days(0, 9, 1); v[3] = Double.NaN;
        is("a missing day and a broken one cost their pairs", Trial.pairs(v, 9, new HashSet<Integer>(Arrays.asList(10))).size(), 12);
        is("too early", Trial.verdict("x", 1, new ArrayList<double[]>(), false), "0 of 14 pairs so far; a first look comes with 7.");
        String s = Trial.verdict("no phone", 1, Trial.pairs(days(60, 9, 1), 9, new HashSet<Integer>()), true);
        is("the verdict: " + s, s.startsWith("With \u201cno phone\u201d: sleep ") && s.contains(" more on average (14 pairs; 95 % between ") && s.endsWith("That is unlikely to be chance."), true);
        is("amounts", Trial.sided(-12, 0) + ", " + Trial.sided(1500, 2) + ", " + Trial.sided(-95, 3), "12 min earlier, 1,500 steps more, 1 h 35 less");
        System.out.println(fail == 0 ? "TrialTest ok" : "TrialTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

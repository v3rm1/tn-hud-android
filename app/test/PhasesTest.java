package com.tokyonight.hud.live;

import java.util.*;

/** Phases found again in made-up days: asleep 23 to 7, work 9 to 17, the evening. */
public class PhasesTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    public static void main(String[] a) {
        Random r = new Random(5); int days = 14, n = days * 96; int[][] x = new int[n][]; int[] truth = new int[n];
        for (int i = 0; i < n; i++) {
            int q = i % 96, late = (i / 96 * 7) % 5, s = q < 28 + late || q >= 92 ? 0 : q >= 36 + late && q < 68 + late ? 1 : 2;
            truth[i] = s;
            x[i] = new int[]{q / 8, s == 1 ? 1 : r.nextInt(12) == 0 ? -1 : 0, s == 0 ? (r.nextInt(20) == 0 ? 1 : 3) : s == 1 ? (r.nextInt(4) == 0 ? 1 : 0) : r.nextInt(3)};
        }
        int[] sizes = {12, 2, 4}; Phases p = Phases.learn(x, sizes, 3, 4, 1); int[] got = p.split(x); int same = 0; int[][] c = new int[3][3];
        for (int i = 0; i < n; i++) c[got[i]][truth[i]]++;
        for (int[] k : c) same += Math.max(k[0], Math.max(k[1], k[2]));
        is("found again, " + same * 100 / n + " %", same > n * 0.9, true);
        Phases.Now now = new Phases.Now(); int end = 12 * 96 + 60; double[][] f = p.follow(Arrays.copyOf(x, end), now); double s = 0;
        for (double v : f[end - 1]) s += v;
        is("chances add up", Math.round(s * 1e6), 1000000);
        is("at three in the afternoon it is work", c[now.best()][1] > c[now.best()][0] + c[now.best()][2], true);
        is("over at about five: in " + now.half() + " quarters", now.half() >= 4 && now.half() <= 16, true);
        is("ever likelier to be over", now.over[2] <= now.over[8] && now.over[8] <= now.over[40] && now.over[40] > 0.99, true);
        for (int i = 0; i < 30; i++) x[end - 1 - i] = new int[]{-1, -1, -1};
        is("nothing known is no trouble", Double.isNaN(p.follow(Arrays.copyOf(x, end), now)[end - 1][0]), false);
        System.out.println(fails == 0 ? "PhasesTest ok" : "PhasesTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

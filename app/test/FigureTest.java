package com.tokyonight.hud.live;

import java.util.*;

/** The figures under the rows say what they show. */
public class FigureTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    static long at(int d, int m) { return AheadTest.at(d, m); }
    static List<List<long[]>> week(long[][]... d) { List<List<long[]>> L = new ArrayList<List<long[]>>(); for (long[][] x : d) L.add(Arrays.asList(x)); return L; }
    public static void main(String[] a) {
        long[] t = new long[12]; for (int i = 0; i < 12; i++) t[i] = i * H; float[] p = {0, 10, 20, 80, 90, 40, 0, 0, 0, 0, 0, 0};
        is("dry until half past two", Arrays.toString(Figure.turn(t, p, H + 5 * M)), "[" + 150 * M + ", 1]"); is("rain until ten to five", Figure.turn(t, p, 3 * H + M)[1] + " " + (Figure.turn(t, p, 3 * H + M)[0] - 4 * H) / M, "0 48");
        is("no turn, too far off, nothing known", Figure.turn(t, p, 6 * H) + " " + Figure.turn(new long[]{0, 9 * H, 10 * H}, new float[]{0, 0, 90}, 0) + " " + Figure.turn(new long[0], new float[0], 0), "null null null");
        is("between the hours", Figure.at(t, p, 2 * H) + " " + Figure.at(t, p, 2 * H + 30 * M) + " " + Figure.at(t, p, 99 * H), "20.0 50.0 0.0");
        Ahead.Plays y = new Ahead.Plays(); for (int i = 0; i < 4; i++) y.at.add(new String[]{"work", i < 3 ? "home" : "out", i < 3 ? "home" : "gym"}); float[][] s = Figure.shares(y, Arrays.asList("work", "home", "out")); is("shares", s[0][0] + " " + s[1][1] + " " + s[2][1] + " " + s[2][2], "1.0 0.75 0.25 0.0");
        ArrayList<Long> O = new ArrayList<Long>(); for (int d = 0; d < 21; d++) if (d % 7 < 5) for (int k = 0; k < 30 + d % 7; k++) O.add(at(d, 420 + k * 25)); for (int k = 0; k < 10; k++) O.add(at(21, 420 + k * 25)); float[][] b = Figure.band(O, at(21, 1000)); int h = 1000 / 30;
        is("a quiet day lies under the band", b != null && b[0][h] == 10 && b[1][h] >= 22 && b[1][h] <= b[2][h] && b[2][h] <= b[3][h] && b[0][h + 1] == -1, true); is("the band never falls", b[2][47] >= b[2][30], true); is("too few days", Figure.band(O.subList(0, 100), at(3, 1000)), null);
        long[] st = {at(1, 0), at(2, 0), at(3, 0)}; List<List<long[]>> W = week(new long[][]{{at(1, 1140), at(1, 1260)}}, new long[][]{{at(2, 600), at(2, 660)}, {at(2, 600), at(2, 700)}}, new long[][]{{at(3, 1200), at(3, 1230)}}); float[][] g = Figure.hills(W, st);
        is("the second evening is free", Figure.free(W, st), 1); is("hills where the events are", g[1][(630 - 420) / 15] > 0.99 && g[1][60] < 0.01 && g[0][(1200 - 420) / 15] > 0.4 && g[0][4] < 0.01, true); is("all free: the first", Figure.free(week(new long[0][], new long[0][]), new long[]{at(1, 0), at(2, 0)}), 0);
        System.out.println(fails == 0 ? "FigureTest ok" : "FigureTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

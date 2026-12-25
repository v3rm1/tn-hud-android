package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

/** Ties: finds what is there, and little of what isn't */
public class TiesTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final int N = 56;
    static boolean[] we() { boolean[] w = new boolean[N]; for (int i = 0; i < N; i++) w[i] = i % 7 >= 5; return w; }
    static boolean[] next() { boolean[] w = new boolean[N]; Arrays.fill(w, true); w[N - 1] = false; return w; }
    static double[][] noise(long seed) { Random r = new Random(seed); double[][] d = new double[N][Ties.NAME.length]; for (double[] v : d) for (int j = 0; j < v.length; j++) v[j] = r.nextGaussian(); return d; }
    static String all(ArrayList<Ties.Tie> L) { StringBuilder b = new StringBuilder(); for (Ties.Tie t : L) b.append(Ties.NAME[t.x]).append(t.night ? ">" : "=").append(Ties.NAME[t.y]).append(t.rho > 0 ? "+ " : "- "); return b.toString().trim(); }
    public static void main(String[] a) {
        int found = 0; for (int s = 0; s < 20; s++) found += Ties.find(noise(s), we(), next()).size();
        is("twenty times pure noise: hardly anything (" + found + ")", found <= 4, true);

        double[][] d = noise(3); for (int i = 0; i + 1 < N; i++) d[i + 1][Ties.SLEEP] = d[i][2] + 0.6 * d[i + 1][Ties.SLEEP];
        is("steps, then sleep the night after", all(Ties.find(d, we(), next())).contains("steps>sleep+"), true);
        d = noise(4); for (int i = 0; i < N; i++) d[i][3] = -d[i][4] + 0.6 * d[i][3];
        is("daylight against screen time", all(Ties.find(d, we(), next())).contains("screen time=daylight-"), true);
        d = noise(5); for (int i = 0; i < N; i++) if (we()[i]) { d[i][2] += 6; d[i][3] += 6; }
        is("only the weekend: not a link", all(Ties.find(d, we(), next())).contains("steps=screen time"), false);
        d = noise(6); for (int i = 0; i < N / 2; i++) d[i][5] = 3 * d[i][6]; for (int i = N / 2; i < N; i++) d[i][5] = -d[i][6] * 0.3 + d[i][5];
        is("only in the first half: not a link", all(Ties.find(d, we(), next())).contains("focus=music"), false);
        double[][] few = Arrays.copyOf(noise(7), 15);
        is("too few days", Ties.find(few, Arrays.copyOf(we(), 15), Arrays.copyOf(next(), 15)).size(), 0);

        is("ranks with a tie", Arrays.toString(Ties.ranks(new double[]{5, 1, 5, 9})), "[1.5, 0.0, 1.5, 3.0]");
        is("bedtime and sleep belong together", Ties.silly(0, 1) + " " + Ties.silly(2, 9) + " " + Ties.silly(9, 2), "true true false");
        Ties.Tie t = new Ties.Tie(); t.x = 2; t.y = 1; t.night = true; t.days = 43; t.rho = 0.41;
        is("said", Ties.say(t), "With more steps comes longer sleep the night after (43 days, moderate)");
        is("asked", Ties.asked("What moves with what?") + " " + Ties.asked("patterns in my habits") + " " + Ties.asked("what goes with fish"), "true true false");
        System.out.println(fail == 0 ? "TiesTest ok" : "TiesTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

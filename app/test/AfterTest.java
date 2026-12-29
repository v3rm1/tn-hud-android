package com.tokyonight.hud.live;

import java.util.*;

/** What usually follows an event. */
public class AfterTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        ArrayList<Forecast.Open> O = new ArrayList<Forecast.Open>(); ArrayList<String> N = new ArrayList<String>(); ArrayList<long[]> E = new ArrayList<long[]>(); Random r = new Random(3);
        for (int d = 0; d < 10; d++) {
            long s = d * 24 * H + 9 * H; N.add("standup"); E.add(new long[]{s, s + 15 * M}); N.add("lunch"); E.add(new long[]{s + 3 * H, s + 4 * H});
            for (long t = d * 24 * H + 7 * H; t < d * 24 * H + 22 * H; t += 12 * M) O.add(new Forecast.Open(t, t + M, "chat", "", 1));
            if (d != 4) O.add(new Forecast.Open(s + 18 * M, s + 25 * M, "notes", "", 3));
            O.add(new Forecast.Open(d * 24 * H + (8 + r.nextInt(12)) * H + M, 0, "news", "", 10));
        }
        Collections.sort(O, new Comparator<Forecast.Open>() { public int compare(Forecast.Open x, Forecast.Open y) { return Long.compare(x.at, y.at); } });
        is("the notes after the standup, nothing after lunch: the chat is always open", After.follows(N, E, O).toString(), "{standup=notes}");
        is("two times are too few", After.follows(N.subList(0, 4), E.subList(0, 4), O).toString(), "{}");
        is("nothing known", After.follows(N, E, new ArrayList<Forecast.Open>()).size(), 0);
        System.out.println(fails == 0 ? "AfterTest ok" : "AfterTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

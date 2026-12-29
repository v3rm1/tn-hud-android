package com.tokyonight.hud.live;

import java.util.*;

/** The sums behind the figures. */
public class AnswersTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L, D = 86400000L;
    static long at(int d, int m) { return AheadTest.at(d, m); }
    public static void main(String[] a) {
        ArrayList<long[]> L = new ArrayList<long[]>(); for (int d = 0; d < 8; d++) for (int h = 8; h < 24; h++) L.add(new long[]{at(d, h * 60), d == 3 && h > 19 ? 101 : 100 - (h - 8) * (d % 2 == 0 ? 5 : 7)});
        float[][] v = Answers.evenings(L, 40, at(8, 1080), at(8, 1380)); is("evenings without the charger", v.length, 7); is("as much as they lost", Answers.quantile(v, 10, 0) + " " + Answers.quantile(v, 10, 0.99) + " " + v[0][0], "5.0 15.0 40.0"); is("never below nothing", Answers.quantile(Answers.evenings(L, 8, at(8, 1080), at(8, 1380)), 10, 0), 0.0);
        is("a hole in the record", Float.isNaN(Answers.level(L, at(0, 1439))) + " " + Answers.level(L, at(0, 510)), "true 97.5");
        float[] dr = new float[24]; Arrays.fill(dr, 6); float[][] k = Answers.likely(dr, 50, at(1, 1080), at(1, 1380), 200); float mid = Answers.quantile(k, 10, 0.5); is("from the hours: " + mid, mid > 14 && mid < 26 && Answers.quantile(k, 10, 0.1) < mid - 5, true);
        double[] s = {0.8, 1, 1, 1.4}; is("caught", Math.round(100 * Answers.caught(30, 5, s)) + " " + Math.round(100 * Answers.caught(2, 5, s)) + " " + (Answers.caught(8, 5, s) > 0.4 && Answers.caught(8, 5, s) < 0.7), "100 0 true"); is("in words", Answers.chance(1) + ", " + Answers.chance(0.3) + ", " + Answers.chance(0), "safe, one in three, gone");
        String m = ""; for (int i = 0; i < 5; i++) m = Answers.moved(m, "tax letter", 100 + i); m = Answers.moved(m, "call Mia", 104); List<Object[]> z = Answers.slipped(m, Arrays.asList("Tax letter", "call Mia"), 110); is("slipped", z.get(0)[0] + " " + z.get(0)[1] + " " + z.get(0)[2] + " " + z.size(), "tax letter 5 10 2"); is("done ones go", Answers.slipped(m, Arrays.asList("milk"), 110).size(), 0);
        List<long[]> f = Answers.usable(new long[]{at(1, 840), at(1, 960)}, new long[]{at(1, 900), at(1, 1020)}, new int[]{0, 25}, new int[]{15, 0}, at(1, 720), at(1, 1320)); StringBuilder b = new StringBuilder(); for (long[] g : f) b.append((g[0] - at(1, 0)) / M).append('-').append((g[1] - at(1, 0)) / M).append(' '); is("sixty minutes that are none", b.toString(), "720-840 1020-1320 ");
        List<Forecast.Open> O = new ArrayList<Forecast.Open>(); O.add(new Forecast.Open(at(1, 1200), at(1, 1212), "chat", "home", AppGroups.SOCIAL)); O.add(new Forecast.Open(at(1, 1230), at(1, 1245), "video", "home", AppGroups.MEDIA)); O.add(new Forecast.Open(at(1, 600), at(1, 610), "video", "work", AppGroups.MEDIA));
        List<Ahead.Stay> S = Arrays.asList(new Ahead.Stay("home", at(1, 0), at(1, 480)), new Ahead.Stay("out", at(1, 480), at(1, 510)), new Ahead.Stay("work", at(1, 510), at(1, 1020)), new Ahead.Stay("home", at(1, 1020), at(2, 0))); int[] sp = Answers.spent(O, S, new ArrayList<long[]>(), Arrays.asList(new long[]{at(1, 900), at(1, 915)}), at(1, 0), at(1, 1260));
        is("what it went to", sp[33] + " " + sp[40] + " " + sp[60] + " " + sp[80] + " " + sp[82] + " " + sp[70] + " " + sp[90] + " | " + Arrays.toString(Answers.sum(sp)), "4 2 1 1 3 0 0 | [58, 2, 33, 1, 2]");
        List<Long> mine = Arrays.asList(5 * M, 20 * M, 30 * M, 60 * M, 40 * M); is("due", Answers.due(mine, 20 * M) + " " + (Answers.due(mine, 90 * M) > 1) + " " + Answers.due(mine.subList(0, 3), H), "0.5 true -1.0");
        is("what asks most", (Answers.weight("can you come at 18:30?") > Answers.weight("can you bring the wine?")) + " " + (Answers.weight("can you bring the wine?") > Answers.weight("see you at 18:30")) + " " + (Answers.weight("see you at 18:30") > Answers.weight("haha nice")) + " " + (Answers.weight("https://x.y/?a=1") < 0.2), "true true true true"); is("says", Answers.says(Arrays.asList("haha", "can you bring the wine?", "tomorrow is fine")) + "; " + Answers.says(Arrays.asList("ok")), "a question, a time; nothing asked");
        System.out.println(fails == 0 ? "AnswersTest ok" : "AnswersTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

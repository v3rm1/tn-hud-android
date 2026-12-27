package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/** Lengths: when an event was really over, and what is usual */
public class LengthsTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static final long M = 60000L;
    static ArrayList<long[]> spans(int... m) { ArrayList<long[]> L = new ArrayList<long[]>(); for (int i = 0; i < m.length; i += 2) L.add(new long[]{m[i] * M, m[i + 1] * M}); return L; }
    /** fixes at minutes, metres north of the place */
    static ArrayList<double[]> fixes(int... v) { ArrayList<double[]> L = new ArrayList<double[]>(); for (int i = 0; i < v.length; i += 2) L.add(new double[]{v[i] * M, 49.48 + v[i + 1] / 111000.0, 8.46}); return L; }

    public static void main(String[] a) {
        is("a name without its date", Lengths.name("Standup 27.12. (KW 52)"), "standup kw"); is("letters stay", Lengths.name("Zahnärztin"), "zahnärztin");

        is("the call's end", Lengths.callEnd(spans(98, 110, 111, 124), 100 * M, 115 * M) / M, 124); is("no call", Lengths.callEnd(spans(), 100 * M, 115 * M), 0);
        is("opened long after the start: another call", Lengths.callEnd(spans(130, 140), 100 * M, 160 * M), 0); is("opened again an hour later", Lengths.callEnd(spans(100, 118, 170, 180), 100 * M, 115 * M) / M, 118);
        is("closed at once", Lengths.callEnd(spans(99, 101), 100 * M, 115 * M), 0);

        is("you left", Lengths.leftAt(fixes(95, 900, 100, 10, 120, 0, 135, 20, 150, 10, 165, 5, 172, 600), 100 * M, 160 * M) / M, 168);
        is("you stayed on", Lengths.leftAt(fixes(100, 0, 130, 10, 150, 0, 340, 10, 345, 900), 100 * M, 160 * M), 0);
        is("no fix near the moment", Lengths.leftAt(fixes(100, 0, 130, 10, 150, 0, 200, 900), 100 * M, 160 * M), 0); is("no fix at all", Lengths.leftAt(fixes(), 100 * M, 160 * M), 0);

        String s = Lengths.line("standup", 1, 15, 24) + Lengths.line("standup", 2, 15, 22) + Lengths.line("dentist", 2, 30, 60) + "broken\n" + Lengths.line("standup", 3, 15, 31);
        HashMap<String, int[]> o = Lengths.over(Lengths.list(s));
        is("three times are enough, one isn't", o.size(), 1); is("in order", Arrays.toString(o.get("standup")), "[7, 9, 16]"); is("the middle one", Lengths.median(o.get("standup")), 9);
        is("worth saying", Lengths.matters(9, 15), true); is("four minutes aren't", Lengths.matters(4, 15), false); is("nor six in an hour", Lengths.matters(6, 60), false); is("shorter counts too", Lengths.matters(-15, 60), true);

        long[] at = {0, 60 * M}, end = {30 * M, 90 * M}; int[] way = {0, 20};
        double usual = Odds.play(at, end, way, new int[][]{{0, 0, 0}, null}, 0, M, Odds.USUAL, 7)[1], late = Odds.play(at, end, way, new int[][]{{25, 30, 40}, null}, 0, M, Odds.USUAL, 7)[1];
        is("one that always runs over makes the next one unlikely", late < 0.2 && usual > 0.5, true);

        HomeData.Item x = new HomeData.Item(), y = new HomeData.Item(); x.at = 10 * 60 * M; x.end = 11 * 60 * M; y.at = x.at; y.end = x.end; y.likely = x.end + 30 * M;
        is("free time begins later", DayPlan.gaps(new ArrayList<HomeData.Item>(Arrays.asList(y)), 0, 20 * 60 * M).get(1)[0] - DayPlan.gaps(new ArrayList<HomeData.Item>(Arrays.asList(x)), 0, 20 * 60 * M).get(1)[0], 30 * M);
        System.out.println("LengthsTest ok");
    }
}

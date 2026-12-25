package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;

/** Fork: day B's events and how the two days compare */
public class ForkTest {
    static int fail;
    static final long M = 60000L;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static HomeData.Item ev(long id, String t, long from, long to) { HomeData.Item i = new HomeData.Item(); i.id = id; i.title = t; i.at = from * M; i.end = to * M; return i; }
    static String day(ArrayList<HomeData.Item> L) { StringBuilder b = new StringBuilder(); for (HomeData.Item i : L) b.append(i.title).append(i.at / M).append(' '); return b.toString().trim(); }
    static String s(Fork.Score s) { return "free " + s.free / M + " longest " + s.longest / M + " clashes " + s.clashes + " way " + s.way + " wet " + s.wet + " done " + s.last / M; }
    public static void main(String[] a) {
        ArrayList<HomeData.Item> A = new ArrayList<HomeData.Item>(Arrays.asList(ev(1, "a", 60, 120), ev(2, "b", 180, 240)));
        is("closed", Fork.on(), false);
        Fork.open();
        is("open", Fork.on() + " " + Fork.count(), "true 0");
        Fork.move(A.get(0), 300 * M, 360 * M);
        is("day B, in its own order", day(Fork.day(A)), "b180 a300");
        is("day A is untouched", day(A), "a60 b180");
        Fork.move(A.get(0), 60 * M, 120 * M);
        is("moved back is not moved", Fork.count(), 0);
        Fork.close();
        is("dropped", Fork.on() + " " + day(Fork.day(A)), "false a60 b180");

        long[][] ev = {{60 * M, 120 * M}, {180 * M, 240 * M}};
        is("two events", s(Fork.score(ev, new int[]{0, 0}, new int[]{0, 60}, 0, 400 * M)), "free 280 longest 160 clashes 0 way 0 wet 1 done 240");
        is("together: a longer stretch", s(Fork.score(new long[][]{{60 * M, 120 * M}, {120 * M, 180 * M}}, new int[]{0, 0}, new int[]{-1, -1}, 0, 400 * M)), "free 280 longest 220 clashes 0 way 0 wet 0 done 180");
        is("the way doesn't fit between", s(Fork.score(ev, new int[]{0, 70}, new int[]{0, 0}, 0, 400 * M)), "free 220 longest 160 clashes 1 way 70 wet 0 done 240");
        is("what is past doesn't count", s(Fork.score(ev, new int[]{0, 0}, new int[]{60, 0}, 150 * M, 400 * M)), "free 190 longest 160 clashes 0 way 0 wet 0 done 240");
        is("nothing on", s(Fork.score(new long[0][], new int[0], new int[0], 0, 400 * M)), "free 400 longest 400 clashes 0 way 0 wet 0 done 0");
        System.out.println(fail == 0 ? "ForkTest ok" : "ForkTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

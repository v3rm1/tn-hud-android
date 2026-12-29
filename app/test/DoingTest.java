package com.tokyonight.hud.live;

import java.util.*;

/** A task goes where such things were done. */
public class DoingTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    public static void main(String[] a) {
        ArrayList<Doing.Done> L = new ArrayList<Doing.Done>();
        ArrayList<long[]> G = new ArrayList<long[]>(); G.add(new long[]{at(28, 600), at(28, 720)}); G.add(new long[]{at(28, 780), at(28, 1320)}); long H = 30 * M, end = at(28, 1320);
        long[] s = Doing.slot(G, H, end, L, "water the plants", null); is("nothing known: the first gap", s[0] + " " + (s[1] == at(28, 600)), "0 true");
        for (int d = 0; d < 10; d++) { if (d % 7 > 4) continue; L.add(new Doing.Done(at(d, 1110), "home", "call the bank")); L.add(new Doing.Done(at(d, 840), "work", "invoice for Mia")); }
        s = Doing.slot(G, H, end, L, "call the landlord", null); long m = (s[1] - at(28, 0)) / M; is("calls about half past six: " + m, s[0] == 1 && m >= 1050 && m <= 1140, true);
        s = Doing.slot(G, H, end, L, "invoice for Tom", null); m = (s[1] - at(28, 0)) / M; is("invoices about two: " + m, m >= 780 && m <= 870, true);
        s = Doing.slot(G, H, at(28, 900), L, "call the landlord", null); is("never after the deadline", s[1] + H <= at(28, 900), true);
        is("no room", Doing.slot(G, 20 * 60 * M, end, L, "x", null), null);
        s = Doing.slot(G, H, end, L, "call the landlord", new Doing.Where() { public double at(String p, long t) { return p.equals("home") ? (t > LivesTest.at(28, 1200) ? 1 : 0) : 0.5; } });
        is("later when you are home later", s[1] > at(28, 1130), true);
        Doing.take(G, 1, at(28, 1080), at(28, 1110)); StringBuilder b = new StringBuilder(); for (long[] g : G) b.append((g[0] - at(28, 0)) / M).append('-').append((g[1] - at(28, 0)) / M).append(' ');
        is("the gap in two", b.toString(), "600-720 780-1075 1125-1320 ");
        is("kept", Doing.list(Doing.keep(L)).size() + " " + Doing.list(Doing.keep(L)).get(1).text, L.size() + " invoice for Mia");
        System.out.println(fails == 0 ? "DoingTest ok" : "DoingTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

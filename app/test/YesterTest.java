package com.tokyonight.hud.live;

import java.util.*;

/** A day as it was guessed and as it was. */
public class YesterTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    public static void main(String[] a) {
        ArrayList<Ghosts.Guess> G = new ArrayList<Ghosts.Guess>(); G.add(new Ghosts.Guess(at(1, 490), "leave home, then out", "home", 0.9)); G.add(new Ghosts.Guess(at(1, 515), "at work", "work", 0.9)); G.add(new Ghosts.Guess(at(1, 1050), "home", "home", 0.8)); G.add(new Ghosts.Guess(at(1, 1140), "gym", "gym", 0.5));
        List<Ahead.Stay> S = Arrays.asList(new Ahead.Stay("home", at(0, 1000), at(1, 495)), new Ahead.Stay("out", at(1, 495), at(1, 520)), new Ahead.Stay("work", at(1, 520), at(1, 1100)), new Ahead.Stay("cinema", at(1, 1120), at(1, 1250)), new Ahead.Stay("home", at(1, 1270), at(2, 480)));
        StringBuilder b = new StringBuilder(); for (Yester.Row r : Yester.beside(G, S, at(1, 0), at(2, 0))) b.append(r.title).append('=').append(r.side).append(r.off ? "! " : " ");
        is("beside", b.toString(), "leave home, then out=08:15 at work=08:40 home=3 h 40 later! cinema=not guessed! gym=not so! ");
        String t = at(1, 0) / M + "|" + at(1, 490) / M + "|leave home|home|90\n" + at(2, 0) / M + "|" + at(2, 490) / M + "|leave home|home|80\nrubbish";
        is("one day's", Yester.of(t, at(2, 0)).size() + " " + Yester.of(t, at(2, 0)).get(0).share, "1 0.8");
        System.out.println(fails == 0 ? "YesterTest ok" : "YesterTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

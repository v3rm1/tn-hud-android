package com.tokyonight.hud.live;

import java.util.*;

/** What you usually choose comes first. */
public class WontTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        is("nothing known", Arrays.toString(Wont.order(new double[]{0, 0, 0})), "[0, 1, 2]");
        is("too few", Arrays.toString(Wont.order(new double[]{0, 2, 0})), "[0, 1, 2]");
        is("one leads, the rest stay", Arrays.toString(Wont.order(new double[]{1, 0, 6, 0})), "[2, 0, 1, 3]");
        is("two", Arrays.toString(Wont.order(new double[]{0, 4, 1, 5})), "[3, 1, 0, 2]");
        is("one among many is no habit", Arrays.toString(Wont.order(new double[]{9, 9, 9, 9, 3})), "[0, 1, 2, 3, 4]".replace("[0, 1, 2, 3, 4]", "[0, 1, 2, 3, 4]"));
        List<String> W = Arrays.asList("join", "alarm before", "done", "odds 82 %");
        is("a swipe", Wont.swipe(W, new double[]{1, 5, 0, 0}) + " " + Wont.swipe(W, new double[]{3, 3, 0, 0}) + " " + Wont.swipe(W, new double[]{0, 0, 9, 0}) + " " + Wont.swipe(W, new double[]{0, 0, 0, 9}), "1 -1 -1 -1");
        is("plain", Wont.plain("odds 82 %"), "odds # %");
        ArrayList<Ghosts.Guess> G = new ArrayList<Ghosts.Guess>(); for (int i = 1; i < 5; i++) G.add(new Ghosts.Guess(i, "g" + i, "", i / 5.0));
        is("guesses sure enough", Ghosts.sure(G, 0).size() + " " + Ghosts.sure(G, 0.5).size() + " " + Ghosts.sure(G, 0.95).size() + " " + Ghosts.sure(new ArrayList<Ghosts.Guess>(), 0.5).size(), "4 2 1 0");
        System.out.println(fails == 0 ? "WontTest ok" : "WontTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

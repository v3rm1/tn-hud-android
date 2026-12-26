package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;

/** Gather: what stands for a thing, and what goes with it */
public class GatherTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    public static void main(String[] a) {
        is("the words worth looking for", Gather.words("Dinner with Mia at Da Lucia, 19:00"), "[lucia, mia]"); is("none in a plain title", Gather.words("Team meeting 2"), "[]"); is("nothing", Gather.words(null), "[]");
        ArrayList<String> known = new ArrayList<String>(Arrays.asList("mia berg", "tom", "will"));
        is("who is in it", Gather.names("Dinner with Mia, will call", Arrays.asList("anna.smith@example.org", "Mia Berg"), known), "[mia, anna]"); is("a stranger's name is only a word", Gather.names("Coffee with Zoe", new ArrayList<String>(), known), "[]");
        ArrayList<String> n = new ArrayList<String>(Arrays.asList("mia")), w = new ArrayList<String>(Arrays.asList("lucia", "bio"));
        is("from her", Gather.match("Mia Berg", "see you", n, w), 2); is("about her", Gather.match("Tom", "is Mia coming?", n, w), 1); is("her and the place", Gather.match("Mia", "table at Lucia's", n, w), 3); is("no part of a word", Gather.match("Shop", "biography of Miami", n, w), 0); is("the start of a long one", Gather.match("Mail", "luciano's", n, w), 1);
        System.out.println("GatherTest ok");
    }
}

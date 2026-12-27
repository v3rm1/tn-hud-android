package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/** Spaces: which open apps are used together, and how they stand in the switcher */
public class SpacesTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }

    public static void main(String[] a) {
        ArrayList<String> p = new ArrayList<String>(); ArrayList<Long> t = new ArrayList<Long>(); long at = 0;
        String[][] runs = {{"web", "notes", "web", "notes", "pdf", "notes"}, {"maps", "rail", "maps", "rail", "tickets", "maps"}, {"web", "chat"}, {"maps", "chat"}, {"cam", "chat"}, {"music", "chat"}};
        for (int i = 0; i < 6; i++) for (String[] r : runs) { at += 3600000L; for (String s : r) { p.add(s); t.add(at += 30000L); } }
        HashMap<String, Float> k = Spaces.ties(p, t);
        is("the chat goes with everything, so with nothing much", k.get("chat|web") * 2 < k.get("notes|web"), true);
        ArrayList<ArrayList<String>> g = Spaces.group(Arrays.asList("chat", "maps", "web", "rail", "notes", "clock", "pdf", "tickets"), k);
        ArrayList<String> said = new ArrayList<String>(); for (ArrayList<String> x : g) { java.util.Collections.sort(x); said.add(x.toString()); } java.util.Collections.sort(said);
        is("work and trip", said, "[[maps, rail, tickets], [notes, pdf, web]]");
        is("only open ones", Spaces.group(Arrays.asList("web", "maps"), k), "[]");
        is("a few times is not often", Spaces.ties(Arrays.asList("a", "b", "a"), Arrays.asList(0L, 1L, 2L)), "{}");
        ArrayList<String> many = new ArrayList<String>(); HashMap<String, Float> all = new HashMap<String, Float>(); for (char x = 'a'; x < 'i'; x++) { many.add("" + x); for (char y = (char) (x + 1); y < 'i'; y++) all.put(x + "|" + y, 0.9f); }
        for (ArrayList<String> x : Spaces.group(many, all)) is("five at most", x.size() <= 5, true);

        is("a group stands where its newest is", Spaces.order(Arrays.asList("chat", "maps", "web", "rail", "notes"), Arrays.asList(null, "T", "W", "T", "W")), "[chat, maps, rail, web, notes]");
        String s = "trip\tcom.maps,de.rail\nwork\torg.notes\n";
        is("kept and read", Spaces.write(Spaces.read(s)), s); is("a broken line goes", Spaces.write(Spaces.read("x\n" + s)), s);
        is("the home a swipe ends in", OverThread.ofGesture(1200, 2500), true); is("a home asked for later", OverThread.ofGesture(2600, 2500), false); is("opened at the side: any home counts", OverThread.ofGesture(1200, 0), false);
        System.out.println("SpacesTest ok");
    }
}

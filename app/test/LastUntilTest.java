package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;

/** LastUntil: what rests so that the charge lasts */
public class LastUntilTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    static ArrayList<String> l(String... s) { return new ArrayList<String>(Arrays.asList(s)); }
    public static void main(String[] a) {
        final long H = 3600000L, now = 1000 * H; ArrayList<String> o = l("a", "b", "c"); HashSet<String> none = new HashSet<String>(), b = new HashSet<String>(l("b"));
        is("short: the dearest rests", LastUntil.next(l(), o, none, now + 3 * H, now + 5 * H, now, false), "[a]"); is("still short: one more", LastUntil.next(l("a"), o, none, now + 4 * H, now + 5 * H, now, false), "[a, b]"); is("one that stays awake", LastUntil.next(l("a"), o, b, now + 4 * H, now + 5 * H, now, false), "[a, c]");
        is("it fits: as it is", LastUntil.next(l("a", "b"), o, none, now + 5 * H + 1, now + 5 * H, now, false), "[a, b]"); is("to spare: one wakes", LastUntil.next(l("a", "b"), o, none, now + 7 * H, now + 5 * H, now, false), "[a]"); is("no more to rest", LastUntil.next(l("a", "b", "c"), o, none, now + H, now + 5 * H, now, false), "[a, b, c]");
        is("on the charger", LastUntil.next(l("a", "b"), o, none, now + H, now + 5 * H, now, true), "[]"); is("over", LastUntil.next(l("a"), o, none, now + H, now, now, false), "[]"); is("pace unknown", LastUntil.next(l("a"), o, none, 0, now + 5 * H, now, false), "[a]");
        HashMap<String, Long> c = new HashMap<String, Long>(); c.put("places", 9000L); c.put("signal", 12000L); ArrayList<String> r = LastUntil.order(c); is("the dearest first, the rest as listed", r.get(0) + ", " + r.get(1) + ", " + r.get(2) + " " + (r.size() == LastUntil.PARTS.length), "signal, places, " + LastUntil.MODEL + " true");
        is("flat", (LastUntil.flat(43, 10, now) - now) / 60000L, 240); is("no pace", LastUntil.flat(43, -1, now), 0);
        is("asked", LastUntil.parse("last until 22:00") + " " + LastUntil.parse("the phone must last until 9 pm") + " " + LastUntil.parse("make it last till bedtime") + " " + LastUntil.parse("battery lasts until midnight") + " " + LastUntil.parse("stop resting") + " " + LastUntil.parse("last until friday") + " " + LastUntil.parse("how long will it last"), "1320 1260 -2 1440 -3 -1 -1");
        System.out.println("LastUntilTest ok");
    }
}

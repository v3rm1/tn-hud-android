package com.tokyonight.hud.live;

/** Chord (both volume keys), Voice.whisper, and the answer haptic */
public class ChordTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        Chord c = new Chord();
        c.key(true, true, 1000);
        is("one key is not a chord", c.ready(5000, 700), false);
        c.key(false, true, 1100);
        is("too early", c.ready(1500, 700), false);
        is("held long enough", c.ready(1900, 700), true);
        is("only once", c.ready(2500, 700), false);
        c.key(true, false, 2600);
        c.key(false, true, 2700);
        is("a key let go and pressed again does not refire", c.ready(5000, 700), false);
        c.key(false, false, 2800);
        c.key(true, true, 3000); c.key(false, true, 3010);
        is("fires again after both were let go", c.ready(3800, 700), true);
        Chord d = new Chord();
        d.key(true, true, 0); d.key(false, true, 10); d.key(true, false, 300);
        is("let go before the hold time", d.ready(2000, 700), false);
        // whisper: the switch, or a silent phone without headphones
        is("on", Voice.whisper(true, 2, false), true);
        is("off, ringer on", Voice.whisper(false, 2, false), false);
        is("vibrate, no headphones", Voice.whisper(false, 1, false), true);
        is("silent, no headphones", Voice.whisper(false, 0, false), true);
        is("silent with headphones", Voice.whisper(false, 0, true), false);
        is("first line", Voice.glance("Leave at 8:40. Then take the 41."), "Leave at 8:40.");
        is("long line cut", Voice.glance(new String(new char[200]).replace((char) 0, (char) 120)).length(), 90);
        Shake sk = new Shake();
        is("one jolt", sk.feed(1000, 30), false);
        is("two jolts", sk.feed(1300, 30), false);
        is("three jolts shake", sk.feed(1700, 30), true);
        is("quiet after", sk.feed(2000, 30) || sk.feed(2300, 30) || sk.feed(2600, 30), false);
        Shake s2 = new Shake();
        is("soft is nothing", s2.feed(1000, 12) || s2.feed(1300, 12) || s2.feed(1700, 12), false);
        is("too slow", s2.feed(10000, 30) || s2.feed(11000, 30) || s2.feed(12000, 30), false);
        is("too close together", new Shake().feed(1000, 30) || new Shake().feed(1050, 30), false);
        // the answer signature differs from the others
        java.util.HashSet<String> feel = new java.util.HashSet<String>();
        for (int k = 10; k <= 20; k++) { Object[] sh = MetroFx.shape(k); feel.add(java.util.Arrays.toString((long[]) sh[0]) + java.util.Arrays.toString((int[]) sh[1])); }
        is("eleven distinct signatures", feel.size(), 11);
        System.out.println(fail == 0 ? "ChordTest ok" : "ChordTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

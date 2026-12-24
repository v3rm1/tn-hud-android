package com.tokyonight.hud.live;

/** Situ.Hold: contexts are entered and left after a short hold, navigation and timers at once */
public class SituTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        Situ.Hold h = new Situ.Hold();
        is("starts normal", h.step(Situ.NORMAL, 0), Situ.NORMAL);
        is("moving not yet", h.step(Situ.MOVING, 1000), Situ.NORMAL);
        is("moving after 6 s", h.step(Situ.MOVING, 7100), Situ.MOVING);
        is("a pause at a crossing keeps it", h.step(Situ.NORMAL, 9000), Situ.MOVING);
        is("still kept after 10 s", h.step(Situ.NORMAL, 19000), Situ.MOVING);
        is("walking again resets the leave", h.step(Situ.MOVING, 20000), Situ.MOVING);
        is("gone 15 s: left", h.step(Situ.NORMAL, 21000) == Situ.MOVING && h.step(Situ.NORMAL, 36100) == Situ.NORMAL, true);
        Situ.Hold n = new Situ.Hold();
        is("navigation at once", n.step(Situ.NAVIGATING, 100), Situ.NAVIGATING);
        is("navigation ends at once", n.step(Situ.NORMAL, 200), Situ.NORMAL);
        Situ.Hold t = new Situ.Hold();
        is("timer at once", t.step(Situ.TIMER, 5), Situ.TIMER);
        is("timer over", t.step(Situ.NORMAL, 6), Situ.NORMAL);
        Situ.Hold f = new Situ.Hold();
        f.step(Situ.LISTENING, 0);
        is("flicker between two readings never lands", f.step(Situ.LISTENING, 1000) == Situ.NORMAL && f.step(Situ.NORMAL, 2000) == Situ.NORMAL && f.step(Situ.LISTENING, 3000) == Situ.NORMAL, true);
        is("morph settled", Situ.morph(5000), "1.0");
        System.out.println(fail == 0 ? "SituTest ok" : "SituTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

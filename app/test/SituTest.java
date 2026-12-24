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
        is("night charging", ModeEngine.want(true, 23 * 60, true, "home", false, false), "NIGHTSTAND");
        is("work hours", ModeEngine.want(false, 10 * 60, true, "work", false, true), "COMMUTE");
        is("work, no earbuds", ModeEngine.want(false, 10 * 60, true, "work", false, false), "DEEP WORK");
        is("weekend at work", ModeEngine.want(false, 10 * 60, false, "work", false, false), "");
        is("evening at home", ModeEngine.want(false, 19 * 60, true, "home", false, true), "HOME EVENING");
        is("camera first", ModeEngine.want(false, 10 * 60, true, "work", true, true), "PHOTO WALK");
        is("a new want waits", ModeEngine.settle("COMMUTE", "", 1000), "");
        is("still waiting at 60 s", ModeEngine.settle("COMMUTE", "", 61000), "");
        is("acted on at 90 s", ModeEngine.settle("COMMUTE", "", 91500), "COMMUTE");
        is("a blip resets", ModeEngine.settle("", "COMMUTE", 92000) + ModeEngine.settle("COMMUTE", "COMMUTE", 93000), "COMMUTECOMMUTE");
        Posture ps = new Posture();
        is("upright in the hand", ps.feed(0, 9.5f, 1, 0) || ps.feed(0, 9.5f, 1, 3000), false);
        Posture fl = new Posture();
        fl.feed(0, 0, 9.8f, 0);
        is("flat but not yet", fl.feed(0, 0, 9.8f, 1000), false);
        is("flat for 2 s: desk", fl.feed(0, 0, 9.8f, 2500), true);
        is("lifted briefly stays", fl.feed(0, 9.5f, 1, 3000), true);
        Posture sd = new Posture();
        sd.feed(9.5f, 0, 1, 0);
        is("on its side: desk", sd.feed(9.5f, 0, 1, 2500), true);
        is("scale", Posture.scale(true) + " " + Posture.scale(false), "0.85 1.0");
        is("morph settled", Situ.morph(5000), "1.0");
        System.out.println(fail == 0 ? "SituTest ok" : "SituTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

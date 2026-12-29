package com.tokyonight.hud.live;

import java.util.*;

/** Which pop-ups wait for a pause. */
public class PauseTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    public static void main(String[] a) {
        HashMap<String, Pause.Rec> m = new HashMap<String, Pause.Rec>(); String[] app = Pause.keys("shop", null, false), mia = Pause.keys("chat", "Mia", true), tom = Pause.keys("chat", "Tom", true);
        is("nothing known: others wait, messages come", Pause.waits(Pause.chance(m, app, false), false) + " " + Pause.waits(Pause.chance(m, mia, true), true), "true false");
        for (int i = 0; i < 12; i++) { Pause.note(m, tom, true, false); Pause.note(m, mia, true, true); }
        is("Tom's are let go, Mia's opened", Pause.waits(Pause.chance(m, tom, true), true) + " " + Pause.waits(Pause.chance(m, mia, true), true), "true false");
        is("a new one in the same chat comes", Pause.waits(Pause.chance(m, Pause.keys("chat", "Kim", true), true), true), false);
        for (int i = 0; i < 12; i++) Pause.note(m, Pause.keys("door", null, false), true, true);
        is("an app you always open breaks in", Pause.waits(Pause.chance(m, Pause.keys("door", null, false), false), false), false);
        for (int i = 0; i < 40; i++) Pause.note(m, tom, true, true);
        is("learnt again", Pause.waits(Pause.chance(m, tom, true), true), false);
        Pause.note(m, app, false, true); is("at a pause is counted apart", m.get("shop").inAll + " " + m.get("shop").atAll, "0.0 1.0");
        HashMap<String, Pause.Rec> n = Pause.list(Pause.keep(m)); is("kept", n.size() + " " + Math.round(n.get("chat/Tom").in), m.size() + " " + Math.round(m.get("chat/Tom").in));
        is("asked", Pause.asked("What waited today?") + " " + Pause.asked("pauses") + " " + Pause.asked("pause the music"), "true true false");
        System.out.println(fails == 0 ? "PauseTest ok" : "PauseTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

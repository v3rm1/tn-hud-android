package com.tokyonight.hud.live;

import java.util.*;

/** A glance or longer: a habit is found, chance is not taken for one. */
public class VisitTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static Visit.Model model(boolean habit, long seed) {
        Random r = new Random(seed); ArrayList<Visit.One> L = new ArrayList<Visit.One>(); long t = AheadTest.at(0, 420);
        for (int i = 0; i < 500; i++) {
            boolean quick = r.nextInt(3) > 0; long gap = quick ? 2 * 60000L : 30 * 60000L; t += gap;
            boolean glance = habit ? r.nextInt(10) < (quick ? 9 : 2) : r.nextInt(2) == 0; long len = glance ? 15000 : 200000;
            L.add(new Visit.One(t, t + len, "home")); t += len;
        }
        return new Visit.Model().learn(L);
    }
    public static void main(String[] a) {
        Visit.Model m = model(true, 1);
        is("found: " + m.held + " of " + m.said, m.good() && m.held > 0.8 * m.said, true);
        double soon = 0, later = 0;
        for (int s = 1; s < 9; s++) { Visit.Model k = model(true, s); soon += k.p(k.last.end + 120000L, "home") / 8; later += k.p(k.last.end + 1800000L, "home") / 8; }
        is("soon after the last: a glance, nine in ten: " + soon, soon > 0.8 && soon < 0.97, true);
        is("after half an hour, two in ten: " + later, later > 0.1 && later < 0.35, true);
        int fooled = 0; for (int s = 0; s < 20; s++) if (model(false, 50 + s).good()) fooled++;
        is("fooled by chance", fooled, 0);
        is("nothing known", new Visit.Model().learn(new ArrayList<Visit.One>()).good(), false);
        System.out.println(fails == 0 ? "VisitTest ok" : "VisitTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

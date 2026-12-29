package com.tokyonight.hud.live;

import java.util.*;

/** A row looked at three times shrinks. */
public class StaleTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        HashMap<String, Stale.Seen> m = new HashMap<String, Stale.Seen>(); String[][] two = {{"x", "1"}, {"y", "1"}}, now = {{"x", "1"}, {"y", "2"}};
        m = Stale.looked(m, two); m = Stale.looked(m, two); is("two looks", Stale.small(m, "x", "1"), false);
        m = Stale.looked(m, now); is("three, and one that changed", Stale.small(m, "x", "1") + " " + Stale.small(m, "y", "2") + " " + Stale.small(m, "x", "3"), "true false false");
        is("kept", Stale.small(Stale.list(Stale.keep(m)), "x", "1"), true);
        is("gone is forgotten", Stale.looked(m, new String[][]{{"y", "2"}}).size(), 1);
        HomeData.Item e = new HomeData.Item(); e.kind = HomeData.TASK; e.title = "milk"; e.sub = "in 5 min"; String s = Stale.sign(e); e.sub = "in 4 min"; is("minutes are no news", Stale.sign(e), s);
        e.kind = HomeData.CHAT; s = Stale.sign(e); e.sub = "in 3 min"; is("a message is", Stale.sign(e).equals(s), false);
        e.kind = HomeData.TASK; is("may", Stale.may(e, 0), true); e.deadline = H; is("not when it is due", Stale.may(e, 0), false); e.deadline = 0; e.kind = HomeData.EVENT; is("nor an event", Stale.may(e, 0), false);
        System.out.println(fails == 0 ? "StaleTest ok" : "StaleTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

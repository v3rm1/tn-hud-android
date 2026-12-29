package com.tokyonight.hud.live;

import java.util.*;

/** What the lock leads with. */
public class ReasonTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    static Reason.Sign s(boolean m, boolean t, boolean f, String spot) { Reason.Sign s = new Reason.Sign(); s.message = m; s.stop = t; s.first = f; s.spot = spot; return s; }
    public static void main(String[] a) {
        ArrayList<Object[]> K = new ArrayList<Object[]>();
        is("the plain rule", Reason.lead(K, s(true, true, true, "h")) + " " + Reason.lead(K, s(true, false, true, "h")) + " " + Reason.lead(K, s(false, false, true, "h")) + " " + Reason.lead(K, s(false, false, false, "h")), "1 0 2 3");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 30; i++) { b.append(Reason.line(s(true, false, false, "work"), i % 5 == 0 ? 3 : 2)).append('\n'); b.append(Reason.line(s(false, false, false, "home"), 3)).append('\n'); b.append(Reason.line(s(true, false, false, "home"), 0)).append('\n'); }
        K = Reason.list(b.toString()); is("read", K.size(), 90);
        is("a message at work: the calendar first; at home: the message; else nothing", Reason.lead(K, s(true, false, false, "work")) + " " + Reason.lead(K, s(true, false, false, "home")) + " " + Reason.lead(K, s(false, false, false, "home")), "2 0 3");
        ArrayList<HomeData.Row> L = new ArrayList<HomeData.Row>(); for (String k : new String[]{"cell", "next", "chats"}) L.add(new HomeData.Row(k));
        b = new StringBuilder(); for (HomeData.Row r : LockClean.lead(L, "chats")) b.append(r.key).append(' '); is("to the top", b.toString(), "chats cell next ");
        is("not there", LockClean.lead(L, null).get(0).key + LockClean.lead(L, "x").size(), "chats3");
        System.out.println(fails == 0 ? "ReasonTest ok" : "ReasonTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}

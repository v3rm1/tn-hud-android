package com.tokyonight.hud.live;

public class TransitDestTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        is("home in the morning: work", TransitDest.autoDest(8, true, "home"), "work");
        is("home at the weekend: none", TransitDest.autoDest(8, false, "home"), "null");
        is("home in the evening: none", TransitDest.autoDest(19, true, "home"), "null");
        is("at work in the afternoon: home", TransitDest.autoDest(16, true, "work"), "home");
        is("at work in the morning: none", TransitDest.autoDest(9, true, "work"), "null");
        is("away, weekday morning: work", TransitDest.autoDest(7, true, null), "work");
        is("away, evening: home", TransitDest.autoDest(18, true, null), "home");
        is("away, weekend: home", TransitDest.autoDest(10, false, null), "home");
        is("away, small hours weekday: none", TransitDest.autoDest(2, true, null), "null");
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(2026, 11, 23, 8, 41, 0);
        is("arrival", TransitDest.arrive("work", k.getTimeInMillis(), 0), "WORK 08:41");
        is("arrival with changes", TransitDest.arrive("work", k.getTimeInMillis(), 2), "WORK 08:41 \u00b7 2\u00d7");
        is("no arrival", TransitDest.arrive("work", 0, 0), "");
        is("walk 400 m", Transit.walkMin(400), 7);
        java.util.ArrayList<Transit.Dep> L = new java.util.ArrayList<Transit.Dep>();
        Transit.Dep d1 = new Transit.Dep(); d1.at = System.currentTimeMillis() + 2 * 60000L; Transit.Dep d2 = new Transit.Dep(); d2.at = System.currentTimeMillis() + 12 * 60000L; L.add(d1); L.add(d2);
        is("the one in 2 min is lost to a 7 min walk", Transit.catchable(L, 400).size(), 1);
        is("close by: all", Transit.catchable(L, 30).size(), 2);
        L.remove(1);
        is("none catchable: all shown", Transit.catchable(L, 400).size(), 1);
        long n0 = 1000000000000L, m1 = 60000L;
        long[] at = {n0 + 5 * m1, n0 + 12 * m1, n0 + 20 * m1};
        is("walk 4 + 1 spare: leave at +0..", LeaveBy.pick(n0 + 0, at, 4, new long[0]), 0);
        is("too early for the first", LeaveBy.pick(n0 - 15 * m1, at, 4, new long[0]), -1);
        is("first one told: wait for the next", LeaveBy.pick(n0, at, 4, new long[]{at[0]}), -1);
        is("first one missed: the next", LeaveBy.pick(n0 + 3 * m1, at, 4, new long[0]), 1);
        is("title in minutes", LeaveBy.title(n0, at[1], 4), "Leave in 7 min");
        is("title now", LeaveBy.title(at[1] - 5 * m1, at[1], 4), "Leave now");
        is("body", LeaveBy.body("4", "Helsfyr", "Jernbanetorget", 7, "WORK 00:14"), "4 to Helsfyr from Jernbanetorget (7 min on foot), arrives 00:14");
        System.out.println(fail == 0 ? "TransitDestTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}

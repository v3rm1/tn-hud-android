package com.tokyonight.hud.live;

/** Knock: how far a delay reaches */
public class KnockTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long M = 60000L;
    static long[] ms(long... min) { long[] r = new long[min.length]; for (int i = 0; i < r.length; i++) r[i] = min[i] * M; return r; }
    static String run(long[] at, long[] end, int[] tr, int first, long late) { StringBuilder b = new StringBuilder(); for (Knock.Effect e : Knock.run(at, end, tr, first, late * M)) b.append(b.length() > 0 ? ", " : "").append(e.event).append(": ").append(Knock.say(e.late)); return b.toString(); }
    public static void main(String[] a) {
        long[] at = ms(60, 125, 200, 400), end = ms(120, 180, 260, 460); int[] tr = {0, 0, 10, 0};
        is("on time after all", run(at, end, tr, 0, -5), "0: just holds, 5 min spare, 1: just holds, 5 min spare");
        is("two late, the third takes it up", run(at, end, tr, 0, 12), "0: late by 12 min, 1: late by 7 min, 2: just holds, 3 min spare");
        is("all the way to the long gap", run(at, end, tr, 0, 30), "0: late by 30 min, 1: late by 25 min, 2: late by 15 min, 3: holds, 2 h 5 spare");
        is("from the middle", run(at, end, tr, 2, 20), "2: late by 20 min, 3: holds, 2 h spare");
        is("the last one", run(at, end, tr, 3, 20), "3: late by 20 min");
        System.out.println(fail == 0 ? "KnockTest ok" : "KnockTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
